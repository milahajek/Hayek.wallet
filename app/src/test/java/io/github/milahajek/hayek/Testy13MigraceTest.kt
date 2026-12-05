package io.github.milahajek.hayek

// POZNÁMKA (1.30.7): testy pocházejí z ověřovací kontroly č. 25 (Claude Code). Nálezy C2, G1, G2, G3 jsou od verze
// 1.30.7 opravené, takže i testy NALEZ_* označené níže „SELŽE“ teď MAJÍ PROJÍT a hlídají, aby se chyby nevrátily.

import android.os.Build
import org.junit.Assert.*
import org.junit.Assume
import org.junit.Test
import java.security.KeyStoreException
import java.security.ProviderException

// ===========================================================================================
// KONTROLA 25 (ověření oprav ve verzi 1.30.6), bod 1 – PŘESUN KLÍČE (nálezy A, B, C ze zprávy 24).
// Stojí na modelu telefonu z Testy12Model.kt (čip s klíči + disk); soubor stačí zkopírovat mezi testy.
// Nic nespouští síť. Slova jsou veřejně známé zkušební věty BIP39.
//
// Proč tyto testy: převzatý test NALEZ_A_* po opravě prochází tou větví, kde je úložiště při dalším odemčení
// STÁLE plné (přesun se pak vůbec nezačne). Nezkouší větev, kterou oprava nově otevřela: úložiště se mezitím
// uvolní, kontrolní zápis projde a přesun pokračuje ze stavu „na disku nová generace, v paměti stará“.
//
// Očekávaný výsledek:
//   poDvouPoruchach_padKdekoli…            PROJDE – po dvou poruchách může proces skončit před kterýmkoli
//                                          krokem dalšího odemčení a peněženka se otevře.
//   poDvouPoruchach_tretiPorucha…          PROJDE – ani třetí porucha v kterémkoli kroku peněženku nezničí.
//   android11_zaznamOPresunu…              PROJDE (nebo se přeskočí, když nejde přepsat číslo verze Androidu).
//   NALEZ_C2_chybaStrongBoxuPriZapeceteni… SELŽE – vedlejší účinek opravy nálezu C: chvilková chyba StrongBoxu
//                                          při zapečetění slov potichu a natrvalo uloží klíč slov mimo StrongBox.
// ===========================================================================================
class Testy13MigraceTest : Testy12Base() {

    private val oldAlias = "seed_key_v1"
    private val newAlias = "seed_key_sb1"

    /** Starší instalace: klíč seed_key_v1 mimo StrongBox, slova a veřejné klíče uložené postaru. */
    private fun olderInstall(): Expect {
        chip.createKey(oldAlias, false)
        phone.legacyRecord(oldAlias, "seed", SEED)
        phone.legacyRecord(oldAlias, "pub_seed", PUB)
        phone.disk.raw { it["key_alias"] = oldAlias }
        return Expect(seed = SEED, extras = mapOf("pub_seed" to PUB))
    }

    /**
     * Dovede telefon do stavu po dvou poruchách z nálezu A (zpráva 24):
     *   zápis č. 1 = kontrolní zápis před přesunem (projde), zápis č. 2 = přesun (projde), hned po něm vyprší
     *   okno ověření (kontrolní čtení novým klíčem selže), zápis č. 3 = návrat (neprojde, plné úložiště).
     * Výsledek: na disku nová generace a jméno nového klíče, v paměti běžící aplikace stará generace, v čipu oba
     * klíče. Poruchy pak pominou. Vrací úložiště běžící aplikace.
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

    /** Po startu ze snímku [m]: otevře se, po dalším odemčení se otevře, po dalším restartu se otevře. */
    private fun assertSurvives(m: Snap, x: Expect, tag: String) {
        val s1 = phone.restartFrom(m)
        assertOpens(s1, x, "$tag – ${m.label} – první start")
        unlock(s1)
        assertOpens(s1, x, "$tag – ${m.label} – po dalším odemčení")
        assertOpens(phone.restart(), x, "$tag – ${m.label} – po dalším restartu")
    }

