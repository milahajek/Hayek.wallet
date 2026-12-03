package io.github.milahajek.hayek

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Domácí těžaři (jen čtení, jen domácí síť). Část WalletViewModelu vytažená beze změny chování:
 * ViewModel ji drží a jeho stejnojmenné funkce a vlastnosti sem jen přeposílají.
 * [scope] se čte až při použití (stejně jako dřív viewModelScope přímo ve ViewModelu).
 */
class MinersModel(private val app: Application, private val scope: () -> CoroutineScope) {
    var minerHosts by mutableStateOf(MinerStore.hosts(app))
    var miners by mutableStateOf<List<MinerStats>?>(null)
    var minersLoading by mutableStateOf(false)
    fun addMiner(input: String): Boolean {
        val h = input.trim()
        if (!MinerMath.isLanHost(h)) return false
        minerHosts = (minerHosts + h).distinct()
        MinerStore.setHosts(app, minerHosts)
        refreshMiners()
        return true
    }
    fun removeMiner(host: String) {
        minerHosts = minerHosts - host
        MinerStore.setHosts(app, minerHosts)
        miners = miners?.filter { it.host != host }
        refreshMiners()
    }
    fun refreshMiners() {
        if (minersLoading) return
        if (minerHosts.isEmpty()) {
            miners = null
            scope().launch {
                MinerStore.refresh(app)
                HayekWidget.updateAll(app)
            }
            return
        }
        minersLoading = true
        scope().launch {
            try {
                miners = MinerStore.refresh(app)
                HayekWidget.updateAll(app)
            } finally { minersLoading = false }
        }
    }
}
