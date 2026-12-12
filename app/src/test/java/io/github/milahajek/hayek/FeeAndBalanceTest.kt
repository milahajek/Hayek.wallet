package io.github.milahajek.hayek

import org.bitcoindevkit.Address
import org.bitcoindevkit.Network
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream

/**
 * Poplatek a zůstatek při přípravě platby (WalletCore.prepare), bez sítě: mince se do peněženky vloží jako
 * vlastní nepotvrzená transakce. Velikosti transakcí P2WPKH: 1 vstup / 2 výstupy ≈ 141 vB, 1 vstup / 1 výstup ≈ 110 vB.
 */
class FeeAndBalanceTest {
    @get:Rule val tmp = TemporaryFolder()

    private val noPins = object : PinStore {
        override fun get(hostPort: String): String? = null
        override fun set(hostPort: String, fingerprint: String) {}
    }
    private val words = "few educate sugar bless boring random strategy waste mutual cargo type hawk prefer denial scan abstract filter extend dignity balcony dust unusual correct bubble"
    private val dest = "bc1qcr8te4kr609gcawutmrza0j4xv80jy8z306fyu"
    private val destScript = Address(dest, Network.BITCOIN).scriptPubkey().toBytes()

    private fun le(v: Long, n: Int) = ByteArray(n) { i -> (v shr (8 * i)).toByte() }
    private fun wallet(vararg amounts: Long): WalletCore = WalletCore(tmp.newFile(), words, "", noPins).also { w ->
        val script = Address(w.state().address, Network.BITCOIN).scriptPubkey().toBytes()
        w.injectUnconfirmed(ByteArrayOutputStream().apply {
            write(le(2, 4)); write(1)
            write(ByteArray(32) { (it + 3).toByte() }); write(le(0, 4)); write(0); write(le(0xFFFFFFFDL, 4))
            write(amounts.size); amounts.forEach { write(le(it, 8)); write(script.size); write(script) }
            write(le(0, 4))
        }.toByteArray(), sentByUs = true)
    }

    private val amountMsg get() = L2("Zadejte částku", "Enter an amount")
    private val feeMsg get() = L2("Poplatek musí být 1–500 sat/vB", "The fee must be 1–500 sat/vB")

    /** Odhad velikosti po podpisu: nepodepsaná váha + svědek P2WPKH (≤ 108 WU na vstup) + značka segwit (2 WU). */
    private fun signedVsize(p: PreparedTx): Long {
        val tx = p.psbt.extractTxUncheckedFeeRate()
        return (tx.weight().toLong() + 2 + 108L * tx.input().size + 3) / 4
    }

    private fun outputs(p: PreparedTx) = p.psbt.extractTxUncheckedFeeRate().output().map { it.scriptPubkey.toBytes() to it.value.toSat().toLong() }

    // ------------------------------------------------------------------ poplatek

    @Test fun feeRateBoundaries() {
        val w = wallet(5_000_000)
        for (r in listOf(0L, -1L, 501L, 1000L, Long.MAX_VALUE, Long.MIN_VALUE)) {
            val e = assertThrows("rate $r", IllegalArgumentException::class.java) { w.prepare(dest, 100_000, r, false) }
            assertEquals(feeMsg, e.message)
        }
        for (r in listOf(1L, 2L, 100L, 500L)) assertEquals(r, w.prepare(dest, 100_000, r, false).feeRate)
    }

    /** Skutečný poplatek odpovídá zvolené sazbě × velikost transakce (s tolerancí 1 vB na odhad podpisu). */
    @Test fun feeMatchesRateTimesSize() {
        val w = wallet(5_000_000)
        for (rate in listOf(1L, 2L, 7L, 50L, 500L)) {
            val p = w.prepare(dest, 100_000, rate, false)
            val vs = signedVsize(p)
            assertTrue("rate $rate: fee ${p.feeSat}, vsize $vs", p.feeSat in rate * (vs - 1)..rate * (vs + 1))
            assertEquals(p.feeSat, p.psbt.fee().toLong())
        }
    }

