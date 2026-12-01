package io.github.milahajek.hayek

import android.text.InputType
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.onNodeWithText
import androidx.lifecycle.ViewModelProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class IncognitoTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    private fun editor(root: View): View? {
        if (root.onCheckIsTextEditor()) return root
        if (root is ViewGroup) for (i in 0 until root.childCount) editor(root.getChildAt(i))?.let { return it }
        return null
    }

    private fun editorInfoFor(screen: Screen): EditorInfo {
        rule.runOnUiThread { ViewModelProvider(rule.activity)[WalletViewModel::class.java].screen = screen }
        rule.waitForIdle()
        rule.onAllNodes(hasSetTextAction())[0].performClick()
        rule.waitForIdle()
        val info = EditorInfo()
        rule.runOnUiThread { editor(rule.activity.window.decorView)!!.onCreateInputConnection(info) }
        return info
    }

    private fun incognito(i: EditorInfo) = i.imeOptions and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING != 0

    /** Na obrazovce nesmí být žádné pole, do kterého píše klávesnice telefonu. */
    private fun noSystemKeyboardOn(screen: Screen) {
        rule.runOnUiThread { ViewModelProvider(rule.activity)[WalletViewModel::class.java].screen = screen }
        rule.waitForIdle()
        assertEquals("slova se nesmí psát klávesnicí telefonu", 0, rule.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().size)
        rule.onNodeWithText("q").assertExists(); rule.onNodeWithText("m").assertExists()
    }

    @Test fun restoreUsesOwnKeyboard() = noSystemKeyboardOn(Screen.Restore)

    @Test fun verifyUsesOwnKeyboard() = noSystemKeyboardOn(Screen.Verify("abandon ".repeat(23) + "art"))

    @Test fun ownKeyboardTypesAndSuggests() {
        rule.runOnUiThread { ViewModelProvider(rule.activity)[WalletViewModel::class.java].screen = Screen.Restore }
        rule.waitForIdle()
        "ab".forEach { rule.onNodeWithText(it.toString()).performClick() }
        rule.waitForIdle()
        // našeptávání nabídne slova na „ab“ a klepnutím se slovo přidá jako první
        rule.onNodeWithText("abandon").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("1. abandon").assertExists()
    }

    @Test fun watchIsIncognito() {
        assertTrue(incognito(editorInfoFor(Screen.WatchImport)))
    }

    @Test fun serverFieldIsNormal() {
        val i = editorInfoFor(Screen.Settings)
        assertTrue("pole serveru nemá být anonymní", !incognito(i))
        println("SETTINGS imeOptions=0x" + i.imeOptions.toString(16))
    }
}
