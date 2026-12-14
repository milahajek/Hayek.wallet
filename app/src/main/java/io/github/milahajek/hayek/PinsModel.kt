package io.github.milahajek.hayek

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Potvrzení, odmítnutí a zapomenutí certifikátu uzlu. Část WalletViewModelu vytažená beze změny chování
 * (jen přesun): ViewModel ji drží a jeho stejnojmenné funkce a vlastnosti sem jen přeposílají.
 * Úložiště otisků (PinStore `pins`) a připojování zůstaly ve ViewModelu; co se po potvrzení
 * a odmítnutí děje se spojením, ViewModel předává jako funkce [afterAccept] a [disconnectAll].
 * Soubor „settings“ zapisuje přes Settings (klíč doslova stejný: „pin:<host:port>“).
 */
class PinsModel(
    /** Soubor „settings“ (společný pro všechny peněženky). */
    private val settings: Settings,
    /** Po potvrzení otisku: připojit a ohlásit, nebo synchronizovat (jako dřív ve ViewModelu). */
    private val afterAccept: () -> Unit,
    /** Po odmítnutí otisku: connected = false, announceConnect = false a odpojit všechna jádra (v tomto pořadí). */
    private val disconnectAll: () -> Unit,
    private val setMessage: (String) -> Unit,
) {
    /** Uživatel otisk potvrdil – uložíme ho a připojíme se. */
    fun acceptPin(hostPort: String, fingerprint: String) {
        settings.setPin(hostPort, fingerprint); pinVersion++; pinNotice = null
        afterAccept()
    }
    /** Právě nově uložený certifikát uzlu (adresa, otisk) – zobrazí se k porovnání. */
    var pinNotice by mutableStateOf<Pair<String, String>?>(null)
    fun rejectPin(hostPort: String) {
        settings.removePin(hostPort)
        pinVersion++
        pinNotice = null
        // Odmítnutý server se nesmí dál používat přes už otevřené spojení.
        disconnectAll()
        PinnedRelay.forget(hostPort)
        setMessage(
            L(
                "Nepřipojeno.\n\nZkontrolujte, že jste ve vlastní síti (ne na cizí Wi-Fi) a že adresa uzlu v Nastavení je správná. Při dalším spojení vám aplikace certifikát znovu ukáže k porovnání.",
                "Not connected.\n\nMake sure you're on your own network (not a foreign Wi-Fi) and that the node address in Settings is correct. On the next connection the app shows you the certificate again for comparison.",
                "Nicht verbunden.\n\nStelle sicher, dass du in deinem eigenen Netz bist (nicht in einem fremden WLAN) und dass die Adresse der Node in den Einstellungen stimmt. Bei der nächsten Verbindung zeigt dir die App das Zertifikat erneut zum Vergleich.",
                "No conectado.\n\nAsegúrate de estar en tu propia red (no en una Wi-Fi ajena) y de que la dirección del nodo en Ajustes es correcta. En la próxima conexión la app te mostrará de nuevo el certificado para compararlo.",
                "Não conectado.\n\nVerifique se você está na sua própria rede (não em um Wi-Fi de terceiros) e se o endereço do nó em Configurações está correto. Na próxima conexão o app mostra o certificado de novo para comparação.",
                "Non connesso.\n\nAssicurati di essere nella tua rete (non su un Wi-Fi altrui) e che l'indirizzo del nodo nelle Impostazioni sia corretto. Alla prossima connessione l'app ti mostrerà di nuovo il certificato da confrontare.",
                "Brak połączenia.\n\nUpewnij się, że jesteś we własnej sieci (nie w obcym Wi-Fi) i że adres węzła w Ustawieniach jest poprawny. Przy następnym połączeniu aplikacja znów pokaże ci certyfikat do porównania.",
                "Pas de connexion.\n\nVérifiez que vous êtes sur votre propre réseau (pas sur un Wi-Fi étranger) et que l'adresse du nœud dans les Réglages est correcte. À la prochaine connexion, l'appli vous montrera à nouveau le certificat pour comparaison."
            )
        )
    }

    /** Zapomene uložený certifikát – při příštím spojení se uloží nový. */
    fun forgetPin(url: String) {
        runCatching { ServerAddr.parse(url) }.getOrNull()?.let { settings.removePin(it.hostPort) }
        pinVersion++
    }
    var pinVersion by mutableIntStateOf(0)
}
