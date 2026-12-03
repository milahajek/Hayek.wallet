package io.github.milahajek.hayek

import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Nastavení vzhledu: skrytí zůstatku, motiv, vlastní prohlížeč bloků (Mempool) a povolení snímků obrazovky.
 * Část WalletViewModelu vytažená beze změny chování: ViewModel ji drží a jeho stejnojmenné funkce
 * a vlastnosti sem jen přeposílají. Klíče v souboru „settings“ zůstávají doslova stejné:
 * „hide_balance“, „theme“, „explorer“, „allow_screenshots“.
 */
class Appearance(
    /** Soubor „settings“ (společný pro všechny peněženky). */
    private val prefs: SharedPreferences,
) {
    // ---------- Skrytí zůstatku ----------
    var hideBalance by mutableStateOf(prefs.getBoolean("hide_balance", false))
    fun toggleHideBalance() { hideBalance = !hideBalance; prefs.edit().putBoolean("hide_balance", hideBalance).apply() }
    /** Částka, nebo hvězdičky, pokud je zůstatek skrytý. */
    fun amount(sat: Long, sign: Boolean = false): String =
        if (hideBalance) "••••• sat" else (if (sign && sat >= 0) "+" else "") + formatSat(sat)

    // ---------- Motiv ----------
    /** 0 = podle telefonu, 1 = světlý, 2 = tmavý */
    var theme by mutableIntStateOf(prefs.getInt("theme", 0))
    fun setThemeMode(t: Int) { theme = t; prefs.edit().putInt("theme", t).apply() }

    // ---------- Prohlížeč bloků ----------
    var explorerUrl by mutableStateOf(prefs.getString("explorer", DEFAULT_EXPLORER) ?: DEFAULT_EXPLORER)
    fun setExplorer(url: String) {
        explorerUrl = url.trim().trimEnd('/')
        prefs.edit().putString("explorer", explorerUrl).apply()
    }
    /** Adresa transakce ve vlastním Mempoolu, nebo null, když není nastaven. */
    fun txLink(txid: String, vout: Int? = null): String? =
        explorerUrl.takeIf { it.isNotBlank() }?.let { "$it/tx/$txid" + (vout?.let { v -> "#vout=$v" } ?: "") }

    // ---------- Snímky obrazovky ----------
    /** Uživatel povolil snímky obrazovky (mimo obrazovky se slovy a klíči – tam jsou zakázané vždy). */
    var allowScreenshots by mutableStateOf(prefs.getBoolean("allow_screenshots", false))
    fun setScreenshots(on: Boolean) { allowScreenshots = on; prefs.edit().putBoolean("allow_screenshots", on).apply() }
}
