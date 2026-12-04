package io.github.milahajek.hayek

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.bitcoindevkit.Address
import org.bitcoindevkit.Descriptor
import org.bitcoindevkit.DescriptorSecretKey
import org.bitcoindevkit.KeychainKind
import org.bitcoindevkit.Mnemonic
import org.bitcoindevkit.Network
import org.bitcoindevkit.NetworkKind
import org.bitcoindevkit.Persister
import org.bitcoindevkit.Psbt
import org.bitcoindevkit.Transaction
import org.bitcoindevkit.Wallet
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.net.ServerSocket
import java.util.concurrent.CountDownLatch
import kotlin.concurrent.thread

/** Urychlení platby, na kterou navazuje pozdější platba, by tu pozdější zrušilo – musí se odmítnout (audit P3-01). */
class BumpChildTest {
    @get:Rule val tmp = TemporaryFolder()

    private val noPins = object : PinStore {
        override fun get(hostPort: String): String? = null
        override fun set(hostPort: String, fingerprint: String) {}
    }
    // Testovací slova z SendCheckTest (žádné skutečné peníze).
    private val words = "few educate sugar bless boring random strategy waste mutual cargo type hawk prefer denial scan abstract filter extend dignity balcony dust unusual correct bubble"
    private val dest = "bc1qcr8te4kr609gcawutmrza0j4xv80jy8z306fyu"
    private val key get() = DescriptorSecretKey(NetworkKind.MAIN, Mnemonic.fromString(words), null)
    private fun signer() = Wallet(Descriptor.newBip84(key, KeychainKind.EXTERNAL, NetworkKind.MAIN),
        Descriptor.newBip84(key, KeychainKind.INTERNAL, NetworkKind.MAIN), Network.BITCOIN, Persister.newInMemory())

    private fun le(v: Long, n: Int) = ByteArray(n) { i -> (v shr (8 * i)).toByte() }
    private fun funding(address: String, amounts: List<Long>, salt: Int): ByteArray {
        val script = Address(address, Network.BITCOIN).scriptPubkey().toBytes()
        return ByteArrayOutputStream().apply {
            write(le(2, 4)); write(1)
            write(ByteArray(32) { (it + salt).toByte() }); write(le(0, 4)); write(0); write(le(0xFFFFFFFDL, 4))
            write(amounts.size)
            amounts.forEach { write(le(it, 8)); write(script.size); write(script) }
            write(le(0, 4))
        }.toByteArray()
    }
    private fun txid(raw: ByteArray) = Transaction(raw).computeTxid().toString()
    private fun sign(s: Wallet, psbt: Psbt): ByteArray {
        val copy = Psbt(psbt.serialize()); assertTrue(s.sign(copy)); return copy.extractTx().serialize()
    }
    private fun inputs(p: Psbt) = p.extractTxUncheckedFeeRate().input().map { "${it.previousOutput.txid}:${it.previousOutput.vout}" }

    /** T1 (platba A) → T2 (platba B) utrácí drobné z T1. Vrací (peněženka, T1, T2). */
    private fun chainOfTwoPayments(salt: Int): Triple<WalletCore, ByteArray, ByteArray> {
        val w = WalletCore(tmp.newFile(), words, "", noPins)
        val s = signer()
        w.injectUnconfirmed(funding(w.state().address, listOf(100_000), salt), sentByUs = true)
        val t1 = sign(s, w.prepare(dest, 30_000, 2, false).psbt)
        w.injectUnconfirmed(t1, sentByUs = true)
        // Jediná volná mince = drobné z T1 (vlastní odeslaná → „důvěryhodná“, WalletCore.kt:571).
        val p2 = w.prepare(dest, 20_000, 2, false)
        assertTrue("T2 má utrácet drobné z T1", inputs(p2.psbt).all { it.startsWith(txid(t1)) })
        val t2 = sign(s, p2.psbt)
        w.injectUnconfirmed(t2, sentByUs = true)
        return Triple(w, t1, t2)
    }

    @Test fun speedUpOfParentIsRefusedAndChildCanBeSpedUp() {
        val (w, t1, t2) = chainOfTwoPayments(11)
        val parent = w.state().txs.first { it.txid == txid(t1) }
        assertFalse("platbu s navazující platbou nejde urychlit", parent.canBump)
        assertTrue(parent.hasChild)
        val e = assertThrows(IllegalArgumentException::class.java) { w.prepareBump(txid(t1), 20) }
        assertEquals(CHILD_BUMP, e.message)
        // Poslední platbu v řetězu urychlit jde.
        val child = w.state().txs.first { it.txid == txid(t2) }
        assertTrue(child.canBump); assertFalse(child.hasChild)
        w.prepareBump(txid(t2), 20)
    }

    @Test fun bumpWithExtremeRateNeedsAcknowledgement() {
        val (w, _, t2) = chainOfTwoPayments(12)
        assertTrue("sazba nad 100 sat/vB se musí odkliknout", w.prepareBump(txid(t2), 150).highFee)
    }

    @Test fun bumpRateOutsideRangeIsRefused() {
        val (w, _, t2) = chainOfTwoPayments(13)
        assertThrows(Exception::class.java) { w.prepareBump(txid(t2), 5000) }
        assertThrows(Exception::class.java) { w.prepareBump(txid(t2), 0) }
    }

    @Test fun bumpNeverAddsCoinsFromUnverifiedBlocks() {
        // Kontrola 17, nález 4: mince s neověřeným blokem se nepřibere ani ve druhém pokusu (s varováním).
        val (w, _, t2) = chainOfTwoPayments(14)
        val never = w.coins().filter { it.txid != txid(t2) }.map { it.id }.toSet()
        for (rate in listOf(3L, 50L, 400L)) {
            val r = runCatching { w.prepareBump(txid(t2), rate, avoid = never, strict = false, never = never) }
            r.onSuccess { b ->
                val used = b.psbt.extractTxUncheckedFeeRate().input().map { "${it.previousOutput.txid}:${it.previousOutput.vout}" }
                assertTrue("přibrána mince z neověřeného bloku", used.none { it in never })
                assertTrue(b.mixedInputIds.none { it in never })
            }
            r.onFailure { e -> if (e !is IllegalArgumentException) throw e }
        }
    }

    @Test fun strictBumpNeverAddsForbiddenCoins() {
        // „Vždy vybírat mince ručně“: když drobné z platby nestačí, chyba – nikdy tiché přibrání jiné mince.
        val (w, _, t2) = chainOfTwoPayments(14)
        val others = w.coins().filter { it.txid != txid(t2) }.map { it.id }.toSet()
        for (rate in listOf(3L, 50L, 400L)) {
            val r = runCatching { w.prepareBump(txid(t2), rate, others, strict = true) }
            r.onSuccess { b ->
                val used = b.psbt.extractTxUncheckedFeeRate().input().map { "${it.previousOutput.txid}:${it.previousOutput.vout}" }
                assertTrue("přibrána zakázaná mince", used.none { it in others })
                assertTrue(b.mixedInputIds.isEmpty())
            }
            r.onFailure { e -> if (e is IllegalArgumentException && e.message == BUMP_NEEDS_COINS) Unit else if (e !is IllegalArgumentException) throw e }
        }
    }
}
