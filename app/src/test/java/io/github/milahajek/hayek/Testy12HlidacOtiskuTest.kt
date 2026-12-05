package io.github.milahajek.hayek

// POZNÁMKA (1.30.6): testy pocházejí z kontroly s důkazy č. 24 (Claude Code). Nálezy A, B, C, E, F, G, H, I, J jsou od
// verze 1.30.6 opravené, takže i testy NALEZ_* označené níže „SELŽE“ teď MAJÍ PROJÍT a hlídají, aby se chyby nevrátily.

import org.junit.Assert.*
import org.junit.Test
import java.security.ProviderException

// ===========================================================================================
// KONTROLA 24, část 1, bod 5 – HLÍDAČ OTISKŮ (ensureBioCanary, fingerprintsChanged, resetBioCanary, bioSeen).
// Hlídač = pomocný klíč, který Android sám zneplatní, když se v telefonu změní otisky prstů. Peněženka podle
// něj pozná, že někdo (se znalostí PINu telefonu) přidal otisk, a před podpisem chce slova ze zálohy.
// Testy běží nad modelem telefonu z Testy12Model.kt.
//
// Očekávané výsledky:
//   NALEZ_E_*      SELŽE  – mezi založením peněženky a prvním dalším odemčením hlídač neexistuje; otisk
//                           přidaný v té době se stane součástí „výchozího stavu“ a nikdo se na slova nezeptá.
//   ostatní testy  PROJDE – změna otisků se pozná; poctivý majitel se slovy se vždy dostane ven.
// ===========================================================================================
class Testy12HlidacOtiskuTest : Testy12Base() {

    /** Stejné rozhodnutí jako MainActivity.kt:188 a :250 – „změnilo se něco, co jde udělat jen s PINem?“ */
    private fun tampered(s: SecureStore) = if (chip.fingerprints > 0) s.fingerprintsChanged() else s.bioSeen()

    /**
     * NÁLEZ E – hlídač vzniká jen v unlocked() (WalletViewModel.kt:856), ne při založení peněženky (saveAndOpen,
     * řádky 976–1049, volání chybí). Postup:
     *   1. Majitel (má v telefonu svůj otisk) založí nebo obnoví peněženku. Hlídač se nevytvoří.
     *   2. Aplikace se zamkne. Kdokoli, kdo zná PIN telefonu, přidá v Nastavení Androidu svůj otisk.
     *   3. Odemkne aplikaci (odemčení dovoluje i PIN). Teprve teď vznikne hlídač – už včetně cizího otisku.
     *   4. Platbu pak potvrdí svým otiskem; kontrola slov se nespustí.
     * DOKAZUJE: po kroku 3 úložiště hlásí „otisky se nezměnily“.
     * OČEKÁVÁM: SELŽE. Po opravě (vytvořit hlídače hned při uložení první peněženky) má projít.
     * Pozn.: krok 1 je tu zapsán tak, jak ho dělá saveAndOpen – saveSeed + saveExtra, bez ensureBioCanary.
     */
    @Test fun NALEZ_E_otiskPridanyPredPrvnimOdemcenimSeNepozna() {
        chip.fingerprints = 1
        val s = phone.store()
        s.saveSeed(SEED); s.saveExtra("pub_seed", PUB)        // 1. založení peněženky (saveAndOpen)
        assertFalse("hned po založení nic změněno není", tampered(s))
        chip.addFingerprint()                                  // 2. cizí otisk (stačí PIN telefonu)
        val s2 = phone.restart()
        unlock(s2)                                             // 3. odemčení aplikace PINem → unlocked()
        assertTrue("NÁLEZ E – přidaný otisk se měl poznat a vyžádat kontrolu slov", tampered(s2))
    }

    /**
     * DOKAZUJE: jakmile hlídač jednou existuje (po prvním odemčení), přidání otisku se pozná – hned, po dalším
     * odemčení i po restartu – a „nezapomene“ se samo.
     * OČEKÁVÁM: projde.
     */
    @Test fun pridanyOtiskSePozna_aNezapomeneSe() {
        val s = phone.store(); s.saveSeed(SEED)
        unlock(s)
        assertFalse(tampered(s))
        chip.addFingerprint()
        assertTrue(tampered(s))
        repeat(3) { val n = phone.restart(); unlock(n); assertTrue("po dalším odemčení č. $it", tampered(n)) }
    }

    /**
     * DOKAZUJE: smazání všech otisků (a případné přidání cizího) se pozná také – i když hlídací klíč z čipu
     * úplně zmizí, protože peněženka si pamatuje, že otiskem chráněná byla (bio_seen).
     * OČEKÁVÁM: projde.
     */
    @Test fun smazaniOtiskuSePozna_iKdyzHlidacZmizi() {
        val s = phone.store(); s.saveSeed(SEED)
        unlock(s)
        chip.removeAllFingerprints()
        assertTrue("bez otisků: samotný PIN nestačí", tampered(s))
        chip.addFingerprint()
        assertTrue("cizí otisk místo původních", tampered(s))
        chip.keys.remove("bio_canary_v1")                      // některé telefony zneplatněný klíč rovnou smažou
        val n = phone.restart(); unlock(n)
        assertTrue("hlídač chybí, ale peněženka chráněná byla", tampered(n))
        assertFalse("nový hlídač nesmí vzniknout bez kontroly slov", chip.keys.containsKey("bio_canary_v1"))
    }

