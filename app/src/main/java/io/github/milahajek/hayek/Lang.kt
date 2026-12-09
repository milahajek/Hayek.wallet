package io.github.milahajek.hayek

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.Locale

/** Jazyk aplikace: čeština, angličtina, nebo němčina. Výchozí podle telefonu (česky / slovensky → čeština, německy → němčina). */
object Lang {
    /** "auto", "cs", "en", "de" */
    var mode by mutableStateOf("auto")
        private set
    /** Skutečně použitý jazyk: "cs", "en", nebo "de". */
    var code by mutableStateOf("cs")
        private set
    /** Pravda pro všechno kromě češtiny (angličtina i němčina) – jen pro starší místa, která rozlišují „česky / jinak“. */
    val english: Boolean get() = code != "cs"
    val german: Boolean get() = code == "de"
    /** Formát čísel a dat podle jazyka. */
    val locale: Locale get() = when (code) { "en" -> Locale.US; "de" -> Locale.GERMANY; else -> Locale.forLanguageTag("cs") }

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
            "cs", "en", "de" -> m
            else -> when (Locale.getDefault().language) {
                "cs", "sk" -> "cs"
                "de" -> "de"
                else -> "en"
            }
        }
    }
}

/** Text v aktuálním jazyce. Kde německý text chybí, použije se anglický. */
fun L(cs: String, en: String, de: String = en): String = when (Lang.code) { "cs" -> cs; "de" -> de; else -> en }

/** Datum (a čas) podle jazyka: „23. 11. 2026 14:05“ / „Nov 23, 2026 2:05 PM“. */
fun fmtDate(millis: Long, time: Boolean = false): String =
    if (Lang.german) java.text.SimpleDateFormat(if (time) "d. M. yyyy HH:mm" else "d. M. yyyy", Locale.GERMANY)
        .format(java.util.Date(millis))
    else if (Lang.english) java.text.SimpleDateFormat(if (time) "MMM d, yyyy h:mm a" else "MMM d, yyyy", Locale.US)
        .format(java.util.Date(millis))
    else java.text.SimpleDateFormat(if (time) "d. M. yyyy HH:mm" else "d. M. yyyy", Locale.forLanguageTag("cs"))
        .format(java.util.Date(millis))
