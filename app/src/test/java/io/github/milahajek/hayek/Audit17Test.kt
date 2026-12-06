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
        vm.showExplorerOff()
        assertTrue(vm.explorerOffShown)
        vm.requestExplorerSettings()
        assertFalse(vm.explorerOffShown)
        assertNull(vm.message)
        assertEquals(Screen.Settings, vm.screen)
        assertTrue(vm.focusExplorerSetting)
        assertFalse(vm.leaveForExplorerSettings)
    }

    // Nález 2: řádek historie podle výsledku kontroly bloku.
    @Test fun historyRowFollowsBlockCheck() {
        assertEquals(ConfirmState.PENDING, confirmStateOf(false, null, true))
        assertEquals(ConfirmState.CONFIRMED, confirmStateOf(true, true, true))
        assertEquals(ConfirmState.REJECTED, confirmStateOf(true, false, true))
        assertEquals(ConfirmState.REJECTED, confirmStateOf(true, false, false))
        assertEquals(ConfirmState.SERVER_ONLY, confirmStateOf(true, null, true))
        // Kontrola 18, N-3: dokud kontrola běží, netvrdí se prosté „Potvrzeno“.
        assertEquals(ConfirmState.CHECKING, confirmStateOf(true, null, false))
        assertEquals("ověřený blok platí i během nové kontroly", ConfirmState.CONFIRMED, confirmStateOf(true, true, false))
    }

    // Kontrola 20, nález 1 (P3-06): akce, která doběhne až po zamčení, peněženku znovu „neotevře“.
    @Test fun actionFinishingAfterLockDoesNotReopenTheApp() {
        val vm = WalletViewModel(ApplicationProvider.getApplicationContext())
        val looper = org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper())
        vm.screen = Screen.Home
        // Akce začne před zamčením a po doběhnutí přepne obrazovku (tady rovnou na tu nejhorší možnou).
        vm.runAction {
            kotlinx.coroutines.delay(50)
            vm.screen = Screen.Intro(Screen.ShowSeed(words))
        }
        vm.lockApp()
        looper.idleFor(java.time.Duration.ofMillis(200))
        assertFalse("po doběhnutí staré akce zůstala citlivá obrazovka", vm.screen.toString().contains("abandon"))
        // Akce spuštěná až po zamčení (třeba samotné odemčení) se nezamyká.
        vm.runAction { kotlinx.coroutines.delay(50); vm.screen = Screen.Settings }
        looper.idleFor(java.time.Duration.ofMillis(200))
        assertEquals(Screen.Settings, vm.screen)
    }

    // Kontrola 20, nález 2: přerušení až po odeslání požadavku není „nepodařilo se spojit“.
    @Test fun lightningDistinguishesNotSentFromUnknownOutcome() {
        assertTrue(failedBeforeSending(java.net.ConnectException("refused")))
        assertTrue(failedBeforeSending(java.net.UnknownHostException("uzel")))
        assertTrue(failedBeforeSending(java.net.SocketTimeoutException("connect timed out")))
        assertFalse(failedBeforeSending(java.net.SocketTimeoutException("Read timed out")))
        assertFalse(failedBeforeSending(java.io.EOFException()))
        assertFalse(failedBeforeSending(java.net.SocketException("Connection reset")))
        assertTrue(LnPayUnknownException().message!!.isNotBlank())
        assertFalse("neznámý výsledek se nesmí tvářit jako chyba před odesláním", failedBeforeSending(LnPayUnknownException()))
    }

    // Kontrola 20, nález 3: vložení přes označený text se pozná jako vložení.
    @Test fun pasteOverSelectionIsNotMistakenForTyping() {
        val taproot = "bc1p" + "q".repeat(58)
        val a = "bc1qcr8te4kr609gcawutmrza0j4xv80jy8z306fyu"
        assertFalse(isSingleKeystroke(taproot, "$a?amount=0.01&req-x=1"))
        assertFalse(isSingleKeystroke("", "bitcoin:$a"))
        assertFalse("stejně dlouhý jiný text", isSingleKeystroke("abcdef", "uvwxyz"))
        assertTrue(isSingleKeystroke("bc1q", "bc1qc"))
        assertTrue(isSingleKeystroke("bc1qc", "bc1q"))
        assertTrue(isSingleKeystroke("bc1q", "bc1q"))
        assertTrue("znak uprostřed", isSingleKeystroke("bc1qc", "bc1xqc"))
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

    // ===== Kontrola 19 (OpenAI Codex, druhý průchod) =====

    // A3: desetinný oddělovač nebo znaménko se nesmí potichu zahodit.
    @Test fun wholeNumberFieldsRejectSeparatorsAndSigns() {
        assertEquals("1234", wholeNumberInput("1 234"))
        assertEquals("1234", wholeNumberInput("1234"))
        for (bad in listOf("1 234,00", "0.0015", "-5", "+5", "1,5", "−7")) assertNull(bad, wholeNumberInput(bad))
        assertNull(wholeNumberInput("12345", 3))   // oprava 6: příliš dlouhé číslo se nezkracuje, odmítne se
        assertEquals("", wholeNumberInput(""))
    }

    // A8: částka Lightning faktury se zaokrouhluje nahoru, faktura pod 1 sat není „bez částky“.
    @Test fun lightningInvoiceAmountRoundsUp() {
        assertEquals(1001L, invoiceSat(1_000_500, 1000))
        assertEquals(1000L, invoiceSat(1_000_000, 1000))
        assertEquals(1L, invoiceSat(500, 0))
        assertEquals(0L, invoiceSat(0, 0))
        assertEquals(0L, invoiceSat(null, null))
        assertEquals("starší uzel bez num_msat", 250L, invoiceSat(null, 250))
    }

    // A11 + A13: zkratka do Nastavení jen po hlášce od aplikace; zamčení rozdělaný přechod zahodí.
    @Test fun explorerShortcutIsTiedToTheAppsOwnMessageAndClearedOnLock() {
        val vm = WalletViewModel(ApplicationProvider.getApplicationContext())
        vm.message = explorerOffMessage()             // stejný text odjinud (např. chyba z uzlu)
        assertFalse(vm.explorerOffShown)
        vm.showExplorerOff()
        vm.leaveForExplorerSettings = true
        vm.focusExplorerSetting = true
        vm.lockApp()
        assertFalse(vm.explorerOffShown)
        assertFalse(vm.leaveForExplorerSettings)
        assertFalse(vm.focusExplorerSetting)
    }

    // A5: import štítků čekající na heslo nepřežije zamčení.
    @Test fun pendingEncryptedImportDoesNotSurviveLock() {
        val vm = WalletViewModel(ApplicationProvider.getApplicationContext())
        vm.labelsImportNeedsPassword = android.net.Uri.parse("content://zaloha/a")
        vm.lockApp()
        assertNull(vm.labelsImportNeedsPassword)
    }

    // ===== Kontrola 22 (ověření oprav 1.30.4) =====

    // Nález 1: stará akce nezamkne aplikaci, kterou si uživatel mezitím řádně odemkl.
    @Test fun staleActionDoesNotLockAFreshSession() {
        val vm = WalletViewModel(ApplicationProvider.getApplicationContext())
        val looper = org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper())
        vm.runAction { kotlinx.coroutines.delay(300) }            // pomalá akce (např. synchronizace)
        vm.lockApp()                                              // zhasnutí displeje
        vm.unlocked()                                             // nové řádné odemčení
        looper.idleFor(java.time.Duration.ofMillis(50))
        vm.screen = Screen.Send                                   // uživatel už pracuje
        looper.idleFor(java.time.Duration.ofMillis(500))          // stará akce doběhne
        assertEquals("stará akce zamkla novou relaci", Screen.Send, vm.screen)
    }

    // Nález 2: výsledek akce, která doběhla za zámkem, se neztratí a ukáže se až po odemčení.
    @Test fun resultOfActionFinishedBehindLockIsShownAfterUnlock() {
        val vm = WalletViewModel(ApplicationProvider.getApplicationContext())
        val looper = org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper())
        vm.previewWallets(listOf(WalletInfo("w1", "", "seed", "hot")), mapOf("w1" to 1L), "w1")
        vm.runAction { kotlinx.coroutines.delay(50); vm.message = "VÝSLEDEK PLATBY" }
        vm.lockApp()
        looper.idleFor(java.time.Duration.ofMillis(200))
        assertNull("výsledek nesmí být vidět nad zámkem", vm.message)
        assertEquals(Screen.Locked, vm.screen)
        // Uložen stranou; odemčení (které v testu bez skutečného klíče neproběhne celé) ho ukáže jako první hlášku.
        assertEquals("VÝSLEDEK PLATBY", vm.pendingNotice)
    }
}
