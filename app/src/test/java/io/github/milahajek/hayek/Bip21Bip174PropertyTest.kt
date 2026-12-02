package io.github.milahajek.hayek

import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

// ===========================================================================================
// Návrh testu (audit, část 3, oblast E – první polovina). NESPUŠTĚNO, NEPŘELOŽENO.
//
// Patří do app/src/test/java/io/github/milahajek/hayek/. Čistý JVM test (JUnit 4), bez sítě.
// Každý test má v komentáři:
//   - co má dokázat,
//   - DNES = očekávaný výsledek ve verzi 1.26.4 (podle čtení kódu),
//   - PO OPRAVĚ = co má platit po navržené opravě.
// Testy označené „HLÍDACÍ“ procházejí už dnes a mají zabránit tomu, aby se vlastnost později rozbila.
// Odkazy na nálezy: audit/_pracovni/E1-oblasti.md (E1–E9).
// ===========================================================================================
class Bip21Bip174PropertyTest {
    private val addr = "bc1qwnqafccacrx0cnfuqdr5sr0scjzeacpw8srt8a"
    private val maxSat = 21_000_000L * 100_000_000L

    // ---------------------------------------------------------------- BIP21 – vlastnosti (HLÍDACÍ)

    /**
     * HLÍDACÍ (vlastnost „zakóduj → přečti = totéž“): pro náhodné částky 1 sat … 21 mil. BTC musí žádost,
     * kterou aplikace sama vyrobí (buildPaymentUri), přečíst parsePaymentQr se stejnou částkou.
     * DNES: projde (Bip21.kt:48-52, :65, :68-74). PO OPRAVĚ: musí dál projít.
     */
    @Test fun roundTrip_amountIsPreservedExactly() {
        val rnd = Random(20261202)
        val samples = List(2_000) { rnd.nextLong(1, maxSat + 1) } + listOf(1L, 99L, 100_000_000L, maxSat)
        for (sat in samples) {
            val uri = buildPaymentUri(addr, sat, "Oběd & káva ?=%")
            val r = parsePaymentQr(uri)
            assertNotNull(uri, r)
            assertEquals(uri, sat, r!!.amountSat)
            assertEquals(addr, r.address)
        }
    }

    /**
     * HLÍDACÍ: btcToSat nikdy nespadne a nikdy nevrátí nulu, zápornou částku ani víc než 21 mil. BTC,
     * ať dostane cokoli (náhodné řetězce ze „zlých“ znaků).
     * DNES: projde (try/catch + kontroly, Bip21.kt:48-52). PO OPRAVĚ: musí dál projít.
     */
    @Test fun btcToSat_neverThrows_andStaysInRange() {
        val rnd = Random(7)
        val alphabet = "0123456789.,-+eE xX_١٠٫%"
        repeat(20_000) {
            val s = String(CharArray(rnd.nextInt(0, 30)) { alphabet[rnd.nextInt(alphabet.length)] })
            val v = btcToSat(s)
            if (v != null) assertTrue("'$s' → $v", v in 1..maxSat)
        }
    }

    /**
     * HLÍDACÍ: neznámý povinný parametr (req-…) se odmítne bez ohledu na velikost písmen klíče.
     * DNES: projde (Bip21.kt:30, :38). PO OPRAVĚ: musí dál projít.
     */
    @Test fun reqParam_anyCase_rejected() {
        assertNull(parsePaymentQr("bitcoin:$addr?amount=0.001&REQ-pj=x"))
        assertNull(parsePaymentQr("BITCOIN:${addr.uppercase()}?Req-Something=1"))
    }

    /**
     * HLÍDACÍ: popis z cizího QR je jeden řádek bez odkazů a nejvýš ~80 znaků.
     * DNES: projde (Bip21.kt:36 → untrusted, Util.kt:72-78). PO OPRAVĚ: musí dál projít.
     */
    @Test fun label_isSingleLine_noLinks_short() {
        val evil = "Faktura%0AKomu:%20bc1qutocnik%0Ahttps://evil.example/obnova%20" + "x".repeat(300)
        val l = parsePaymentQr("bitcoin:$addr?label=$evil")!!.label!!
        assertFalse(l.contains('\n')); assertFalse(l.contains("https://")); assertFalse(l.contains("evil.example"))
        assertTrue(l.length <= 81)
    }

    // ---------------------------------------------------------------- BIP21 – nálezy