    /**
     * DOKAZUJE: po dvou poruchách (stav z nálezu A) se úložiště uvolní a uživatel aplikaci ve stejném běhu odemkne
     * znovu. Proces může skončit PŘED kterýmkoli krokem tohoto odemčení (kontrolní zápis, smazání zbylého nového
     * klíče, vytvoření nového, zápis, smazání starého) a peněženka se po startu otevře.
     * Ve verzi 1.30.5 by tento test selhal na okamžiku „po smazání nového klíče“ (disk na něj ještě odkazoval).
     * OČEKÁVÁM: projde.
     */
    @Test fun poDvouPoruchach_padKdekoliPriDalsimOdemceni_penezenkaSeOtevre() {
        assumeLevelsWork()
        val x = olderInstall()
        val s = afterTwoFaults()
        // Úprava ve verzi 1.30.7 (nález P1): ve stejném běhu aplikace se zbylý nový klíč už nemaže a přesun se
        // neopakuje; dokončí se až v pozdějším běhu, nejdřív za hodinu. Pády se ověřují v obou odemčeních.
        phone.snaps.clear(); phone.recording = true
        assertFalse("ve stejném běhu se přesun neopakuje", unlock(s))
        phone.recording = false
        assertTrue("zbylý nový klíč se ve stejném běhu nemaže", newAlias in chip.keys)
        assertOpens(s, x, "běžící aplikace po druhém odemčení")
        for (m in phone.snaps.toList() + phone.snapshot("po druhém odemčení")) assertSurvives(m, x, "po dvou poruchách")
        assertFalse("ani po restartu dřív než za hodinu", unlock(phone.restart()))
        val s2 = later()
        phone.snaps.clear(); phone.recording = true
        val moved = unlock(s2)
        phone.recording = false
        val moments = phone.snaps.toList() + phone.snapshot("po dokončení")
        assertTrue("pozdější odemčení má přesun dokončit", moved)
        assertTrue("čekám aspoň 4 kroky měnící stav, je jich ${moments.size}", moments.size >= 4)
        assertOpens(s2, x, "běžící aplikace po dokončeném přesunu")
        for (m in moments) assertSurvives(m, x, "po dvou poruchách, pozdější přesun")
    }

