package io.github.milahajek.hayek

import com.code_intelligence.jazzer.api.FuzzedDataProvider
import com.code_intelligence.jazzer.junit.FuzzTest
import java.math.BigDecimal

/**
 * Fuzz testy (Jazzer) parseru QR / BIP21 a parserů částek.
 *
 * Cíl: žádná výjimka. Tyto funkce chybný vstup hlásí vrácením null, nikdy výjimkou – jakákoli výjimka nebo porušený
 * invariant (AssertionError) je nález. Vstup z QR kódu nebo schránky je zcela pod kontrolou útočníka.
 *
 * Spuštění:
 *  - běžně (`./gradlew test`, resp. samostatně `./gradlew fuzzTest`): každý cíl proběhne jen na uložených vstupech
 *    (src/test/resources/io/github/milahajek/hayek/Bip21FuzzTestInputs/<cíl>/) a na prázdném vstupu – rychlý
 *    regresní test,
 *  - fuzzování jednoho cíle (vždy jen jeden na spuštění), délka podle maxDuration:
 *      JAZZER_FUZZ=1 ./gradlew fuzzTest --tests 'io.github.milahajek.hayek.Bip21FuzzTest.qrArbitrary'
 *    Nalezený pád Jazzer uloží jako soubor do složky se vstupy výše, od té chvíle ho hlídá i běžný `./gradlew test`.
 *    Průběžný korpus si ukládá do app/.cifuzz-corpus/ (v .gitignore). Fuzz testy běží ve vlastním JVM
 *    (úloha fuzzTest v app/build.gradle.kts), protože instrumentace Jazzeru se nesnese s Robolectricem.
 */
class Bip21FuzzTest {
    private val maxSat = 21_000_000L * 100_000_000L
    private val sats = BigDecimal(100_000_000)
    /** Odkaz = schéma, „://“ a aspoň jeden znak cíle (http://x, javascript://x). Samotné „://“ ani „abc://“ nikam nevede. */
    private val link = Regex("[A-Za-z][A-Za-z0-9+.-]*://\\S")

    private fun require(ok: Boolean, input: String, what: () -> String) {
        if (!ok) throw AssertionError(what() + " | vstup: " + input.map { if (it.code in 32..126) "$it" else "\\u%04x".format(it.code) }.joinToString(""))
    }

    /** Invarianty každé přijaté platební žádosti. */
    private fun checkRequest(input: String, r: PaymentRequest) {
        val a = r.address
        require(a.isNotEmpty() && a.none { it.isWhitespace() }, input) { "adresa s mezerou: '$a'" }
        require(a.length in 26..90, input) { "délka adresy ${a.length}" }
        require(a.all { it in '0'..'9' || it in 'a'..'z' || it in 'A'..'Z' }, input) { "adresa s jiným než ASCII znakem: '$a'" }
        require(runCatching { org.bitcoindevkit.Address(a, NETWORK).close() }.isSuccess, input) { "neplatná mainnetová adresa '$a'" }
        if (a.lowercase().startsWith("bc1") || a.lowercase().startsWith("tb1")) {
            require(a == a.lowercase(), input) { "bech32 adresa není malými písmeny: '$a'" }
        }
        r.amountSat?.let { require(it in 1..maxSat, input) { "částka mimo rozsah: $it" } }
        r.label?.let { l ->
            require(l.isNotBlank() && l.length <= 81, input) { "popis prázdný nebo dlouhý (${l.length})" }
            require(l.none { it.isISOControl() || it == ' ' || it == ' ' }, input) { "popis s řídicím znakem / novým řádkem" }
            require(l.none { Character.getType(it) == Character.FORMAT.toInt() }, input) { "popis se skrytým znakem (bidi apod.)" }
            require(!link.containsMatchIn(l), input) { "popis s odkazem: '$l'" }
            require(l.indices.none { i -> l[i].isSurrogate() && !(l[i].isHighSurrogate() && i + 1 < l.length && l[i + 1].isLowSurrogate()) &&
                !(l[i].isLowSurrogate() && i > 0 && l[i - 1].isHighSurrogate()) }, input) { "popis s rozbitým znakem (půlka emoji)" }
        }
    }

    /** Nezávislé čtení části za „?“: povinný neznámý parametr nebo dvojí částka musí žádost zneplatnit. */
    private fun checkQuery(input: String, r: PaymentRequest?) {
        val body = input.trim().let { if (it.startsWith("bitcoin:", true)) it.substring(8) else it }
        if (!body.contains('?')) return
        val keys = body.substringAfter('?').split('&').map { it.substringBefore('=').lowercase() }
        if (r == null) return
        require(keys.none { it.startsWith("req-") }, input) { "žádost s req- parametrem přijata" }
        require(keys.count { it == "amount" } <= 1, input) { "dvojí částka přijata" }
        r.amountSat?.let { sat ->
            val raw = urlDecode(body.substringAfter('?').split('&').first { it.substringBefore('=').lowercase() == "amount" }
                .substringAfter('=', "")).trim()
            require(BigDecimal(raw).multiply(sats).compareTo(BigDecimal(sat)) == 0, input) { "částka $sat neodpovídá '$raw'" }
        }
    }

