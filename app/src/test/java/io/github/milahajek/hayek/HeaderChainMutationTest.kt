package io.github.milahajek.hayek

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.math.BigInteger

// ===========================================================================================
// Návrh testu (audit, část 3, F) – ověřování řetězu hlaviček: dvě kontroly, které dnešní testy
// NEHLÍDAJÍ (mutace přežije).
//
// 1) oldChunkMustEndAtCheckpoint – zabije mutaci M-H3: smazání řádku
//    `if (prev != checkpoints[chunk].hash) throw ChainMismatch(...)` (K/Headers.kt:181).
//    Bez něj by server mohl podvrhnout CELÉ staré období (2016 hlaviček, bez proof-of-work,
//    navazující samo na sebe) a „potvrdit“ v něm vymyšlenou platbu. Dnešní testy mění jen
//    jednu hlavičku uprostřed, a to chytí už kontrola návaznosti na :178.
// 2) brokenLinkInsideBatchIsRejected – zabije mutaci M-H2: smazání kontroly návaznosti uvnitř
//    dávky `if (HeaderMath.prevHash(data, o) != prev) throw ...` (K/Headers.kt:143). Dnešní testy
//    rozbíjejí jen PRVNÍ hlavičku dávky (tu chytí :123).
//
// Pomocník header() je kopie z HeaderChainTest (tam je private).
// Očekávaný výsledek: dnes (1.26.4) oba testy PROJDOU. Po zavedení mutace SELŽOU.
// ===========================================================================================
class HeaderChainMutationTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun unhex(s: String) = ByteArray(s.length / 2) { s.substring(2 * it, 2 * it + 2).toInt(16).toByte() }
    private fun le(v: Long) = ByteArray(4) { i -> (v shr (8 * i)).toByte() }
    private val easy = HeaderMath.bitsToTarget(0x207fffffL)

    private fun header(prev: String, time: Long, bits: Long, seed: Int, target: BigInteger? = null): ByteArray {
        var nonce = 0L
        while (true) {
            val h = le(1) + unhex(prev).reversedArray() + ByteArray(32) { (it * 7 + seed).toByte() } + le(time) + le(bits) + le(nonce)
            if (target == null || BigInteger(HeaderMath.hash(h), 16) <= target) return h
            nonce++
        }
    }

    /** Staré období 0–2015 navazující samo na sebe; [seed] mění obsah (jiné „merkle“). */
    private fun oldChunk(seed: Int): List<ByteArray> {
        val out = ArrayList<ByteArray>(); var prev = "0".repeat(64)
        repeat(2016) { i -> header(prev, 1_000_000L + i * 600, 0x207fffffL, i + seed).also { out += it; prev = HeaderMath.hash(it) } }
        return out
    }

    private fun fetchOf(list: List<ByteArray>) = { start: Int, count: Int ->
        list.subList(start, minOf(list.size, start + count)).fold(ByteArray(0)) { a, b -> a + b }
    }

    @Test fun oldChunkMustEndAtCheckpoint() {
        val real = oldChunk(0)
        val cp = listOf(Checkpoint(HeaderMath.hash(real.last()), easy))
        // Server pošle jiné, ale vnitřně konzistentní období (každá hlavička navazuje na předchozí).
        val forged = oldChunk(5000)
        assertNotEquals(HeaderMath.hash(real[100]), HeaderMath.hash(forged[100]))
        val c = HeaderChain(tmp.newFolder(), cp, easy)
        val e = assertThrows(ChainMismatch::class.java) { c.hashAt(100, fetchOf(forged)) }
        assertTrue(e.message, e.message!!.contains("kontrolním bodem"))
        // poctivé období projde
        assertEquals(HeaderMath.hash(real[100]), HeaderChain(tmp.newFolder(), cp, easy).hashAt(100, fetchOf(real)))
    }

    @Test fun brokenLinkInsideBatchIsRejected() {
        val old = oldChunk(0)
        val cp = listOf(Checkpoint(HeaderMath.hash(old.last()), easy))
        val fresh = ArrayList<ByteArray>()
        var prev = cp[0].hash
        repeat(5) { i -> header(prev, 3_000_000L + i * 600, 0x207fffffL, 100 + i, easy).also { fresh += it; prev = HeaderMath.hash(it) } }
        // 6. hlavička má práci a správnou obtížnost, ale navazuje na 3. hlavičku, ne na 5.
        fresh += header(HeaderMath.hash(fresh[2]), 3_010_000L, 0x207fffffL, 999, easy)
        val c = HeaderChain(tmp.newFolder(), cp, easy)
        val e = assertThrows(ChainMismatch::class.java) { c.extendTo(2016 + 5, fetchOf(old + fresh)) }
        assertTrue(e.message, e.message!!.contains("nenavazuje na předchozí"))
        assertEquals("z vadné dávky se nic neuloží", 2015, c.tip())
    }
}
