package io.github.milahajek.hayek

// POZNÁMKA (1.30.8): testy pocházejí z ověřovací kontroly č. 26 (Claude Code). Nálezy N1, N2, N3 jsou od verze 1.30.8
// opravené, takže i testy NALEZ_* označené níže „SELŽE“ teď MAJÍ PROJÍT a hlídají, aby se chyby nevrátily.

import org.junit.Assert.*
import org.junit.Test
import java.security.KeyStoreException
import java.security.ProviderException

// ===========================================================================================
// KONTROLA 26 (zadání 14, ověření verze 1.30.7), bod 1 – PŘESUN KLÍČE PO OPRAVĚ NÁLEZU P1.
// Stojí na modelu telefonu z Testy12Model.kt (čip s klíči + disk, hodiny nowMs a later()); soubor stačí
// zkopírovat do app/src/test/java/io/github/milahajek/hayek/. Nic nespouští síť. Slova jsou veřejně známé
// zkušební věty BIP39. TESTY NIKDO NESPUSTIL – výsledky níže jsou očekávání.
//
// „Návrat souboru“ = krátce po zápisu telefon natvrdo ztratí napájení a po zapnutí je na disku PŘEDCHOZÍ podoba
// souboru s tajemstvími; klíče v čipu zůstanou tak, jak byly ve chvíli výpadku (nález P1 ze zprávy 25).
//
// Očekávaný výsledek:
//   navratSouboruPoKazdemKroku_…        PROJDE – hlavní důkaz: po kterémkoli kroku přesunu (první přesun, další
//                                       odemčení po dvou poruchách, pozdější zopakovaný přesun) se může vrátit
//                                       předchozí podoba souboru a peněženka se otevře, hned i později.
//   tretiPoruchaPriPozdejsimPresunu_…   PROJDE – vrací dosah převzatému testu poDvouPoruchach_tretiPorucha…,
//                                       který po změně pravidel zkouší už jen krátkou cestu (viz zpráva 26).
//   NALEZ_N1_druhyObjektVeStejnemBehu_… SELŽE – pravidlo „klíč nevytvořil tento běh“ hlídá jen jeden objekt
//                                       úložiště; druhý objekt ve stejném běhu zbylý klíč smaže a návrat souboru
//                                       pak peněženku zamkne. Čtyři vzácné události za sebou – velmi nízká.
//   NALEZ_N2_casteOdemykaniOdkladaUklid SELŽE – hodina se počítá od POSLEDNÍHO pokusu, a každé odemčení je pokus:
//                                       kdo odemyká častěji než jednou za hodinu, tomu se přesun nedokončí.
//                                       Nic se neztratí, jen klíč zůstává mimo StrongBox. Drobnost.
// ===========================================================================================
class Testy15MigraceTest : Testy12Base() {

    private val oldAlias = "seed_key_v1"
    private val newAlias = "seed_key_sb1"
    private val HOUR = 60 * 60 * 1000L

    /** Starší instalace: klíč seed_key_v1 mimo StrongBox, slova a veřejné klíče uložené postaru. */
    private fun olderInstall(): Expect {
        chip.createKey(oldAlias, false)
        phone.legacyRecord(oldAlias, "seed", SEED)
        phone.legacyRecord(oldAlias, "pub_seed", PUB)
        phone.disk.raw { it["key_alias"] = oldAlias }
        return Expect(seed = SEED, extras = mapOf("pub_seed" to PUB))
    }

    /**
     * Stav po dvou poruchách (opsáno z Testy13MigraceTest): přesun se zapíše, kontrolní čtení selže (vypršelo okno
     * ověření), návrat se nezapíše (plné úložiště). Na disku nová generace, v paměti stará, v čipu oba klíče.
     */
    private fun afterTwoFaults(): SecureStore {
        val s = phone.restart()
        s.ensureBioCanary()
        var writes = 0
        phone.trap = { _, e ->
            if (e.startsWith("write:")) {
                writes++
                if (writes == 2) chip.authenticated = false
                if (writes == 3) phone.disk.failWrites = true
            }
        }
        assertFalse(runCatching { s.migrateToStrongBox(true) }.getOrDefault(false))
        phone.trap = null
        assertEquals("příprava: na disku je nová generace", newAlias, phone.disk.disk["key_alias"])
        assertEquals("příprava: paměť běžící aplikace má starou generaci", oldAlias, phone.disk.mem["key_alias"])
        assertTrue("příprava: oba klíče existují", chip.keys.keys.containsAll(listOf(oldAlias, newAlias)))
        chip.clearFaults(); phone.disk.failWrites = false
        return s
    }

