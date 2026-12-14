package io.github.milahajek.hayek

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Upozornění na příchozí platby (na pozadí). Část WalletViewModelu vytažená beze změny chování:
 * ViewModel ji drží a jeho stejnojmenné funkce a vlastnosti sem jen přeposílají.
 * Zapnutí/vypnutí dál běží ve ViewModelu přes run { } (příznak busy a hlášení chyb), sem se
 * přesunulo jen jeho tělo [setNotify]. Seznam peněženek a jejich jader se čte přes funkce až při použití.
 */
class NotifyModel(
    private val app: Application,
    private val scope: () -> CoroutineScope,
    private val wallets: () -> List<WalletInfo>,
    private val cores: () -> Map<String, WalletCore>,
    private val walletName: (WalletInfo) -> String,
    private val setMessage: (String) -> Unit,
) {
    var notifyEnabled by mutableStateOf(IncomingNotifier.enabled(app))

    /** Tělo ViewModelového setNotify (to ho spouští přes run { }). */
    suspend fun setNotify(on: Boolean) {
        val ctx = app
        if (on) {
            if (cores().isEmpty()) return
            withContext(Dispatchers.IO) { IncomingNotifier.enable(ctx, notifyEntries(), reset = true) }
            notifyEnabled = true
            setMessage(
                L(
                    "Upozornění zapnuta ✔\nTelefon se zhruba každých 15 minut podívá na váš uzel. ",
                    "Alerts on ✔\nAbout every 15 minutes the phone will check your node. ",
                    "Benachrichtigungen an ✔\nEtwa alle 15 Minuten fragt das Telefon deine Node ab. ",
                    "Avisos activados ✔\nAproximadamente cada 15 minutos el teléfono consultará tu nodo. ",
                    "Alertas ativados ✔\nA cada 15 minutos, aproximadamente, o telefone vai consultar o seu nó. ",
                    "Avvisi attivi ✔\nCirca ogni 15 minuti il telefono interrogherà il tuo nodo. ",
                    "Powiadomienia włączone ✔\nMniej więcej co 15 minut telefon zapyta twój węzeł. ",
                    "Alertes activées ✔\nEnviron toutes les 15 minutes, le téléphone interrogera votre nœud. "
                ) +
                    L(
                        "Mimo domácí síť to funguje jen se zapnutou VPN (Teleport).",
                        "Away from your home network it only works with VPN (Teleport) on.",
                        "Außerhalb deines Heimnetzes funktioniert das nur mit eingeschaltetem VPN (Teleport).",
                        "Fuera de tu red doméstica solo funciona con la VPN (Teleport) activada.",
                        "Fora da sua rede doméstica só funciona com a VPN (Teleport) ligada.",
                        "Fuori dalla rete di casa funziona solo con la VPN (Teleport) attiva.",
                        "Poza siecią domową działa to tylko z włączonym VPN (Teleport).",
                        "Hors de votre réseau domestique, cela ne fonctionne qu'avec le VPN (Teleport) activé."
                    )
            )
        } else {
            withContext(Dispatchers.IO) { IncomingNotifier.disable(ctx) }
            notifyEnabled = false
        }
    }

    private fun notifyEntries(): List<IncomingNotifier.Entry> =
        wallets().mapNotNull { w ->
            cores()[w.id]?.let { IncomingNotifier.Entry(w.id, walletName(w), it.publicDescriptor()) }
        }

    /** Po přidání / smazání / přejmenování peněženky aktualizuje hlídání na pozadí (bez ztráty už viděných plateb). */
    fun refreshNotifyList() {
        if (!notifyEnabled || cores().isEmpty()) return
        val ctx = app
        val list = notifyEntries()
        scope().launch(Dispatchers.IO) { runCatching { IncomingNotifier.enable(ctx, list, reset = false) } }
    }
}
