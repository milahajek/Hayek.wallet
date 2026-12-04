package io.github.milahajek.hayek

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.ByteArrayInputStream
import java.io.IOException

/** Testy k nálezům nezávislé kontroly č. 17 (OpenAI Codex, 4. 12. 2026). */
@RunWith(RobolectricTestRunner::class)
class Audit17Test {
    private val words = "abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon about"

    // Nález 1: slova nesmí přežít „schovaná“ za průvodcem.
    @Test fun introCannotBeOpenedFromSeedScreens() {
        val vm = WalletViewModel(ApplicationProvider.getApplicationContext())
        for (s in listOf(Screen.ShowSeed(words), Screen.Verify(words), Screen.Dice, Screen.Restore)) {
            vm.screen = s
            vm.openIntro()
            assertEquals("průvodce se otevřel z citlivého kroku $s", s, vm.screen)
        }
        vm.screen = Screen.Welcome
        vm.openIntro()
        assertEquals(Screen.Intro(Screen.Welcome), vm.screen)
    }

    @Test fun introHoldingSeedCountsAsSecretAndLockDropsIt() {
        val vm = WalletViewModel(ApplicationProvider.getApplicationContext())
        vm.screen = Screen.Intro(Screen.ShowSeed(words))   // stav, který šel vyrobit před opravou
        assertTrue(vm.inSecretSetup)
        vm.lockApp()
        assertFalse("slova zůstala v navigaci", vm.screen.toString().contains("abandon"))
        vm.screen = Screen.Intro(Screen.Welcome)
        assertFalse(vm.inSecretSetup)
    }

    // 1.30.2: z hlášky „Odkazy jsou vypnuté“ rovnou k políčku s adresou Mempoolu.
    @Test fun explorerOffMessageLeadsToSettings() {
        val vm = WalletViewModel(ApplicationProvider.getApplicationContext())
        vm.screen = Screen.Home
        vm.message = explorerOffMessage()
        vm.requestExplorerSettings()
        assertNull(vm.message)
        assertEquals(Screen.Settings, vm.screen)
        assertTrue(vm.focusExplorerSetting)
        assertFalse(vm.leaveForExplorerSettings)
    }

    // Nález 2: řádek historie podle výsledku kontroly bloku.
    @Test fun historyRowFollowsBlockCheck() {
        assertEquals(ConfirmState.PENDING, confirmStateOf(false, true, null, true))
        assertEquals(ConfirmState.CONFIRMED, confirmStateOf(true, true, true, true))
        assertEquals(ConfirmState.REJECTED, confirmStateOf(true, true, false, true))
        assertEquals(ConfirmState.REJECTED, confirmStateOf(true, false, false, false))
        assertEquals(ConfirmState.SERVER_ONLY, confirmStateOf(true, true, null, true))
        // Kontrola 18, N-3: dokud kontrola běží, netvrdí se prosté „Potvrzeno“ – u příchozí ani odchozí platby.
        assertEquals(ConfirmState.CHECKING, confirmStateOf(true, true, null, false))
        assertEquals(ConfirmState.CHECKING, confirmStateOf(true, false, null, false))
        assertEquals("ověřený blok platí i během nové kontroly", ConfirmState.CONFIRMED, confirmStateOf(true, true, true, false))
        assertEquals("odchozí bez výsledku", ConfirmState.CONFIRMED, confirmStateOf(true, false, null, true))
    }

    /**
     * Napodobuje Android při selhání zápisu: commit() změní hodnoty v paměti, na „disk“ nezapíše a vrátí false.
     * (Kontrola 18, N-1 – chování SharedPreferencesImpl.)
     */
    private class FailingPrefs(private val real: android.content.SharedPreferences) :
        android.content.SharedPreferences by real {
        var fail = true
        override fun edit(): android.content.SharedPreferences.Editor {
            val e = real.edit()
            return object : android.content.SharedPreferences.Editor by e {
                override fun commit(): Boolean = if (fail) { e.apply(); false } else e.commit()
                override fun putString(k: String?, v: String?) = apply { e.putString(k, v) }
                override fun remove(k: String?) = apply { e.remove(k) }
            }
        }
    }

    // Nález 3 + N-1: neúspěšný zápis je chyba a v paměti po něm nezůstane nic „jako uložené“.
    @Test fun failedWriteLeavesNothingBehindInMemory() {
        val ctx: Context = ApplicationProvider.getApplicationContext()
        val real = ctx.getSharedPreferences("audit17_fail", Context.MODE_PRIVATE).also { it.edit().clear().commit() }
        val prefs = FailingPrefs(real)
        assertFalse(commitOrRollback(prefs, mapOf("seed" to "šifra", "iv" to "iv1")))
        assertFalse("po selhání to vypadá jako uložené", prefs.contains("seed"))
        assertFalse(prefs.contains("iv"))
        // přepis existující hodnoty: po selhání platí zase ta původní
        real.edit().putString("x_pub", "stará").commit()
        assertFalse(commitOrRollback(prefs, mapOf("x_pub" to "nová")))
        assertEquals("stará", prefs.getString("x_pub", null))
        // seznam peněženek
        val s = Settings(prefs)
        assertFalse(s.saveWalletsJson("[1]"))
        assertFalse(s.hasWallets())
        prefs.fail = false
        assertTrue(s.saveWalletsJson("[1]"))
        assertEquals("[1]", s.walletsJson())
        assertTrue(StorageWriteException().message!!.isNotBlank())
    }

    // Nález 5: odmítnutá žádost ze schránky se nezmění v samotnou adresu.
    @Test fun rejectedRequestFromClipboardIsNotReducedToAddress() {
        val a = "bc1qcr8te4kr609gcawutmrza0j4xv80jy8z306fyu"
        for (bad in listOf("bitcoin:$a?amount=1&amount=2", "bitcoin:$a?req-neco=1", "$a?amount=abc", "bitcoin:$a?amount=x")) {
            assertNull("QR/parser má odmítnout: $bad", parsePaymentQr(bad))
            assertNull("schránka nesmí vzít jen adresu: $bad", bareAddressFromPaste(bad))
        }
        assertEquals(a, bareAddressFromPaste("  $a \n"))
        assertEquals("něco jiného", "ahoj", bareAddressFromPaste("ahoj"))
        assertNull(bareAddressFromPaste("   "))
        // Kontrola 18, N-2: pole adresy pozná žádost i s velkými písmeny a bez předpony.
        assertTrue(looksLikePaymentRequest("BITCOIN:$a"))
        assertTrue(looksLikePaymentRequest("$a?amount=0.1"))
        assertFalse(looksLikePaymentRequest(a))
        assertEquals(10_000L, parsePaymentQr("$a?amount=0.0001")!!.amountSat)
    }

    // Nález 6: omezené čtení odpovědí.
    @Test fun boundedReadsRefuseOversizedResponses() {
        assertEquals(10, readBounded(ByteArrayInputStream(ByteArray(10)), 10).size)
        assertThrows(IOException::class.java) { readBounded(ByteArrayInputStream(ByteArray(11)), 10) }
        assertThrows(IOException::class.java) { readBounded(ByteArrayInputStream(ByteArray(100_000)), 1000) }
        assertEquals("ahoj", readLineBounded(ByteArrayInputStream("ahoj\r\ndalsi".toByteArray()), 100))
        assertNull(readLineBounded(ByteArrayInputStream(ByteArray(0)), 100))
        assertThrows(IOException::class.java) { readLineBounded(ByteArrayInputStream(ByteArray(5000) { 65 }), 4096) }
    }
}