    /** Odemčení se záznamem: snímek stavu před každým krokem, který něco mění, a jeden na konci. */
    private fun recordUnlock(s: SecureStore): Pair<Boolean, List<Snap>> {
        phone.snaps.clear(); phone.recording = true
        val moved = unlock(s)
        phone.recording = false
        return moved to (phone.snaps.toList() + phone.snapshot("po doběhnutí odemčení"))
    }

    /**
     * Po startu ze stavu [m]: otevře se, po odemčení se otevře, po restartu se otevře – a totéž ještě dvakrát
     * vždy o dvě hodiny později (to už běží úklid zbylého klíče a zopakovaný přesun).
     */
    private fun assertSurvives(m: Snap, x: Expect, tag: String) {
        val s1 = phone.restartFrom(m)
        assertOpens(s1, x, "$tag – ${m.label} – první start")
        unlock(s1)
        assertOpens(s1, x, "$tag – ${m.label} – po odemčení")
        assertOpens(phone.restart(), x, "$tag – ${m.label} – po restartu")
        repeat(2) { n ->
            val l = later()
            unlock(l)
            assertOpens(l, x, "$tag – ${m.label} – o ${2 * (n + 1)} hodiny později, po odemčení")
        }
        assertOpens(phone.restart(), x, "$tag – ${m.label} – na konci")
    }

    /**
     * Ke každému okamžiku přidá variantu „na disk se vrátila předchozí podoba souboru“: klíče jako v tom
     * okamžiku, disk jako před posledním zápisem, který ho změnil. Vrací počet prověřených variant.
     */
    private fun revertChecks(moments: List<Snap>, x: Expect, tag: String): Int {
        var n = 0
        for (j in moments.indices) {
            val i = (j - 1 downTo 0).firstOrNull { moments[it].disk != moments[j].disk } ?: continue
            val m = Snap(
                "${moments[j].label} + NÁVRAT SOUBORU do stavu „${moments[i].label}“", moments[i].disk, moments[j].keys
            )
            assertSurvives(m, x, tag)
            n++
        }
        return n
    }

    /**
     * DOKAZUJE (hlavní otázka zadání 14, bod 1): ve čtyřech situacích se po kterémkoli kroku odemčení může na disk
     * vrátit předchozí podoba souboru – a i bez návratu může proces skončit před kterýmkoli krokem – a peněženka
     * se otevře hned, po dalším odemčení, po restartu i o dvě a čtyři hodiny později:
     *   A) první přesun starší instalace,
     *   B) další odemčení ve stejném běhu po dvou poruchách (na disku nová generace, v paměti stará),
     *   C) pozdější běh po dvou poruchách: úklid zbylého nového klíče a zopakovaný přesun,
     *   D) pozdější běh po přesunu, jehož kontrolní čtení selhalo a návrat se ZAPSAL.
     * OČEKÁVÁM: projde. Selhání vypíše situaci a krok – to by byla posloupnost, po které peněženka nejde otevřít.
     */
    @Test fun navratSouboruPoKazdemKroku_penezenkaSeOtevre() {
        assumeLevelsWork()
        var checked = 0

        // A) první přesun
        var x = olderInstall()
        var (moved, moments) = recordUnlock(phone.restart())
        assertTrue("A: první přesun má proběhnout", moved)
        for (m in moments) assertSurvives(m, x, "A bez návratu")
        checked += revertChecks(moments, x, "A")

        // B) po dvou poruchách, stejný běh
        phone.reset(); x = olderInstall()
        recordUnlock(afterTwoFaults()).let { moved = it.first; moments = it.second }
        assertFalse("B: ve stejném běhu se přesun neopakuje", moved)
        for (m in moments) assertSurvives(m, x, "B bez návratu")
        checked += revertChecks(moments, x, "B")

        // C) po dvou poruchách, pozdější běh
        phone.reset(); x = olderInstall()
        unlock(afterTwoFaults())
        recordUnlock(later()).let { moved = it.first; moments = it.second }
        assertTrue("C: pozdější běh má přesun dokončit", moved)
        assertTrue("C: čekám aspoň 4 kroky měnící stav, je jich ${moments.size}", moments.size >= 4)
        for (m in moments) assertSurvives(m, x, "C bez návratu")
        checked += revertChecks(moments, x, "C")

        // D) kontrolní čtení selže, návrat se zapíše; pozdější běh
        phone.reset(); x = olderInstall()
        val t = phone.restart()
        t.ensureBioCanary()
        var writes = 0
        phone.trap = { _, e -> if (e.startsWith("write:") && ++writes == 2) chip.authenticated = false }
        assertFalse(runCatching { t.migrateToStrongBox(true) }.getOrDefault(false))
        phone.trap = null; chip.clearFaults()
        assertTrue("D: nový klíč po návratu zůstává", newAlias in chip.keys)
        recordUnlock(later()).let { moved = it.first; moments = it.second }
        assertTrue("D: pozdější běh má přesun dokončit", moved)
        for (m in moments) assertSurvives(m, x, "D bez návratu")
        checked += revertChecks(moments, x, "D")

        assertTrue("čekám aspoň 10 prověřených návratů souboru, je jich $checked", checked >= 10)
    }

