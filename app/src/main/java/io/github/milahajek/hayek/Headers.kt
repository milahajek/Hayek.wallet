package io.github.milahajek.hayek

import java.io.File
import java.io.RandomAccessFile
import java.math.BigInteger
import java.security.MessageDigest

/**
 * Vlastní ověřování řetězu bitcoinových bloků (hlaviček), nezávisle na tom, co tvrdí server.
 *
 * Proč: peněženka se ptá Electrum serveru a ten by mohl ukázat „potvrzenou“ platbu v bloku, který neexistuje.
 * Tady si proto u každé potvrzené platby ověříme, že její blok opravdu patří do skutečného řetězu:
 *  - starší bloky musí navazovat na kontrolní body zabudované v aplikaci (hash posledního bloku každých 2016 bloků),
 *  - novější bloky (za posledním kontrolním bodem) musí navazovat jeden na druhý a KAŽDÝ musí mít odvedenou práci
 *    (proof-of-work) na obtížnosti, kterou si sami přepočítáváme podle pravidel sítě.
 * Podvrhnout takový blok znamená skutečně ho vytěžit – tedy vynaložit výkon celé sítě.
 */
object HeaderMath {
    const val SIZE = 80
    const val CHUNK = 2016
    private const val TIMESPAN = 14L * 24 * 3600
    val MAX_TARGET: BigInteger = BigInteger("00000000FFFF0000000000000000000000000000000000000000000000000000", 16)

    private fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }

    /** Hash hlavičky tak, jak se běžně zapisuje (obráceně, 64 hex znaků). */
    fun hash(h: ByteArray, off: Int = 0): String {
        val md = MessageDigest.getInstance("SHA-256")
        md.update(h, off, SIZE)
        return hex(md.digest(md.digest()).reversedArray())
    }
    fun prevHash(h: ByteArray, off: Int = 0): String = hex(h.copyOfRange(off + 4, off + 36).reversedArray())
    private fun u32(h: ByteArray, at: Int): Long =
        (h[at].toLong() and 0xff) or ((h[at + 1].toLong() and 0xff) shl 8) or ((h[at + 2].toLong() and 0xff) shl 16) or ((h[at + 3].toLong() and 0xff) shl 24)
    fun time(h: ByteArray, off: Int = 0): Long = u32(h, off + 68)
    fun bits(h: ByteArray, off: Int = 0): Long = u32(h, off + 72)

    fun bitsToTarget(bits: Long): BigInteger {
        val exp = (bits ushr 24).toInt()
        val mant = BigInteger.valueOf(bits and 0x007fffff)
        require(exp in 3..0x20 && bits and 0x00800000L == 0L) { "bits" }
        return mant.shiftLeft(8 * (exp - 3))
    }

    fun targetToBits(target: BigInteger): Long {
        var bytes = target.toByteArray().dropWhile { it == 0.toByte() }
        var size = bytes.size
        while (bytes.size < 3) bytes = bytes + 0
        var base = ((bytes[0].toLong() and 0xff) shl 16) or ((bytes[1].toLong() and 0xff) shl 8) or (bytes[2].toLong() and 0xff)
        if (base >= 0x800000) { size++; base = base shr 8 }
        return (size.toLong() shl 24) or base
    }

    /** Obtížnost dalšího období z prvního a posledního bloku období právě skončeného (pravidlo sítě Bitcoin). */
    fun nextTarget(firstTime: Long, lastTime: Long, lastBits: Long, maxTarget: BigInteger = MAX_TARGET): BigInteger {
        val actual = (lastTime - firstTime).coerceIn(TIMESPAN / 4, TIMESPAN * 4)
        val t = bitsToTarget(lastBits).multiply(BigInteger.valueOf(actual)).divide(BigInteger.valueOf(TIMESPAN))
            .min(maxTarget)
        return bitsToTarget(targetToBits(t))
    }

    /** Má hlavička odvedenou práci pro cíl [target] a hlásí právě tuto obtížnost? */
    fun hasWork(h: ByteArray, off: Int, target: BigInteger): Boolean =
        bits(h, off) == targetToBits(target) && BigInteger(hash(h, off), 16) <= target
}

