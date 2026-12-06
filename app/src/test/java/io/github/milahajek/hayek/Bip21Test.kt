package io.github.milahajek.hayek

import org.junit.Assert.*
import org.junit.Test

/**
 * BIP21 podle specifikace: https://github.com/bitcoin/bips/blob/master/bip-0021.mediawiki
 * (oddíly „ABNF grammar“, „Transfer amount“, „Forward compatibility“ a „Examples“).
 *
 * Příklady v BIP21 záměrně používají neplatnou adresu 175tWpb8K1S7NmH4Zx6rewF9WQrcZv245W („intentionally invalid
 * to prevent accidental transactions“). Proto se každý příklad zkouší se stejnými parametry na platných adresách:
 *  - P2PKH 1FsSia9rv4NeEwvJ2GvXrX7LyxYspbN2mo (bitcoin/bitcoin src/test/data/key_io_valid.json, chain main),
 *  - P2WPKH bc1qcr8te4kr609gcawutmrza0j4xv80jy8z306fyu (bitcoin/bips bip-0084.mediawiki, první přijímací adresa).
 */
class Bip21Test {
    private val bip21Example = "175tWpb8K1S7NmH4Zx6rewF9WQrcZv245W"
    private val legacy = "1FsSia9rv4NeEwvJ2GvXrX7LyxYspbN2mo"
    private val segwit = "bc1qcr8te4kr609gcawutmrza0j4xv80jy8z306fyu"
    private val addrs = listOf(legacy, segwit)

    // ------------------------------------------------------------------ příklady z BIP21 („Examples“)

    @Test fun justTheAddress() {
        for (a in addrs) assertEquals(PaymentRequest(a), parsePaymentQr("bitcoin:$a"))
    }

    @Test fun addressWithName() {
        for (a in addrs) assertEquals(PaymentRequest(a, label = "Luke-Jr"), parsePaymentQr("bitcoin:$a?label=Luke-Jr"))
    }

    @Test fun request20_30BtcToLukeJr() {
        for (a in addrs) assertEquals(
            PaymentRequest(a, 2_030_000_000L, "Luke-Jr"), parsePaymentQr("bitcoin:$a?amount=20.3&label=Luke-Jr")
        )
    }

    /** Aplikace ukazuje jeden popis: přednost má label, message se použije jen bez něj. */
    @Test fun request50BtcWithMessage() {
        for (a in addrs) {
            assertEquals(
                PaymentRequest(a, 5_000_000_000L, "Luke-Jr"),
                parsePaymentQr("bitcoin:$a?amount=50&label=Luke-Jr&message=Donation%20for%20project%20xyz"),
            )
            assertEquals(
                PaymentRequest(a, 5_000_000_000L, "Donation for project xyz"),
                parsePaymentQr("bitcoin:$a?amount=50&message=Donation%20for%20project%20xyz"),
            )
        }
    }

    /** „If a client does not implement any variables which are prefixed with req-, it MUST consider the entire URI invalid.“ */
    @Test fun unknownRequiredParametersInvalidateTheUri() {
        for (a in addrs) {
            assertNull(parsePaymentQr("bitcoin:$a?req-somethingyoudontunderstand=50&req-somethingelseyoudontget=999"))
            assertNull(parsePaymentQr("bitcoin:$a?amount=1&req-x=1"))
            assertNull(parsePaymentQr("bitcoin:$a?req-x"))                 // i bez hodnoty
            assertNull(parsePaymentQr("bitcoin:$a?label=a&REQ-X=1"))       // i velkými písmeny
            assertNull(parsePaymentQr("bitcoin:$a?req-=1"))
            assertNull(parsePaymentQr("$a?req-x=1"))                       // i bez předpony bitcoin:
        }
    }