    /**
     * DOKAZUJE: po dvou poruchách přijde TŘETÍ porucha až při pozdějším (zopakovaném) přesunu – kterákoli ze šesti
     * druhů, od kteréhokoli kroku. Ověřuje se totéž co v Testy13MigraceTest.poDvouPoruchach_tretiPorucha…:
     * běžící aplikace čte, po dalším zápisu a restartu se otevře, po pádu před kterýmkoli krokem se otevře.
     * Proč nový test: převzatý test pouští třetí poruchu do odemčení ve STEJNÉM běhu, a to od verze 1.30.7 skončí
     * hned po kontrolním zápisu (nic se nemaže, nevytváří ani nepřepisuje). Mazání zbytku, nový klíč a zápis nové
     * generace teď běží až tady.
     * OČEKÁVÁM: projde.
     */
    @Test fun tretiPoruchaPriPozdejsimPresunu_penezenkuNeznici() {
        assumeLevelsWork()
        var x = olderInstall()
        unlock(afterTwoFaults())
        var s = later()
        val e0 = phone.events
        assertTrue("příprava: pozdější běh bez poruchy přesun dokončí", unlock(s))
        val steps = phone.events - e0
        assertTrue("čekám aspoň 8 událostí pozdějšího odemčení, je jich $steps", steps >= 8)

        val faults: List<Pair<String, () -> Unit>> = listOf(
            "úložiště odmítá zápis" to { phone.disk.failWrites = true },
            "čip neumí použít nový klíč" to { chip.broken += newAlias },
            "vypršelo 60s okno po ověření" to { chip.authenticated = false },
            "StrongBox klíč nevytvoří (StrongBoxUnavailableException)" to { chip.hasStrongBox = false },
            "StrongBox ohlásí jinou chybu (ProviderException)" to {
                chip.strongBoxError = { ProviderException("model: Keystore key generation failed") }
            },
            "čip odmítne smazat klíč (KeyStoreException)" to { chip.deleteError = { KeyStoreException("model") } },
        )
        var runs = 0
        for ((name, on) in faults) for (k in 1..steps) {
            val tag = "třetí porucha při pozdějším přesunu: $name od kroku $k"
            phone.reset()
            x = olderInstall()
            unlock(afterTwoFaults())
            s = later()
            val base = phone.events
            phone.snaps.clear(); phone.recording = true
            phone.trap = { i, _ -> if (i - base == k) on() }
            unlock(s)
            phone.recording = false; phone.trap = null
            val moments = phone.snaps.toList() + phone.snapshot("po doběhnutí poruchového odemčení")
            chip.clearFaults(); chip.hasStrongBox = true; phone.disk.failWrites = false
            assertOpens(s, x, "$tag – běžící aplikace")
            s.sealError = null                                   // pozdější úspěšný zápis uloží celou paměť
            assertOpens(phone.restart(), x, "$tag – po dalším zápisu a restartu")
            for (m in moments) assertSurvives(m, x, tag)
            runs++
        }
        assertTrue(runs >= 48)
    }

