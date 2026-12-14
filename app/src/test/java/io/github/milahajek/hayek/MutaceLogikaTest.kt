package io.github.milahajek.hayek

import org.junit.Assert.*
import org.junit.Test

/**
 * Testy doplněné podle mutačního testování (PIT, prosinec 2026). Nástroj schválně rozbíjí kód po malých kouscích
 * a hlásí místa, kde přesto všechny testy projdou. Tyhle testy hlídají přesné hranice, které předtím nehlídalo nic:
 * stačilo by zaměnit „<“ za „<=“ a nikdo by si nevšiml.
 */
class MutaceLogikaTest {

    // ---------- kontrola hodů kostkou ----------

    @Test fun kostka_pocitaJenCislaJednaAzSest() {
        val s = DiceCheck.stats("1a06 7-6")
        assertArrayEquals(intArrayOf(1, 0, 0, 0, 0, 2), s.counts)
    }

    @Test fun kostka_nejdelsiRadaAJejiCislo() {
        DiceCheck.stats("112221").let { assertEquals(3, it.longestRun); assertEquals(2, it.runFace) }
        // při shodě délek platí první řada
        DiceCheck.stats("1122").let { assertEquals(2, it.longestRun); assertEquals(1, it.runFace) }
        DiceCheck.stats("6").let { assertEquals(1, it.longestRun); assertEquals(6, it.runFace) }
    }

    @Test fun kostka_chiKvadratSeSpocitaSpravne() {
        // 6× jednička, 6× dvojka, očekáváno 2 od každé: 2·(4²/2) + 4·(2²/2) = 24
        assertEquals(24.0, DiceCheck.stats("111111222222").chi2, 1e-9)
        assertEquals(0.0, DiceCheck.stats("123456123456").chi2, 1e-9)
        assertEquals(0.0, DiceCheck.stats("").chi2, 0.0)
    }

    @Test fun kostka_vzorec_hraniceDelky() {
        // perioda 2 se pozná až od 14 hodů (porovnává se aspoň 12 dvojic)
        assertNull(DiceCheck.stats("1212121212123").period)
        assertEquals(2, DiceCheck.stats("12121212121212").period)
    }

    @Test fun kostka_vzorec_nejdelsiHlidanaPeriodaJeDvanact() {
        assertEquals(12, DiceCheck.stats("123456654321".repeat(4)).period)
        assertNull("perioda 13 se už nehlídá", DiceCheck.stats("1234566543212".repeat(4)).period)
    }

    @Test fun kostka_vzorec_presneSedesatProcentUzJeVzorec() {
        // 16 hodů, 15 sousedních dvojic, 9 z nich stejných = přesně 60 %
        assertEquals(1, DiceCheck.stats("1112223334445561").period)
        // o jednu shodu méně už vzorec není
        assertNull(DiceCheck.stats("1112223334454561").period)
    }

    @Test fun kostka_kratkeHodyseNeposuzuji() {
        assertNull(DiceCheck.problem("11111111111"))          // 11 hodů
        assertNotNull(DiceCheck.problem("111111111111"))      // 12 hodů
    }

    @Test fun kostka_jednaADveHodnoty_majiRuznouHlasku_triUzProjdou() {
        val one = DiceCheck.problem("111111111111")!!
        val two = DiceCheck.problem("112122211212")!!
        assertTrue(one, one.contains("jedna hodnota") || one.contains("one value"))
        assertTrue(two, two.contains("dvě různé hodnoty") || two.contains("two different values"))
        assertNull("tři různé hodnoty bez vzorce jsou v pořádku", DiceCheck.problem("121322111123"))
    }

    @Test fun kostka_radaOsmiStejnychUzVadi_sedmJeste() {
        val base = "364215326146"
        assertNull(DiceCheck.problem(base + "5".repeat(7) + "2416"))
        val msg = DiceCheck.problem(base + "5".repeat(8) + "2416")!!
        assertTrue(msg, msg.contains("5") && msg.contains("8"))
    }

    @Test fun kostka_nevyvazenostSePosuzujeAzOdPlnehoPoctuHodu() {
        val biased = "213115126151113311153161161663111512315162511661215161614532464221111625424261153121431156222646411"
        assertEquals(MIN_ROLLS, biased.length)
        assertNull("o jeden hod méně se rozložení ještě neposuzuje", DiceCheck.unevenWarning(biased.dropLast(1)))
        assertNull("nerovnoměrnost hody neodmítá, jen varuje", DiceCheck.problem(biased))
        val msg = DiceCheck.unevenWarning(biased)!!
        // hláška vypisuje, kolikrát které číslo padlo
        assertTrue(msg, msg.contains("1: 40×") && msg.contains("2: 15×") && msg.contains("6: 16×"))
    }

    // ---------- cena utracení mince ----------

