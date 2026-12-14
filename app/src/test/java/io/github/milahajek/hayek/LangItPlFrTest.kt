package io.github.milahajek.hayek

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.Locale

/** Italian, Polish and French: detection, formats, labels and plurals. Cross-language data tests live in LangEsPtTest. */
@RunWith(RobolectricTestRunner::class)
class LangItPlFrTest {
    private val ctx: Context = ApplicationProvider.getApplicationContext()
    private val saved = Locale.getDefault()
    @After fun reset() { Locale.setDefault(saved); Lang.set(ctx, "auto") }

    @Test fun `auto follows the phone for every region`() {
        mapOf("it-IT" to "it", "it-CH" to "it", "pl-PL" to "pl", "fr-FR" to "fr", "fr-CA" to "fr", "fr-BE" to "fr", "fr-CH" to "fr")
            .forEach { (tag, code) ->
                Locale.setDefault(Locale.forLanguageTag(tag)); Lang.set(ctx, "auto"); assertEquals(tag, code, Lang.code)
            }
        // Slovak stays Czech, unknown languages fall back to English
        Locale.setDefault(Locale.forLanguageTag("sk-SK")); Lang.set(ctx, "auto"); assertEquals("cs", Lang.code)
        Locale.setDefault(Locale.forLanguageTag("nl-NL")); Lang.set(ctx, "auto"); assertEquals("en", Lang.code)
    }

    @Test fun `a stored choice wins over the phone language`() {
        Locale.setDefault(Locale.FRANCE); Lang.set(ctx, "pl"); assertEquals("pl", Lang.code)
        Locale.setDefault(Locale.forLanguageTag("pl-PL")); Lang.set(ctx, "it"); assertEquals("it", Lang.code)
    }

    @Test fun `amounts keep every digit and group thousands`() {
        listOf("it", "pl", "fr").forEach {
            Lang.set(ctx, it)
            val s = formatSat(2_100_000_000_000_000)
            assertEquals(it, "2100000000000000", s.filter(Char::isDigit))
            assertTrue("$it: $s", s.endsWith(" sat"))
            assertTrue("$it: $s", s.length > "2100000000000000 sat".length)   // grouped
        }
        Lang.set(ctx, "it"); assertEquals("1.234.567 sat", formatSat(1_234_567))
    }

    @Test fun `dates are day first`() {
        val t = java.util.GregorianCalendar(2026, 10, 23, 14, 5).timeInMillis
        listOf("it", "fr").forEach { Lang.set(ctx, it); assertEquals(it, "23/11/2026 14:05", fmtDate(t, time = true)) }
        Lang.set(ctx, "pl"); assertEquals("23.11.2026 14:05", fmtDate(t, time = true))
    }

    @Test fun `coin tag, fee and cost labels are translated`() {
        Lang.set(ctx, "it")
        assertEquals("Senza KYC", CoinTag.NOKYC.label); assertEquals("Veloce", FeeChoice.FAST.title)
        assertEquals("~1 ora", FeeChoice.NORMAL.eta); assertEquals("Non conviene", SpendCost.Level.DUST.label)
        Lang.set(ctx, "pl")
        assertEquals("Bez KYC", CoinTag.NOKYC.label); assertEquals("Tanio", FeeChoice.SLOW.title)
        assertEquals("~1 dzień", FeeChoice.SLOW.eta); assertEquals("Nie opłaca się", SpendCost.Level.DUST.label)
        Lang.set(ctx, "fr")
        assertEquals("Sans KYC", CoinTag.NOKYC.label); assertEquals("Rapide", FeeChoice.FAST.title)
        assertEquals("~1 heure", FeeChoice.NORMAL.eta); assertEquals("Ne vaut pas la peine", SpendCost.Level.DUST.label)
        listOf("it", "pl", "fr").forEach { Lang.set(ctx, it); assertEquals(it, "KYC", CoinTag.KYC.label) }
    }

    @Test fun `the new languages write label files in English`() {
        listOf("it", "pl", "fr").forEach {
            Lang.set(ctx, it)
            assertEquals(it, "No KYC", Bip329.tagLabel(CoinTag.NOKYC)); assertEquals(it, "KYC", Bip329.tagLabel(CoinTag.KYC))
        }
    }

    @Test fun `labels typed in the new languages are read correctly`() {
        listOf("Senza KYC", "senza-kyc", "Bez KYC", "bez_kyc", "Sans KYC", "sans kyc").forEach {
            assertEquals(it, CoinTag.NOKYC, Bip329.tagFromLabel(it))
        }
    }

    @Test fun `Polish plural of changes`() {
        Lang.set(ctx, "pl")
        assertEquals("zmiana", changesWord(1)); assertEquals("zmiany", changesWord(3)); assertEquals("zmian", changesWord(5))
    }

    @Test fun `time ago reads naturally`() {
        Lang.set(ctx, "it"); assertEquals("4 min fa", NetFmt.ago(240))
        Lang.set(ctx, "pl"); assertEquals("4 min temu", NetFmt.ago(240))
        Lang.set(ctx, "fr"); assertEquals("il y a 4 min", NetFmt.ago(240))
    }

    @Test fun `the language picker offers every language`() {
        listOf("cs", "en", "de", "es", "pt", "it", "pl", "fr").forEach { Lang.set(ctx, it); assertEquals(it, Lang.code) }
    }
}