    /** „Any other variables which are not implemented, but which are not prefixed with a req-, can be safely ignored.“ */
    @Test fun unknownOptionalParametersAreIgnored() {
        for (a in addrs) {
            assertEquals(PaymentRequest(a), parsePaymentQr("bitcoin:$a?somethingyoudontunderstand=50&somethingelseyoudontget=999"))
            assertEquals(PaymentRequest(a, 100_000L), parsePaymentQr("bitcoin:$a?amount=0.001&lightning=lnbc1xyz&pj=https://x.y/z"))
            assertEquals(PaymentRequest(a, 100_000L), parsePaymentQr("bitcoin:$a?xreq-a=1&amount=0.001&reqx=2"))
        }
    }

    /**
     * Doslovné příklady z BIP21 mají úmyslně neplatnou adresu („intentionally invalid to prevent accidental
     * transactions“) – oprava 1: peněženka je odmítne celé.
     */
    @Test fun literalBip21ExamplesWithInvalidAddressAreRejected() {
        for (q in listOf("", "?label=Luke-Jr", "?amount=20.3&label=Luke-Jr",
                         "?amount=50&label=Luke-Jr&message=Donation%20for%20project%20xyz",
                         "?req-somethingyoudontunderstand=50&req-somethingelseyoudontget=999",
                         "?somethingyoudontunderstand=50&somethingelseyoudontget=999")) {
            assertNull(q, parsePaymentQr("bitcoin:$bip21Example$q"))
        }
    }

    /**
     * Oprava 1 (nálezy fuzz testu A, C): adresa s ne-ASCII písmenem (řecké θ, ϒ, cyrilské „а“, které vypadá jako
     * latinské „a“, plnošířková písmena) se odmítne – i když by jinak vypadala jako platná.
     */
    @Test fun nonAsciiLettersInAddressAreRejected() {
        assertNull(parsePaymentQr("bitcoin:175tWpb8K1S7NmH4\u03b86rewF9WQrcZv245W"))
        assertNull(parsePaymentQr("BITCOIN:BC1QCR8TE4\u03d2WURZA0J4XV80JY8Z306FY2"))
        for (fake in listOf(segwit.replace("a", "\u0430"), segwit.replace("e", "\u0435"), segwit.replace("q", "\uff51"),
                            legacy.replace("S", "\u0405"), legacy.replace("1", "\uff11"))) {
            assertNotEquals(fake, if (fake.startsWith("bc1")) segwit else legacy)
            assertNull(fake, parsePaymentQr(fake))
            assertNull(fake, parsePaymentQr("bitcoin:$fake?amount=0.001"))
            assertNull(fake, Contacts.normalize(fake))
        }
    }

    /**
     * Oprava 5 (nález fuzz testu D): popis se zkracuje na 80 znaků a dřív mohl rozpůlit emoji (dvojici UTF-16
     * surrogate) – popis pak končil rozbitým znakem. Teď se celé emoji vynechá a popis končí „…“.
     */
    @Test fun labelTruncationNeverSplitsEmoji() {
        val label = parsePaymentQr("bitcoin:$segwit?label=" + "x".repeat(79) + "%F0%9F%98%80%F0%9F%98%80")!!.label!!
        assertEquals("x".repeat(79) + "\u2026", label)
        // Emoji, které se vejde celé (80. a 81. jednotka by byla jen u dalšího), zůstane.
        val fits = parsePaymentQr("bitcoin:$segwit?label=" + "x".repeat(78) + "%F0%9F%98%80%F0%9F%98%80")!!.label!!
        assertEquals("x".repeat(78) + "\uD83D\uDE00\u2026", fits)
        // Celý popis z emoji: na každé hranici zkrácení zůstanou jen celé dvojice.
        for (pad in 0..3) {
            val l = parsePaymentQr("bitcoin:$segwit?label=" + "x".repeat(pad) + "%F0%9F%98%80".repeat(60))!!.label!!
            assertTrue(l, l.endsWith("\u2026") && l.length <= 81)
            assertFalse(l, l.dropLast(1).last().isHighSurrogate())
            assertEquals(l.dropLast(1), String(l.dropLast(1).codePoints().toArray(), 0, l.dropLast(1).codePointCount(0, l.length - 1)))
        }
    }