/** Kontrolní bod: hash posledního bloku období a obtížnost (cíl) období následujícího. */
class Checkpoint(val hash: String, val nextTarget: BigInteger)

class ChainMismatch(msg: String) : Exception(msg)

/**
 * Ověřený řetěz hlaviček. [fetch] (začátek, počet) vrací surové hlavičky ze serveru – nic z toho se nebere na slovo.
 * Hlavičky za posledním kontrolním bodem se ukládají do souboru, aby se příště stahovaly jen nové.
 */
class HeaderChain(
    private val dir: File,
    private val checkpoints: List<Checkpoint>,
    private val maxTarget: BigInteger = HeaderMath.MAX_TARGET
) {
    private val base = checkpoints.size * HeaderMath.CHUNK
    private val file = File(dir, "headers.bin")
    private val oldFile = File(dir, "verified.txt")
    private val old: MutableMap<Int, String> = runCatching {
        oldFile.readLines().mapNotNull { l -> l.split(" ").takeIf { it.size == 2 }?.let { it[0].toInt() to it[1] } }
            .toMap()
    }.getOrDefault(emptyMap()).toMutableMap()
    private val targets = HashMap<Int, BigInteger>()
    private var lastOld: Pair<Int, ByteArray>? = null
    /** Je starý blok na této výšce už ověřený (bez stahování)? */
    @Synchronized fun knownOld(height: Int) = height in old || lastOld?.first == height / HeaderMath.CHUNK

    init {
        dir.mkdirs()
        // Nedopsaná hlavička (aplikace skončila uprostřed zápisu) by rozhodila všechny další – soubor se zarovná.
        if (file.exists() && file.length() % HeaderMath.SIZE != 0L) truncate((file.length() / HeaderMath.SIZE).toInt())
    }

    val baseHeight get() = base
    @Synchronized fun count(): Int = (file.length() / HeaderMath.SIZE).toInt()
    /** Výška posledního ověřeného bloku. */
    @Synchronized fun tip(): Int = base + count() - 1

    private fun read(index: Int, n: Int = 1): ByteArray = RandomAccessFile(file, "r").use { f ->
        f.seek(index.toLong() * HeaderMath.SIZE); ByteArray(n * HeaderMath.SIZE).also { f.readFully(it) }
    }

    /** Cíl (obtížnost) období [chunk] – ze zabudovaného kontrolního bodu, nebo přepočítaný z uloženého předchozího období. */
    private fun target(chunk: Int): BigInteger = targets.getOrPut(chunk) {
        if (chunk == checkpoints.size) checkpoints.last().nextTarget
        else {
            val first = (chunk - 1 - checkpoints.size) * HeaderMath.CHUNK
            val a = read(first); val b = read(first + HeaderMath.CHUNK - 1)
            HeaderMath.nextTarget(HeaderMath.time(a), HeaderMath.time(b), HeaderMath.bits(b), maxTarget)
        }
    }

    /** Dotáhne ověřený řetěz až k výšce [tipHeight]. Každá nová hlavička musí navazovat a mít odvedenou práci. */
    @Synchronized fun extendTo(tipHeight: Int, fetch: (Int, Int) -> ByteArray) {
        var reorgs = 0
        var restarted = false
        while (tip() < tipHeight) {
            val cnt = count()
            val start = base + cnt
            val n = minOf(HeaderMath.CHUNK, tipHeight - start + 1)
            val data = fetch(start, n)
            if (data.size != n * HeaderMath.SIZE) throw ChainMismatch(
                "server vrátil ${data.size / HeaderMath.SIZE} hlaviček místo $n"
            )
            var prev = if (cnt == 0) checkpoints.last().hash else HeaderMath.hash(read(cnt - 1))
            if (HeaderMath.prevHash(data, 0) != prev) {
                // Poslední uložené bloky mohla nahradit jiná větev (reorganizace) – pár jich zahodit a zkusit znovu.
                if (cnt == 0) throw ChainMismatch("hlavička $start nenavazuje na ověřený řetěz")
                if (++reorgs > 3) {
                    // Ani po zahození posledních bloků to nenavazuje: buď je poškozený uložený soubor, nebo server lže.
                    // Jednou začneme znovu od kontrolního bodu (ten je zabudovaný a server ho neovlivní).
                    if (restarted) throw ChainMismatch("hlavička $start nenavazuje na ověřený řetěz")
                    restarted = true; reorgs = 0; truncate(0); continue
                }
                truncate(maxOf(0, cnt - 12)); continue
            }
            // Ověřuje se po částech tak, aby se obtížnost dalšího období počítala už z uložených hlaviček.
            var off = 0
            while (off < n) {
                val h = start + off
                val chunk = h / HeaderMath.CHUNK
                val end = minOf(n, off + (HeaderMath.CHUNK - h % HeaderMath.CHUNK))
                val t = target(chunk)
                for (i in off until end) {
                    val o = i * HeaderMath.SIZE
                    if (HeaderMath.prevHash(data, o) != prev) throw ChainMismatch(
                        "hlavička ${start + i} nenavazuje na předchozí"
                    )
                    if (!HeaderMath.hasWork(data, o, t)) throw ChainMismatch(
                        "hlavička ${start + i} nemá odvedenou práci (proof-of-work)"
                    )
                    prev = HeaderMath.hash(data, o)
                }
                java.io.FileOutputStream(file, true).use {
                    it.write(data, off * HeaderMath.SIZE, (end - off) * HeaderMath.SIZE)
                }
                off = end
            }
        }
    }

    private fun truncate(count: Int) {
        RandomAccessFile(file, "rw").use { it.setLength(count.toLong() * HeaderMath.SIZE) }
        targets.clear()
    }

    /**
     * Ověřený hash bloku na výšce [height] (≤ [tip] po [extendTo]). Starší bloky se ověří návazností celého období
     * na zabudované kontrolní body (jedno stažení 2016 hlaviček, výsledek se pamatuje).
     */
    @Synchronized fun hashAt(height: Int, fetch: (Int, Int) -> ByteArray): String {
        require(height >= 0)
        if (height >= base) {
            if (height > tip()) throw ChainMismatch("blok $height ještě není ověřen")
            return HeaderMath.hash(read(height - base))
        }
        old[height]?.let { return it }
        val chunk = height / HeaderMath.CHUNK
        val start = chunk * HeaderMath.CHUNK
        // Poslední ověřené období se drží v paměti: víc plateb ze stejného období = jedno stažení.
        val data = lastOld?.takeIf { it.first == chunk }?.second ?: run {
            val d = fetch(start, HeaderMath.CHUNK)
            if (d.size != HeaderMath.CHUNK * HeaderMath.SIZE) throw ChainMismatch("neúplné období $chunk")
            var prev = if (chunk == 0) "0".repeat(64) else checkpoints[chunk - 1].hash
            for (i in 0 until HeaderMath.CHUNK) {
                val o = i * HeaderMath.SIZE
                if (HeaderMath.prevHash(d, o) != prev) throw ChainMismatch("hlavička ${start + i} nenavazuje")
                prev = HeaderMath.hash(d, o)
            }
            if (prev != checkpoints[chunk].hash) throw ChainMismatch("období $chunk nekončí kontrolním bodem")
            lastOld = chunk to d
            d
        }
        val found = HeaderMath.hash(data, (height - start) * HeaderMath.SIZE)
        old[height] = found
        runCatching { oldFile.appendText("$height $found\n") }
        return found
    }

    companion object {
        /** Kontrolní body zabudované v aplikaci (převzaté z peněženky Electrum; jeden za každých 2016 bloků). */
        fun builtIn(): List<Checkpoint> =
            (HeaderChain::class.java.getResourceAsStream("/checkpoints.txt") ?: error("checkpoints")).bufferedReader()
                .useLines { lines ->
                    lines.filter { it.isNotBlank() }
                        .map { l -> l.split(" ").let { Checkpoint(it[0], BigInteger(it[1], 16)) } }
                        .toList()
                }
    }
}

