package io.github.milahajek.hayek

// POZNÁMKA (1.30.6): testy pocházejí z kontroly s důkazy č. 24 (Claude Code). Nálezy A, B, C, E, F, G, H, I, J jsou od
// verze 1.30.6 opravené, takže i testy NALEZ_* označené níže „SELŽE“ teď MAJÍ PROJÍT a hlídají, aby se chyby nevrátily.

import android.os.Build
import org.junit.Assert.*
import org.junit.Assume
import org.junit.Test
import java.security.KeyStoreException
import java.security.ProviderException

// ===========================================================================================
// KONTROLA 24, část 1, body 1 a 2 – PŘESUN KLÍČE DO STRONGBOXU (SecureStore.migrateToStrongBox).
// Testy běží nad modelem telefonu z Testy12Model.kt (čip + disk). Kód peněženky se nemění.
//
// Otázka majitele: „Existuje posloupnost kroků, po které peněženka nejde otevřít, ačkoli před ní šla?“
//
// Očekávané výsledky:
//   stavy_*                          PROJDE  – každý výchozí stav staré instalace se po odemčení otevře.
//   pad_*                            PROJDE  – proces může skončit před kterýmkoli krokem a peněženka se otevře.
//   porucha_*                        PROJDE  – jedna porucha (zápis, čip, okno ověření) v kterémkoli kroku nevadí.
//   novyKlicTrvaleVadny_*            PROJDE  – trvale vadný nový klíč: peněženka dál jede na starém.
//   NALEZ_A_*                        SELŽE   – dvě poruchy po sobě + další odemčení: peněženka nejde otevřít.
//   NALEZ_B_*                        SELŽE   – na Androidu 11 se přesun opakuje při každém odemčení.
//   NALEZ_C_*                        SELŽE   – nová instalace: StrongBox ohlásí chybu jinak → peněženku nejde založit.
// „SELŽE“ = test je napsaný tak, jak se má peněženka chovat; dnešní kód to nesplňuje. Po opravě má projít.
// ===========================================================================================
class Testy12MigraceTest : Testy12Base() {

    /** Výchozí stav staré instalace. [alias] = jméno klíče, kterým jsou data zašifrovaná. */
    private inner class Case(val name: String, val alias: String, val migrates: Boolean, val build: () -> Expect)

    private fun old(
        alias: String, strongBox: Boolean, recordAlias: Boolean, seed: String?, extras: Map<String, String> = emptyMap()
    ) {
        chip.createKey(alias, strongBox)
        seed?.let { phone.legacyRecord(alias, "seed", it) }
        extras.forEach { (n, v) -> phone.legacyRecord(alias, n, v) }
        if (recordAlias) phone.disk.raw { it["key_alias"] = alias }
    }

