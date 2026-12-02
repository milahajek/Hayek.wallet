package io.github.milahajek.hayek

import org.junit.Assert.*
import org.junit.Test

// ===========================================================================================
// Návrh testu (audit, část 2) – K8: Electrum server pojmenovaný „ln“ nesmí přeskočit potvrzení
// certifikátu. PinStore ve WalletViewModel ukládá bez potvrzení jen klíče „ln:host:port“
// (WalletViewModel.kt:613: prefix „ln:“ a aspoň dvě dvojtečky).
//
// Co má dokázat: žádná Electrum adresa nevytvoří hostPort, který by tu podmínku splnil.
// Před 1.26.1 (podmínka jen startsWith("ln:")): "ln:50002" by se uložil bez potvrzení – první
// test s původní podmínkou SELŽE. Po 1.26.1: projde.
// ===========================================================================================
class PinKeyTest {
    /** Stejná podmínka jako WalletViewModel.kt:613 (při změně tam upravit i zde). */
    private fun skipsConfirmation(hostPort: String) = hostPort.startsWith("ln:") && hostPort.count { it == ':' } >= 2

    @Test fun electrumHostPortNeverLooksLikeLightningKey() {
        listOf("ssl://ln:50002", "ssl://LN:50002", "ssl://ln.:50002", "ssl://ln​:50002", "ssl://ln：50002")
            .mapNotNull { runCatching { ServerAddr.parse(it).hostPort }.getOrNull() }
            .forEach { assertFalse(it, skipsConfirmation(it)) }
        listOf("ssl://ln:1:50002", "ssl://[ln::1]:50002", "ssl://ln::50002")
            .forEach { u -> assertThrows(u, IllegalArgumentException::class.java) { ServerAddr.parse(u) } }
    }

    @Test fun lightningKeyStillSkips() {
        assertTrue(skipsConfirmation("ln:192.168.1.5:8080"))
    }
    // Robolectric varianta (přesnější): vm.pins.set("ln:50002", "AA") musí vyhodit NewCertException a nastavit pinNotice.
}
