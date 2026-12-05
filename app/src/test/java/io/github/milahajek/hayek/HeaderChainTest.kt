package io.github.milahajek.hayek

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.math.BigInteger

/** Vlastní ověřování řetězu bloků (S6): návaznost, proof-of-work, přepočet obtížnosti, kontrolní body. */
class HeaderChainTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun unhex(s: String) = ByteArray(s.length / 2) { s.substring(2 * it, 2 * it + 2).toInt(16).toByte() }
    private fun le(v: Long) = ByteArray(4) { i -> (v shr (8 * i)).toByte() }

    /** Lehká obtížnost jen pro testy (každý druhý hash projde). */
    private val easy = HeaderMath.bitsToTarget(0x207fffffL)

    /** Vyrobí hlavičku navazující na [prev]; s [mine] hledá nonce, dokud nemá práci pro [target]. */
    private fun header(prev: String, time: Long, bits: Long, seed: Int, target: BigInteger? = null, work: Boolean = true): ByteArray {
        var nonce = 0L
        while (true) {
            val h = le(1) + unhex(prev).reversedArray() + ByteArray(32) { (it * 7 + seed).toByte() } + le(time) + le(bits) + le(nonce)
            if (target == null) return h
            val ok = BigInteger(HeaderMath.hash(h), 16) <= target
            if (ok == work) return h
            nonce++
        }
    }

    @Test fun genesisBlockHashAndWork() {
        val g = unhex("0100000000000000000000000000000000000000000000000000000000000000000000003ba3edfd7a7b12b27ac72c3e67768f617fc81bc3888a51323a9fb8aa4b1e5e4a29ab5f49ffff001d1dac2b7c")
        assertEquals("000000000019d6689c085ae165831e934ff763ae46a2a6c172b3f1b60a8ce26f", HeaderMath.hash(g))
        assertEquals("0".repeat(64), HeaderMath.prevHash(g))
        assertEquals(1231006505L, HeaderMath.time(g)); assertEquals(0x1d00ffffL, HeaderMath.bits(g))
        assertEquals(HeaderMath.MAX_TARGET, HeaderMath.bitsToTarget(0x1d00ffffL))
        assertTrue(HeaderMath.hasWork(g, 0, HeaderMath.MAX_TARGET))
        // změněný nonce = žádná práce
        val bad = g.clone().also { it[79] = (it[79] + 1).toByte() }
        assertFalse(HeaderMath.hasWork(bad, 0, HeaderMath.MAX_TARGET))
    }

    @Test fun compactTargetRoundTripAndRetarget() {
        for (bits in listOf(0x1d00ffffL, 0x1b0404cbL, 0x170b3ce9L, 0x17053894L, 0x207fffffL))
            assertEquals(bits, HeaderMath.targetToBits(HeaderMath.bitsToTarget(bits)))
        val two = 14L * 24 * 3600
        // období trvalo přesně 2 týdny → obtížnost stejná; týden → cíl poloviční; nejvýš 4× oběma směry
        assertEquals(HeaderMath.bitsToTarget(0x1b0404cbL), HeaderMath.nextTarget(1000, 1000 + two, 0x1b0404cbL))
        val half = HeaderMath.nextTarget(1000, 1000 + two / 2, 0x1b0404cbL)
        assertTrue(half < HeaderMath.bitsToTarget(0x1b0404cbL))
        assertTrue(half.subtract(HeaderMath.bitsToTarget(0x1b0404cbL).shiftRight(1)).abs() < half.shiftRight(16))
        assertEquals(HeaderMath.nextTarget(0, two / 4, 0x1b0404cbL), HeaderMath.nextTarget(0, 10, 0x1b0404cbL))
        assertEquals(HeaderMath.nextTarget(0, two * 4, 0x1b0404cbL), HeaderMath.nextTarget(0, two * 40, 0x1b0404cbL))
        // nikdy lehčí než nejnižší obtížnost sítě
        assertEquals(HeaderMath.MAX_TARGET, HeaderMath.nextTarget(0, two * 4, 0x1d00ffffL))
    }

    @Test fun builtInCheckpointsLoad() {
        val cp = HeaderChain.builtIn()
        assertTrue(cp.size >= 478)
        assertEquals("00000000693067b0e6b440bc51450b9f3850561b07f6d3c021c54fbd6abb9763", cp[0].hash)   // blok 2015
        assertEquals(HeaderMath.MAX_TARGET, cp[0].nextTarget)
        assertTrue(cp.all { it.hash.length == 64 && it.nextTarget <= HeaderMath.MAX_TARGET && it.nextTarget.signum() > 0 })
        // obtížnost dlouhodobě roste: cíl posledního bodu je řádově menší než prvního
        assertTrue(cp.last().nextTarget < cp[0].nextTarget.shiftRight(40))
    }

    /** Umělý svět: jedno „staré“ období (bloky 0–2015) uzavřené kontrolním bodem, za ním nové bloky s lehkou obtížností. */
    private inner class World {
        val oldChunk = ArrayList<ByteArray>()
        val fresh = ArrayList<ByteArray>()
        val cp: List<Checkpoint>
        init {
            var prev = "0".repeat(64)
            repeat(2016) { i -> header(prev, 1_000_000L + i * 600, 0x207fffffL, i).also { oldChunk += it; prev = HeaderMath.hash(it) } }
            cp = listOf(Checkpoint(prev, easy))
        }
        fun tipHash() = HeaderMath.hash(fresh.lastOrNull() ?: oldChunk.last())
        fun mine(n: Int, seed: Int = 0, spacing: Long = 600) = repeat(n) {
            val h = 2016 + fresh.size
            val t = (fresh.lastOrNull()?.let { HeaderMath.time(it) } ?: 3_000_000L) + spacing
            val target = if (h < 4032) easy else HeaderMath.nextTarget(HeaderMath.time(fresh[0]), HeaderMath.time(fresh[2015]), HeaderMath.bits(fresh[2015]), easy)
            fresh += header(tipHash(), t, HeaderMath.targetToBits(target), h + seed, target)
        }
        val fetch = { start: Int, count: Int ->
            val all = oldChunk + fresh
            all.subList(start, minOf(all.size, start + count)).fold(ByteArray(0)) { a, b -> a + b }
        }
        fun chain() = HeaderChain(tmp.newFolder(), cp, easy)
    }

    @Test fun realChainIsAcceptedAndStoredIncrementally() {
        val w = World(); w.mine(30)
        val c = w.chain()
        c.extendTo(2016 + 29, w.fetch)
        assertEquals(2016 + 29, c.tip())
        assertEquals(HeaderMath.hash(w.fresh[10]), c.hashAt(2016 + 10, w.fetch))
        // další bloky se jen přidají
        w.mine(5); c.extendTo(2016 + 34, w.fetch)
        assertEquals(w.tipHash(), c.hashAt(2016 + 34, w.fetch))
        // starý blok: ověří se návazností na kontrolní bod a zapamatuje se (podruhé už bez stahování)
        assertEquals(HeaderMath.hash(w.oldChunk[777]), c.hashAt(777, w.fetch))
        assertEquals(HeaderMath.hash(w.oldChunk[777]), c.hashAt(777) { _, _ -> error("nemá se stahovat") })
    }

    @Test fun blockWithoutWorkIsRejected() {
        val w = World(); w.mine(5)
        // server přidá blok, který navazuje, ale nemá odvedenou práci
        w.fresh += header(w.tipHash(), 4_000_000L, 0x207fffffL, 99, easy, work = false)
        val c = w.chain()
        val e = assertThrows(ChainMismatch::class.java) { c.extendTo(2016 + 5, w.fetch) }
        assertTrue(e.message, e.message!!.contains("proof-of-work"))
        assertEquals("z dávky s podvrženým blokem se neuloží nic", 2015, c.tip())
    }

    @Test fun blockClaimingEasierDifficultyIsRejected() {
        val w = World(); w.mine(3)
        // hlavička má práci, ale hlásí jinou obtížnost, než jaká v období platí
        w.fresh += header(w.tipHash(), 4_000_000L, 0x2000ffffL, 5, HeaderMath.bitsToTarget(0x2000ffffL))
        assertThrows(ChainMismatch::class.java) { w.chain().extendTo(2016 + 3, w.fetch) }
    }

    @Test fun chainNotLinkedToCheckpointIsRejected() {
        val w = World()
        // vymyšlený řetěz, který nenavazuje na kontrolní bod
        w.fresh += header("ab".repeat(32), 4_000_000L, 0x207fffffL, 1, easy)
        assertThrows(ChainMismatch::class.java) { w.chain().extendTo(2016, w.fetch) }
        // a podvržené staré období
        val forged = World()
        val c = HeaderChain(tmp.newFolder(), w.cp, easy)
        assertThrows(ChainMismatch::class.java) { c.hashAt(100) { s, n -> forged.fetch(s, n).also { it[40] = (it[40] + 1).toByte() } } }
    }

    @Test fun difficultyIsRecomputedAcrossPeriods() {
        val w = World(); w.mine(2016 + 20, spacing = 300)   // období dvakrát rychlejší → další musí být těžší
        val c = w.chain()
        c.extendTo(2016 + 2016 + 19, w.fetch)
        assertEquals(w.tipHash(), c.hashAt(c.tip(), w.fetch))
        assertTrue(HeaderMath.bitsToTarget(HeaderMath.bits(w.fresh[2016])) < easy)
        // blok dalšího období vytěžený na staré (lehčí) obtížnosti neprojde
        val cheat = World(); cheat.mine(2016, spacing = 300)
        cheat.fresh += header(cheat.tipHash(), 9_000_000L, 0x207fffffL, 3, easy)
        assertThrows(ChainMismatch::class.java) { cheat.chain().extendTo(2016 + 2016, cheat.fetch) }
    }

    @Test fun reorgOfLastBlocksIsFollowed() {
        val w = World(); w.mine(20)
        val c = w.chain(); c.extendTo(2016 + 19, w.fetch)
        // poslední 3 bloky nahradí jiná větev, která je delší
        repeat(3) { w.fresh.removeAt(w.fresh.size - 1) }
        w.mine(6, seed = 1000)
        c.extendTo(2016 + 22, w.fetch)
        assertEquals(w.tipHash(), c.hashAt(2016 + 22, w.fetch))
        assertEquals(HeaderMath.hash(w.fresh[18]), c.hashAt(2016 + 18, w.fetch))
    }

    // --- doplněno podle mutačního testování (prosinec 2026) ---

    @Test fun hashAt_hraniceMeziStarymANovymUsekem() {
        val w = World(); w.mine(5)
        val c = w.chain(); c.extendTo(2016 + 4, w.fetch)
        assertEquals("první blok za kontrolním bodem", HeaderMath.hash(w.fresh[0]), c.hashAt(2016, w.fetch))
        assertEquals("poslední blok starého období", HeaderMath.hash(w.oldChunk[2015]), c.hashAt(2015, w.fetch))
        assertEquals("blok 0", HeaderMath.hash(w.oldChunk[0]), c.hashAt(0, w.fetch))
        assertEquals(HeaderMath.hash(w.fresh[4]), c.hashAt(2016 + 4, w.fetch))
        assertThrows("blok za ověřeným koncem", ChainMismatch::class.java) { c.hashAt(2016 + 5, w.fetch) }
        assertThrows(IllegalArgumentException::class.java) { c.hashAt(-1, w.fetch) }
    }

    @Test fun overenyStaryBlokSePamatujeIPoNovemOtevreni() {
        val w = World()
        val dir = tmp.newFolder()
        val c = HeaderChain(dir, w.cp, easy)
        assertFalse(c.knownOld(777))
        c.hashAt(777, w.fetch)
        assertTrue(c.knownOld(777))
        assertTrue("celé období je v paměti", c.knownOld(5))
        // nový objekt nad stejnou složkou: zapsaný blok zná, jiný z téhož období už ne (paměť je pryč)
        val again = HeaderChain(dir, w.cp, easy)
        assertTrue(again.knownOld(777))
        assertFalse(again.knownOld(5))
        assertEquals(HeaderMath.hash(w.oldChunk[777]), again.hashAt(777) { _, _ -> error("nemá se stahovat") })
    }

    @Test fun hlubsiReorganizaceSeDotahne() {
        // nahradí se posledních 30 bloků – víc než jedno „couvnutí“ o 12
        val w = World(); w.mine(60)
        val c = w.chain(); c.extendTo(2016 + 59, w.fetch)
        repeat(30) { w.fresh.removeAt(w.fresh.size - 1) }
        w.mine(35, seed = 5000)
        c.extendTo(2016 + 64, w.fetch)
        assertEquals(w.tipHash(), c.hashAt(2016 + 64, w.fetch))
        assertEquals(HeaderMath.hash(w.fresh[29]), c.hashAt(2016 + 29, w.fetch))
        assertEquals(HeaderMath.hash(w.fresh[30]), c.hashAt(2016 + 30, w.fetch))
    }

    @Test fun velmiHlubokaReorganizace_zacneZnovuOdKontrolnihoBodu() {
        // nahradí se 55 z 60 bloků – tři couvnutí o 12 nestačí, řetěz se ověří znovu od kontrolního bodu
        val w = World(); w.mine(60)
        val c = w.chain(); c.extendTo(2016 + 59, w.fetch)
        repeat(55) { w.fresh.removeAt(w.fresh.size - 1) }
        w.mine(60, seed = 9000)
        c.extendTo(2016 + 64, w.fetch)
        assertEquals(2016 + 64, c.tip())
        assertEquals(w.tipHash(), c.hashAt(2016 + 64, w.fetch))
        assertEquals(HeaderMath.hash(w.fresh[4]), c.hashAt(2016 + 4, w.fetch))
        assertEquals(HeaderMath.hash(w.fresh[5]), c.hashAt(2016 + 5, w.fetch))
    }

    @Test fun serverKteryNikdyNenavaze_skonciChybouANezacykliSe() {
        val w = World(); w.mine(20)
        val c = w.chain(); c.extendTo(2016 + 19, w.fetch)
        // vymyšlený řetěz 40 bloků s odvedenou prací, který nenavazuje ani na kontrolní bod
        val fake = ArrayList<ByteArray>()
        var prev = "ab".repeat(32)
        repeat(40) { i -> header(prev, 5_000_000L + i * 600, 0x207fffffL, 7000 + i, easy).also { fake += it; prev = HeaderMath.hash(it) } }
        var calls = 0
        assertThrows(ChainMismatch::class.java) {
            c.extendTo(2016 + 39) { st, n ->
                calls++
                fake.subList(st - 2016, minOf(fake.size, st - 2016 + n)).fold(ByteArray(0)) { a, b -> a + b }
            }
        }
        assertTrue("počet dotazů na server je omezený (bylo jich $calls)", calls in 1..12)
        // a poctivý server potom řetěz zase dotáhne
        w.mine(5); c.extendTo(2016 + 24, w.fetch)
        assertEquals(w.tipHash(), c.hashAt(2016 + 24, w.fetch))
    }

    @Test fun nedopsanaHlavickaSeZarovna_aDalsiBlokySeUloziSpravne() {
        val w = World(); w.mine(10)
        val dir = tmp.newFolder()
        HeaderChain(dir, w.cp, easy).extendTo(2016 + 9, w.fetch)
        val f = java.io.File(dir, "headers.bin")
        f.appendBytes(ByteArray(37) { 1 })                      // aplikace skončila uprostřed zápisu
        val c = HeaderChain(dir, w.cp, easy)
        assertEquals("soubor je zarovnaný na celé hlavičky", 0L, f.length() % 80)
        assertEquals(2016 + 9, c.tip())
        // nové bloky musí přijít přesně za poslední celou hlavičku
        w.mine(6); c.extendTo(2016 + 15, w.fetch)
        for (i in listOf(9, 10, 15)) assertEquals("blok ${2016 + i}", HeaderMath.hash(w.fresh[i]), c.hashAt(2016 + i, w.fetch))
        assertEquals(16L * 80, f.length())
    }

    @Test fun verifierFlagsPaymentInFakeBlock() {
        val w = World(); w.mine(10)
        val c = w.chain(); c.extendTo(2016 + 9, w.fetch)
        val real = HeaderMath.hash(w.fresh[4])
        val res = ChainVerifier.verify(c, mapOf("tx-ok" to (2016 + 4 to real), "tx-fake" to (2016 + 5 to "cd".repeat(32)))) { error("síť není potřeba") }
        assertEquals(mapOf("tx-ok" to true, "tx-fake" to false), res)
    }

    @Test fun damagedStoredFileRecovers() {
        val w = World(); w.mine(20)
        val dir = tmp.newFolder()
        HeaderChain(dir, w.cp, easy).extendTo(2016 + 14, w.fetch)
        val f = java.io.File(dir, "headers.bin")
        // nedopsaná hlavička na konci
        f.appendBytes(ByteArray(37) { 1 })
        val c = HeaderChain(dir, w.cp, easy)
        assertEquals(2016 + 14, c.tip())
        // poškozený obsah uprostřed (poslední uložené hlavičky nesedí) → začne znovu od kontrolního bodu
        val bytes = f.readBytes(); for (i in 0 until 80 * 15) bytes[i] = (bytes[i] + 1).toByte(); f.writeBytes(bytes)
        val c2 = HeaderChain(dir, w.cp, easy)
        c2.extendTo(2016 + 19, w.fetch)
        assertEquals(w.tipHash(), c2.hashAt(2016 + 19, w.fetch))
        assertEquals(HeaderMath.hash(w.fresh[3]), c2.hashAt(2016 + 3, w.fetch))
    }
}