    /**
     * E6: BIP21 povoluje u amount jen desetinný zápis (*digit ["." *digit]). Exponent, znaménko „+“
     * a jiné než ASCII číslice jiné peněženky odmítnou; Hayek je přijme (BigDecimal je volnější).
     * DNES: SELŽE – btcToSat("1e3") = 100 000 000 000 (1000 BTC), "+0.001" = 100 000, "١" = 100 000 000.
     * PO OPRAVĚ (regex ^[0-9]*\.?[0-9]+$ / ^[0-9]+\.?[0-9]*$ před BigDecimal): projde.
     */
    @Test fun amount_onlyPlainDecimalAccepted() {
        assertNull("exponent", btcToSat("1e3"))
        assertNull("exponent malý", btcToSat("1E-3"))
        assertNull("znaménko +", btcToSat("+0.001"))
        assertNull("arabsko-indická číslice", btcToSat("١"))
        // Tyto musí zůstat platné:
        assertEquals(100_000L, btcToSat("0.001"))
        assertEquals(50_000_000L, btcToSat(".5"))
        assertEquals(500_000_000L, btcToSat("5."))
    }

    /**
     * E6: dvě různé částky ve stejném odkazu – dnes vyhraje POSLEDNÍ (Bip21.kt:33), u popisu PRVNÍ (:36).
     * Jiná aplikace / člověk čtoucí odkaz může vidět jinou částku než Hayek.
     * DNES: SELŽE (amountSat = 100 000 000). PO OPRAVĚ (duplicitní amount = odmítnout žádost): projde.
     */
    @Test fun duplicateAmount_rejected() {
        assertNull(parsePaymentQr("bitcoin:$addr?amount=0.0001&amount=1"))
    }

    /**
     * E6: neplatná částka (čárka místo tečky, víc než 8 desetinných míst) se dnes TIŠE zahodí a žádost projde
     * bez částky – uživatel nedostane upozornění, že QR kód částku obsahoval.
     * DNES: SELŽE (vrací PaymentRequest(addr, null, null)). PO OPRAVĚ: buď null (odmítnout celou žádost),
     * nebo nový příznak „částka nečitelná“ – test pak upravit podle zvolené opravy.
     */
    @Test fun invalidAmount_isNotSilentlyDropped() {
        assertNull(parsePaymentQr("bitcoin:$addr?amount=0,001"))
        assertNull(parsePaymentQr("bitcoin:$addr?amount=0.000000001"))
    }

    /**
     * E9 (drobnost): BIP173 – adresa se smíšenými velkými a malými písmeny je neplatná. Hayek ji převede
     * na malá písmena (Bip21.kt:23-24). Kontrolní součet se tím nemění, peníze neohrozí – jen nesoulad s normou.
     * DNES: SELŽE (vrací adresu malými písmeny). PO OPRAVĚ: projde. (Velmi nízká priorita.)
     */
    @Test fun mixedCaseBech32_rejected() {
        val mixed = "bc1Q" + addr.substring(4)
        assertNull(parsePaymentQr(mixed))
        // Celé velkými písmeny je platné a musí dál projít:
        assertEquals(addr, parsePaymentQr(addr.uppercase())?.address)
    }

    // ---------------------------------------------------------------- untrusted() – E7

    /**
     * E7: untrusted() maže řídicí znaky (isISOControl = jen C0/C1) a U+2028/2029, ale ne znaky pro směr textu
     * (U+202A–202E, U+2066–2069) ani neviditelné znaky (U+200B–200D, U+FEFF). Ty umí v popisu z QR / od LND
     * přeházet pořadí zobrazených znaků (např. otočit konec adresy nebo částky).
     * DNES: SELŽE. PO OPRAVĚ (filtrovat Character.getType(c) == Character.FORMAT): projde.
     */
    @Test fun untrusted_removesBidiAndInvisible() {
        for (c in listOf('‮', '‭', '⁦', '⁧', '⁩', '​', '‍', '﻿')) {
            val out = untrusted("ab${c}cd", 80)
            assertFalse("znak U+%04X zůstal".format(c.code), out.contains(c))
        }
    }

    // ---------------------------------------------------------------- Bip174 / NFC – vlastnosti

