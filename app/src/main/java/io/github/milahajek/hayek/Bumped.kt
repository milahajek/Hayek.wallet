package io.github.milahajek.hayek

import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Urychlené transakce (verze 1.29.0): aby lidé neurychlovali tutéž platbu zbytečně znovu.
 *
 * Po úspěšném urychlení (RBF) se txid nové transakce uloží do nastavení dané peněženky (klíč „bumped_txids“).
 * Jakmile transakce přestane být nepotvrzená (potvrdí se, nebo ze seznamu zmizí), záznam se smaže.
 * Je jen v telefonu: po obnově ze slov se ztratí (stejně jako záznam, co tento telefon odeslal).
 */
class BumpedTxs(private val wPrefs: () -> SharedPreferences) {
    /** Compose stav: změna překreslí seznam transakcí. */
    var ids by mutableStateOf(load())
        private set

    private fun load(): Set<String> = wPrefs().getStringSet(Settings.BUMPED_TXIDS, emptySet())!!.toSet()

    private fun save(new: Set<String>) {
        ids = new
        wPrefs().edit().putStringSet(Settings.BUMPED_TXIDS, HashSet(new)).apply()
    }

    /** Po přepnutí peněženky nebo smazání se načte záznam aktuální peněženky. */
    fun reload() { ids = load() }

    fun mark(txid: String) { save(ids + txid) }

    fun isBumped(txid: String): Boolean = txid in ids

    /** Ponechá jen txid, které jsou v [txs] jako nepotvrzené. Zapisuje jen při změně. */
    fun prune(txs: List<TxItem>) {
        val pending = txs.filter { !it.confirmed }.map { it.txid }.toSet()
        val kept = ids.filter { it in pending }.toSet()
        if (kept != ids) save(kept)
    }
}