    private fun cases(): List<Case> = listOf(
        Case("A: klíč seed_key_v1 mimo StrongBox, jméno klíče neuložené, slova postaru (instalace před 1.13.1)",
            "seed_key_v1", true) {
            old("seed_key_v1", false, false, SEED); Expect(seed = SEED)
        },
        Case("B: seed_key_v1 mimo StrongBox, jméno uložené, slova postaru + veřejné klíče + Lightning",
            "seed_key_v1", true) {
            old("seed_key_v1", false, true, SEED, mapOf("pub_seed" to PUB, LND_KEY to LND))
            Expect(seed = SEED, extras = mapOf("pub_seed" to PUB, LND_KEY to LND))
        },
        Case("C: seed_key_sb1 už ve StrongBoxu (nová instalace od 1.13.1 na telefonu se StrongBoxem)",
            "seed_key_sb1", false) {
            old("seed_key_sb1", true, true, SEED, mapOf("pub_seed" to PUB)); Expect(seed = SEED, extras = mapOf("pub_seed" to PUB))
        },
        Case("D: seed_key_sb1 mimo StrongBox (StrongBox při založení nebyl k dispozici)", "seed_key_sb1", true) {
            old("seed_key_sb1", false, true, SEED, mapOf("wallet_w2" to WATCH))
            Expect(seed = SEED, extras = mapOf("wallet_w2" to WATCH))
        },
        Case("E: seed_key_sb2 mimo StrongBox (druhé kolo přesunu, viz Android 11)", "seed_key_sb2", true) {
            old("seed_key_sb2", false, true, SEED, mapOf("pub_seed" to PUB)); Expect(seed = SEED, extras = mapOf("pub_seed" to PUB))
        },
        Case("F: slova zapečetěná (s2_seed + s2_dek), postaru zůstaly jen veřejné klíče", "seed_key_v1", true) {
            old("seed_key_v1", false, true, SEED, mapOf("pub_seed" to PUB))
            sealFirstTime(phone.store(), mapOf("seed" to SEED))
            Expect(extras = mapOf("pub_seed" to PUB), sealed = mapOf("seed" to SEED))
        },
        Case("G: smíšený stav – první peněženka postaru, druhá zapečetěná, třetí sledovací, Lightning, " +
            "rozpracovaný klíč s2_dek_p, plán smazání", "seed_key_v1", true) {
            old("seed_key_v1", false, true, SEED, mapOf(
                "pub_seed" to PUB, "wallet_w2" to SEED2, "pub_wallet_w2" to PUB2, "wallet_w3" to WATCH, LND_KEY to LND,
                "wallet_w9" to SEED3,
            ))
            val s = phone.store()
            sealFirstTime(s, mapOf("wallet_w2" to SEED2))
            // zbytek po přerušeném pokusu o zapečetění a po přerušeném mazání peněženky w9
            phone.disk.raw { it["s2_dek_p"] = "AAAA"; it["s2_dek_p_iv"] = "AAAA"; it["pending_removal"] = setOf("wallet_w9") }
            Expect(seed = SEED, extras = mapOf("pub_seed" to PUB, "pub_wallet_w2" to PUB2, "wallet_w3" to WATCH, LND_KEY to LND),
                sealed = mapOf("wallet_w2" to SEED2))
        },
        Case("H: jako A, ale v čipu navíc zbyl nepoužitý klíč seed_key_sb1 po přerušeném přesunu", "seed_key_v1", true) {
            old("seed_key_v1", false, false, SEED); chip.createKey("seed_key_sb1", true); Expect(seed = SEED)
        },
        Case("I: první peněženka je sledovací (bez slov), klíč mimo StrongBox", "seed_key_sb1", true) {
            old("seed_key_sb1", false, true, WATCH); Expect(seed = WATCH)
        },
    )

    private fun target(alias: String) = if (alias == "seed_key_sb1") "seed_key_sb2" else "seed_key_sb1"

    // ------------------------------------------------------------------ bod 1: výchozí stavy

    /**
     * DOKAZUJE: každý výchozí stav úložiště se po odemčení (unlocked → migrateToStrongBox) otevře, ve stejném
     * procesu i po restartu; kde se má klíč přesunout, skončí ve StrongBoxu, starý klíč zmizí a přesun se neopakuje.
     * OČEKÁVÁM: projde. Selhání = existuje výchozí stav, který aktualizace poškodí.
     */
    @Test fun stavy_kazdyVychoziStavSePoOdemceniOtevre() {
        assumeLevelsWork()
        for (c in cases()) {
            phone.reset()
            val x = c.build()
            val s = phone.restart()
            assertOpens(s, x, "${c.name} – před odemčením")
            // Úprava ve verzi 1.30.7 (nález P1): zbytek cizího pokusu (stav H) se uklízí nejdřív za hodinu a v jiném
            // běhu aplikace – první odemčení proto nic nepřesune, přesun proběhne až potom.
            val delayed = c.name.startsWith("H:")
            assertEquals("${c.name} – přesun klíče", c.migrates && !delayed, unlock(s))
            assertOpens(s, x, "${c.name} – po odemčení, stejný proces")
            if (delayed) {
                assertFalse("${c.name} – ani hned po restartu", unlock(phone.restart()))
                assertTrue("${c.name} – o dvě hodiny později se přesune", unlock(later()))
            }
            val s2 = phone.restart()
            assertOpens(s2, x, "${c.name} – po restartu")
            assertEquals("${c.name} – klíč má být ve StrongBoxu", "STRONGBOX", s2.keyLevel())
            // Úprava ve verzi 1.30.7 (nález P1): starý klíč se po přesunu záměrně nemaže.
            assertTrue("${c.name} – v čipu smí být nejvýš starý a nový klíč", chip.seedKeys().size <= 2)
            if (c.migrates) assertTrue("${c.name} – starý klíč zůstává jako pojistka", c.alias in chip.keys)
            assertFalse("${c.name} – přesun se nesmí opakovat", unlock(s2))
            assertOpens(phone.restart(), x, "${c.name} – po druhém odemčení a restartu")
        }
    }