    /**
     * NÁLEZ N1 – SecureStore.kt:147 (createdHere je vlastnost objektu) a :233–237.
     * Pravidlo (a) „zbytek nevytvořil tento běh aplikace“ platí jen pro objekt, který klíč vytvořil. V jednom běhu
     * může vzniknout druhý objekt úložiště (nový WalletViewModel po zavření a novém otevření okna aplikace).
     * Postup:
     *   1. Přesun se zapíše, kontrolní čtení selže, návrat se nezapíše (dvě poruchy). Disk: nová generace,
     *      paměť: stará, v čipu oba klíče. Objekt č. 1 si pamatuje, že nový klíč vytvořil, a nemaže ho.
     *   2. Aplikace běží dál. Za dvě hodiny vznikne objekt č. 2 (stejný běh, stejná paměť) a odemkne se.
     *      Kontrolní zápis projde (disk = stará generace), pravidla (a), (b), (c) jsou splněná → nový klíč se smaže.
     *   3. Do několika vteřin telefon natvrdo ztratí napájení a vrátí se předchozí podoba souboru – nová generace,
     *      zašifrovaná právě smazaným klíčem.
     * DOKAZUJE: po kroku 3 peněženka nejde otevřít.
     * OČEKÁVÁM: SELŽE (hláška „… NÁVRAT SOUBORU … PENĚŽENKA NEJDE OTEVŘÍT – KeyLostException“). Po opravě
     * (pamatovat si vytvořené klíče pro celý běh aplikace, ne pro objekt) má projít.
     * Závažnost: velmi nízká – čtyři vzácné události za sebou (dvě poruchy, dvě hodiny bez ukončení aplikace a
     * nový objekt, výpadek napájení do vteřin po odemčení). Verze 1.30.6 byla v téže situaci zranitelná hned
     * při dalším odemčení, takže nejde o zhoršení.
     */
    @Test fun NALEZ_N1_druhyObjektVeStejnemBehu_smazeZbylyKlicANavratSouboruZamkne() {
        assumeLevelsWork()
        val x = olderInstall()
        afterTwoFaults()
        nowMs += 2 * HOUR
        val second = phone.store()                               // druhý objekt, stejný běh aplikace
        val (_, moments) = recordUnlock(second)
        revertChecks(moments, x, "NÁLEZ N1 – druhý objekt úložiště ve stejném běhu")
    }

    /**
     * NÁLEZ N2 – SecureStore.kt:228–229 a :234: čas posledního pokusu se přepisuje při KAŽDÉM odemčení, i když
     * se přesun jen odkládá. Podmínka „od posledního pokusu uplynula hodina“ se tak splní jen tomu, kdo aspoň
     * jednou nechá mezi dvěma odemčeními hodinovou pauzu.
     * Postup: v telefonu leží zbylý nový klíč (po nepovedeném pokusu nebo po návratu souboru). Uživatel aplikaci
     * odemyká každých 30 minut, pokaždé v novém běhu, šest hodin.
     * DOKAZUJE: přesun se za tu dobu nedokončí ani jednou (kontrola nahoře: po jediné pauze 61 minut ano).
     * OČEKÁVÁM: SELŽE. Nic se neztratí a peněženka se pokaždé otevře – klíč jen zůstává mimo StrongBox déle, než
     * je potřeba; u běžného uživatele to vyřeší první noc. Po opravě (počítat hodinu od PRVNÍHO odloženého pokusu,
     * tedy čas při odkladu nepřepisovat) má projít.
     */
    @Test fun NALEZ_N2_casteOdemykaniOdkladaUklid() {
        assumeLevelsWork()
        // Kontrola: jedna pauza delší než hodina stačí.
        var x = olderInstall()
        chip.createKey(newAlias, true)                           // zbytek po dřívějším pokusu
        assertFalse(unlock(phone.restart()))
        nowMs += 61 * 60 * 1000L
        assertTrue("kontrola: po pauze 61 minut se přesun dokončí", unlock(phone.restart()))

        phone.reset()
        x = olderInstall()
        chip.createKey(newAlias, true)
        var moved = false
        repeat(12) {
            nowMs += HOUR / 2
            val s = phone.restart()
            if (unlock(s)) moved = true
            assertOpens(s, x, "odemčení č. ${it + 1}")
        }
        assertTrue(
            "NÁLEZ N2 – za šest hodin a dvanáct odemčení (každých 30 minut, vždy nový běh) se přesun do StrongBoxu " +
                "nedokončil; každé odemčení odpočet hodiny vynulovalo", moved
        )
    }
}