    /**
     * Oprava 5: untrusted() (popis z QR, hláška serveru, memo Lightning, jméno těžaře) pro každý limit délky:
     * nikdy nenechá půlku dvojice surrogate, nikdy nepřekročí limit + „…“ a text bez emoji zkrátí přesně jako dřív.
     */
    @Test fun untrustedNeverSplitsSurrogatePairsForAnyLimit() {
        val texts = listOf("\uD83D\uDE00".repeat(50), "a\uD83D\uDE00".repeat(40), "ab\uD83D\uDCB0č".repeat(30),
                           "\uD800\uDF48x".repeat(40), "plain ascii text ".repeat(20), "žluťoučký kůň ".repeat(20))
        fun broken(t: String) = t.indices.any { i ->
            (t[i].isHighSurrogate() && (i + 1 >= t.length || !t[i + 1].isLowSurrogate())) ||
            (t[i].isLowSurrogate() && (i == 0 || !t[i - 1].isHighSurrogate()))
        }
        for (t in texts) for (max in 1..170) {
            val r = untrusted(t, max)
            assertFalse("max $max: $r", broken(r))
            val body = r.removeSuffix("\u2026")
            assertTrue("max $max: ${body.length}", body.length <= max)
            assertTrue("max $max: není začátek původního textu", t.trim().replace(Regex("\\s+"), " ").startsWith(body))
            if (r != body) assertTrue("max $max: zkráceno víc než o jednu jednotku", body.length >= max - 1)
            if (t.none { it.isSurrogate() } && t.trim().length > max) assertEquals(t.trim().take(max) + "\u2026", r)
        }
    }

    // ------------------------------------------------------------------ částka („Transfer amount“)

    /** „amount=50.00 or amount=50 is treated as 50 BTC, and amount=50,000.00 is invalid.“ */
    @Test fun amountFormatFromSpec() {
        assertEquals(5_000_000_000L, parsePaymentQr("bitcoin:$segwit?amount=50.00")?.amountSat)
        assertEquals(5_000_000_000L, parsePaymentQr("bitcoin:$segwit?amount=50")?.amountSat)
        assertNull(parsePaymentQr("bitcoin:$segwit?amount=50,000.00"))
    }

    /** Nečitelná nebo dvojí částka zneplatní celou žádost (tiše zahozená částka by vypadala jako „bez částky“). */
    @Test fun badAmountInvalidatesRequest() {
        for (v in listOf("abc", "-1", "1e3", "0.000000001", "21000001", "1,5", "", "%2D1", "1%2C5")) {
            assertNull("amount=$v", parsePaymentQr("bitcoin:$segwit?amount=$v"))
        }
        assertNull(parsePaymentQr("bitcoin:$segwit?amount"))
        // Procentové kódování se dekóduje před kontrolou částky: %31 je podle RFC 3986 totéž co „1“.
        assertEquals(100_000_000L, parsePaymentQr("bitcoin:$segwit?amount=%31")?.amountSat)
        assertNull(parsePaymentQr("bitcoin:$segwit?amount=1&amount=1"))
        assertNull(parsePaymentQr("bitcoin:$segwit?amount=1&AMOUNT=2"))
    }

    @Test fun zeroAmountMeansNoAmount() {
        for (v in listOf("0", "0.0", "0.00000000", "000")) {
            assertEquals(PaymentRequest(segwit), parsePaymentQr("bitcoin:$segwit?amount=$v"))
        }
    }

    @Test fun amountLimits() {
        assertEquals(1L, parsePaymentQr("bitcoin:$segwit?amount=0.00000001")?.amountSat)
        assertEquals(2_100_000_000_000_000L, parsePaymentQr("bitcoin:$segwit?amount=21000000")?.amountSat)
    }

    // ------------------------------------------------------------------ schéma, velikost písmen, kódování

    /** „The scheme component ("bitcoin:") is case-insensitive.“ */
    @Test fun schemeIsCaseInsensitive() {
        for (s in listOf("bitcoin:", "BITCOIN:", "Bitcoin:", "bItCoIn:")) {
            assertEquals(PaymentRequest(segwit, 100_000L), parsePaymentQr("$s$segwit?amount=0.001"))
        }
        assertEquals(PaymentRequest(segwit), parsePaymentQr("BITCOIN:" + segwit.uppercase()))   // QR v režimu alfanumerickém
        assertEquals(PaymentRequest(segwit), parsePaymentQr("bitcoin://$segwit"))
    }