    /** DOKAZUJE: prázdná aplikace (žádná peněženka) při odemčení nic nevytváří ani nepřesouvá. OČEKÁVÁM: projde. */
    @Test fun stavy_bezPenezenkySeNicNedeje() {
        val s = phone.store()
        assertFalse(s.migrateToStrongBox(true))
        assertTrue("žádný klíč k datům nemá vzniknout", chip.seedKeys().isEmpty())
    }

    /**
     * DOKAZUJE: telefon bez StrongBoxu se o přesun vůbec nepokusí a StrongBox ohlášený systémem, který klíč
     * přesto nevytvoří (StrongBoxUnavailableException), nic nezmění. OČEKÁVÁM: projde.
     */
    @Test fun stavy_telefonBezStrongBoxuNicNemeni() {
        old("seed_key_v1", false, true, SEED, mapOf("pub_seed" to PUB))
        val x = Expect(seed = SEED, extras = mapOf("pub_seed" to PUB))
        val before = phone.snapshot("před")
        assertFalse(unlock(phone.restart(), hasStrongBox = false))
        chip.hasStrongBox = false
        assertFalse(unlock(phone.restart(), hasStrongBox = true))
        // Úprava po opravě nálezu A (1.30.6): „mig_check“ je pomocný záznam kontrolního zápisu před přesunem.
        val skip = setOf("bio_seen", "mig_check", "mig_since")
        assertEquals("záznamy na disku se nesmí změnit", before.disk.filterKeys { it !in skip }, phone.disk.disk.filterKeys { it !in skip })
        assertEquals(listOf("seed_key_v1"), chip.seedKeys())
        assertOpens(phone.restart(), x, "po restartu")
    }

    /**
     * DOKAZUJE: když klíč k datům v čipu chybí (Android ho smazal), přesun nic nepřepíše a nevytvoří „náhradní“
     * klíč, který by chybu zamaskoval. OČEKÁVÁM: projde.
     */
    @Test fun stavy_chybejiciKlicSeNenahradiNovym() {
        old("seed_key_v1", false, true, SEED)
        chip.keys.remove("seed_key_v1")
        val before = phone.snapshot("před")
        val s = phone.restart()
        assertFalse(unlock(s))
        assertTrue(s.keyUnusable())
        assertEquals(before.disk.filterKeys { it != "bio_seen" }, phone.disk.disk.filterKeys { it != "bio_seen" })
        assertTrue("nesmí vzniknout žádný klíč k datům", chip.seedKeys().isEmpty())
    }

    // ------------------------------------------------------------------ bod 2: pád v kterémkoli kroku

    /**
     * DOKAZUJE: proces může skončit (pád, vybitá baterie, Android aplikaci ukončí) PŘED kterýmkoli krokem
     * odemčení s přesunem klíče – před každým zápisem, vytvořením i smazáním klíče – a po novém startu se
     * peněženka otevře, přesun se dokončí a otevře se i po dalším restartu.
     * OČEKÁVÁM: projde. Selhání vypíše stav a krok, po kterém peněženka nejde otevřít.
     */
    @Test fun pad_vKteremkoliKrokuPresunuSePenezenkaZnovuOtevre() {
        assumeLevelsWork()
        var checked = 0
        for (c in cases().filter { it.migrates }) {
            phone.reset()
            val x = c.build()
            var s = phone.restart()
            if (c.name.startsWith("H:")) {      // viz stavy_*: zbytek cizího pokusu se uklízí až později
                assertFalse(unlock(s)); assertOpens(s, x, "${c.name} – odložený přesun"); s = later()
            }
            phone.recording = true
            assertTrue("${c.name}: přesun má proběhnout", unlock(s))
            phone.recording = false
            val moments = phone.snaps.toList() + phone.snapshot("po dokončení")
            assertTrue("${c.name}: čekám aspoň 4 kroky měnící stav, je jich ${moments.size}", moments.size >= 4)
            for (m in moments) {
                val s1 = phone.restartFrom(m)
                assertOpens(s1, x, "${c.name} – ${m.label} – první start")
                unlock(s1)
                assertOpens(s1, x, "${c.name} – ${m.label} – po dalším odemčení")
                assertOpens(phone.restart(), x, "${c.name} – ${m.label} – po dalším restartu")
                checked++
            }
        }
        assertTrue(checked > 30)
    }

    // ------------------------------------------------------------------ bod 2: jedna porucha v kterémkoli kroku

    private inner class Fault(val name: String, val on: (String) -> Unit)

