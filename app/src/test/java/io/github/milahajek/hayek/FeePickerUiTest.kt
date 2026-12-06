package io.github.milahajek.hayek

import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performTextReplacement
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Pole „Vlastní poplatek“: nepřijatý text se nesmí potichu zahodit ani zkrátit – volající dostane onRejected (oprava 6). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class FeePickerUiTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    private var rejected = 0
    private val accepted = mutableListOf<String>()

    private fun type(text: String): String {
        var shown = ""
        rule.runOnUiThread {
            rule.activity.setContent {
                var rate by remember { mutableStateOf("5") }
                shown = rate
                FeePicker(
                    estimates = null, choice = FeeChoice.CUSTOM, rate = rate, onChoice = {},
                    onCustomRate = { rate = it; accepted += it }, onRejected = { rejected++ }, loading = false,
                )
            }
        }
        rule.waitForIdle()
        rule.onNode(hasSetTextAction()).performTextReplacement(text)
        rule.waitForIdle()
        rule.runOnUiThread { }
        return shown
    }

    @Test fun validRateIsAccepted() {
        type("12")
        assertEquals(listOf("12"), accepted)
        assertEquals(0, rejected)
    }

    @Test fun tooLongRateIsRejectedNotTruncated() {
        type("1000")
        assertEquals(emptyList<String>(), accepted)   // dřív by vzniklo „100“
        assertEquals(1, rejected)
    }

    @Test fun decimalAndForeignDigitsAreRejected() {
        for (t in listOf("1,5", "2.5", "١٢", "5 sat")) type(t)
        assertEquals(emptyList<String>(), accepted)
        assertEquals(4, rejected)
    }
}
