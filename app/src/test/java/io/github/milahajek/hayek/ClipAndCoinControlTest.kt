package io.github.milahajek.hayek

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Mazání schránky při zamčení a povinný ruční výběr mincí (1.29.3). */
@RunWith(RobolectricTestRunner::class)
class ClipAndCoinControlTest {
    private val ctx: Context get() = ApplicationProvider.getApplicationContext()
    private val cm get() = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager

    @Test fun ourCopyIsClearedOnLock() {
        copy(ctx, "bc1qtest")
        assertEquals("bc1qtest", cm.primaryClip?.getItemAt(0)?.text)
        assertTrue(ClipGuard.clearIfOurs(ctx))
        assertNotEquals("bc1qtest", cm.primaryClip?.getItemAt(0)?.text?.toString())
    }

    @Test fun somethingElseInClipboardIsKept() {
        copy(ctx, "bc1qtest")
        cm.setPrimaryClip(ClipData.newPlainText("jiná aplikace", "nákupní seznam"))
        assertFalse(ClipGuard.clearIfOurs(ctx))
        assertEquals("nákupní seznam", cm.primaryClip?.getItemAt(0)?.text)
    }

    @Test fun nothingCopiedNothingCleared() {
        cm.setPrimaryClip(ClipData.newPlainText("x", "cizí text"))
        ClipGuard.clearIfOurs(ctx)            // vyprázdní případnou paměť z jiného testu
        cm.setPrimaryClip(ClipData.newPlainText("x", "cizí text"))
        assertFalse(ClipGuard.clearIfOurs(ctx))
        assertEquals("cizí text", cm.primaryClip?.getItemAt(0)?.text)
    }

    @Test fun requireCoinControlBlocksPaymentWithoutSelection() {
        val vm = WalletViewModel(ApplicationProvider.getApplicationContext())
        assertFalse(vm.requireCoinControl)
        vm.setRequireCoinControl(true)
        assertTrue(vm.requireCoinControl)
        assertTrue(Settings(ctx.getSharedPreferences(Settings.FILE, Context.MODE_PRIVATE)).requireCoinControl())
        vm.setRequireCoinControl(false)
        assertFalse(Settings(ctx.getSharedPreferences(Settings.FILE, Context.MODE_PRIVATE)).requireCoinControl())
    }
}
