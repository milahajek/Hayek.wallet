package io.github.milahajek.hayek

import android.content.Context
import android.os.Looper
import androidx.lifecycle.ViewModelProvider
import com.github.takahirom.roborazzi.captureScreenRoboImage
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Snímky „urychleno“ v seznamu a rady k poplatku v detailu nepotvrzené odeslané platby (verze 1.29.0).
 *
 * Proč takhle:
 * - Testy běží v jednom procesu a snímkové testy si předávají stav (Compose, nastavení). V celé sadě se tahle
 *   obrazovka nepřekreslí a snímek ukáže úvodní obrazovku (stejně jako starší reference 4_penezenka, 10_tmavy_rezim).
 *   Test proto běží jen samostatně se systémovou vlastností `hayek.shots.urychleno=1`, jinak se přeskočí:
 *   `JAVA_TOOL_OPTIONS=-Dhayek.shots.urychleno=1 ./gradlew testDebugUnitTest --tests '*UrychlenoShotsTest'`
 *   (skript ~/refaktor-shots/promo3.sh; reference ~/refaktor-shots/baseline-urychleno).
 * - Název „Urychleno…“ ho navíc řadí podle abecedy až po LabelsUiTest, PromoTest a ScreenshotTest.
 * - V Robolectricu se u druhého a dalšího testu ve třídě obrazovka spolehlivě nepřekreslí, proto jsou všechny tři
 *   snímky v jednom testu na jedné aktivitě.
 * - Dialog se otevírá bez znovuvytvoření aktivity (po něm ho snímek nezachytí, viz PromoTest.p3_detail).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class UrychlenoShotsTest {
    private val pendingOut = TxItem("9f8e7d6c5b4a39281706f5e4d3c2b1a098765433", -40_281, 281, false, null, 1795700000, feeRate = 2, canBump = true)
    private val bumped = pendingOut.copy(txid = "e1f2a3b4c5d6e7f8091a2b3c4d5e6f7081928374", feeSat = 1_974, feeRate = 14)
    private val confirmed = TxItem("0a1b2c3d4e5f60718293a4b5c6d7e8f901234567", 225_000, 520, true, 925_102, 1795600000)
    private val state = WalletState(
        confirmedSat = 184_250, pendingSat = 0, totalSat = 184_250,
        address = "bc1qcr8te4kr609gcawutmrza0j4xv80jy8z306fyu", txs = listOf(confirmed)
    )

    private fun settle() {
        androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
        repeat(10) { shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(200)) }
    }

    @Test fun bumpedListAndFeeAdvice() {
        org.junit.Assume.assumeTrue(
            "jen samostatný běh s -Dhayek.shots.urychleno=1",
            System.getProperty("hayek.shots.urychleno") == "1"
        )
        val ctx = androidx.test.core.app.ApplicationProvider.getApplicationContext<Context>()
        android.provider.Settings.Global.putFloat(ctx.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        val act = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val vm = ViewModelProvider(act)[WalletViewModel::class.java]
        Lang.set(act, "cs")
        try {
            vm.setThemeMode(0); if (vm.hideBalance) vm.toggleHideBalance()
            vm.feeEstimates = FeeEstimates(12, 6, 2)
            vm.connected = true; vm.screen = Screen.Home
            vm.setNote(pendingOut.txid, "Nájem – listopad"); vm.setNote(bumped.txid, "Faktura – listopad")

            // 1) Seznam: urychlená platba „Čeká na potvrzení · urychleno“, neurychlená pořád „· lze urychlit“.
            vm.state = state.copy(txs = listOf(bumped, pendingOut, confirmed))
            vm.bumpedTxs.mark(bumped.txid)
            settle()
            captureScreenRoboImage("build/shots/u1_seznam_urychleno.png")

            // 2) Detail: poplatek 2 sat/vB proti doporučení 12 sat/vB – oranžová věta „urychlení může pomoct“.
            vm.txDetail = pendingOut
            settle()
            captureScreenRoboImage("build/shots/u2_detail_nizky_poplatek.png")

            // 3) Detail urychlené platby za 14 sat/vB – zelená věta „urychlovat není potřeba“, tlačítko Urychlit zůstává.
            vm.txDetail = null; settle()
            vm.txDetail = bumped
            settle()
            captureScreenRoboImage("build/shots/u3_detail_poplatek_staci.png")
        } finally {
            vm.txDetail = null
            Lang.set(act, "auto")
            ctx.getSharedPreferences("settings", Context.MODE_PRIVATE).edit().remove("bumped_txids").commit()
        }
    }
}