    /**
     * DOKAZUJE: po dvou poruchách přijde při dalším odemčení TŘETÍ porucha – kterákoli ze šesti druhů, od
     * kteréhokoli kroku. Ověřuje se:
     *   a) běžící aplikace dál čte všechna tajemství,
     *   b) po pozdějším úspěšném zápisu jiného údaje a restartu se peněženka otevře,
     *   c) po pádu před kterýmkoli krokem toho poruchového odemčení se peněženka otevře.
     * OČEKÁVÁM: projde. Selhání vypíše druh poruchy a krok – to by byla posloupnost tří poruch, po které
     * peněženka nejde otevřít.
     */
    @Test fun poDvouPoruchach_tretiPoruchaVKteremkoliKroku_penezenkuNeznici() {
        assumeLevelsWork()
        var x = olderInstall()
        var s = afterTwoFaults()
        val e0 = phone.events
        unlock(s)
        val steps = phone.events - e0
        assertTrue("čekám aspoň 5 událostí druhého odemčení, je jich $steps", steps >= 5)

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
            val tag = "třetí porucha: $name od kroku $k"
            phone.reset()
            x = olderInstall()
            s = afterTwoFaults()
            val base = phone.events
            phone.snaps.clear(); phone.recording = true
            phone.trap = { i, _ -> if (i - base == k) on() }
            unlock(s)
            phone.recording = false; phone.trap = null
            val moments = phone.snaps.toList() + phone.snapshot("po doběhnutí poruchového odemčení")
            chip.clearFaults(); chip.hasStrongBox = true; phone.disk.failWrites = false
            // a) stejný proces
            assertOpens(s, x, "$tag – běžící aplikace")
            // b) pozdější úspěšný zápis uloží celou paměť; pak restart
            s.sealError = null
            assertOpens(phone.restart(), x, "$tag – po dalším zápisu a restartu")
            // c) pád před kterýmkoli krokem
            for (m in moments) assertSurvives(m, x, tag)
            runs++
        }
        assertTrue(runs >= 30)
    }

    /**
     * Bod 1 B – záznam „sb_alias“ (Android 11 neumí zjistit, že je klíč ve StrongBoxu, proto si to aplikace píše).
     * DOKAZUJE na Androidu 11:
     *   1. nová instalace: klíč vznikne rovnou ve StrongBoxu, ale záznam o tom ještě není → první další odemčení
     *      ho JEDNOU zbytečně přesune (neškodné, jen se ukáže hláška o přesunu) a pak už ne,
     *   2. po neúspěšném přesunu s úspěšným návratem záznam netvrdí StrongBox o starém klíči a příští odemčení
     *      přesun zopakuje,
     *   3. po „smazat vše“ záznam nezůstane.
     * OČEKÁVÁM: projde. Kdyby prostředí nedovolilo přepsat číslo verze Androidu, test se přeskočí.
     */
    @Test fun android11_zaznamOPresunuJePravdivy() {
        assumeLevelsWork()
        val real = Build.VERSION.SDK_INT
        try {
            runCatching { org.robolectric.util.ReflectionHelpers.setStaticField(Build.VERSION::class.java, "SDK_INT", 30) }
            Assume.assumeTrue("číslo verze Androidu se nepodařilo přepsat", Build.VERSION.SDK_INT == 30)

            // 1. nová instalace
            val s = phone.store()
            s.saveSeed(SEED); s.saveExtra("pub_seed", PUB)
            val x = Expect(seed = SEED, extras = mapOf("pub_seed" to PUB))
            assertTrue("klíč nové instalace vznikl ve StrongBoxu", chip.keys.getValue(newAlias).strongBox)
            val moves = (1..4).map { unlock(phone.restart()) }
            assertEquals("jeden přesun navíc, pak už žádný", listOf(true, false, false, false), moves)
            assertEquals("STRONGBOX", phone.restart().keyLevel())
            assertOpens(phone.restart(), x, "nová instalace po čtyřech odemčeních")

            // 3. smazat vše
            phone.restart().wipe()
            assertFalse("po smazání nesmí záznam o přesunu zůstat", phone.disk.disk.containsKey("sb_alias"))
            assertTrue("po smazání nesmí zůstat žádný klíč k datům", chip.seedKeys().isEmpty())

            // 2. neúspěšný přesun s úspěšným návratem
            phone.reset()
            val y = olderInstall()
            val t = phone.restart()
            t.ensureBioCanary()
            var writes = 0
            phone.trap = { _, e -> if (e.startsWith("write:") && ++writes == 2) chip.authenticated = false }
            assertFalse(runCatching { t.migrateToStrongBox(true) }.getOrDefault(false))
            phone.trap = null; chip.clearFaults()
            assertNotEquals("po návratu nesmí záznam tvrdit StrongBox", "STRONGBOX", t.keyLevel())
            assertFalse(phone.disk.disk.containsKey("sb_alias"))
            assertOpens(t, y, "po návratu")
            assertFalse("hned po restartu se přesun ještě neopakuje (1.30.7)", unlock(phone.restart()))
            assertTrue("o dvě hodiny později se přesun zopakuje", unlock(later()))
            assertEquals(listOf(false, false), (1..2).map { unlock(phone.restart()) })
            assertOpens(phone.restart(), y, "po zopakovaném přesunu")
        } finally {
            runCatching { org.robolectric.util.ReflectionHelpers.setStaticField(Build.VERSION::class.java, "SDK_INT", real) }
        }
    }

    /**
     * NÁLEZ C2 (vedlejší účinek opravy nálezu C) – SecureStore.kt:351–354, signKey(create = true).
     * Postup:
     *   1. Telefon má StrongBox, peněženka existuje, klíč k datům je ve StrongBoxu.
     *   2. Uživatel ťukne na „Zamknout slova do čipu“. StrongBox právě v tu chvíli jednou ohlásí chybu
     *      (jinou než „StrongBox není“).
     *   3. Verze 1.30.5: zapečetění selže, v Nastavení je vidět chyba, dá se zkusit znovu.
     *      Verze 1.30.6: klíč slov se potichu vytvoří mimo StrongBox (v TEE) a slova se zapečetí jím. Nikde se to
     *      neukáže (signKeyLevel() aplikace nikde nevolá) a tento klíč se – na rozdíl od klíče k datům – později
     *      do StrongBoxu nepřesouvá. Zůstane tak, dokud se peněženka nesmaže a neobnoví.
     * DOKAZUJE: po takové chybě je zapečetění „úspěšné“ a klíč slov není ve StrongBoxu.
     * OČEKÁVÁM: SELŽE. Nic se neztratí (slova jdou číst – to ověřuje první kontrola); jde o slabší uložení, než
     * jaké telefon umí. Po opravě (u klíče slov na telefonu se StrongBoxem náhradní cestu nepoužít, nebo ji
     * aspoň ohlásit) má projít.
     */
    @Test fun NALEZ_C2_chybaStrongBoxuPriZapeceteni_klicSlovSkonciMimoStrongBox() {
        val s = phone.store()
        s.saveSeed(SEED)
        assertTrue("klíč k datům je ve StrongBoxu", chip.keys.getValue(newAlias).strongBox)
        chip.strongBoxError = { ProviderException("model: chvilková chyba čipu") }
        val r = runCatching { sealFirstTime(s, mapOf("seed" to SEED)) }
        chip.clearFaults()
        val x = if (r.isSuccess) Expect(sealed = mapOf("seed" to SEED)) else Expect(seed = SEED)
        assertOpens(s, x, "po pokusu o zapečetění")
        assertOpens(phone.restart(), x, "po pokusu o zapečetění a restartu")
        assertTrue(
            "NÁLEZ C2 – slova jsou zapečetěná klíčem mimo StrongBox, ačkoli telefon StrongBox má, a nikdo se to nedozví",
            r.isFailure || chip.keys.getValue("sign_key_v1").strongBox
        )
    }
}
