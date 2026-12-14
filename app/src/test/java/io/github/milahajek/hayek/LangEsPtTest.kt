package io.github.milahajek.hayek

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.Locale

/** Spanish and Portuguese: texts, auto-detection, formats, and that stored data never depends on the language. */
@RunWith(RobolectricTestRunner::class)
class LangEsPtTest {
    private val ctx: Context = ApplicationProvider.getApplicationContext()
    private val saved = Locale.getDefault()
    private val all = listOf("cs", "en", "de", "es", "pt", "it", "pl", "fr")
    @After fun reset() { Locale.setDefault(saved); Lang.set(ctx, "auto") }

    @Test fun `each language returns its own text`() {
        val expect = mapOf("cs" to "a", "en" to "b", "de" to "c", "es" to "d", "pt" to "e", "it" to "f", "pl" to "g", "fr" to "h")
        all.forEach { Lang.set(ctx, it); assertEquals(it, expect[it], L("a", "b", "c", "d", "e", "f", "g", "h")) }
    }

    @Test fun `auto follows the phone for every Spanish and Portuguese region`() {
        listOf("es-ES", "es-MX", "es-AR", "es-419", "es").forEach {
            Locale.setDefault(Locale.forLanguageTag(it)); Lang.set(ctx, "auto"); assertEquals(it, "es", Lang.code)
        }
        listOf("pt-BR", "pt-PT", "pt").forEach {
            Locale.setDefault(Locale.forLanguageTag(it)); Lang.set(ctx, "auto"); assertEquals(it, "pt", Lang.code)
        }
        // neighbours that must NOT be taken for Spanish or Portuguese
        listOf("ca-ES", "gl-ES", "ro-RO").forEach {
            Locale.setDefault(Locale.forLanguageTag(it)); Lang.set(ctx, "auto"); assertEquals(it, "en", Lang.code)
        }
    }

    @Test fun `a stored choice wins over the phone language`() {
        Locale.setDefault(Locale.GERMANY); Lang.set(ctx, "es"); assertEquals("es", Lang.code)
        Locale.setDefault(Locale.forLanguageTag("es-ES")); Lang.set(ctx, "pt"); assertEquals("pt", Lang.code)
    }

    @Test fun `amounts group thousands with a dot and never lose or add digits`() {
        listOf("es", "pt").forEach {
            Lang.set(ctx, it)
            assertEquals(it, "1.234.567 sat", formatSat(1_234_567))
            assertEquals(it, "1.234 sat", formatSat(1_234))
            assertEquals(it, "0 sat", formatSat(0))
            assertEquals(it, "2.100.000.000.000.000 sat", formatSat(2_100_000_000_000_000))
        }
    }

    @Test fun `the same amount has the same digits in every language`() {
        val v = 2_797_009L
        all.forEach { Lang.set(ctx, it); assertEquals(it, "2797009", formatSat(v).filter(Char::isDigit)) }
    }

    @Test fun `dates are day first`() {
        val t = java.util.GregorianCalendar(2026, 10, 23, 14, 5).timeInMillis
        listOf("es", "pt").forEach { Lang.set(ctx, it); assertEquals(it, "23/11/2026 14:05", fmtDate(t, time = true)) }
        Lang.set(ctx, "cs"); assertEquals("23. 11. 2026 14:05", fmtDate(t, time = true))
        Lang.set(ctx, "de"); assertEquals("23. 11. 2026 14:05", fmtDate(t, time = true))
        Lang.set(ctx, "en"); assertEquals("Nov 23, 2026", fmtDate(t))
    }

    @Test fun `coin tag, fee and cost labels are translated`() {
        Lang.set(ctx, "es")
        assertEquals("Sin KYC", CoinTag.NOKYC.label); assertEquals("KYC", CoinTag.KYC.label)
        assertEquals("Rápida", FeeChoice.FAST.title); assertEquals("~1 hora", FeeChoice.NORMAL.eta)
        assertEquals("No compensa", SpendCost.Level.DUST.label)
        Lang.set(ctx, "pt")
        assertEquals("Sem KYC", CoinTag.NOKYC.label); assertEquals("KYC", CoinTag.KYC.label)
        assertEquals("Barata", FeeChoice.SLOW.title); assertEquals("~1 dia", FeeChoice.SLOW.eta)
        assertEquals("Não compensa", SpendCost.Level.DUST.label)
    }

    @Test fun `the No-KYC label never reads as KYC in any language`() {
        all.forEach { lang ->
            Lang.set(ctx, lang)
            assertEquals(lang, CoinTag.NOKYC, Bip329.tagFromLabel(Bip329.tagLabel(CoinTag.NOKYC)))
            assertEquals(lang, CoinTag.KYC, Bip329.tagFromLabel(Bip329.tagLabel(CoinTag.KYC)))
            assertNotEquals(lang, CoinTag.KYC.label, CoinTag.NOKYC.label)
        }
    }

