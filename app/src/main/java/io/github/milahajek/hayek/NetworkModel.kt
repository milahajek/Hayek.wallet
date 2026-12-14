package io.github.milahajek.hayek

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Stav sítě (veřejné statistiky z uzlu). Část WalletViewModelu vytažená beze změny chování:
 * ViewModel ji drží a jeho stejnojmenné vlastnosti a funkce sem jen přeposílají.
 * Vše, co se mění (zobrazená peněženka, adresa serveru), se čte přes funkce až při použití.
 */
class NetworkModel(
    private val app: Application,
    private val scope: () -> CoroutineScope,
    /** Zámek spojení s uzlem sdílený s ViewModelem. */
    private val lock: Mutex,
    private val core: () -> WalletCore?,
    private val serverUrl: () -> String,
    private val refreshMiners: () -> Unit,
    private val friendly: (Exception) -> String,
) {
    var netStats by mutableStateOf<NetworkStats?>(NetworkCache.load(app))
    var netLoading by mutableStateOf(false)
    var netError by mutableStateOf<String?>(null)

    /** Načte statistiky ze serveru. Neblokuje ostatní práci (nenastavuje busy), jen sdílí zámek spojení. */
    fun refreshNetwork() {
        refreshMiners()
        val c = core() ?: return
        if (netLoading) return
        netLoading = true
        scope().launch {
            try {
                val s = lock.withLock { withContext(Dispatchers.IO) { c.networkStats() } }
                netStats = s; netError = null
                withContext(Dispatchers.IO) {
                    NetworkCache.save(app, s, isPublicServer(serverUrl()))
                    HayekWidget.updateAll(app)
                }
            } catch (e: Exception) {
                netError = if (isNewCert(e) != null) L(
                    "Nejdřív potvrďte certifikát uzlu.", "First confirm the node certificate.",
                    "Bestätige zuerst das Zertifikat der Node.",
                    "Primero confirma el certificado del nodo.",
                    "Primeiro confirme o certificado do nó.",
                    "Conferma prima il certificato del nodo.",
                    "Najpierw potwierdź certyfikat węzła.",
                    "Confirmez d'abord le certificat du nœud."
                )
                else friendly(e)
            } finally { netLoading = false }
        }
    }
}
