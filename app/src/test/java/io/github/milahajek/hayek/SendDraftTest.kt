package io.github.milahajek.hayek

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Rozepsaná platba (adresa, částka) se při odskoku z obrazovky Poslat do výběru mincí odkládá, aby po návratu
 * nezmizela (1.30.10). Odložená data nesmí přežít zamčení ani odchod do výběru mincí odjinud.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SendDraftTest {
    private val ctx: Application = ApplicationProvider.getApplicationContext()
    private val draft = SendDraft("bc1qzkusebni", "50000", false, null)

    @Test fun zamceniOdlozenouPlatbuSmaze() {
        val vm = WalletViewModel(ctx)
        vm.sendDraft = draft
        vm.lockApp()
        assertNull(vm.sendDraft)
    }

    @Test fun vyberMinciZObrazovkyPoslatJiZachova_odjinudSmaze() {
        val vm = WalletViewModel(ctx)
        vm.sendDraft = draft
        vm.openCoins(Screen.Send)
        assertEquals(draft, vm.sendDraft)
        assertEquals(Screen.Send, vm.coinsReturn)
        vm.openCoins(Screen.Home)
        assertNull(vm.sendDraft)
    }

    @Test fun prepnutiPenezenkyJiSmaze() {
        val vm = WalletViewModel(ctx)
        vm.sendDraft = draft
        vm.switchWallet("jina")
        assertNull(vm.sendDraft)
    }
}