    @Test fun `a label backup written in one language restores the same tags in every other`() {
        val tx = "ab".repeat(32)
        val labels = Bip329.Labels(
            notes = mapOf(tx to "nota"),
            outputs = mapOf("$tx:0" to Bip329.Output(CoinTag.NOKYC, false), "$tx:1" to Bip329.Output(CoinTag.KYC, null)),
            addresses = mapOf("bc1qexample" to CoinTag.NOKYC, "bc1qother" to CoinTag.KYC),
        )
        all.forEach { writer ->
            Lang.set(ctx, writer)
            val file = Bip329.toJsonl(labels)
            all.forEach { reader ->
                Lang.set(ctx, reader)
                val back = Bip329.parse(file)
                assertEquals("$writer→$reader", labels.outputs, back.outputs)
                assertEquals("$writer→$reader", labels.addresses, back.addresses)
                assertEquals("$writer→$reader", labels.notes, back.notes)
            }
        }
    }

    @Test fun `foreign negated labels are No-KYC, look-alikes are not`() {
        listOf("Sin KYC", "sin-kyc", "SEM KYC", "sem_kyc", "ohne KYC", "sans KYC", "senza kyc").forEach {
            assertEquals(it, CoinTag.NOKYC, Bip329.tagFromLabel(it))
        }
        // a word that merely ends in "no" / "sin" / "sem" is not a negation
        listOf("Casino KYC", "Juno KYC", "Milano-KYC", "Coinbase KYC", "Basin KYC", "Totem KYC").forEach {
            assertEquals(it, CoinTag.KYC, Bip329.tagFromLabel(it))
        }
        listOf("#nokyc", "no kyc", "Bisq (no-KYC)", "kyc-free", "KYC free", "bez_kyc", "Non-KYC").forEach {
            assertEquals(it, CoinTag.NOKYC, Bip329.tagFromLabel(it))
        }
        listOf("Bisq", "sinónimo", "semana").forEach { assertNull(it, Bip329.tagFromLabel(it)) }
    }

    @Test fun `review findings - more negations, glued labels, old versions can read the file`() {
        listOf("não KYC", "nao-kyc", "Não KYC (Bisq)", "kein KYC", "keine KYC", "without KYC", "BisqNoKYC", "p2pNoKyc", "NOKYC").forEach {
            assertEquals(it, CoinTag.NOKYC, Bip329.tagFromLabel(it))
        }
        listOf("CasinoKYC", "Juno KYC", "Nano KYC", "Keinemann KYC", "Volcano kyc").forEach {
            assertNotEquals(it, CoinTag.NOKYC, Bip329.tagFromLabel(it))
        }
        // the 1.31.2 reader: a file written in any language must be read correctly by older versions too
        fun old(label: String): CoinTag? {
            val l = label.lowercase()
            if (Regex("""(bez[\s_-]*kyc|no[nt]?[\s_-]*kyc|kyc[\s_-]*free)""").containsMatchIn(l)) return CoinTag.NOKYC
            if (Regex("""(^|[^a-z])kyc([^a-z]|$)""").containsMatchIn(l)) return CoinTag.KYC
            return null
        }
        all.forEach { lang ->
            Lang.set(ctx, lang)
            assertEquals(lang, CoinTag.NOKYC, old(Bip329.tagLabel(CoinTag.NOKYC)))
            assertEquals(lang, CoinTag.KYC, old(Bip329.tagLabel(CoinTag.KYC)))
        }
    }

    private val noPins = object : PinStore {
        override fun get(hostPort: String): String? = null
        override fun set(hostPort: String, fingerprint: String) {}
    }
    @Test fun `connection diagnostics are recognised in every language`() {
        all.forEach { lang ->
            Lang.set(ctx, lang)
            val text = diagnoseConnection("ssl://127.0.0.1:1", noPins)
            assertTrue("$lang: $text", isDiagnosticsText(text))
        }
        assertTrue(!isDiagnosticsText("Saved."))
    }

    @Test fun `time ago reads naturally`() {
        Lang.set(ctx, "es"); assertEquals("hace 4 min", NetFmt.ago(240))
        Lang.set(ctx, "pt"); assertEquals("há 4 min", NetFmt.ago(240))
        Lang.set(ctx, "en"); assertEquals("4 min ago", NetFmt.ago(240))
    }

    @Test fun `fee choices keep their time estimates`() {
        listOf("es", "pt").forEach {
            Lang.set(ctx, it)
            assertTrue(it, FeeChoice.entries.all { c -> c == FeeChoice.CUSTOM || c.eta.any(Char::isDigit) })
        }
    }
}
