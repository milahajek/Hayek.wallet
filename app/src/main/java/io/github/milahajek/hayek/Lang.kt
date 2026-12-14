package io.github.milahajek.hayek

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.Locale

/**
 * Jazyk aplikace: čeština, angličtina, němčina, španělština, portugalština, italština, polština nebo francouzština.
 * Výchozí podle telefonu (česky / slovensky → čeština, jinak jazyk telefonu, pokud ho aplikace umí, jinak angličtina).
 */
object Lang {
    /** "auto", "cs", "en", "de", "es", "pt", "it", "pl", "fr" */
    var mode by mutableStateOf("auto")
        private set
    /** Skutečně použitý jazyk: "cs", "en", "de", "es", "pt", "it", "pl" nebo "fr". */
    var code by mutableStateOf("cs")
        private set
    /** Pravda pro všechno kromě češtiny – jen pro starší místa, která rozlišují „česky / jinak“. */
    val english: Boolean get() = code != "cs"
    val german: Boolean get() = code == "de"
    /** Formát čísel a dat podle jazyka. */
    val locale: Locale get() = when (code) {
        "en" -> Locale.US
        "de" -> Locale.GERMANY
        "es" -> Locale.forLanguageTag("es-ES")
        "pt" -> Locale.forLanguageTag("pt-BR")
        "it" -> Locale.ITALY
        "pl" -> Locale.forLanguageTag("pl-PL")
        "fr" -> Locale.FRANCE
        else -> Locale.forLanguageTag("cs")
    }

    fun init(ctx: Context) {
        val m = ctx.getSharedPreferences("settings", Context.MODE_PRIVATE).getString("lang", "auto") ?: "auto"
        apply(m)
    }

    fun set(ctx: Context, m: String) {
        ctx.getSharedPreferences("settings", Context.MODE_PRIVATE).edit().putString("lang", m).apply()
        apply(m)
    }

    private fun apply(m: String) {
        mode = m
        code = when (m) {
            "cs", "en", "de", "es", "pt", "it", "pl", "fr" -> m
            else -> when (Locale.getDefault().language) {
                "cs", "sk" -> "cs"
                "de" -> "de"
                "es" -> "es"
                "pt" -> "pt"
                "it" -> "it"
                "pl" -> "pl"
                "fr" -> "fr"
                else -> "en"
            }
        }
    }
}

/**
 * Text v aktuálním jazyce. Všech osm jazyků je povinných, takže chybějící překlad neprojde překladačem
 * (žádný tichý návrat k angličtině u varování).
 */
fun L(cs: String, en: String, de: String, es: String, pt: String, it: String, pl: String, fr: String): String =
    when (Lang.code) {
        "cs" -> cs
        "de" -> de
        "es" -> es
        "pt" -> pt
        "it" -> it
        "pl" -> pl
        "fr" -> fr
        else -> en
    }

/** Datum (a čas) podle jazyka: „23. 11. 2026 14:05“ / „Nov 23, 2026 2:05 PM“ / „23/11/2026 14:05“. */
fun fmtDate(millis: Long, time: Boolean = false): String {
    val pattern = when (Lang.code) {
        "en" -> if (time) "MMM d, yyyy h:mm a" else "MMM d, yyyy"
        "es", "pt", "it", "fr" -> if (time) "d/M/yyyy HH:mm" else "d/M/yyyy"
        "pl" -> if (time) "d.MM.yyyy HH:mm" else "d.MM.yyyy"
        else -> if (time) "d. M. yyyy HH:mm" else "d. M. yyyy"
    }
    return java.text.SimpleDateFormat(pattern, Lang.locale).format(java.util.Date(millis))
}