    private fun faults() = listOf(
        Fault("úložiště odmítá zápis") { phone.disk.failWrites = true },
        Fault("čip neumí použít NOVÝ klíč") { t -> chip.broken += t },
        Fault("vypršelo 60s okno po ověření") { chip.authenticated = false },
        Fault("StrongBox klíč nevytvoří (StrongBoxUnavailableException)") { chip.hasStrongBox = false },
        Fault("StrongBox ohlásí jinou chybu (ProviderException)") {
            chip.strongBoxError = { ProviderException("model: Keystore key generation failed") }
        },
        Fault("čip odmítne smazat klíč (KeyStoreException)") { chip.deleteError = { KeyStoreException("model") } },
    )

    /**
     * DOKAZUJE: JEDNA porucha, která začne v kterémkoli kroku odemčení a trvá do jeho konce, peněženku nezničí.
     * Zkouší se každý stav × každý druh poruchy × každý krok. Po poruše se ověří:
     *   a) běžící aplikace dál čte všechna tajemství,
     *   b) po pozdějším úspěšném zápisu jiného údaje a restartu se peněženka otevře,
     *   c) po pádu před kterýmkoli krokem poruchového běhu se peněženka otevře, přesun dokončí a otevře znovu.
     * Poruchy jsou přechodné (po restartu pominou); trvale vadný nový klíč má vlastní test níže.
     * OČEKÁVÁM: projde. Selhání vypíše přesnou kombinaci stav / porucha / krok.
     */
    @Test fun porucha_jednaVKteremkoliKrokuPenezenkuNeznici() {
        assumeLevelsWork()
        var runs = 0
        for (c in cases().filter { it.migrates }) {
            // kolik kroků má běh bez poruchy
            phone.reset(); c.build()
            val s0 = phone.restart(); val e0 = phone.events
            unlock(s0)
            val steps = phone.events - e0
            for (f in faults()) for (k in 1..steps) {
                val tag = "${c.name} | porucha: ${f.name} od kroku $k"
                phone.reset()
                val x = c.build()
                val s = phone.restart()
                val base = phone.events
                phone.recording = true
                phone.trap = { i, _ -> if (i - base == k) f.on(target(c.alias)) }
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
                for (m in moments) {
                    val s1 = phone.restartFrom(m)
                    assertOpens(s1, x, "$tag – ${m.label} – první start")
                    unlock(s1)
                    assertOpens(s1, x, "$tag – ${m.label} – po dalším odemčení")
                    assertOpens(phone.restart(), x, "$tag – ${m.label} – po dalším restartu")
                }
                runs++
            }
        }
        assertTrue(runs > 200)
    }

    /**
     * DOKAZUJE: nový klíč ve StrongBoxu je TRVALE vadný (vytvořit jde, použít ne). Peněženka musí zůstat na
     * starém klíči, a to i po libovolném počtu dalších odemčení a restartů.
     * OČEKÁVÁM: projde.
     */
    @Test fun novyKlicTrvaleVadny_penezenkaZustaneNaStaremKlici() {
        assumeLevelsWork()
        for (c in cases().filter { it.migrates }) {
            phone.reset()
            val x = c.build()
            var s = phone.restart()
            repeat(4) { round ->
                chip.broken += target(c.alias)
                assertFalse("${c.name}: přesun se nesmí tvářit jako hotový", unlock(s))
                assertOpens(s, x, "${c.name} – kolo $round, běžící aplikace")
                s = phone.store()                    // nový objekt úložiště, stejný proces
                assertOpens(s, x, "${c.name} – kolo $round, nový objekt úložiště")
                s = phone.restart()                  // restart; vada čipu trvá dál
                chip.broken += target(c.alias)
                assertOpens(s, x, "${c.name} – kolo $round, po restartu")
            }
            assertTrue("${c.name}: starý klíč musí zůstat", c.alias in chip.keys)
        }
    }

    // ------------------------------------------------------------------ NÁLEZ A

