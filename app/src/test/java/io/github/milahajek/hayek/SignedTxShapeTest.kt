package io.github.milahajek.hayek

import org.bitcoindevkit.Address
import org.bitcoindevkit.Network
import org.bitcoindevkit.Transaction
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream

// ===========================================================================================
// Návrh testu (audit, část 3, F) – „transakce z Coldcardu = přesně připravená platba“
// (WalletCore.sameUnsigned, K/WalletCore.kt:623-634, volá broadcastSigned :647).
//
// SendCheckTest dnes mění jen částku, příjemce a poplatek. Tyto mutace proto PŘEŽIJÍ:
//   M-W6  smazání `x.size == y.size`           (:631) – podepsaná tx s VÝSTUPEM NAVÍC by prošla
//   M-W7  smazání `a.size == b.size`           (:627) – tx se VSTUPEM NAVÍC by prošla
//   M-W8  smazání `a[i].sequence == b[i].sequence` (:629)
//   M-W9  smazání `prepared.lockTime() == signed.lockTime()` (:626)
//   M-W10 smazání `prepared.version() == signed.version()` (:626)
// Test podstrčí nepodepsanou transakci upravenou v jednom ohledu (podpis tu nevadí: kontrola
// shody proběhne PŘED odesláním; bez uzlu by odeslání stejně selhalo s „TXID“ ve zprávě).
//
// Očekávaný výsledek: dnes všechny asserty PROJDOU (kód je správně). S mutací SELŽE
// odpovídající řádek (zpráva bude o neodeslání s TXID místo „NEODPOVÍDÁ“).
// Neověřeno: že bdk-jvm 3.1.1 Transaction(bytes) přijme nepodepsanou tx bez witness
// (rust-bitcoin to umí; SendCheckTest:80 posílá nepodepsané PSBT, ne tx).
// ===========================================================================================
class SignedTxShapeTest {
    @get:Rule val tmp = TemporaryFolder()
    private val noPins = object : PinStore {
        override fun get(hostPort: String): String? = null
        override fun set(hostPort: String, fingerprint: String) {}
    }
    private val words = "few educate sugar bless boring random strategy waste mutual cargo type hawk prefer denial scan abstract filter extend dignity balcony dust unusual correct bubble"
    private val dest = "bc1qcr8te4kr609gcawutmrza0j4xv80jy8z306fyu"

    private fun le(v: Long, n: Int) = ByteArray(n) { i -> (v shr (8 * i)).toByte() }
    private fun funding(address: String, amounts: List<Long>, salt: Int): ByteArray {
        val script = Address(address, Network.BITCOIN).scriptPubkey().toBytes()
        return ByteArrayOutputStream().apply {
            write(le(2, 4)); write(1)
            write(ByteArray(32) { (it + salt).toByte() }); write(le(0, 4)); write(0); write(le(0xFFFFFFFDL, 4))
            write(amounts.size); amounts.forEach { write(le(it, 8)); write(script.size); write(script) }
            write(le(0, 4))
        }.toByteArray()
    }

    /** Rozložená nepodepsaná transakce (bez witness, počty < 0xfd). */
    private class Raw(var version: ByteArray, val ins: MutableList<ByteArray>, val outs: MutableList<ByteArray>, var lock: ByteArray) {
        fun bytes() = ByteArrayOutputStream().apply {
            write(version); write(ins.size); ins.forEach { write(it) }; write(outs.size); outs.forEach { write(it) }; write(lock)
        }.toByteArray()
        companion object {
            fun parse(b: ByteArray): Raw {
                var p = 4
                val nIn = b[p++].toInt() and 0xff
                val ins = MutableList(nIn) { val s = p; p += 36; val l = b[p].toInt() and 0xff; p += 1 + l + 4; b.copyOfRange(s, p) }
                val nOut = b[p++].toInt() and 0xff
                val outs = MutableList(nOut) { val s = p; p += 8; val l = b[p].toInt() and 0xff; p += 1 + l; b.copyOfRange(s, p) }
                return Raw(b.copyOfRange(0, 4), ins, outs, b.copyOfRange(p, p + 4))
            }
        }
    }

    private fun mismatch(e: Throwable) = e.message.orEmpty().let { it.contains("NEODPOVÍDÁ") || it.contains("DOES NOT match") }

    @Test fun anyStructuralDifferenceIsRejected() {
        val w = WalletCore(tmp.newFile(), words, "", noPins)
        w.injectUnconfirmed(funding(w.state().address, listOf(100_000, 60_000), 11), sentByUs = true)
        val p = w.prepare(dest, 30_000, 2, false)
        val base = p.psbt.extractTxUncheckedFeeRate().serialize()
        assertEquals("pomocník musí rozložit a složit tx beze změny", base.toList(), Raw.parse(base).bytes().toList())

        val variants = mapOf(
            "výstup navíc (M-W6)" to Raw.parse(base).apply { outs += outs[0] },
            "vstup navíc (M-W7)" to Raw.parse(base).apply { ins += ins[0] },
            "jiná sequence (M-W8)" to Raw.parse(base).apply { val i = ins[0]; for (k in 1..4) i[i.size - k] = 0xff.toByte() },
            "jiný locktime (M-W9)" to Raw.parse(base).apply { lock = le(800_000, 4) },
            "jiná verze (M-W10)" to Raw.parse(base).apply { version = le(1, 4) },
        )
        for ((why, raw) in variants) {
            val bytes = raw.bytes()
            if (bytes.contentEquals(base)) continue   // např. sequence už byla 0xffffffff – pak varianta nic nemění
            val e = assertThrows(why, Exception::class.java) { w.broadcastSigned(p, bytes) }
            assertTrue("$why: ${e.message}", mismatch(e))
        }
    }
}
