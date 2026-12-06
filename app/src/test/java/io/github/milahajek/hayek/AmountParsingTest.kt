package io.github.milahajek.hayek

import org.junit.Assert.*
import org.junit.Test
import java.math.BigDecimal
import kotlin.random.Random

/**
 * Převody částek. V aplikaci jsou dvě cesty:
 *  - pole „Částka v satoshi“ (odeslání, žádost o platbu, Lightning): wholeNumberInput → String.toLongOrNull,
 *    desetinná čísla v BTC se tu nezadávají vůbec; pod polem se ukazuje formatBtc,
 *  - částka v BTC z QR / odkazu BIP21: btcToSat (jen tečka, max. 8 desetinných míst) a zpět satToBtcString.
 * 1 BTC = 100 000 000 sat; maximum je 21 000 000 BTC (limit v btcToSat).
 */
class AmountParsingTest {
    private val maxSat = 21_000_000L * 100_000_000L

    // ------------------------------------------------------------------ BTC → sat (BIP21)

    @Test fun btcToSatExactValues() {
        val ok = mapOf(
            "1" to 100_000_000L, "0.00000001" to 1L, "0.1" to 10_000_000L, "0.0015" to 150_000L,
            "1.23456789" to 123_456_789L, "20999999.99999999" to maxSat - 1, "21000000" to maxSat,
            "21000000.00000000" to maxSat, ".5" to 50_000_000L, "5." to 500_000_000L, "007" to 700_000_000L,
            " 0.001 " to 100_000L, "\t1\n" to 100_000_000L, "0.10000000" to 10_000_000L,
        )
        for ((s, sat) in ok) assertEquals("'$s'", sat, btcToSat(s))
    }

    @Test fun btcToSatRejects() {
        val bad = listOf(
            "", " ", ".", "0", "0.0", "0.00000000", "-0", "-1", "-0.001", "+1", "−1",       // nula, záporné, znaménko
            "0,001", "1,5", "1 000", "1,000.5", "1.000,5", "1_000",                         // čárka a oddělovače
            "1.123456789", "0.000000001", "0.000000015",                                    // zlomek satoshi
            "21000000.00000001", "21000001", "99999999999999999999", "1" + "0".repeat(400), // přes 21 mil. BTC
            "1e3", "1E-8", "0x10", "NaN", "Infinity", "1.2.3", "..1", "abc", "1btc", "1 BTC",
            "١", "１", "1​",                                                           // cizí číslice, neviditelné
        )
        for (s in bad) assertNull("'$s'", btcToSat(s))
    }

    /**
     * Oprava 3: nuly navíc za 8. desetinným místem hodnotu nemění, částka se přijme přesně. Odmítne se jen
     * skutečný zlomek satoshi (nenulová číslice za 8. místem).
     */
    @Test fun trailingZerosBeyondEightDecimalsAreAccepted() {
        val ok = mapOf("0.000000010" to 1L, "1.000000000" to 100_000_000L, "0.0015000000000" to 150_000L,
                       "21000000.000000000000" to maxSat, "20999999.999999990" to maxSat - 1,
                       "1." + "0".repeat(500) to 100_000_000L, "0.12345678" + "0".repeat(30) to 12_345_678L)
        for ((s, sat) in ok) assertEquals("'$s'", sat, btcToSat(s))
        for (s in listOf("0.000000001", "0.0000000010", "0.000000015", "1.000000000" + "0".repeat(40) + "1",
                         "0.000000000", "0." + "0".repeat(300), "21000000.000000010", "21000000.0000000100"))
            assertNull("'$s'", btcToSat(s))
        val a = "bc1qcr8te4kr609gcawutmrza0j4xv80jy8z306fyu"
        assertEquals(PaymentRequest(a, 100_000_000L), parsePaymentQr("bitcoin:$a?amount=1.000000000"))
        assertEquals(PaymentRequest(a, 1L), parsePaymentQr("bitcoin:$a?amount=0.0000000100"))
        assertNull(parsePaymentQr("bitcoin:$a?amount=0.0000000101"))
    }

    @Test fun satToBtcStringExactAndRoundTrips() {
        val exact = mapOf(1L to "0.00000001", 10L to "0.0000001", 150_000L to "0.0015", 100_000_000L to "1",
                          123_456_789L to "1.23456789", maxSat to "21000000", maxSat - 1 to "20999999.99999999")
        for ((sat, s) in exact) assertEquals(s, satToBtcString(sat))
        val rnd = Random(84)
        repeat(20_000) {
            val sat = if (it < 9) listOf(1L, 9L, 10L, 99L, 100L, 99_999_999L, 100_000_000L, 100_000_001L, maxSat)[it]
                      else rnd.nextLong(1, maxSat + 1)
            assertEquals(sat, btcToSat(satToBtcString(sat)))
        }
    }

    // ------------------------------------------------------------------ zobrazení v BTC pod polem