    /**
     * HLÍDACÍ (robustnost): Bip174.kind nikdy nespadne na libovolných bajtech (soubor z karty / NFC).
     * DNES: projde (Bip174.kt:11-20). PO OPRAVĚ: musí dál projít.
     */
    @Test fun kind_neverThrows_onRandomBytes() {
        val rnd = Random(174)
        repeat(5_000) {
            val b = rnd.nextBytes(rnd.nextInt(0, 64))
            Bip174.kind(b)
        }
        Bip174.kind(ByteArray(0))
    }

    /**
     * HLÍDACÍ (dokumentace chování): poškozený hex po hlavičce PSBT vyhodí výjimku. To je v pořádku jen proto,
     * že ji volající chytí (WalletViewModel.run, WalletViewModel.kt:732-744). Test hlídá, že to zůstane výjimka
     * (ne tichý nesmysl), kterou lze zachytit.
     * DNES: projde. PO OPRAVĚ: musí dál projít.
     */
    @Test fun psbtHex_withGarbage_throwsCatchable() {
        val bad = "70736274ffZZ".toByteArray()
        assertEquals(Bip174.Kind.PSBT_HEX, Bip174.kind(bad))
        try { Bip174.psbtBase64(bad); fail("čekal jsem výjimku") } catch (e: IllegalArgumentException) { /* ok */ }
    }

    /**
     * E9 (drobnost): Bip174.hex přijme lichý počet znaků a poslední „půlbajt“ tiše doplní (Bip174.kt:22).
     * Nic se tím neodešle (BDK pak data odmítne), jen je chybové hlášení matoucí.
     * DNES: SELŽE (vrací [0xAB, 0x0C]). PO OPRAVĚ (require(s.length % 2 == 0)): projde.
     */
    @Test fun hex_oddLength_rejected() {
        try {
            val r = Bip174.hex("abc")
            fail("lichý hex přijat: ${r.joinToString { "%02x".format(it) }}")
        } catch (_: IllegalArgumentException) { /* po opravě */ }
    }

    /**
     * HLÍDACÍ: textový NDEF záznam se zfalšovanou délkou jazyka vyhodí výjimku (ne pád celé aplikace,
     * ColdcardUi.kt:131 ji chytá). Test hlídá, že výjimka je běžná RuntimeException, kterou catch(Exception) chytí.
     * DNES: projde. PO OPRAVĚ (vracet "" místo výjimky): upravit na assertEquals("", …).
     */
    @Test fun ndefText_badLangLength_isCatchable() {
        val p = byteArrayOf(0x3F, 'e'.code.toByte(), 'n'.code.toByte())   // tvrdí 63 B jazyka, má 2
        try { ColdcardNfc.textPayload(p) } catch (e: Exception) { /* ok – chytí ColdcardImportDialog */ }
    }

    /**
     * HLÍDACÍ (E8): ze štítku se bere hotová transakce přednostně, i když je až za PSBT; vlastní nepodepsané
     * PSBT se ignoruje. Bezpečnost pak stojí na sameUnsigned (WalletCore.kt:623-635) – viz test níže v návrhu.
     * DNES: projde.
     */
    @Test fun signedFrom_prefersTxn_ignoresOwnPsbt() {
        val written = byteArrayOf(1, 2, 3)
        assertArrayEquals(byteArrayOf(9),
            ColdcardNfc.signedFrom(listOf("bitcoin.org:psbt" to byteArrayOf(4), "bitcoin.org:txn" to byteArrayOf(9)), written))
        assertNull(ColdcardNfc.signedFrom(listOf("bitcoin.org:psbt" to written.copyOf()), written))
        assertNull(ColdcardNfc.signedFrom(listOf("text" to byteArrayOf(1), "other" to byteArrayOf(2)), written))
    }

    // Návrh na doplnění do SendCheckTest (potřebuje Funded peněženku z FakeElectrum, proto jen popis):
    //  - broadcastSigned s cizí platnou transakcí (jiný výstup / jiná částka drobných / jiný locktime / jiná
    //    sequence) → IllegalStateException „NEODPOVÍDÁ“ a FakeElectrum nedostane transaction.broadcast.
    //  - broadcastSigned s PSBT, kde se liší jen pořadí výstupů → odmítnout (sameUnsigned porovnává podle indexu).
    //  - prepare("tb1q…", …) na mainnetu → IllegalArgumentException „Neplatná bitcoinová adresa“
    //    (dnes neověřeno testem; Address(…, NETWORK) WalletCore.kt:562).
}
