package io.github.milahajek.hayek

import android.view.View
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

/**
 * Klávesnice nesmí překrýt číselné pole ani nápovědu pod ním (hlášeno z Galaxy S10 i S25 Ultra u „Vlastního
 * poplatku“: ani po odrolování úplně dolů nebyla vidět víc než horní polovina pole). Aplikace běží edge-to-edge,
 * takže okno se s klávesnicí samo nezmenší – o klávesnici musí plochu zmenšit ScreenArea (obrazovky) a
 * KeyboardSafeDialog (urychlení platby v detailu transakce).
 *
 * Otevřenou klávesnici test předstírá vložením insetů typu ime() do okna. Pole je dole na dlouhé rolovací ploše
 * jako na obrazovce Odeslat nebo Lightning; test odroluje úplně dolů a zkontroluje, že spodní okraj nápovědy
 * (nebo pole, pokud nápovědu nemá) leží nad horním okrajem klávesnice.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h760dp-xxhdpi")
class KeyboardInsetsUiTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    private val keyboardPx = 900          // ≈ 300 dp při xxhdpi, běžná výška klávesnice
    private val navBarPx = 72
    private val statusBarPx = 72

    private fun keyboard(root: View) {
        val insets = WindowInsetsCompat.Builder()
            .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, keyboardPx))
            .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 0, navBarPx))
            .setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, statusBarPx, 0, 0))
            .setVisible(WindowInsetsCompat.Type.ime(), true)
            .build()
        rule.runOnUiThread { ViewCompat.dispatchApplyWindowInsets(root, insets) }
        rule.waitForIdle()
    }

    /** Dlouhý rolovací obsah s polem dole (jako obrazovka Odeslat / Lightning / urychlení). */
    @Composable private fun LongForm(field: @Composable () -> Unit) {
        Spacer(Modifier.height(520.dp))
        field()
        Spacer(Modifier.height(16.dp))
    }

    private val feeField: @Composable () -> Unit = {
        var rate by remember { mutableStateOf("5") }
        FeePicker(estimates = null, choice = FeeChoice.CUSTOM, rate = rate, onChoice = {},
                  onCustomRate = { rate = it }, onRejected = {}, loading = false)
    }
    private val feeHint get() = L2("Běžná platba ≈", "Typical payment ≈")

    private val amountField: @Composable () -> Unit = {
        var v by remember { mutableStateOf("") }
        OutlinedTextField(v, { wholeNumberInput(it)?.let { n -> v = n } }, label = { Text("sat") },
            singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth())
    }

    /** Zaměří pole, otevře klávesnici, odroluje úplně dolů; vrátí, zda je pole i s nápovědou celé nad klávesnicí. */
    private fun visibleAboveKeyboard(root: () -> View, hint: String?): Boolean {
        rule.onNode(hasSetTextAction()).performScrollTo().performClick()
        rule.onNode(hasSetTextAction()).assertIsFocused()
        keyboard(root())
        rule.onNode(hasScrollAction()).performTouchInput { swipeUp(startY = bottom - 1f, endY = top + 1f) }
        rule.onNode(hasScrollAction()).performTouchInput { swipeUp(startY = bottom - 1f, endY = top + 1f) }
        rule.waitForIdle()
        val field = rule.onNode(hasSetTextAction()).fetchSemanticsNode().boundsInWindow.bottom
        val bottom = hint?.let { rule.onNodeWithText(it, substring = true).fetchSemanticsNode().boundsInWindow.bottom } ?: field
        val kbTop = root().height - keyboardPx
        return field <= kbTop && bottom <= kbTop
    }

    // ------------------------------------------------------------------ obrazovky (ScreenArea)

    private fun screen(area: Boolean, field: @Composable () -> Unit) {
        rule.runOnUiThread {
            rule.activity.setContent {
                Scaffold { pad ->
                    val body: @Composable BoxScope.() -> Unit = {
                        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) { LongForm(field) }
                    }
                    if (area) ScreenArea(pad, body) else Box(Modifier.padding(pad).fillMaxSize(), content = body)
                }
            }
        }
        rule.waitForIdle()
    }
    private val activityRoot = { rule.activity.window.decorView }

    @Test fun customFeeWithHintIsAboveKeyboardOnSendScreen() {
        screen(true, feeField)
        assertTrue("„Vlastní poplatek“ nebo nápověda pod ním je pod klávesnicí", visibleAboveKeyboard(activityRoot, feeHint))
    }

    /** Částka k odeslání, žádost o platbu, Lightning částky a limit: stejné pole na rolovací obrazovce. */
    @Test fun amountFieldIsAboveKeyboard() {
        screen(true, amountField)
        assertTrue("pole částky je pod klávesnicí", visibleAboveKeyboard(activityRoot, null))
    }

    /** Kontrola samotného testu: bez ScreenArea (stav do 1.30.12) zůstane pole pod klávesnicí i po odrolování. */
    @Test fun withoutScreenAreaFieldStaysUnderKeyboard() {
        screen(false, feeField)
        assertTrue("test by chybu z 1.30.12 nepoznal", !visibleAboveKeyboard(activityRoot, feeHint))
    }

    // ------------------------------------------------------------------ urychlení platby (KeyboardSafeDialog)

    private fun dialog(safe: Boolean) {
        rule.runOnUiThread {
            rule.activity.setContent {
                if (safe) KeyboardSafeDialog(onDismiss = {}) { LongForm(feeField) }
                // Okno urychlení do 1.30.12 (TxDetail): běžný Dialog bez odsazení o klávesnici.
                else Dialog(onDismissRequest = {}, properties = DialogProperties(usePlatformDefaultWidth = false)) {
                    Card(Modifier.fillMaxWidth(0.94f).padding(vertical = 24.dp)) {
                        Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp)) { LongForm(feeField) }
                    }
                }
            }
        }
        rule.waitForIdle()
    }
    private val dialogRoot = { ShadowDialog.getLatestDialog().window!!.decorView }

    @Test fun customFeeWithHintIsAboveKeyboardInBumpDialog() {
        dialog(true)
        assertTrue("„Vlastní poplatek“ při urychlení je pod klávesnicí", visibleAboveKeyboard(dialogRoot, feeHint))
    }

    /** Klepnutí vedle karty okno zavře (jako před opravou); klepnutí do karty ne. */
    @Test fun tapOutsideCardStillClosesBumpDialog() {
        var closed = 0
        rule.runOnUiThread { rule.activity.setContent { if (closed == 0) KeyboardSafeDialog(onDismiss = { closed++ }) { LongForm(feeField) } } }
        rule.waitForIdle()
        rule.onNodeWithText(feeHint, substring = true).performClick()
        assertTrue("klepnutí do karty okno zavřelo", closed == 0)
        val root = dialogRoot()
        rule.runOnUiThread {
            val x = 2f; val y = root.height / 2f            // levý okraj: karta má jen 94 % šířky
            val t = android.os.SystemClock.uptimeMillis()
            root.dispatchTouchEvent(android.view.MotionEvent.obtain(t, t, android.view.MotionEvent.ACTION_DOWN, x, y, 0))
            root.dispatchTouchEvent(android.view.MotionEvent.obtain(t, t + 50, android.view.MotionEvent.ACTION_UP, x, y, 0))
        }
        rule.waitForIdle()
        assertTrue("klepnutí vedle karty okno nezavřelo", closed == 1)
    }

    @Test fun oldBumpDialogFieldStaysUnderKeyboard() {
        dialog(false)
        assertTrue("test by chybu z 1.30.12 v urychlení nepoznal", !visibleAboveKeyboard(dialogRoot, feeHint))
    }
}
