package io.github.milahajek.hayek

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Nastavení vzhledu: skrytí zůstatku, motiv, vlastní prohlížeč bloků (Mempool) a povolení snímků obrazovky.
 * Část WalletViewModelu vytažená beze změny chování: ViewModel ji drží a jeho stejnojmenné funkce
 * a vlastnosti sem jen přeposílají. Soubor „settings“ čte a zapisuje přes Settings (klíče doslova stejné:
 * „hide_balance“, „theme“, „explorer“, „allow_screenshots“).
 */
class Appearance(
    /** Soubor „settings“ (společný pro všechny peněženky). */
    private val settings: Settings,
) {
    // ---------- Skrytí zůstatku ----------
    var hideBalance by mutableStateOf(settings.hideBalance())
    fun toggleHideBalance() { hideBalance = !hideBalance; settings.setHideBalance(hideBalance) }
    /** Částka, nebo hvězdičky, pokud je zůstatek skrytý. */
    fun amount(sat: Long, sign: Boolean = false): String =
        if (hideBalance) "••••• sat" else (if (sign && sat >= 0) "+" else "") + formatSat(sat)

    // ---------- Motiv ----------
    /** 0 = podle telefonu, 1 = světlý, 2 = tmavý, 3 = černý (čistá černá pro AMOLED displeje) */
    var theme by mutableIntStateOf(settings.theme())
    fun setThemeMode(t: Int) { theme = t; settings.setTheme(t) }

    // ---------- Prohlížeč bloků ----------
    var explorerUrl by mutableStateOf(settings.explorer() ?: DEFAULT_EXPLORER)
    fun setExplorer(url: String) {
        explorerUrl = url.trim().trimEnd('/')
        settings.setExplorer(explorerUrl)
    }
    /** Adresa transakce ve vlastním Mempoolu, nebo null, když není nastaven. */
    fun txLink(txid: String, vout: Int? = null): String? =
        explorerUrl.takeIf { it.isNotBlank() }?.let { "$it/tx/$txid" + (vout?.let { v -> "#vout=$v" } ?: "") }

    // ---------- Snímky obrazovky ----------
    /** Uživatel povolil snímky obrazovky (mimo obrazovky se slovy a klíči – tam jsou zakázané vždy). */
    var allowScreenshots by mutableStateOf(settings.allowScreenshots())
    fun setScreenshots(on: Boolean) { allowScreenshots = on; settings.setAllowScreenshots(on) }

    // ---------- Schránka ----------
    /** Při zamčení smazat schránku, pokud v ní zůstalo něco zkopírovaného z aplikace. */
    var clearClipboard by mutableStateOf(settings.clearClipboard())
    fun changeClearClipboard(on: Boolean) { clearClipboard = on; settings.setClearClipboard(on) }

    // ---------- Ruční výběr mincí ----------
    /** Platba odejde jen z mincí, které uživatel vybral sám (Mince › výběr). */
    var requireCoinControl by mutableStateOf(settings.requireCoinControl())
    fun changeRequireCoinControl(on: Boolean) { requireCoinControl = on; settings.setRequireCoinControl(on) }
}