    /** Base58 adresa je citlivá na velikost písmen – nesmí se převádět. */
    @Test fun legacyAddressCaseIsKept() {
        assertEquals(legacy, parsePaymentQr("bitcoin:$legacy")?.address)
    }

    /** „…must first be encoded according to UTF-8, and then each octet … percent-encoded“. */
    @Test fun percentEncodedUtf8Label() {
        assertEquals("Česká spořitelna – dar", parsePaymentQr(
            "bitcoin:$segwit?label=%C4%8Cesk%C3%A1%20spo%C5%99itelna%20%E2%80%93%20dar")?.label)
        assertEquals("100% dar", parsePaymentQr("bitcoin:$segwit?label=100%25%20dar")?.label)
        assertEquals("100% dar", parsePaymentQr("bitcoin:$segwit?label=100% dar")?.label)        // neplatné %: ponechá se
        assertEquals("a=b", parsePaymentQr("bitcoin:$segwit?label=a=b")?.label)                 // = uvnitř hodnoty
    }

    /** Popis je jeden krátký řádek bez odkazů a bez skrytých znaků – nedá se vydávat za text aplikace. */
    @Test fun labelIsSanitized() {
        assertEquals("Platba Komu: útočník", parsePaymentQr("bitcoin:$segwit?label=Platba%0AKomu:%20%C3%BAto%C4%8Dn%C3%ADk")?.label)
        assertFalse(parsePaymentQr("bitcoin:$segwit?label=see%20https://evil.example/x")!!.label!!.contains("://"))
        assertEquals("ab", parsePaymentQr("bitcoin:$segwit?label=a%E2%80%AEb")?.label)          // U+202E pryč
        assertTrue(parsePaymentQr("bitcoin:$segwit?label=" + "x".repeat(500))!!.label!!.length <= 81)
        assertNull(parsePaymentQr("bitcoin:$segwit?label=%20%20")!!.label)
    }

    @Test fun emptyAndSeparatorEdgeCases() {
        assertEquals(PaymentRequest(segwit), parsePaymentQr("bitcoin:$segwit?"))
        assertEquals(PaymentRequest(segwit, 100_000L), parsePaymentQr("bitcoin:$segwit?&&amount=0.001&"))
        assertEquals(PaymentRequest(segwit), parsePaymentQr("  bitcoin:$segwit  \n"))
        assertNull(parsePaymentQr("bitcoin:"))
        assertNull(parsePaymentQr("bitcoin:?amount=1"))
        assertNull(parsePaymentQr("bitcoin:?address=$segwit"))
        assertNull(parsePaymentQr(""))
        assertNull(parsePaymentQr("lightning:lnbc1xyz"))
        assertNull(parsePaymentQr("https://example.com/?bitcoin:$segwit"))
    }

    /** Žádost vyrobená aplikací (buildPaymentUri) se přečte zpět beze změny. */
    @Test fun ownRequestsRoundTrip() {
        for (a in addrs) for (amt in listOf(null, 1L, 150_000L, 2_030_000_000L)) for (label in listOf(null, "Luke-Jr", "Česká & spol. = 100% ?")) {
            val uri = buildPaymentUri(a, amt, label)
            assertEquals(uri, PaymentRequest(a, amt, label), parsePaymentQr(uri))
        }
    }

    /** Vložení ze schránky: odmítnutá žádost se nesmí „zachránit“ vzetím samotné adresy. */
    @Test fun rejectedRequestIsNotSalvagedAsBareAddress() {
        assertNull(bareAddressFromPaste("bitcoin:$segwit?req-x=1"))
        assertNull(bareAddressFromPaste("$segwit?amount=abc"))
        assertEquals(segwit, bareAddressFromPaste(" $segwit\n"))
    }
}