    @Test fun cenaMince_hraniceStupnu() {
        // poplatek za vstup = 68 vB × sazba
        assertEquals(SpendCost.Level.CHEAP, SpendCost.level(6_801, 1))
        assertEquals("přesně 1 % už není levná", SpendCost.Level.FAIR, SpendCost.level(6_800, 1))
        assertEquals(SpendCost.Level.FAIR, SpendCost.level(681, 1))
        assertEquals("přesně 10 % už je drahá", SpendCost.Level.COSTLY, SpendCost.level(680, 1))
        assertEquals(SpendCost.Level.COSTLY, SpendCost.level(69, 1))
        assertEquals("poplatek = hodnota mince: nevyplatí se", SpendCost.Level.DUST, SpendCost.level(68, 1))
        assertEquals(SpendCost.Level.DUST, SpendCost.level(0, 1))
    }

    @Test fun cenaMince_procenta_hranice() {
        assertEquals(">999 %", SpendCost.pct(10.0))
        assertEquals(">999 %", SpendCost.pct(Double.POSITIVE_INFINITY))
        assertNotEquals(">999 %", SpendCost.pct(9.99))
        assertTrue(SpendCost.pct(0.0009).startsWith("<"))
        assertFalse("přesně 0,1 % se už vypíše číslem", SpendCost.pct(0.001).startsWith("<"))
    }

    // ---------- heslo k slovům (passphrase) ----------

    @Test fun heslo_upozorneni_hranice() {
        assertNull("znak ~ (kód 126) je ještě běžný", Passphrase.warning("abc~def123"))
        assertNotNull("znak s kódem 127 už ne", Passphrase.warning("abc\u007Fdef123"))
        assertNotNull("pět znaků je krátké heslo", Passphrase.warning("abcde"))
        assertNull("šest znaků už upozornění nedostane", Passphrase.warning("abcdef"))
    }

    // ---------- částky a žádost o platbu ----------

    @Test fun castka_hranice() {
        assertNull(btcToSat(""))
        assertNull(btcToSat("."))
        assertNull(btcToSat("0"))
        assertEquals(1L, btcToSat("0.00000001"))
        assertNull("devět desetinných míst je moc", btcToSat("0.000000001"))
        assertEquals(900_000_000L, btcToSat("9"))
        assertEquals(2_100_000_000_000_000L, btcToSat("21000000"))
        assertNull("víc než 21 milionů BTC neexistuje", btcToSat("21000000.00000001"))
    }

    @Test fun zadostOPlatbu_nulovaCastkaAPrazdnyPopisSeVynechaji() {
        assertEquals("bitcoin:adresa", buildPaymentUri("adresa", 0, "   "))
        assertEquals("bitcoin:adresa?amount=0.00000001", buildPaymentUri("adresa", 1, null))
        assertEquals("bitcoin:adresa?label=a%20b", buildPaymentUri("adresa", null, " a b "))
    }

    // ---------- transakce z hardwarové peněženky ----------

    @Test fun hex_lichaDelkaNeboCiziZnakNeprojde() {
        assertArrayEquals(byteArrayOf(0x0a, 0xff.toByte()), Bip174.hex(" 0aFF "))
        assertThrows(IllegalArgumentException::class.java) { Bip174.hex("0af") }
        assertThrows(IllegalArgumentException::class.java) { Bip174.hex("0g") }
        assertEquals(Bip174.Kind.TX_HEX, Bip174.kind("0aff".toByteArray()))
        assertEquals("lichá délka není hex", Bip174.Kind.TX_BINARY, Bip174.kind("0af".toByteArray()))
        assertEquals(Bip174.Kind.TX_BINARY, Bip174.kind("".toByteArray()))
    }

    // ---------- zapečetěný záznam ----------

    @Test fun pecet_zaznamBezObsahuSeOdmitneHned() {
        val key = ByteArray(32) { it.toByte() }
        // 12 bajtů IV + 16 bajtů značky = záznam, ve kterém nic není; odmítne se dřív, než se sáhne na šifru
        assertThrows(IllegalArgumentException::class.java) { SealBox.decrypt(key, "s", ByteArray(28)) }
        assertThrows(IllegalArgumentException::class.java) { SealBox.decrypt(ByteArray(31), "s", ByteArray(40)) }
        val rec = SealBox.encrypt(key, "s", "x")
        assertEquals(29, rec.size)
        assertEquals("x", SealBox.decrypt(key, "s", rec))
    }

    // ---------- připojení k Lightning uzlu ----------

    @Test fun lnd_port_hranice() {
        assertEquals("uzel.local:1", normalizeLndHost("uzel.local:1"))
        assertEquals("uzel.local:65535", normalizeLndHost("uzel.local:65535"))
        assertThrows(IllegalArgumentException::class.java) { normalizeLndHost("uzel.local:0") }
        assertThrows(IllegalArgumentException::class.java) { normalizeLndHost("uzel.local:65536") }
        assertEquals("bez portu se doplní 8080", "uzel.local:8080", normalizeLndHost("https://uzel.local/"))
    }

