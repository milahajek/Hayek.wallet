package io.github.milahajek.hayek

import org.junit.Assert.*
import org.junit.Test

/** Opravy z nezávislé bezpečnostní analýzy (verze 1.21.0). */
class HardeningTest {
    @Test fun tcpOnlyOnHomeNetwork() {
        // S5: nešifrované spojení jen v domácí síti / v telefonu / přes Tor
        listOf("tcp://192.168.1.10:50001", "tcp://10.0.0.5:50001", "tcp://172.20.1.1:50001", "tcp://127.0.0.1:50001",
            "tcp://raspiblitz.local:50001", "tcp://abcdefghijklmnop.onion:50001", "tcp://100.64.1.2:50001")
            .forEach { assertFalse(it, ServerAddr.parse(it).ssl) }
        listOf("tcp://electrum.example.com:50001", "tcp://8.8.8.8:50001", "tcp://172.32.0.1:50001", "tcp://192.169.1.1:50001",
            "tcp://010.0.0.1:50001", "tcp://0127.0.0.1:50001", "tcp://192.168.01.1:50001")
            .forEach { u -> assertThrows(u, IllegalArgumentException::class.java) { ServerAddr.parse(u) } }
        assertTrue(ServerAddr.parse("ssl://electrum.example.com:50002").ssl)
    }

    @Test fun backgroundOnlyOverSsl() {
        assertTrue(backgroundAllowed("ssl://192.168.1.10:50002"))
        assertFalse(backgroundAllowed("tcp://192.168.1.10:50001"))
        assertFalse(backgroundAllowed("tcp://example.com:50001"))
        assertFalse(backgroundAllowed(""))
    }

    @Test fun newCertIsFoundInCauseChain() {
        val e = RuntimeException("wrapped", IllegalStateException("x", NewCertException("h:1", "AA")))
        assertEquals("h:1", isNewCert(e)?.hostPort)
        assertNull(isNewCert(RuntimeException("plain")))
    }

    @Test fun contactNamesCantBeDuplicated() {
        // S4: druhá „Brácha“ s jinou adresou by šla v adresáři zaměnit
        val a = "bc1qar0srrr7xfkvy5l643lydnw9re59gtzzwf5mdq"
        val b = "bc1qw508d6qejxtdg4y5r3zarvary0c5xw7kv8f3t4"
        val list = listOf(Contact("Brácha", a))
        assertTrue(Contacts.nameTaken(list, " brácha ", b))
        assertFalse(Contacts.nameTaken(list, "Brácha", a))   // přejmenování téhož kontaktu je v pořádku
        assertFalse(Contacts.nameTaken(list, "Máma", b))
    }

    @Test fun newContactIsFlaggedAndSurvivesJson() {
        val now = 1_800_000_000_000L
        val fresh = Contact("Nový", "bc1qar0srrr7xfkvy5l643lydnw9re59gtzzwf5mdq", now - 3600_000L)
        val old = Contact("Starý", "bc1qw508d6qejxtdg4y5r3zarvary0c5xw7kv8f3t4", now - 30L * 24 * 3600_000L)
        assertTrue(fresh.isNew(now)); assertFalse(old.isNew(now))
        assertFalse(Contact("Bez data", old.address).isNew(now))   // kontakty ze starších verzí
        val back = Contacts.fromJson(Contacts.toJson(listOf(fresh, old)))
        assertEquals(setOf(fresh, old), back.toSet())
    }

    @Test fun sealBoxRoundTripAndBinding() {
        val k = SealBox.newKey(); val seed = "few educate sugar bless\nheslo ž"
        val rec = SealBox.encrypt(k, "seed", seed)
        assertEquals(seed, SealBox.decrypt(k, "seed", rec))
        assertFalse(String(rec, Charsets.ISO_8859_1).contains("educate"))
        // pokaždé jiný záznam (náhodný IV)
        assertFalse(rec.contentEquals(SealBox.encrypt(k, "seed", seed)))
        // záznam nejde přenést do jiného slotu, otevřít jiným klíčem ani pozměnit
        assertThrows(Exception::class.java) { SealBox.decrypt(k, "wallet_w2", rec) }
        assertThrows(Exception::class.java) { SealBox.decrypt(SealBox.newKey(), "seed", rec) }
        val bad = rec.clone().also { it[it.size - 1] = (it[it.size - 1] + 1).toByte() }
        assertThrows(Exception::class.java) { SealBox.decrypt(k, "seed", bad) }
    }

    @Test fun secretScreensAlwaysBlockScreenshots() {
        val w = "abandon ".repeat(23) + "art"
        listOf(Screen.Dice, Screen.Restore, Screen.ShowSeed(w), Screen.Verify(w), Screen.Seed, Screen.LnSetup).forEach { assertTrue(it.toString(), isSecretScreen(it)) }
        listOf(Screen.Home, Screen.Receive, Screen.Send, Screen.Settings, Screen.Coins, Screen.Network, Screen.History(), Screen.Lightning, Screen.Locked, Screen.Welcome)
            .forEach { assertFalse(it.toString(), isSecretScreen(it)) }
    }

    @Test fun sealBoxRecordLayoutAndKdfStrength() {
        // Záznam = 12 B IV + text + 16 B ověřovací značka (128 bitů). Kratší značka by se zpětným čtením nepoznala.
        val key = SealBox.newKey()
        assertEquals(12 + 5 + 16, SealBox.encrypt(key, "s", "ahoj!").size)
        assertThrows(IllegalArgumentException::class.java) { SealBox.encrypt(ByteArray(16), "s", "x") }
        // Heslo k záloze štítků: počet kol odvození klíče nesmí potichu klesnout.
        assertTrue(Bip329.ITER >= 310_000)
    }

    @Test fun incognitoKeyboardFlags() {
        val info = android.view.inputmethod.EditorInfo()
        applyIncognito(info)
        assertTrue(info.imeOptions and android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING != 0)
        assertTrue(info.inputType and android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS != 0)
        assertEquals(android.text.InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD, info.inputType and android.text.InputType.TYPE_MASK_VARIATION)
    }
}
