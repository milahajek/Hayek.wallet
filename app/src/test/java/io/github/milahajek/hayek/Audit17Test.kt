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

    // Nález 2: řádek historie podle výsledku kontroly bloku.
    @Test fun historyRowFollowsBlockCheck() {
        assertEquals(ConfirmState.PENDING, confirmStateOf(false, true, null, true))
        assertEquals(ConfirmState.CONFIRMED, confirmStateOf(true, true, true, true))
        assertEquals(ConfirmState.REJECTED, confirmStateOf(true, true, false, true))
        assertEquals(ConfirmState.REJECTED, confirmStateOf(true, false, false, false))
        assertEquals(ConfirmState.SERVER_ONLY, confirmStateOf(true, true, null, true))
        assertEquals("kontrola ještě běží", ConfirmState.CONFIRMED, confirmStateOf(true, true, null, false))
        assertEquals("odchozí bez výsledku", ConfirmState.CONFIRMED, confirmStateOf(true, false, null, true))
    }

    // Nález 3: neúspěšný zápis je chyba.
    @Test fun walletListWriteReportsResult() {
        val ctx: Context = ApplicationProvider.getApplicationContext()
        val s = Settings(ctx.getSharedPreferences(Settings.FILE, Context.MODE_PRIVATE))
        assertTrue(s.saveWalletsJson("[]"))
        assertTrue(StorageWriteException().message!!.isNotBlank())
        assertTrue(StorageWriteException() is IOException)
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
