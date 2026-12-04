package io.github.milahajek.hayek

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/** Mazání schránky při zamčení a povinný ruční výběr mincí (1.29.3, opravy po kontrole 1.29.4). */
@RunWith(RobolectricTestRunner::class)
class ClipAndCoinControlTest {
    private val ctx: Context get() = ApplicationProvider.getApplicationContext()
    private val cm get() = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    private fun text() = cm.primaryClip?.getItemAt(0)?.text?.toString()

    @org.junit.Before fun cleanGuard() { ClipGuard.init(ctx); ClipGuard.resetForTest() }

    @Test fun ourCopyIsClearedOnLock() {
        copy(ctx, "bc1qtest")
        assertEquals("bc1qtest", text())
        assertTrue(ClipGuard.clearIfOurs(ctx))
        assertNotEquals("bc1qtest", text())
    }

    @Test fun somethingElseInClipboardIsKept() {
        copy(ctx, "bc1qtest")
        cm.setPrimaryClip(ClipData.newPlainText("jiná aplikace", "nákupní seznam"))
        assertFalse(ClipGuard.clearIfOurs(ctx))
        assertEquals("nákupní seznam", text())
    }

    @Test fun ourTextWithoutOurMarksIsStillCleared() {
        // Telefon (Samsung) si schránku uloží po svém a značku i štítek zahodí – pozná se podle textu.
        copy(ctx, "bc1qtest")
        cm.setPrimaryClip(ClipData.newPlainText("", "bc1qtest"))
        assertTrue(ClipGuard.clearIfOurs(ctx))
        assertNotEquals("bc1qtest", text())
    }

    @Test fun inBackgroundThenForeignCopyIsKeptOnReturn() {
        copy(ctx, "bc1qtest")
        ClipGuard.clearIfOurs(null as Boolean?) {}
        cm.setPrimaryClip(ClipData.newPlainText("správce hesel", "tajne-heslo"))
        ClipGuard.onForeground(ctx)
        assertEquals("tajne-heslo", text())
    }

    @Test fun lockClearsEvenWhenClipboardUnreadableAndAgainOnReturn() {
        // Zhasnutí displeje: schránku nejde přečíst → smazat naslepo a po návratu do popředí ještě jednou.
        copy(ctx, "bc1qtest")
        var cleared = 0
        assertTrue(ClipGuard.clearIfOurs(null as Boolean?) { cleared++ })
        assertEquals(1, cleared); assertTrue(ClipGuard.pending)
        ClipGuard.onForeground(ctx)                       // telefon slepé mazání zahodil, text tam pořád je
        assertNotEquals("bc1qtest", text()); assertFalse(ClipGuard.pending)
    }

    @Test fun unreadableClipboardOnReturnDoesNotForgetOurCopy() {
        // Těsně po návratu Android čtení ještě odmítá (vypadá jako prázdná): kopie se nesmí zapomenout.
        copy(ctx, "bc1qtest")
        ClipGuard.clearIfOurs(null as Boolean?) {}        // telefon slepé mazání zahodil
        cm.clearPrimaryClip(); assertTrue(ClipGuard.onForeground(ctx)) // „nic nevidím“ → zkusit znovu
        cm.setPrimaryClip(ClipData.newPlainText(ClipGuard.LABEL, "bc1qtest"))
        ClipGuard.onForeground(ctx)                       // teď už čtení jde → smazat
        assertNotEquals("bc1qtest", text())
    }

    @Test fun returnBeforeClipboardIsReadableNeverWipesForeignCopy() {
        // Kontrola 16, nález N-1: zamčeno, jinde zkopírována adresa příjemce, návrat – první volání schránku
        // ještě nepřečte. Nesmí mazat naslepo; jakmile čtení jde a obsah je cizí, zůstane a už se na něj nesáhne.
        copy(ctx, "bc1qtest")
        ClipGuard.clearIfOurs(null as Boolean?) {}
        var wiped = false
        assertTrue(ClipGuard.onForeground(null as Boolean?, lastTry = false) { wiped = true })
        assertFalse(ClipGuard.onForeground(false, lastTry = false) { wiped = true })
        assertFalse(ClipGuard.clearIfOurs(null as Boolean?) { wiped = true })   // další zamčení na pozadí
        assertFalse(wiped)
    }

    @Test fun emptyClipboardAfterRetriesIsForgottenWithoutWiping() {
        copy(ctx, "bc1qtest")
        ClipGuard.clearIfOurs(null as Boolean?) {}
        var wiped = false
        assertFalse(ClipGuard.onForeground(null as Boolean?, lastTry = true) { wiped = true })
        assertFalse(ClipGuard.pending)
        assertFalse(ClipGuard.clearIfOurs(null as Boolean?) { wiped = true })
        assertFalse(wiped)
    }

    @Test fun newProcessCleansUpCopyLeftByKilledApp() {
        ClipGuard.init(ctx)
        copy(ctx, "bc1qtest")
        ClipGuard.killForTest()                           // aplikace ukončena dřív, než se zamkla
        ClipGuard.init(ctx)
        assertTrue(ClipGuard.pending)
        assertFalse(ClipGuard.onForeground(ctx))
        assertNotEquals("bc1qtest", text())
    }

    @Test fun newProcessLeavesForeignCopyAlone() {
        ClipGuard.init(ctx)
        copy(ctx, "bc1qtest")
        ClipGuard.killForTest()
        cm.setPrimaryClip(ClipData.newPlainText("signal", "adresa-prijemce"))
        ClipGuard.init(ctx)
        ClipGuard.onForeground(ctx)
        assertEquals("adresa-prijemce", text())
        assertFalse(ClipGuard.pending)
    }

    @Test fun nothingCopiedNothingCleared() {
        cm.setPrimaryClip(ClipData.newPlainText("x", "cizí text"))
        assertFalse(ClipGuard.clearIfOurs(ctx))
        assertEquals("cizí text", text())
    }

    @Test fun requireCoinControlBlocksPaymentWithoutSelection() {
        val vm = WalletViewModel(ApplicationProvider.getApplicationContext())
        vm.setRequireCoinControl(true)
        assertTrue(Settings(ctx.getSharedPreferences(Settings.FILE, Context.MODE_PRIVATE)).requireCoinControl())
        vm.prepare("bc1qcr8te4kr609gcawutmrza0j4xv80jy8z306fyu", "10000", false)
        repeat(3) { shadowOf(Looper.getMainLooper()).idle() }
        assertEquals(COIN_CONTROL_REQUIRED, vm.message)
        assertNull(vm.prepared)
        vm.setRequireCoinControl(false)
    }
}
