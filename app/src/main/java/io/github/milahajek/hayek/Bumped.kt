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
    fun reload() { unseen = emptySet(); ids = load() }

    /**
     * Právě urychlené, které seznam ještě neukázal. Sync hned po urychlení může od serveru dostat ještě původní
     * transakci a novou ne – takovou značku [prune] nesmaže. Jen v paměti: po restartu aplikace platí běžné pravidlo.
     */
    private var unseen: Set<String> = emptySet()

    fun mark(txid: String) { unseen = unseen + txid; save(ids + txid) }

    fun isBumped(txid: String): Boolean = txid in ids

    /**
     * Ponechá jen txid, které jsou v [txs] jako nepotvrzené, a čerstvě urychlené, které seznam ještě neukázal.
     * Zapisuje jen při změně.
     */
    fun prune(txs: List<TxItem>) {
        val pending = txs.filter { !it.confirmed }.map { it.txid }.toSet()
        unseen = unseen - txs.map { it.txid }.toSet()
        val kept = ids.filter { it in pending || it in unseen }.toSet()
        if (kept != ids) save(kept)
    }
}

/** Text za „Čeká na potvrzení“ v seznamu transakcí. Urychlená má přednost před „lze urychlit“. */
fun pendingSuffix(canBump: Boolean, bumped: Boolean): String = when {
    bumped -> L(" · urychleno", " · sped up", " · beschleunigt", " · acelerada", " · acelerada", " · accelerata", " · przyspieszona", " · accélérée")
    canBump -> L(" · lze urychlit", " · can be sped up", " · kann beschleunigt werden", " · se puede acelerar", " · pode ser acelerada", " · si può accelerare", " · można przyspieszyć", " · peut être accélérée")
    else -> ""
}

/** Poplatek nepotvrzené transakce proti doporučení sítě pro rychlé potvrzení (obojí v sat/vB). */
data class FeeAdvice(val feeRate: Long, val fastRate: Long) {
    /** Stejný nebo vyšší poplatek než doporučení stačí. */
    val enough: Boolean get() = feeRate >= fastRate

    fun recommendation(): String = L(
        "Doporučení sítě pro rychlé potvrzení: $fastRate sat/vB",
        "Network recommendation for fast confirmation: $fastRate sat/vB",
        "Empfehlung des Netzwerks für schnelle Bestätigung: $fastRate sat/vB",
        "Recomendación de la red para una confirmación rápida: $fastRate sat/vB",
        "Recomendação da rede para confirmação rápida: $fastRate sat/vB",
        "Raccomandazione della rete per una conferma rapida: $fastRate sat/vB",
        "Zalecenie sieci dla szybkiego potwierdzenia: $fastRate sat/vB",
        "Recommandation du réseau pour une confirmation rapide : $fastRate sat/vB"
    )

    fun text(): String =
        if (enough) L(
            "Poplatek stačí na rychlé potvrzení, urychlovat není potřeba.",
            "The fee is enough for fast confirmation, no need to speed it up.",
            "Die Gebühr reicht für eine schnelle Bestätigung, Beschleunigen ist nicht nötig.",
            "La comisión basta para una confirmación rápida, no hace falta acelerarla.",
            "A taxa é suficiente para uma confirmação rápida, não é preciso acelerar.",
            "La commissione basta per una conferma rapida, non serve accelerare.",
            "Opłata wystarcza do szybkiego potwierdzenia, nie trzeba przyspieszać.",
            "Les frais suffisent pour une confirmation rapide, inutile d'accélérer."
        )
        else L(
            "Poplatek je nižší než aktuální doporučení ($fastRate sat/vB), urychlení může pomoct.",
            "The fee is lower than the current recommendation ($fastRate sat/vB), speeding up may help.",
            "Die Gebühr liegt unter der aktuellen Empfehlung ($fastRate sat/vB), Beschleunigen kann helfen.",
            "La comisión es inferior a la recomendación actual ($fastRate sat/vB); acelerarla puede ayudar.",
            "A taxa está abaixo da recomendação atual ($fastRate sat/vB); acelerar pode ajudar.",
            "La commissione è più bassa della raccomandazione attuale ($fastRate sat/vB), accelerare può aiutare.",
            "Opłata jest niższa niż obecne zalecenie ($fastRate sat/vB), przyspieszenie może pomóc.",
            "Les frais sont inférieurs à la recommandation actuelle ($fastRate sat/vB), accélérer peut aider."
        )
}

/**
 * null, když chybí sazba transakce nebo odhad sítě – pak se ukáže jen poplatek.
 *
 * Odhad 1/1/1 se bere jako chybějící: [WalletCore.feeEstimates] ho dosadí, když server odhad nemá (vrátí -1,
 * např. čerstvě spuštěný uzel). Rada „stačí“ by pak neplatila. Při opravdu prázdném mempoolu se tak rada
 * neukáže, což je bezpečná strana.
 */
fun feeAdvice(feeRate: Long?, estimates: FeeEstimates?): FeeAdvice? = when {
    feeRate == null || estimates == null -> null
    estimates.fast <= 1 && estimates.normal <= 1 && estimates.slow <= 1 -> null
    else -> FeeAdvice(feeRate, estimates.fast)
}

/**
 * Rada pro detail transakce: jen u nepotvrzené odchozí platby, na kterou nenavazuje další (CPFP) –
 * u té by sazba samotné platby nebyla sazba celku.
 */
fun txFeeAdvice(tx: TxItem, estimates: FeeEstimates?): FeeAdvice? =
    if (tx.confirmed || tx.deltaSat >= 0 || tx.hasChild) null else feeAdvice(tx.feeRate, estimates)
