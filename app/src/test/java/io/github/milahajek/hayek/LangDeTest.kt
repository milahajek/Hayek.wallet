package io.github.milahajek.hayek

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.Locale

/** German: the third language. Texts, number format and the fallback to English. */
@RunWith(RobolectricTestRunner::class)
class LangDeTest {
    private val ctx: Context = ApplicationProvider.getApplicationContext()
    private val saved = Locale.getDefault()
    @After fun reset() { Locale.setDefault(saved); Lang.set(ctx, "auto") }

    @Test fun `each language returns its own text`() {
        Lang.set(ctx, "cs"); assertEquals("a", L("a", "b", "c"))
        Lang.set(ctx, "en"); assertEquals("b", L("a", "b", "c"))
        Lang.set(ctx, "de"); assertEquals("c", L("a", "b", "c"))
    }

    @Test fun `missing German text falls back to English, never to Czech`() {
        Lang.set(ctx, "de"); assertEquals("b", L("a", "b"))
    }

    @Test fun `auto follows the phone - German, Czech and Slovak, everything else English`() {
        Locale.setDefault(Locale.GERMANY); Lang.set(ctx, "auto"); assertEquals("de", Lang.code)
        Locale.setDefault(Locale.forLanguageTag("de-AT")); Lang.set(ctx, "auto"); assertEquals("de", Lang.code)
        Locale.setDefault(Locale.forLanguageTag("sk")); Lang.set(ctx, "auto"); assertEquals("cs", Lang.code)
        Locale.setDefault(Locale.FRANCE); Lang.set(ctx, "auto"); assertEquals("en", Lang.code)
    }

    @Test fun `an unknown stored value behaves like auto`() {
        Locale.setDefault(Locale.US); Lang.set(ctx, "xx"); assertEquals("en", Lang.code)
    }

    @Test fun `amounts use German thousands separators`() {
        Lang.set(ctx, "de"); assertEquals("1.234.567 sat", formatSat(1_234_567))
        Lang.set(ctx, "en"); assertEquals("1,234,567 sat", formatSat(1_234_567))
    }

    @Test fun `coin tag and fee labels are German`() {
        Lang.set(ctx, "de")
        assertEquals("No-KYC", CoinTag.NOKYC.label)
        assertEquals("Schnell", FeeChoice.FAST.title)
        assertEquals("~1 Stunde", FeeChoice.NORMAL.eta)
    }
}
