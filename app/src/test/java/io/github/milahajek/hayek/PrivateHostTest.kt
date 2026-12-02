package io.github.milahajek.hayek

import org.junit.Assert.*
import org.junit.Test

// ===========================================================================================
// Návrh testu (audit, část 2) – K3: isPrivateHost / ServerAddr.parse a jiné zápisy IP adres.
//
// Co má dokázat: oprava 1.26.1 (CertPinning.kt:309) odmítá každý zápis, který by systémový
// resolver mohl přečíst jinak než aplikace (osmičkově, šestnáctkově, jedním číslem, zkráceně,
// unicode číslicemi, s tečkou na konci, IPv4 uvnitř IPv6).
// Před 1.26.1: "010.0.0.1" apod. procházely -> první test SELŽE. Po 1.26.1: projde.
// Poslední test dokumentuje KONSTRUKČNÍ zbytek K3 (jména .lan/.local, 100.64/10): projde
// před i po; změní se jen, pokud autor tcp:// pro jména a CGNAT zakáže.
// ===========================================================================================
class PrivateHostTest {
    @Test fun alternativeIpNotationsAreRejected() {
        listOf(
            "010.0.0.1", "0x0a.0.0.1", "0xa000001", "167772161", "10.1", "10.0.1",
            "+10.0.0.1", "10.0.0.-0", "١٠.٠.٠.١", "10.0.0.1.", "10.0.0.1..",
            "::ffff:10.0.0.1", "[::ffff:a00:1]", "fc", "fdexample.com", "10.0.0.256",
        ).forEach { assertFalse(it, isPrivateHost(it)) }
    }

    @Test fun parseRejectsMultipleColonsSoIpv6NeverReachesTcpCheck() {
        listOf("tcp://[::ffff:10.0.0.1]:50001", "tcp://::1:50001", "tcp://[fd00::1]:50001")
            .forEach { u -> assertThrows(u, IllegalArgumentException::class.java) { ServerAddr.parse(u) } }
    }

    @Test fun plainPrivateAddressesStillWork() {
        listOf("10.0.0.1", "192.168.1.10", "172.16.0.1", "100.64.0.1", "127.0.0.1", "SERVER.LAN", "x.home.arpa")
            .forEach { assertTrue(it, isPrivateHost(it)) }
        assertFalse("tečka na konci jména", isPrivateHost("server.lan."))
    }

    /** Zbytkové riziko K3: tato jména / rozsahy může na cizí Wi-Fi obsadit kdokoli (DHCP/DNS, mDNS, CGNAT). */
    @Test fun residual_namesAreTrustedByDesign() {
        listOf("tcp://umbrel.local:50001", "tcp://node.lan:50001", "tcp://x.home.arpa:50001", "tcp://100.100.1.1:50001")
            .forEach { assertFalse(it, ServerAddr.parse(it).ssl) }   // projde = tcp povoleno
    }
}