    @Test fun lnd_pristupovyKlic_hraniceDelky() {
        assertEquals(100, macaroonToHex("ab".repeat(50)).length)
        assertThrows("49 bajtů je neúplný klíč", IllegalArgumentException::class.java) { macaroonToHex("ab".repeat(49)) }
        assertThrows(IllegalArgumentException::class.java) { macaroonToHex("  ") }
        assertEquals("velká písmena se sjednotí", "ab".repeat(50), macaroonToHex("AB".repeat(50)))
    }

    @Test fun lnd_otiskCertifikatu_zQrKodu() {
        val mac = "ab".repeat(60)
        val fp = (0 until 32).joinToString(":") { "%02X".format(it) }
        assertEquals(fp, parseLndConnect("lndconnect://10.0.0.5:8080?macaroon=$mac&certfp=${fp.lowercase()}").certFp)
        assertNull("poškozený otisk se nepoužije", parseLndConnect("lndconnect://10.0.0.5:8080?macaroon=$mac&certfp=AA:BB").certFp)
        assertNull(parseLndConnect("lndconnect://10.0.0.5:8080?macaroon=$mac").certFp)
        assertNull("prázdný certifikát není otisk", parseLndConnect("lndconnect://10.0.0.5:8080?macaroon=$mac&cert=").certFp)
        // certifikát v QR kódu → otisk SHA-256 jeho obsahu
        val der = byteArrayOf(1, 2, 3, 4)
        val b64 = java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(der)
        val want = java.security.MessageDigest.getInstance("SHA-256").digest(der).joinToString(":") { "%02X".format(it) }
        assertEquals(want, parseLndConnect("lndconnect://10.0.0.5:8080?macaroon=$mac&cert=$b64").certFp)
        assertEquals(want, certFingerprintFromBase64(b64))
        assertNull(certFingerprintFromBase64("***"))
    }

    @Test fun lnd_fakturaMusiBytDelsiNezPadesatZnaku() {
        assertFalse(LndClient.looksLikeInvoice("lnbc" + "1".repeat(46)))      // 50 znaků
        assertTrue(LndClient.looksLikeInvoice("lnbc" + "1".repeat(47)))       // 51 znaků
        assertFalse(LndClient.looksLikeInvoice("lntb" + "1".repeat(60)))
    }

    @Test fun lnd_kazdyDuvodSelhaniMaVlastniHlasku() {
        val reasons = listOf(
            "FAILURE_REASON_NO_ROUTE", "FAILURE_REASON_INSUFFICIENT_BALANCE", "FAILURE_REASON_TIMEOUT",
            "FAILURE_REASON_INCORRECT_PAYMENT_DETAILS", "invoice is already paid", "ALREADY_PAID",
            "self-payments not allowed", "invoice expired", "neco uplne jineho",
        )
        val msgs = reasons.map { LndClient.translateFailure(it) }
        // „already paid“ a „ALREADY_PAID“ jsou tatáž hláška, ostatní se liší
        assertEquals(msgs[4], msgs[5])
        assertEquals(8, msgs.toSet().size)
        assertTrue("neznámý důvod se ukáže doslova", msgs.last().contains("neco uplne jineho"))
        assertFalse(msgs[3].contains("INCORRECT_PAYMENT_DETAILS"))
        assertFalse(msgs[6].contains("self-payments"))
        assertFalse(msgs[7].contains("invoice expired"))
        assertFalse(msgs[4].contains("already paid"))
    }

    // ---------- odhad poplatku ze serveru ----------

    @Test fun odhadPoplatku_celaCislaSeNezaokrouhlujiOJednoNahoru() {
        // 0,00001 BTC/kB je přesně 1 sat/vB. Chyba nalezená mutačním testováním: dřív z toho vyšly 2 sat/vB.
        assertEquals(1L, btcPerKbToSatVb(0.00001))
        assertEquals(2L, btcPerKbToSatVb(0.00002))
        assertEquals(3L, btcPerKbToSatVb(0.00003))
        assertEquals(10L, btcPerKbToSatVb(0.0001))
        assertEquals(500L, btcPerKbToSatVb(0.005))
        for (n in 1..600) assertEquals("přesně $n sat/vB", n.toLong(), btcPerKbToSatVb(n / 100_000.0))
        // necelé hodnoty se zaokrouhlují nahoru
        assertEquals(2L, btcPerKbToSatVb(0.00001001))
        assertEquals(13L, btcPerKbToSatVb(0.00012345))
        assertEquals("pod 1 sat/vB je nejméně 1", 1L, btcPerKbToSatVb(0.000001))
        // nesmysly
        assertNull(btcPerKbToSatVb(0.0)); assertNull(btcPerKbToSatVb(-0.0001))
        assertNull(btcPerKbToSatVb(Double.NaN)); assertNull(btcPerKbToSatVb(Double.POSITIVE_INFINITY))
        assertEquals(100_000L, btcPerKbToSatVb(1.0)); assertEquals(100_000L, btcPerKbToSatVb(1e300))
        assertEquals(99_999L, btcPerKbToSatVb(0.99999))
    }
}