    private fun parseAll(s: String) {
        val r = parsePaymentQr(s)
        r?.let { checkRequest(s, it) }
        checkQuery(s, r)
        // Ostatní vstupní cesty se stejným textem: nesmí spadnout.
        bareAddressFromPaste(s)?.let { b -> require(b.none { it.isWhitespace() } && !looksLikePaymentRequest(b), s) { "holá adresa '$b'" } }
        Contacts.normalize(s)?.let { n -> require(n == parsePaymentQr(s.trim())?.address, s) { "kontakt '$n'" } }
        // Žádost, kterou aplikace z přečteného údaje znovu sestaví, se musí přečíst stejně.
        if (r != null) {
            val again = parsePaymentQr(buildPaymentUri(r.address, r.amountSat, r.label))
            require(again == r, s) { "buildPaymentUri → parsePaymentQr dalo $again místo $r" }
        }
    }

    /** Zcela libovolný text (obsah QR kódu nebo schránky). */
    @FuzzTest(maxDuration = "5m")
    fun qrArbitrary(data: FuzzedDataProvider) = parseAll(data.consumeRemainingAsString())

    /** Platná nebo téměř platná adresa + libovolné parametry: fuzzer se rovnou dostane k parametrům BIP21. */
    @FuzzTest(maxDuration = "5m")
    fun qrParameters(data: FuzzedDataProvider) {
        val scheme = data.pickValue(listOf("bitcoin:", "BITCOIN:", "Bitcoin:", "bitcoin://", "", " bitcoin:"))
        val address = data.pickValue(listOf(
            "bc1qcr8te4kr609gcawutmrza0j4xv80jy8z306fyu", "BC1QCR8TE4KR609GCAWUTMRZA0J4XV80JY8Z306FYU",
            "1FsSia9rv4NeEwvJ2GvXrX7LyxYspbN2mo", "bc1p0xlxvlhemja6c4dqv22uapctqupfhlxm9h8z3k2e72q4k9hcz7vqzk5jj0",
            "tb1qrp33g0q5c5txsp9arysrx4k6zdkfs4nce4xj0gdcccefvpysxf3q0sl5k7", "bc1qcr8t e4kr 609g",
        ))
        parseAll(scheme + address + "?" + data.consumeRemainingAsString())
    }

    /** Částka v BTC (BIP21): rozdílový test proti BigDecimal. */
    @FuzzTest(maxDuration = "5m")
    fun btcAmount(data: FuzzedDataProvider) {
        val s = data.consumeRemainingAsString()
        val r = btcToSat(s)
        val t = s.trim()
        val plain = Regex("[0-9]*\\.?[0-9]*").matches(t) && t.any { it in '0'..'9' }
        if (r != null) {
            require(plain, s) { "přijat zápis, který není obyčejné desetinné číslo" }
            require(r in 1..maxSat, s) { "mimo rozsah: $r" }
            require(BigDecimal(t).multiply(sats).compareTo(BigDecimal(r)) == 0, s) { "nepřesný převod: $r" }
            require(btcToSat(satToBtcString(r)) == r, s) { "satToBtcString nejde přečíst zpět" }
        } else if (plain) {
            val v = BigDecimal(t)
            require(v.signum() == 0 || v.stripTrailingZeros().scale() > 8 || v.multiply(sats) > BigDecimal(maxSat), s) { "platná částka odmítnuta" }
        }
    }

    /** Pole „Částka v satoshi“: výsledek jsou jen číslice a ViewModel ho vždy přečte (toLongOrNull). */
    @FuzzTest(maxDuration = "5m")
    fun satoshiField(data: FuzzedDataProvider) {
        val maxLen = data.consumeInt(1, 16)
        val s = data.consumeRemainingAsString()
        val r = wholeNumberInput(s, maxLen)
        val allowed = s.all { it in '0'..'9' || it.isWhitespace() } && s.count { it in '0'..'9' } <= maxLen
        if (r == null) {
            require(!allowed, s) { "odmítnuty jen číslice a mezery v povolené délce" }
        } else {
            require(allowed, s) { "přijat jiný znak než číslice 0–9 a mezera, nebo příliš dlouhé číslo" }
            require(r == s.filter { it in '0'..'9' }, s) { "výstup '$r' není přesně zadané číslo (zkrácení?)" }
            require(r.length <= maxLen && r.all { it in '0'..'9' }, s) { "výstup '$r'" }
            if (r.isNotEmpty()) require((r.trim().toLongOrNull() ?: -1) >= 0, s) { "'$r' nejde přečíst jako číslo" }
        }
        urlDecode(s)
        untrusted(s, 80).let { require(it.length <= 81 && it.none { c -> c.isISOControl() }, s) { "untrusted: '$it'" } }
    }
}