    /**
     * DOKAZUJE: poctivý majitel, který zná svá slova, se po kontrole slov (resetBioCanary) vždy dostane ven –
     * ať má v telefonu otisk, nemá žádný, nebo se hlídač nedaří vytvořit. A po novém výchozím stavu se další
     * změna otisků zase pozná.
     * OČEKÁVÁM: projde.
     */
    @Test fun poKontroleSlovSeMajitelVzdyDostaneVen() {
        // a) má otisk
        var s = phone.store(); s.saveSeed(SEED); unlock(s)
        chip.addFingerprint(); assertTrue(tampered(s))
        s.resetBioCanary()
        assertFalse("a) po kontrole slov", tampered(s))
        assertFalse("a) i po restartu", tampered(phone.restart().also { unlock(it) }))
        chip.addFingerprint(); assertTrue("a) další změna se pozná znovu", tampered(s))
        // b) všechny otisky smazal a zůstal u PINu
        phone.reset(); s = phone.store(); s.saveSeed(SEED); unlock(s)
        chip.removeAllFingerprints(); assertTrue(tampered(s))
        s.resetBioCanary()
        assertFalse("b) po kontrole slov stačí PIN", tampered(s))
        assertFalse("b) i po restartu", tampered(phone.restart().also { unlock(it) }))
        // c) hlídače se nedaří vytvořit (jiná chyba čipu než „není otisk“)
        phone.reset(); s = phone.store(); s.saveSeed(SEED); unlock(s)
        chip.addFingerprint(); assertTrue(tampered(s))
        chip.onEvent = { e -> if (e == "generate:bio_canary_v1") throw ProviderException("model: chyba čipu") }
        s.resetBioCanary()
        assertFalse("c) nový hlídač nevznikl", chip.keys.containsKey("bio_canary_v1"))
        assertFalse("c) majitel přesto není zamčený", tampered(s))
        assertNotNull("c) a v Nastavení má varování, že ochrana neběží", s.canaryProblem())
    }

    /**
     * DOKAZUJE: když hlídače nejde vytvořit kvůli chybě čipu, peněženka to nezamlčí (canaryProblem → varování
     * v Nastavení), nezamkne majitele a po odeznění chyby si vyžádá kontrolu slov (mezitím mohl někdo přidat otisk).
     * OČEKÁVÁM: projde.
     */
    @Test fun chybaPriVytvareniHlidace_neniZamlcenaAPakChceSlova() {
        // Model: čip při vytváření hlídacího klíče ohlásí chybu (ProviderException).
        // Úprava po opravě nálezu E (1.30.6): hlídač vzniká už při uložení slov, chyba proto musí být nastavená
        // předem. Zároveň se tím ověřuje, že kvůli ní uložení slov neselže.
        chip.onEvent = { e -> if (e == "generate:bio_canary_v1") throw ProviderException("model: chyba čipu") }
        val s = phone.store(); s.saveSeed(SEED)
        val gen = chip.keys.size
        s.ensureBioCanary()
        assertEquals(gen, chip.keys.size)
        assertNotNull("chyba se má zapamatovat pro varování v Nastavení", s.canaryProblem())
        assertFalse("majitel nesmí zůstat zamčený", tampered(s))
        chip.onEvent = null
        s.ensureBioCanary()
        assertNull(s.canaryProblem())
        assertTrue("po odeznění chyby se chce kontrola slov", tampered(s))
        s.resetBioCanary()
        assertFalse(tampered(s))
    }

    /**
     * DOKAZUJE (vědomá vlastnost, ne chyba): telefon, který při prvním odemčení žádný otisk neměl. Hlídač vzniknout
     * nemohl, peněženka „otiskem chráněná“ nebyla, takže později přidaný otisk se bere jako výchozí stav.
     * Není to zvýšení práv: do té chvíle stačil ke všemu PIN a přidat otisk jde jen s PINem.
     * OČEKÁVÁM: projde.
     */
    @Test fun telefonBezOtisku_pozdejiPridanyOtiskJeVychoziStav() {
        chip.fingerprints = 0
        val s = phone.store(); s.saveSeed(SEED); unlock(s)
        assertNull(s.canaryProblem()); assertFalse(s.bioSeen()); assertFalse(tampered(s))
        chip.addFingerprint()
        val n = phone.restart(); unlock(n)
        assertFalse(tampered(n))
        chip.addFingerprint()
        assertTrue("od teď se další změna pozná", tampered(n))
    }
}
