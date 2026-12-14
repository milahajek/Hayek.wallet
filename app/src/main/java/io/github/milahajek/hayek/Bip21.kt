package io.github.milahajek.hayek

import org.bitcoindevkit.Address
import java.math.BigDecimal

/** Výsledek načtení platebního QR kódu / odkazu bitcoin:… (BIP21). */
data class PaymentRequest(val address: String, val amountSat: Long? = null, val label: String? = null)

/**
 * Rozebere obsah QR kódu na adresu a případnou částku.
 * Podporuje holou adresu i odkaz `bitcoin:ADRESA?amount=0.001&label=…` (BIP21),
 * velká písmena (QR kódy často používají `BITCOIN:BC1Q…`) a mezery.
 * Vrací null, pokud to není platná adresa pro bitcoinový mainnet: odkaz na web, překlep (špatný kontrolní součet),
 * adresa testnetu / signetu / regtestu nebo adresa s jinými než ASCII znaky (cyrilské „а“ vypadá jako latinské „a“).
 * Totéž platí pro kontakty (Contacts.normalize) a vkládání platební žádosti ze schránky.
 */
fun parsePaymentQr(raw: String): PaymentRequest? {
    val text = raw.trim()
    if (text.isEmpty()) return null
    val hasScheme = text.startsWith("bitcoin:", ignoreCase = true)
    val body = if (hasScheme) text.substring("bitcoin:".length).removePrefix("//") else text
    // Mezery uvnitř adresy (zobrazení po čtveřicích v jiných aplikacích) se zahodí.
    val address = body.substringBefore("?").filterNot { it.isWhitespace() }
    if (!looksLikeAddress(address)) return null
    // Bech32 se smíšenými velkými a malými písmeny je podle normy neplatná adresa.
    if (address.lowercase().let { it.startsWith("bc1") || it.startsWith("tb1") } && address.any { it.isUpperCase() } &&
        address.any { it.isLowerCase() }) return null
    // Bech32 adresy jsou v QR často velkými písmeny, peněženky je chtějí malými.
    val addr = if (address.startsWith("BC1", ignoreCase = true) || address.startsWith("TB1", ignoreCase = true))
        address.lowercase() else address
    // Úplná kontrola adresy (kontrolní součet, síť) – stejná jako při přípravě platby v WalletCore.prepare.
    if (runCatching { Address(addr, NETWORK).close() }.isFailure) return null
    // Parametry se čtou i bez předpony „bitcoin:“ – jinak by se částka nebo povinný údaj potichu zahodily.
    if (!body.contains("?")) return PaymentRequest(addr)

    var amountSat: Long? = null
    var amountSeen = false
    var label: String? = null
    for (pair in body.substringAfter("?").split("&")) {
        val key = pair.substringBefore("=").lowercase()
        val value = urlDecode(pair.substringAfter("=", ""))
        when (key) {
            // Dvě částky nebo nečitelná částka = žádost odmítneme celou. Tiše zahozená částka by vypadala,
            // jako by ji příjemce neurčil. Nula znamená „bez částky“.
            "amount" -> {
                if (amountSeen) return null
                amountSeen = true
                amountSat = btcToSat(value)
                if (amountSat == null && runCatching { BigDecimal(value.trim()).signum() }.getOrNull() != 0) return null
            }
            // Popis píše ten, kdo QR kód vyrobil: zobrazí se jen jako jeden krátký řádek bez odkazů,
            // aby se nedal vydávat za text aplikace (např. podvržené „Komu: …“ na dalším řádku).
            "label", "message" -> if (label == null && value.isNotBlank()) label = untrusted(value, 80).ifBlank { null }
            // Povinné neznámé parametry (req-…) neumíme splnit – takovou žádost odmítneme.
            else -> if (key.startsWith("req-")) return null
        }
    }
    return PaymentRequest(addr, amountSat, label)
}

/** Dekóduje %XX a +; neplatný zápis (např. „100%“ v popisu) nechá tak, jak je – QR kód nesmí aplikaci shodit. */
fun urlDecode(s: String): String =
    try { java.net.URLDecoder.decode(s, "UTF-8") } catch (_: IllegalArgumentException) { s }

