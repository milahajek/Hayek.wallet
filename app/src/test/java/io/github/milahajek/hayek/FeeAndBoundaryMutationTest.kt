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
// Návrh testu (audit, část 3, F) – hraniční hodnoty, které dnešní testy nechávají bez kontroly.
//
//  highFeeEachRuleOnItsOwn – PreparedTx.highFee (K/WalletCore.kt:144) má tři podmínky spojené
//    „nebo“. ServerAttackTest:234 testuje jen 500 sat/vB, kde platí dvě najednou, takže přežije
//    smazání kterékoli jedné (M-W1 `feeSat > amountSat / 10` → false, M-W2 `feeRate > 100` → false)
//    i posun hranice M-W3 `feeRate > 100` → `feeRate >= 100`.
//  - feeRateOutsideRangeIsRefused – zabije M-W4 `feeRateSatVb in 1..500` → `1..5000` (:566)
//    a M-W5 totéž v buildBump (:719).
//  - coldcardTxnWinsOverPsbt – zabije M-CC1 (pořadí v ColdcardNfc.signedFrom, K/Coldcard.kt:58-59).
//  - exportScreenBlocksScreenshots – zabije M-V1 smazání `|| s == Screen.Export`
//    (K/WalletViewModel.kt:1446); HardeningTest:66 Screen.Export nezkouší.
//  - cannotSendMoreThanBalance / watchOnlyWalletCannotSign / watchImportRejectsPrivateAndTestnetKeys –
//    vlastnosti bez jakéhokoli dnešního testu (M-W25 až M-W28, viz komentáře u testů).
//  - zeroAmountQrIsIgnored – btcToSat("0") (K/Bip21.kt:50, `signum() <= 0`). Zabije `<= 0` → `< 0`.
//
// Očekávaný výsledek: dnes PROJDE vše. Neověřeno: přesné vbyte BDK (počítám ~141 vB pro
// 1 vstup / 2 výstupy P2WPKH); hodnoty jsou zvolené s velkou rezervou.
// ===========================================================================================
class FeeAndBoundaryMutationTest {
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
    private fun funded(): WalletCore = WalletCore(tmp.newFile(), words, "", noPins).also {
        it.injectUnconfirmed(funding(it.state().address, listOf(5_000_000), 21), sentByUs = true)
    }

    @Test fun highFeeEachRuleOnItsOwn() {
        val w = funded()
        // jen pravidlo „sazba > 100 sat/vB“ (poplatek ~14 tis. < 10 % z 1 mil. a < 100 tis.)
        val rate = w.prepare(dest, 1_000_000, 101, false)
        assertTrue("${rate.feeSat}", rate.feeSat < 100_000 && rate.feeSat <= rate.amountSat / 10)
        assertTrue(rate.highFee)
        // přesně 100 sat/vB už varovat nemá (hranice je „víc než 100“)
        val edge = w.prepare(dest, 2_000_000, 100, false)
        assertTrue(edge.feeSat <= edge.amountSat / 10); assertFalse(edge.highFee)
        // jen pravidlo „poplatek > 10 % částky“ (sazba 20, částka 10 000)
        val share = w.prepare(dest, 10_000, 20, false)
        assertTrue("${share.feeSat}", share.feeSat > share.amountSat / 10 && share.feeRate <= 100)
        assertTrue(share.highFee)
    }

    @Test fun feeRateOutsideRangeIsRefused() {
        val w = funded()
        for (bad in listOf(0L, -1L, 501L, 5_000L))
            assertThrows("$bad", IllegalArgumentException::class.java) { w.prepare(dest, 10_000, bad, false) }
        w.prepare(dest, 10_000, 500, false)   // 500 ještě smí
    }

    @Test fun coldcardTxnWinsOverPsbt() {
        val written = byteArrayOf(1, 2, 3)
        assertArrayEquals(byteArrayOf(9), ColdcardNfc.signedFrom(listOf("bitcoin.org:psbt" to byteArrayOf(4), "bitcoin.org:txn" to byteArrayOf(9)), written))
        assertNull(ColdcardNfc.signedFrom(emptyList(), written))
        assertArrayEquals(byteArrayOf(1, 2, 3), ColdcardNfc.signedFrom(listOf("bitcoin.org:psbt" to byteArrayOf(1, 2, 3)), null))
    }

    /** Zabije M-W25: náhrada chyby BDK InsufficientFunds něčím, co projde (žádný dnešní test neposílá víc než zůstatek). */
    @Test fun cannotSendMoreThanBalance() {
        val w = funded()
        assertThrows(Exception::class.java) { w.prepare(dest, 5_000_000, 2, false) }   // + poplatek > zůstatek
        assertThrows(Exception::class.java) { w.prepare(dest, 6_000_000, 2, false) }
        val all = w.prepare(dest, 0, 2, true)
        assertEquals(5_000_000L, all.amountSat + all.feeSat)
    }

    /** Zabije M-W26 smazání `check(!watchOnly)` v signPsbt (K/WalletCore.kt:441) – dnes netestováno. */
    @Test fun watchOnlyWalletCannotSign() {
        val full = funded()
        val watch = WalletCore(tmp.newFile(), WalletCore.WATCH_PREFIX + full.publicDescriptor(), "", noPins)
        watch.injectUnconfirmed(funding(watch.state().address, listOf(100_000), 22), sentByUs = true)
        val p = watch.prepare(dest, 10_000, 2, false)
        val e = assertThrows(Exception::class.java) { watch.signAndBroadcast(p) }
        assertFalse("nesmí dojít k odeslání", e.message.orEmpty().contains("TXID"))
    }

    /** Zabije M-W27 (K/WalletCore.kt:209 requirePublic → nic) a M-W28 (:220-221 kontrola prv / tpub). */
    @Test fun watchImportRejectsPrivateAndTestnetKeys() {
        val key = org.bitcoindevkit.DescriptorSecretKey(org.bitcoindevkit.NetworkKind.MAIN, org.bitcoindevkit.Mnemonic.fromString(words), null)
        val secretDesc = org.bitcoindevkit.Descriptor.newBip84(key, org.bitcoindevkit.KeychainKind.EXTERNAL, org.bitcoindevkit.NetworkKind.MAIN)
        assertThrows(IllegalArgumentException::class.java) { WatchOnly.requirePublic(secretDesc) }
        assertThrows(IllegalArgumentException::class.java) { WatchOnly.descriptors(secretDesc.toStringWithSecret()) }
        assertThrows(IllegalArgumentException::class.java) { WatchOnly.descriptors("tpubD6NzVbkrYhZ4XgiXtGrdW5XDAPFCL9h7we1vwNCpn8tGbBcgfVYjXyhWo4E1xkh56hjod1RhGjxbaTLV3X4FyWuejifB9jusQ46QzG87VKp") }
    }

    @Test fun exportScreenBlocksScreenshots() {
        assertTrue(isSecretScreen(Screen.Export))
    }

    @Test fun zeroAmountQrIsIgnored() {
        assertNull(btcToSat("0")); assertNull(btcToSat("0.00000000")); assertNull(btcToSat("-0.0"))
    }
}