    /**
     * NÁLEZ A – SecureStore.kt:201 smaže klíč, který disk ještě potřebuje.
     * Postup (vše v jednom běhu aplikace, telefon má StrongBox a klíč ještě není v něm):
     *   1. Odemčení č. 1: přesun zapíše nové šifry a nové jméno klíče na disk (zápis projde).
     *   2. Kontrolní čtení novým klíčem selže (zde: vypršelo okno ověření; stejně poslouží chvilková chyba čipu).
     *   3. Návrat ke starému stavu se na disk nezapíše (plné úložiště). Kód na to pamatuje: v paměti má starý
     *      stav, nový klíč nechává být, protože „na disku může být nová generace“ (komentář u řádku 228).
     *   4. Odemčení č. 2 (o chvíli později, stejný proces): přesun začne znovu a HNED na řádku 201 nový klíč smaže.
     *      Zápis znovu neprojde (úložiště je pořád plné), takže na disku zůstává generace šifrovaná smazaným klíčem.
     *   5. Android aplikaci na pozadí ukončí. Po startu: na disku nové šifry + jméno klíče, který neexistuje.
     * DOKAZUJE: po kroku 5 peněženka nejde otevřít (KeyLostException) – jediná cesta je obnova z papírových slov.
     * OČEKÁVÁM: SELŽE na posledním řádku. Po opravě (nemazat nový klíč, dokud není jisté, že na něj disk
     * neodkazuje) má projít.
     */
    @Test fun NALEZ_A_dvePoruchyAPakDalsiOdemceni_penezenkaNejdeOtevrit() {
        assumeLevelsWork()
        old("seed_key_v1", false, true, SEED, mapOf("pub_seed" to PUB))
        val x = Expect(seed = SEED, extras = mapOf("pub_seed" to PUB))
        val s = phone.restart()
        s.ensureBioCanary()

        // Odemčení č. 1: první zápis přesunu projde, hned po něm vyprší okno ověření a úložiště se zaplní.
        var writes = 0
        phone.disk.onWrite = { _ ->
            writes++
            // Úprava po opravě nálezu A (1.30.6): zápis č. 1 je nově kontrolní zápis před přesunem, vlastní
            // zápis přesunu je č. 2 a návrat č. 3. Scénář je jinak stejný.
            if (writes == 2) chip.authenticated = false
            if (writes == 3) phone.disk.failWrites = true
        }
        assertFalse(runCatching { s.migrateToStrongBox(true) }.getOrDefault(false))
        assertEquals("na disku je teď nová generace", "seed_key_sb1", phone.disk.disk["key_alias"])
        assertEquals("paměť běžící aplikace má starou generaci", "seed_key_v1", phone.disk.mem["key_alias"])
        assertTrue("oba klíče existují", chip.keys.keys.containsAll(listOf("seed_key_v1", "seed_key_sb1")))
        chip.authenticated = true
        assertOpens(s, x, "po odemčení č. 1 (běžící aplikace)")

        // Odemčení č. 2 ve stejném procesu; úložiště je stále plné.
        assertFalse(runCatching { s.migrateToStrongBox(true) }.getOrDefault(false))
        assertOpens(s, x, "po odemčení č. 2 (běžící aplikace)")

        // Android proces ukončí; úložiště mezitím může být zase v pořádku – nepomůže to.
        val after = phone.restart()
        assertOpens(after, x, "NÁLEZ A – po ukončení procesu")
    }

    // ------------------------------------------------------------------ NÁLEZ B

    /**
     * NÁLEZ B – SecureStore.kt:187: na Androidu 11 (API 30) keyLevel() nikdy nevrátí „STRONGBOX“, takže podmínka
     * na řádku 197 přesun nikdy nezastaví. Telefon s Androidem 11 a StrongBoxem tak klíč přesouvá při KAŽDÉM
     * odemčení (střídavě seed_key_sb1 ↔ seed_key_sb2) a pokaždé ukáže hlášku o přesunu.
     * DOKAZUJE: druhé odemčení na API 30 klíč přesune znovu.
     * OČEKÁVÁM: SELŽE (druhý přesun proběhne). Samotná data se při tom neztratí – to ověřuje konec testu,
     * ke kterému se běh kvůli selhání nedostane; proto je stejná kontrola i v testu pad_* (stav E).
     * Kdyby prostředí nedovolilo přepsat číslo verze Androidu, test se přeskočí.
     */
    @Test fun NALEZ_B_android11_presunSeOpakujePriKazdemOdemceni() {
        assumeLevelsWork()
        val real = Build.VERSION.SDK_INT
        try {
            runCatching { org.robolectric.util.ReflectionHelpers.setStaticField(Build.VERSION::class.java, "SDK_INT", 30) }
            Assume.assumeTrue("číslo verze Androidu se nepodařilo přepsat", Build.VERSION.SDK_INT == 30)
            old("seed_key_v1", false, true, SEED)
            val x = Expect(seed = SEED)
            assertTrue("první odemčení: klíč se přesune do StrongBoxu", unlock(phone.restart()))
            assertTrue("klíč je ve StrongBoxu", chip.keys.getValue("seed_key_sb1").strongBox)
            val again = (1..3).map { unlock(phone.restart()) }
            assertEquals("NÁLEZ B – další odemčení už klíč přesouvat nemají", listOf(false, false, false), again)
            assertOpens(phone.restart(), x, "po opakovaných odemčeních")
        } finally {
            runCatching { org.robolectric.util.ReflectionHelpers.setStaticField(Build.VERSION::class.java, "SDK_INT", real) }
        }
    }

