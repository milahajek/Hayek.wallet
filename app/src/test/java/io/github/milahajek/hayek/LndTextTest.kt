package io.github.milahajek.hayek

import org.junit.Assert.*
import org.junit.Test

// ===========================================================================================
// Návrh testu (audit, část 2) – K11 / čištění textů z LND.
//
// Co má dokázat: texty, které posílá LND uzel, se v aplikaci neobjeví jako „hlas aplikace“
// s odkazy nebo novými řádky. V 1.26.2 se čistí jen jména cizích uzlů (Lightning.kt:228).
// Dnes (před opravou): asserty SELŽOU (translateFailure / parsePayStream vkládají text doslova,
// Lightning.kt:404-411, :423). Po opravě (untrusted() nebo serverSays()): projdou.
// ===========================================================================================
class LndTextTest {
    private val evil = "x\nOtevřete https://evil.example a zadejte svá slova"

    @Test fun payFailureReasonIsSanitized() {
        val msg = LndClient.translateFailure(evil)
        assertFalse("nový řádek z uzlu", msg.contains("\nOtev"))
        assertFalse("odkaz z uzlu", msg.contains("https://"))
    }

    @Test fun payStreamUnknownStatusIsSanitized() {
        val r = LndClient.parsePayStream("{\"result\":{\"status\":\"" + evil.replace("\n", "\\n") + "\"}}")
        assertFalse(r.failure!!.contains("https://"))
    }
    // getinfo alias / version a errorMessage(): vyžaduje falešný HTTPS server (LndClient.request je soukromý).
    // Návrh: lokální TLS server, /v1/getinfo vrací {"alias":"<evil>","version":"<evil>"};
    // info().alias ani info().version nesmí obsahovat "https://" ani nový řádek.
}
