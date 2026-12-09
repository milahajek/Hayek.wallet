package io.github.milahajek.hayek

import org.bitcoindevkit.Address
import org.bitcoindevkit.Network
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream

/**
 * "Send all": the amount shown on the Send screen (sum of [WalletCore.sendAllCoins]) must be exactly what
 * [WalletCore.prepare] spends – amount for the recipient plus fee – in every way the coins can be narrowed down.
 */
class SendAllPreviewTest {
    @get:Rule val tmp = TemporaryFolder()

    private val noPins = object : PinStore {
        override fun get(hostPort: String): String? = null
        override fun set(hostPort: String, fingerprint: String) {}
    }
    private val words = "few educate sugar bless boring random strategy waste mutual cargo type hawk prefer denial scan abstract filter extend dignity balcony dust unusual correct bubble"
    private val dest = "bc1qcr8te4kr609gcawutmrza0j4xv80jy8z306fyu"

    private fun le(v: Long, n: Int) = ByteArray(n) { i -> (v shr (8 * i)).toByte() }
    private fun fund(w: WalletCore, seed: Int, sentByUs: Boolean, vararg amounts: Long) {
        val script = Address(w.state().address, Network.BITCOIN).scriptPubkey().toBytes()
        w.injectUnconfirmed(ByteArrayOutputStream().apply {
            write(le(2, 4)); write(1)
            write(ByteArray(32) { (it + seed).toByte() }); write(le(0, 4)); write(0); write(le(0xFFFFFFFDL, 4))
            write(amounts.size); amounts.forEach { write(le(it, 8)); write(script.size); write(script) }
            write(le(0, 4))
        }.toByteArray(), sentByUs = sentByUs)
    }
    private fun wallet(vararg amounts: Long) = WalletCore(tmp.newFile(), words, "", noPins).also { fund(it, 3, true, *amounts) }

    private fun check(
        w: WalletCore, expected: Long, selected: Set<String> = emptySet(), avoid: Set<String> = emptySet(),
        distrusted: Set<String> = emptySet(), unverified: Set<String> = emptySet()
    ) {
        val shown = w.sendAllCoins(w.coins(), selected, avoid, distrusted, unverified)
        assertEquals(expected, shown.sumOf { it.valueSat })
        val p = w.prepare(dest, 0, 2, true, selected, avoid, distrusted, unverified)
        assertEquals(expected, p.amountSat + p.feeSat)
        assertEquals(shown.map { it.id }.toSet(), p.inputIds.toSet())
    }

    @Test fun `whole wallet`() = check(wallet(1_000_000, 700_000, 300_000), 2_000_000)

    @Test fun `one selected coin - only that coin, the fee comes out of it`() {
        val w = wallet(1_000_000, 700_000, 300_000)
        val one = w.coins().single { it.valueSat == 700_000L }
        check(w, 700_000, selected = setOf(one.id))
    }

    @Test fun `two selected coins`() {
        val w = wallet(1_000_000, 700_000, 300_000)
        val ids = w.coins().filter { it.valueSat != 700_000L }.map { it.id }.toSet()
        check(w, 1_300_000, selected = ids)
    }

    @Test fun `frozen coin is left out`() {
        val w = wallet(1_000_000, 700_000)
        val big = w.coins().single { it.valueSat == 1_000_000L }
        w.setFrozen(big.txid, big.vout, true)
        check(w, 700_000)
    }

    @Test fun `coins of another tag group are left out`() {
        val w = wallet(1_000_000, 700_000, 300_000)
        val other = w.coins().filter { it.valueSat == 300_000L }.map { it.id }.toSet()
        check(w, 1_700_000, avoid = other)
    }

    @Test fun `unconfirmed incoming payment is left out unless picked by hand`() {
        val w = wallet(1_000_000)
        fund(w, 40, false, 500_000)
        check(w, 1_000_000)
        check(w, 1_500_000, selected = w.coins().map { it.id }.toSet())
    }

    @Test fun `coin from an unverified block is left out unless picked by hand`() {
        val w = wallet(1_000_000)
        fund(w, 40, true, 500_000)
        val late = w.coins().single { it.valueSat == 500_000L }
        check(w, 1_000_000, unverified = setOf(late.txid))
        check(w, 500_000, selected = setOf(late.id), unverified = setOf(late.txid))
    }

    @Test fun `coin from a rejected block is never offered`() {
        val w = wallet(1_000_000)
        fund(w, 40, true, 500_000)
        val bad = w.coins().single { it.valueSat == 500_000L }
        check(w, 1_000_000, distrusted = setOf(bad.txid))
    }

    @Test fun `nothing to spend shows zero`() {
        val w = wallet(1_000_000)
        val c = w.coins().single()
        w.setFrozen(c.txid, c.vout, true)
        assertTrue(w.sendAllCoins(w.coins()).isEmpty())
    }
}