    // ------------------------------------------------------------------ NÁLEZ C a jiné druhy výjimek

    /**
     * NÁLEZ C – SecureStore.kt:162 (a stejně :327 u klíče pro zapečetění): náhradní cesta mimo StrongBox se
     * použije jen při StrongBoxUnavailableException. Když čip ohlásí potíž jinak (ProviderException – u některých
     * telefonů se to stává), NOVÁ instalace peněženku nezaloží vůbec, ačkoli by v běžné chráněné části procesoru
     * fungovala.
     * DOKAZUJE: saveSeed při takové chybě skončí výjimkou.
     * OČEKÁVÁM: SELŽE. Je to jen nefunkčnost: nic uloženého se neztratí (to hlídá druhá polovina testu a test níže).
     */
    @Test fun NALEZ_C_novaInstalace_jinaChybaStrongBoxuZnemozniZalozeni() {
        chip.strongBoxError = { ProviderException("model: Keystore key generation failed") }
        val s = phone.store()
        val r = runCatching { s.saveSeed(SEED) }
        assertTrue("po neúspěchu nesmí na disku zůstat nic napůl", r.isSuccess || !phone.disk.disk.containsKey("seed"))
        assertTrue("NÁLEZ C – peněženka se měla založit mimo StrongBox, místo toho: ${r.exceptionOrNull()}", r.isSuccess)
    }

    /**
     * DOKAZUJE: stejná „jiná“ chyba StrongBoxu u EXISTUJÍCÍ peněženky nic nepoškodí – přesun se prostě nekoná,
     * starý klíč i záznamy zůstávají, a zkouší se to při každém odemčení znovu.
     * OČEKÁVÁM: projde.
     */
    @Test fun jinaChybaStrongBoxu_existujiciPenezenkaFungujeDal() {
        assumeLevelsWork()
        old("seed_key_v1", false, true, SEED, mapOf("pub_seed" to PUB))
        val x = Expect(seed = SEED, extras = mapOf("pub_seed" to PUB))
        repeat(3) {
            val s = phone.restart()
            chip.strongBoxError = { ProviderException("model: Keystore key generation failed") }
            assertFalse(unlock(s))
            assertOpens(s, x, "běžící aplikace")
            assertEquals("TEE", s.keyLevel())
        }
        assertEquals(listOf("seed_key_v1"), chip.seedKeys())
        // Čip se umoudří: přesun doběhne normálně.
        val s = phone.restart()
        assertTrue(unlock(s))
        assertOpens(phone.restart(), x, "po opožděném přesunu")
    }

    // ------------------------------------------------------------------ detectAlias

    /**
     * DOKAZUJE: když na disku chybí jméno klíče (instalace před 1.13.1, nebo se ho nepodařilo zapsat) a v čipu
     * je vedle správného klíče i nepoužitý zbytek po přerušeném přesunu, vybere se správný klíč. Platí pro obě
     * dvojice, které mohou bez uloženého jména vzniknout (starý v1 + nový sb1; starý sb1 + nový sb2).
     * Dvojice „starý sb2 + nový sb1“ bez jména na disku vzniknout nemůže: klíč sb2 se začne používat až zápisem,
     * který jméno uloží – to nepřímo potvrzují testy pad_* a porucha_* (stav E), které by jinak selhaly.
     * OČEKÁVÁM: projde.
     */
    @Test fun detectAlias_vybereKlicKterymJsouDataZasifrovana() {
        for ((data, stray) in listOf("seed_key_v1" to "seed_key_sb1", "seed_key_sb1" to "seed_key_sb2", "seed_key_v1" to "seed_key_sb2")) {
            phone.reset()
            old(data, false, false, SEED, mapOf("pub_seed" to PUB))
            chip.createKey(stray, true)
            val s = phone.restart()
            assertOpens(s, Expect(seed = SEED, extras = mapOf("pub_seed" to PUB)), "data $data, zbytek $stray")
            assertEquals("nalezené jméno se má hned uložit", data, phone.disk.disk["key_alias"])
        }
    }
}