/** „0.0015“ BTC → 150 000 sat. Neplatné nebo záporné částky ignoruje (vrátí null). */
fun btcToSat(btc: String): Long? = try {
    // Jen obyčejný desetinný zápis: žádný exponent (1e3), znaménko ani cizí číslice.
    val t = btc.trim()
    if (!Regex("[0-9]*\\.?[0-9]*").matches(t) || t.none { it in '0'..'9' }) throw NumberFormatException()
    val v = BigDecimal(t)
    // Nuly na konci nemění hodnotu („0.000000010“ = 1 sat): o zlomek satoshi jde až po jejich odříznutí.
    if (v.signum() <= 0 || v.stripTrailingZeros().scale() > 8) null
    else v.movePointRight(8).longValueExact().takeIf { it <= 21_000_000L * 100_000_000L }
} catch (e: Exception) { null }

/** Rychlé předtřídění podle tvaru. Jen ASCII písmena a číslice – isLetterOrDigit() by pustil i θ nebo cyrilici. */
private fun looksLikeAddress(a: String): Boolean {
    if (a.length !in 26..90) return false
    if (!a.all { it in '0'..'9' || it in 'a'..'z' || it in 'A'..'Z' }) return false
    val lower = a.lowercase()
    return lower.startsWith("bc1") || lower.startsWith("tb1") || lower.startsWith("bcrt1") || a[0] in "13mn2"
}

/** „150000“ sat → „0.0015“ BTC (bez zbytečných nul) – pro odkaz BIP21. */
fun satToBtcString(sat: Long): String = BigDecimal(sat).movePointLeft(8).stripTrailingZeros().toPlainString()

/** Sestaví žádost o platbu `bitcoin:ADRESA?amount=…&label=…` (BIP21). Bez částky a popisu vrátí jen odkaz s adresou. */
fun buildPaymentUri(address: String, amountSat: Long? = null, label: String? = null): String {
    val params = buildList {
        if (amountSat != null && amountSat > 0) add("amount=" + satToBtcString(amountSat))
        label?.trim()?.takeIf { it.isNotEmpty() }
            ?.let { add("label=" + java.net.URLEncoder.encode(it, "UTF-8").replace("+", "%20")) }
    }
    return "bitcoin:$address" + if (params.isEmpty()) "" else "?" + params.joinToString("&")
}

/**
 * Vložení ze schránky, které [parsePaymentQr] nepřijal: vrátí text jako samotnou adresu jen tehdy, když to není
 * platební žádost (nemá schéma „bitcoin:“ ani část za otazníkem). Odmítnutá žádost vrací null – nesmí se z ní
 * potichu vzít jen adresa a zahodit částka nebo povinný údaj.
 */
fun bareAddressFromPaste(raw: String): String? {
    val text = raw.filterNot { it.isWhitespace() }
    if (text.isEmpty() || looksLikePaymentRequest(text)) return null
    return text
}

/** Text vypadá jako platební žádost (má předponu „bitcoin:“ nebo část za otazníkem), ne jako samotná adresa. */
fun looksLikePaymentRequest(raw: String): Boolean {
    val text = raw.filterNot { it.isWhitespace() }
    return text.contains('?') || text.startsWith("bitcoin:", ignoreCase = true)
}

/** Liší se [new] od [old] jen jedním napsaným nebo smazaným znakem? Vše ostatní je vložení (i přes označený text). */
fun isSingleKeystroke(old: String, new: String): Boolean {
    if (kotlin.math.abs(new.length - old.length) > 1) return false
    val p = old.commonPrefixWith(new).length
    val s = old.substring(p).commonSuffixWith(new.substring(p)).length
    return maxOf(old.length, new.length) - p - s <= 1
}