/** Ověření potvrzených plateb proti vlastnímu řetězu hlaviček. */
object ChainVerifier {
    private const val MAX_HEIGHT = 100_000_000
    /** Kolik starých období (po 2016 hlavičkách, ~320 kB) se smí stáhnout při jednom ověření. */
    const val MAX_OLD_DOWNLOADS = 24

    @Volatile private var shared: HeaderChain? = null
    fun chain(dir: File): HeaderChain = shared ?: synchronized(this) {
        shared ?: HeaderChain(dir, HeaderChain.builtIn()).also { shared = it }
    }

    /**
     * [blocks]: txid → (výška, hash bloku, jak ho uvedl server). Vrací txid → true (blok je ve skutečném řetězu) /
     * false (není, nebo server podává řetěz, který neprojde ověřením). Co se ověřit nepodařilo (síť), ve výsledku chybí.
     * [open] se zavolá jen tehdy, když je potřeba něco stáhnout.
     */
    fun verify(
        chain: HeaderChain, blocks: Map<String, Pair<Int, String>>, open: () -> ElectrumRaw
    ): Map<String, Boolean> {
        if (blocks.isEmpty()) return emptyMap()
        var raw: ElectrumRaw? = null
        fun net(): ElectrumRaw = raw ?: open().also { raw = it }
        val fetch = { start: Int, count: Int -> net().headers(start, count) }
        val out = HashMap<String, Boolean>()
        try {
            // Výšky tvrdí server: nesmyslné (záporné, obří) se rovnou berou jako podvrh.
            val sane = { h: Int -> h in 0..MAX_HEIGHT }
            val top = blocks.values.map { it.first }.filter(sane).maxOrNull() ?: -1
            var badChain = false
            var serverTip = Int.MAX_VALUE
            if (top > chain.tip()) {
                try {
                    serverTip = net().tipHeight()
                    chain.extendTo(maxOf(minOf(serverTip, top), chain.tip()), fetch)
                } catch (e: ChainMismatch) { badChain = true }
            }
            // Stará období se stahují po 2016 hlavičkách. Server by vymyšlenými platbami ve stovkách různých období
            // mohl vynutit stahování stovek MB při každé synchronizaci –
            // proto strop na jedno ověření a paměť neúspěchů.
            var budget = MAX_OLD_DOWNLOADS
            val failedChunks = HashSet<Int>()
            for ((txid, b) in blocks.entries.sortedBy { it.value.first }.map { it.key to it.value }) {
                val (height, hash) = b
                if (!sane(height)) { out[txid] = false; continue }
                if (height < chain.baseHeight) {
                    val chunk = height / HeaderMath.CHUNK
                    if (chunk in failedChunks) { out[txid] = false; continue }
                    if (!chain.knownOld(height)) { if (budget <= 0) continue; budget-- }
                    try { out[txid] = chain.hashAt(height, fetch) == hash }
                    catch (e: ChainMismatch) { failedChunks += chunk; out[txid] = false }
                    catch (e: Exception) { /* síť – zůstane neověřeno */ }
                    continue
                }
                if (height > chain.tip() && height >= chain.baseHeight) {
                    // Server tvrdí potvrzení ve výšce, kterou sám nemá, nebo jeho řetěz neprošel ověřením.
                    if (badChain || height > serverTip) out[txid] = false
                    continue
                }
                try { out[txid] = chain.hashAt(height, fetch) == hash }
                catch (e: ChainMismatch) { out[txid] = false }
                catch (e: Exception) { /* síť – zůstane neověřeno */ }
            }
        } catch (e: Exception) { /* síť – co je hotové, to platí */ } finally { raw?.close() }
        return out
    }
}
