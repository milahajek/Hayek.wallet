package io.github.milahajek.hayek

import org.junit.Assert.*
import org.junit.Test

/**
 * Nezávislá kontrola výstupů před podpisem (17. 12. 2026): v platbě smí být jen příjemce
 * a nejvýš jeden vlastní výdavek. Testy na čisté funkci – cizí výdavek, druhý příjemce, chybějící
 * příjemce, nulový výstup, jiná částka.
 */
class OutputCheckTest {
    private val target = byteArrayOf(0, 20) + ByteArray(20) { 1 }
    private val mine = byteArrayOf(0, 20) + ByteArray(20) { 2 }
    private val thief = byteArrayOf(0, 20) + ByteArray(20) { 3 }
    private val isMine: (ByteArray) -> Boolean = { it.contentEquals(mine) }
    private fun o(s: ByteArray, sat: Long) = OutputCheck.Out(s, sat)
    private fun bad(vararg outs: OutputCheck.Out, amount: Long? = null) =
        OutputCheck.problem(outs.toList(), target, isMine, amount) != null

    @Test fun normalPaymentAndSendAllPass() {
        assertFalse(bad(o(target, 30_000), o(mine, 69_000), amount = 30_000))
        assertFalse(bad(o(mine, 69_000), o(target, 30_000)))                 // pořadí nehraje roli
        assertFalse(bad(o(target, 99_000)))                                  // poslat vše: bez výdavku
    }

    @Test fun foreignChangeIsRefused() {
        assertTrue(bad(o(target, 30_000), o(thief, 69_000)))
    }

    @Test fun extraOrMissingRecipientIsRefused() {
        assertTrue(bad(o(target, 30_000), o(mine, 1_000), o(mine, 68_000)))    // dva „výdavky“
        assertTrue(bad(o(target, 15_000), o(target, 15_000), o(mine, 69_000))) // příjemce dvakrát
        assertTrue(bad(o(mine, 99_000)))                                      // příjemce chybí
        assertTrue(bad())                                                     // prázdná transakce
    }

    @Test fun zeroOutputAndWrongAmountAreRefused() {
        assertTrue(bad(o(target, 30_000), o(mine, 0)))
        assertTrue(bad(o(target, 29_999), o(mine, 69_001), amount = 30_000))
    }

    @Test fun requireThrowsWithReason() {
        val e = runCatching { OutputCheck.require(listOf(o(target, 1), o(thief, 2)), target, isMine) }.exceptionOrNull()
        assertTrue(e is IllegalStateException)
        assertTrue(e!!.message!!.contains("foreign output"))
    }

    /** Kontrola 22, N3: výdavek na tutéž vlastní adresu jako příjemce – zastaví se, ale srozumitelně. */
    @Test fun payingToOwnChangeAddressExplainsWhy() {
        val e = runCatching {
            OutputCheck.require(listOf(o(mine, 30_000), o(mine, 50_000)), mine, isMine, 30_000)
        }.exceptionOrNull()
        assertTrue("$e", e is IllegalStateException && e.message!!.contains("výdavkům") && e.message!!.contains("target outputs: 2"))
        // Cizí adresa dvakrát dostane obecnou hlášku, ne tuhle.
        val f = runCatching { OutputCheck.require(listOf(o(target, 1), o(target, 2)), target, isMine) }.exceptionOrNull()
        assertTrue("$f", f is IllegalStateException && !f.message!!.contains("výdavkům"))
    }
}
