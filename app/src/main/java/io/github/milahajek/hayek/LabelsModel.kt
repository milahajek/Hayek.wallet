package io.github.milahajek.hayek

import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue

/**
 * Poznámky k transakcím a značky mincí KYC / bez KYC (jen v telefonu). Část WalletViewModelu vytažená
 * beze změny chování: ViewModel ji drží a jeho stejnojmenné funkce a vlastnosti sem jen přeposílají.
 *
 * Soubory poznámek a značek patří vždy ZOBRAZENÉ peněžence a ViewModel je při přepnutí mění,
 * proto se sem předávají jako funkce ([notesPrefs], [tagPrefs]) a čtou se až při použití.
 * Klíče zůstávají doslova stejné: txid (poznámky), „c:<txid:vout>“, „a:<adresa>“, „t:<txid>“ (značky).
 */
class LabelsModel(
    private val notesPrefs: () -> SharedPreferences,
    private val tagPrefs: () -> SharedPreferences,
    private val state: () -> WalletState?,
    /** Po změně značky mincí se zahodí připravená platba (jako dřív `prepared = null`). */
    private val clearPrepared: () -> Unit,
    private val labelChanged: () -> Unit,
) {
    // ---------- Poznámky k transakcím (jen v telefonu) ----------
    var notesVersion by mutableIntStateOf(0)
    fun note(txid: String): String = notesPrefs().getString(txid, "").orEmpty()
    fun setNote(txid: String, text: String) {
        if (note(txid) == text.trim().take(200)) return
        notesPrefs().edit().apply { if (text.isBlank()) remove(txid) else putString(txid, text.trim().take(200)) }.apply()
        notesVersion++; labelChanged()
    }

    // ---------- Značky mincí KYC / bez KYC (jen v telefonu) ----------
    var tagsVersion by mutableIntStateOf(0)
    fun tagRaw(k: String): String? = tagPrefs().getString(k, null)
    fun coinTag(c: CoinItem): CoinTag? { tagsVersion; return resolveTag(c, ::tagRaw) }
    fun coinTagKey(c: CoinItem): String = CoinTag.keyOf(coinTag(c))
    fun addressTag(address: String): CoinTag? { tagsVersion; return CoinTag.of(tagRaw("a:$address")) }
    fun setCoinTag(ids: Collection<String>, tag: CoinTag?) {
        tagPrefs().edit().apply { ids.forEach { putString("c:$it", CoinTag.keyOf(tag)) } }.apply()
        tagsVersion++; clearPrepared(); labelChanged()
    }
    fun setAddressTag(address: String, tag: CoinTag?) {
        if (addressTag(address) == tag) return
        tagPrefs().edit().apply { if (tag == null) remove("a:$address") else putString("a:$address", tag.key) }.apply()
        tagsVersion++; labelChanged()
    }
    /**
     * Do které skupiny transakce patří: klíč CoinTag, [CoinTag.NONE], nebo [TX_MIXED].
     * Odeslaná platba podle utracených mincí (nebo uložené značky „t:“), přijatá podle vlastních výstupů.
     * Funguje i u mincí, které už jsou utracené (značky zůstávají uložené u txid:vout a adres).
     */
    fun txGroup(tx: TxItem): String {
        tagsVersion
        tagRaw("t:${tx.txid}")?.let { return it }
        val index = ownOutIndex()
        val src = if (tx.deltaSat < 0 && tx.ins.isNotEmpty()) tx.ins.mapNotNull { index[it] } else tx.outs
        val tags = src.map { CoinTag.keyOf(resolveTag(it.asCoin(), ::tagRaw)) }.distinct().filter { it != CoinTag.NONE }
        return when (tags.size) { 0 -> CoinTag.NONE; 1 -> tags[0]; else -> TX_MIXED }
    }
    /** Patří transakce do filtru (null = všechny)? Smíšená transakce patří do obou značek. */
    fun txMatches(tx: TxItem, filter: String?): Boolean =
        filter == null || txGroup(tx).let { it == filter || (it == TX_MIXED && filter != CoinTag.NONE) }
    private var outIndexState: WalletState? = null
    private var outIndex: Map<String, OwnOut> = emptyMap()
    private fun ownOutIndex(): Map<String, OwnOut> {
        val st = state()
        if (st !== outIndexState) {
            outIndex = st?.txs.orEmpty().flatMap { it.outs }.associateBy { it.id }
            outIndexState = st
        }
        return outIndex
    }
}