    /** Nic se neztratí ani nepřibude: vstupy = výstupy + poplatek; příjemce dostane přesně zadanou částku. */
    @Test fun amountsAddUp() {
        val w = wallet(5_000_000)
        for (amount in listOf(1_000L, 100_000L, 4_000_000L)) {
            val p = w.prepare(dest, amount, 3, false)
            val outs = outputs(p)
            assertEquals(amount, p.amountSat)
            assertEquals(amount, outs.filter { it.first.contentEquals(destScript) }.sumOf { it.second })
            assertEquals(5_000_000L, outs.sumOf { it.second } + p.feeSat)
            assertEquals(1, p.inputs)
        }
    }

    // ------------------------------------------------------------------ zůstatek

    @Test fun sendAllUsesExactlyTheBalance() {
        val w = wallet(5_000_000)
        val all = w.prepare(dest, 0, 2, true)
        assertEquals(5_000_000L, all.amountSat + all.feeSat)
        assertEquals(1, outputs(all).size)
    }

    /** Přesně „vše minus poplatek“ projde, o 1 sat víc už ne. */
    @Test fun cannotSendEvenOneSatMoreThanBalance() {
        val w = wallet(5_000_000)
        val max = w.prepare(dest, 0, 2, true).amountSat
        val p = w.prepare(dest, max, 2, false)
        assertEquals(max, p.amountSat)
        assertEquals(5_000_000L, p.amountSat + p.feeSat)
        for (a in listOf(max + 1, 5_000_000L, 5_000_001L, 21_000_000L * 100_000_000L, Long.MAX_VALUE)) {
            assertThrows("$a", Exception::class.java) { w.prepare(dest, a, 2, false) }
        }
    }

    @Test fun zeroAndNegativeAmountsAreRejected() {
        val w = wallet(5_000_000)
        for (a in listOf(0L, -1L, -5_000_000L, Long.MIN_VALUE)) {
            val e = assertThrows("$a", IllegalArgumentException::class.java) { w.prepare(dest, a, 2, false) }
            assertEquals(amountMsg, e.message)
        }
    }

    /** Částka pod hranicí prachu (dust) se nepošle – výstup by nešel utratit a uzly by ho nepřenesly. */
    @Test fun dustAmountIsRejected() {
        val w = wallet(5_000_000)
        assertThrows(Exception::class.java) { w.prepare(dest, 1, 2, false) }
        assertThrows(Exception::class.java) { w.prepare(dest, 293, 2, false) }
        w.prepare(dest, 1_000, 2, false)
    }

    @Test fun balanceAcrossSeveralCoins() {
        val w = wallet(1_000_000, 1_000_000, 1_000_000)
        val p = w.prepare(dest, 2_900_000, 2, false)
        assertEquals(3, p.inputs)
        assertEquals(3_000_000L, outputs(p).sumOf { it.second } + p.feeSat)
        assertThrows(Exception::class.java) { w.prepare(dest, 3_000_000, 2, false) }
        val all = w.prepare(dest, 0, 2, true)
        assertEquals(3_000_000L, all.amountSat + all.feeSat)
    }

    /** Zmrazená mince se do zůstatku k odeslání nepočítá. */
    @Test fun frozenCoinsAreNotSpendable() {
        val w = wallet(3_000_000, 2_000_000)
        val big = w.coins().single { it.valueSat == 3_000_000L }
        w.setFrozen(big.txid, big.vout, true)
        assertThrows(Exception::class.java) { w.prepare(dest, 2_500_000, 2, false) }
        val all = w.prepare(dest, 0, 2, true)
        assertEquals(2_000_000L, all.amountSat + all.feeSat)
        assertFalse(all.inputIds.contains(big.id))
        w.setFrozen(big.txid, big.vout, false)
        assertEquals(5_000_000L, w.prepare(dest, 0, 2, true).let { it.amountSat + it.feeSat })
    }

    @Test fun emptyWalletCannotSend() {
        val w = WalletCore(tmp.newFile(), words, "", noPins)
        assertThrows(Exception::class.java) { w.prepare(dest, 1_000, 2, false) }
        assertThrows(Exception::class.java) { w.prepare(dest, 0, 2, true) }
    }
}
