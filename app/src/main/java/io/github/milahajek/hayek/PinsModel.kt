package io.github.milahajek.hayek

import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Potvrzení, odmítnutí a zapomenutí certifikátu uzlu. Část WalletViewModelu vytažená beze změny chování
 * (jen přesun): ViewModel ji drží a jeho stejnojmenné funkce a vlastnosti sem jen přeposílají.
 * Úložiště otisků (PinStore `pins`) a připojování zůstaly ve ViewModelu; co se po potvrzení
 * a odmítnutí děje se spojením, ViewModel předává jako funkce [afterAccept] a [disconnectAll].
 * Klíč v souboru „settings“ zůstává doslova stejný: „pin:<host:port>“.
 */
class PinsModel(
    /** Soubor „settings“ (společný pro všechny peněženky). */
    private val prefs: SharedPreferences,
    /** Po potvrzení otisku: připojit a ohlásit, nebo synchronizovat (jako dřív ve ViewModelu). */
    private val afterAccept: () -> Unit,
    /** Po odmítnutí otisku: connected = false, announceConnect = false a odpojit všechna jádra (v tomto pořadí). */
    private val disconnectAll: () -> Unit,
    private val setMessage: (String) -> Unit,
) {
    /** Uživatel otisk potvrdil – uložíme ho a připojíme se. */
    fun acceptPin(hostPort: String, fingerprint: String) {
        prefs.edit().putString("pin:$hostPort", fingerprint).apply(); pinVersion++; pinNotice = null
        afterAccept()
    }
    /** Právě nově uložený certifikát uzlu (adresa, otisk) – zobrazí se k porovnání. */
    var pinNotice by mutableStateOf<Pair<String, String>?>(null)
    fun rejectPin(hostPort: String) {
        prefs.edit().remove("pin:$hostPort").apply()
        pinVersion++
        pinNotice = null
        // Odmítnutý server se nesmí dál používat přes už otevřené spojení.
        disconnectAll()
        PinnedRelay.forget(hostPort)
        setMessage(
            L(
                "Nepřipojeno.\n\nZkontrolujte, že jste ve vlastní síti (ne na cizí Wi-Fi) a že adresa uzlu v Nastavení je správná. Při dalším spojení vám aplikace certifikát znovu ukáže k porovnání.",
                "Not connected.\n\nMake sure you're on your own network (not a foreign Wi-Fi) and that the node address in Settings is correct. On the next connection the app shows you the certificate again for comparison."
            )
        )
    }

    /** Zapomene uložený certifikát – při příštím spojení se uloží nový. */
    fun forgetPin(url: String) {
        runCatching { ServerAddr.parse(url) }.getOrNull()?.let { prefs.edit().remove("pin:${it.hostPort}").apply() }
        pinVersion++
    }
    var pinVersion by mutableIntStateOf(0)
}