/**
 * Vstup do pole pro celé číslo (satoshi, sat/vB). Vrací číslice, nebo null, když text obsahuje cokoli jiného než
 * číslice 0–9 a mezery, nebo víc než [maxLen] číslic. Desetinný oddělovač (v jakémkoli písmu: „,“ „.“ „，“ „٫“ …),
 * znaménko, písmena ani číslice jiných písem (١٢٣, １２３) se nesmí potichu zahodit ani převést („1 234,00“ by se
 * změnilo na 123 400, „1，5“ na 15). Stejně tak se příliš dlouhé číslo nesmí potichu zkrátit (vložené „1000“ do pole
 * na 3 číslice by dalo 100). Mezery jako oddělovač tisíců nevadí a do délky se nepočítají.
 */
fun wholeNumberInput(raw: String, maxLen: Int = 16): String? {
    if (raw.any { it !in '0'..'9' && !it.isWhitespace() }) return null
    return raw.filter { it in '0'..'9' }.takeIf { it.length <= maxLen }
}

/** Nápověda k polím s částkou v satoshi (wholeNumberInput s výchozí délkou 16 číslic). */
val WHOLE_NUMBER_HINT get() = L(
    "Zadává se celé číslo (nejvýš 16 číslic) bez desetinné tečky, čárky, znaménka a jiných znaků.\n\n1 BTC = 100 000 000 sat, tedy například 0,001 BTC = 100 000 sat.",
    "Enter a whole number (at most 16 digits) without a decimal point, comma, sign or other characters.\n\n1 BTC = 100,000,000 sat, so for example 0.001 BTC = 100,000 sat.",
    "Gib eine ganze Zahl ein (höchstens 16 Ziffern), ohne Punkt, Komma, Vorzeichen oder andere Zeichen.\n\n1 BTC = 100.000.000 sat, also zum Beispiel 0,001 BTC = 100.000 sat.",
    "Introduce un número entero (máximo 16 cifras), sin punto decimal, coma, signo ni otros caracteres.\n\n1 BTC = 100.000.000 sat, así que por ejemplo 0,001 BTC = 100.000 sat.",
    "Digite um número inteiro (no máximo 16 dígitos), sem ponto decimal, vírgula, sinal ou outros caracteres.\n\n1 BTC = 100.000.000 sat, então por exemplo 0,001 BTC = 100.000 sat.",
    "Inserisci un numero intero (al massimo 16 cifre), senza punto decimale, virgola, segno o altri caratteri.\n\n1 BTC = 100.000.000 sat, quindi per esempio 0,001 BTC = 100.000 sat.",
    "Wpisz liczbę całkowitą (najwyżej 16 cyfr) bez kropki dziesiętnej, przecinka, znaku ani innych symboli.\n\n1 BTC = 100 000 000 sat, więc na przykład 0,001 BTC = 100 000 sat.",
    "Saisissez un nombre entier (16 chiffres au maximum), sans point décimal, virgule, signe ni autres caractères.\n\n1 BTC = 100 000 000 sat, donc par exemple 0,001 BTC = 100 000 sat."
)

/** Nápověda k poli „Vlastní poplatek“ (wholeNumberInput s délkou 3 číslice). */
val FEE_RATE_HINT get() = L(
    "Poplatek se zadává jako celé číslo 1–500 sat/vB, bez desetinné tečky, čárky a jiných znaků.",
    "Enter the fee as a whole number 1–500 sat/vB, without a decimal point, comma or other characters.",
    "Gib die Gebühr als ganze Zahl von 1–500 sat/vB ein, ohne Punkt, Komma oder andere Zeichen.",
    "Introduce la comisión como un número entero de 1 a 500 sat/vB, sin punto decimal, coma ni otros caracteres.",
    "Digite a taxa como um número inteiro de 1 a 500 sat/vB, sem ponto decimal, vírgula ou outros caracteres.",
    "Inserisci la commissione come numero intero da 1 a 500 sat/vB, senza punto decimale, virgola o altri caratteri.",
    "Wpisz opłatę jako liczbę całkowitą od 1 do 500 sat/vB, bez kropki dziesiętnej, przecinka ani innych znaków.",
    "Saisissez les frais sous forme de nombre entier de 1 à 500 sat/vB, sans point décimal, virgule ni autres caractères."
)