    /** formatBtc počítá v double: pro celý rozsah 0 … 21 mil. BTC musí být všech 8 desetinných míst přesně. */
    @Test fun formatBtcIsExactForWholeSupply() {
        fun exact(sat: Long) = BigDecimal(sat).movePointLeft(8).setScale(8).toPlainString() + " BTC"
        val edge = listOf(0L, 1L, 5L, 9L, 99_999_999L, 100_000_000L, 100_000_001L, 2_099_999_999_999_999L, maxSat,
                          1_999_999_999_999_999L, 1_234_567_890_123_456L, 16_777_216L * 100_000_000L - 1)
        for (s in edge) assertEquals(exact(s), formatBtc(s))
        val rnd = Random(21)
        repeat(200_000) { val s = rnd.nextLong(0, maxSat + 1); assertEquals(exact(s), formatBtc(s)) }
        assertEquals("-0.00000001 BTC", formatBtc(-1))
    }

    // ------------------------------------------------------------------ pole „Částka v satoshi“

    @Test fun wholeNumberInputAcceptsDigitsAndThousandSeparators() {
        val ok = mapOf("" to "", "0" to "0", "123" to "123", "1 234" to "1234", "1 234 567" to "1234567",
                       "  42 " to "42", "007" to "007", "1 000" to "1000", "1\t000\n" to "1000")
        for ((raw, v) in ok) assertEquals("'$raw'", v, wholeNumberInput(raw))
        assertEquals("1234567890123456", wholeNumberInput("1234567890123456"))        // 16 číslic projde
        assertEquals("500", wholeNumberInput("500", maxLen = 3))
        assertEquals("1234", wholeNumberInput(" 1 234 ", maxLen = 4))                    // mezery se do délky nepočítají
    }

    /** Oprava 6: příliš dlouhé číslo se odmítne celé – oříznutí by potichu změnilo hodnotu. */
    @Test fun tooLongNumberIsRejectedNotTruncated() {
        assertNull(wholeNumberInput("12345678901234567"))                    // 17 číslic, výchozí pole (sat)
        assertNull(wholeNumberInput("12345678901234567890"))
        assertNull(wholeNumberInput("1000", maxLen = 3))                     // vlastní poplatek: dřív „100“
        assertNull(wholeNumberInput("12345", maxLen = 3))
        assertNull(wholeNumberInput("1 000", maxLen = 3))
        // Pole částky má 16 číslic: to pokryje celou zásobu 21 mil. BTC (2 100 000 000 000 000 sat = 16 číslic).
        assertEquals((21_000_000L * 100_000_000L).toString(), wholeNumberInput("2 100 000 000 000 000"))
    }

    /** Desetinný oddělovač ani znaménko se nesmí potichu zahodit („0.0015“ → 15, „1 234,00“ → 123 400). */
    @Test fun wholeNumberInputRejectsDecimalsAndSigns() {
        for (raw in listOf("1.5", "1,5", "0.0015", "1 234,00", ",", ".", "-5", "+5", "−5", "5-", "1e5".replace("e", "."))) {
            assertNull("'$raw'", wholeNumberInput(raw))
        }
    }

    /** Oprava 2: desetinné oddělovače jiných písem se odmítnou, nezahodí („1，5“ dřív dalo 15). */
    @Test fun nonAsciiDecimalSeparatorsAreRejected() {
        for (sep in listOf('，', '٫', '。', '．', '·', '․', '⎖')) {
            assertNull("U+%04X".format(sep.code), wholeNumberInput("1${sep}5"))
        }
    }

    /** Oprava 2: povolené jsou jen ASCII číslice 0–9 a mezery – cokoli jiného (i číslice jiných písem) se odmítne. */
    @Test fun onlyAsciiDigitsAndSpacesAreAccepted() {
        for (raw in listOf("abc", "1000 sat", "1'000", "1_000", "1k", "0x10", "1e3",
                           "١٢٣",          // arabsko-indické číslice
                           "１２３",          // plnošířkové číslice
                           "१२",                // dévanágarí
                           "12​3", "12­3")) {   // neviditelné znaky
            assertNull("'$raw'", wholeNumberInput(raw))
        }
    }

    /** Výstup pole se v ViewModelu čte přes toLongOrNull: nikdy nepřeteče a nikdy není záporný. */
    @Test fun fieldOutputAlwaysParsesToNonNegativeLong() {
        val rnd = Random(7)
        val pool = "0123456789 ,.-+abc ١٢３".toList()
        repeat(50_000) {
            val raw = String(CharArray(rnd.nextInt(0, 30)) { pool[rnd.nextInt(pool.size)] })
            val v = wholeNumberInput(raw) ?: return@repeat
            if (v.isEmpty()) return@repeat
            val n = v.trim().toLongOrNull()
            assertNotNull("'$raw' → '$v'", n)
            assertTrue(n!! >= 0)
        }
    }
}
