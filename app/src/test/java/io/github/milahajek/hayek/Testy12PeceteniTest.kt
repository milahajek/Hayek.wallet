package io.github.milahajek.hayek

// POZNÁMKA (1.30.6): testy pocházejí z kontroly s důkazy č. 24 (Claude Code). Nálezy A, B, C, E, F, G, H, I, J jsou od
// verze 1.30.6 opravené, takže i testy NALEZ_* označené níže „SELŽE“ teď MAJÍ PROJÍT a hlídají, aby se chyby nevrátily.

import org.junit.Assert.*
import org.junit.Test

// ===========================================================================================
// KONTROLA 24, část 1, bod 3 – ZAPEČETĚNÍ SLOV (wrapCipher → storePendingDek → unwrapCipher(pending) →
// kontrola → sealSeeds). Testy běží nad modelem telefonu z Testy12Model.kt; oba systémové dialogy se berou
// jako potvrzené. Kroky jsou ve stejném pořadí jako v MainActivity.sealWallets a WalletViewModel.finishSeal.
//
// Otázky zadání: Co když proces skončí mezi kterýmikoli dvěma kroky? Může wrapCipher smazat klíč sign_key_v1,
// kterým už je něco zabaleno? Může zůstat stav, kdy starý záznam slov je pryč a nový nejde otevřít?
// Co druhá peněženka přidaná později (promote = false)?
//
// OČEKÁVANÝ VÝSLEDEK VŠECH TESTŮ V TOMTO SOUBORU: PROJDE (= zapečetění drží). Selhání kteréhokoli testu
// by znamenalo skutečnou chybu a vypíše krok, po kterém slova nejdou přečíst.
// ===========================================================================================
class Testy12PeceteniTest : Testy12Base() {

    /** Kapesní peněženky (slot → slova) a ostatní záznamy, které musí jít kdykoli přečíst. */
    private val hot = LinkedHashMap<String, String>()
    private val other = LinkedHashMap<String, String>()

    private fun pub(slot: String) = "veřejné-klíče-$slot"

    /** Každá kapesní peněženka musí jít otevřít právě jedním ze dvou způsobů; nic mezi tím. */
    private fun assertWallets(s: SecureStore, where: String) {
        try {
            val dek by lazy { s.unwrapDek(s.unwrapCipher()) }
            hot.forEach { (slot, words) ->
                val got = if (s.isSealed(slot)) s.openSealed(dek, slot)
                else if (slot == "seed") s.loadSeed() else s.loadExtra(slot)
                assertEquals("$where: slova peněženky „$slot“", words, got)
                assertEquals("$where: veřejné klíče „$slot“", pub(slot), s.loadExtra("pub_$slot"))
            }
            other.forEach { (n, v) -> assertEquals("$where: záznam „$n“", v, s.loadExtra(n)) }
        } catch (e: Exception) {
            fail("$where: SLOVA NEJDOU PŘEČÍST – ${e.javaClass.simpleName}: ${e.message}")
        }
        val d = phone.disk.mem
        if (d.keys.any { it.startsWith("s2_") && !it.startsWith("s2_dek") })
            assertTrue("$where: zapečetěný záznam bez datového klíče", d.containsKey("s2_dek") && d.containsKey("s2_dek_iv"))
    }

    private fun addHot(s: SecureStore, slot: String, words: String) {
        if (slot == "seed") s.saveSeed(words) else s.saveExtra(slot, words)
        s.saveExtra("pub_$slot", pub(slot))
        hot[slot] = words
    }

    private fun legacySlots(s: SecureStore) = hot.filterKeys { !s.isSealed(it) }

    /** Co udělá tlačítko „Zamknout slova do čipu“ (MainActivity.sealWallets): podle toho, jestli datový klíč už je. */
    private fun tapSeal(s: SecureStore) {
        val todo = legacySlots(s)
        if (todo.isEmpty()) return
        if (s.hasDek()) sealMore(s, todo) else sealFirstTime(s, todo)
    }

    /** Co udělá WalletViewModel.sealFailed. */
    private fun sealFailed(s: SecureStore) {
        runCatching { if (!s.hasDek()) s.clearPendingDek() }
        s.sealError = "zkouška"
    }

    private fun threeWallets(): SecureStore {
        val s = phone.store()
        addHot(s, "seed", SEED); addHot(s, "wallet_w2", SEED2)
        s.saveExtra("wallet_w3", WATCH); other["wallet_w3"] = WATCH
        s.saveExtra(LND_KEY, LND); other[LND_KEY] = LND
        return s
    }

    /**
     * DOKAZUJE: první zapečetění (dvě ověření). Proces může skončit před kterýmkoli krokem – před smazáním
     * a vytvořením klíče sign_key_v1, před uložením zkušebního datového klíče, před závěrečným zápisem i po něm.
     * Po startu jdou všechna slova přečíst (postaru, nebo už zapečetěná – nikdy „ani jedno“), zapečetění jde
     * spustit znovu a dokončit, a po dalším restartu jdou slova přečíst zase.
     * OČEKÁVÁM: projde.
     */
    @Test fun pad_meziKterymikoliKrokyPrvnihoZapeceteni() {
        val s = threeWallets()
        assertWallets(s, "před zapečetěním")
        phone.recording = true
        sealFirstTime(s, legacySlots(s))
        phone.recording = false
        val moments = phone.snaps.toList() + phone.snapshot("po dokončení")
        assertEquals("čekám 4 kroky měnící stav (smazání a vytvoření klíče, dva zápisy) + konec", 5, moments.size)
        for (m in moments) {
            val s1 = phone.restartFrom(m)
            assertWallets(s1, "${m.label} – první start")
            tapSeal(s1)
            assertWallets(s1, "${m.label} – po novém zapečetění")
            val s2 = phone.restart()
            assertWallets(s2, "${m.label} – po dalším restartu")
            assertTrue("${m.label} – všechna slova mají být zapečetěná", legacySlots(s2).isEmpty())
            assertFalse("${m.label} – starý záznam slov má být pryč", phone.disk.disk.containsKey("seed") || phone.disk.disk.containsKey("x_wallet_w2"))
        }
    }

    /**
     * DOKAZUJE: druhá kapesní peněženka přidaná později (promote = false, jedno ověření). Pád před zápisem i po
     * něm: obě peněženky jdou otevřít, první zapečetěná zůstává netknutá.
     * OČEKÁVÁM: projde.
     */
    @Test fun pad_priZapeceteniDalsiPenezenky() {
        val s = phone.store()
        addHot(s, "seed", SEED)
        sealFirstTime(s, legacySlots(s))
        addHot(s, "wallet_w2", SEED2)
        assertWallets(s, "před zapečetěním druhé")
        phone.recording = true
        sealMore(s, legacySlots(s))
        phone.recording = false
        val moments = phone.snaps.toList() + phone.snapshot("po dokončení")
        assertEquals(2, moments.size)
        for (m in moments) {
            val s1 = phone.restartFrom(m)
            assertWallets(s1, "${m.label} – první start")
            assertTrue("první peněženka zůstává zapečetěná", s1.isSealed("seed"))
            tapSeal(s1)
            assertWallets(phone.restart(), "${m.label} – po zapečetění a restartu")
        }
    }

    /**
     * DOKAZUJE: závěrečný zápis zapečetění selže (plné úložiště). V paměti je už zapečetěný stav, na disku starý.
     * Ať se pak stane cokoli, slova jdou přečíst:
     *   a) v běžící aplikaci,
     *   b) když se později podaří jiný zápis (uloží se celá paměť = zapečetěný stav) a aplikace se restartuje,
     *   c) když proces skončí hned (na disku starý stav + zkušební klíč) a zapečetění se spustí znovu.
     * OČEKÁVÁM: projde.
     */
    @Test fun selhaniZaverecnehoZapisu_slovaJdouPrecistVeVsechPokracovanich() {
        val s = threeWallets()
        var writes = 0
        phone.disk.onWrite = { _ -> writes++; if (writes == 2) phone.disk.failWrites = true }
        val r = runCatching { sealFirstTime(s, legacySlots(s)) }
        assertTrue("zapečetění má ohlásit neúspěch", r.isFailure)
        sealFailed(s)
        val failed = phone.snapshot("hned po neúspěšném zápisu")
        assertTrue("na disku je starý záznam slov", failed.disk.containsKey("seed"))
        assertWallets(s, "a) běžící aplikace")
        // b) úložiště se uvolní, pozdější zápis uloží celou paměť
        phone.disk.failWrites = false; phone.disk.onWrite = null
        s.sealError = null
        val sb = phone.restart()
        assertWallets(sb, "b) po pozdějším zápisu a restartu")
        assertTrue(sb.isSealed("seed") && sb.isSealed("wallet_w2"))
        // c) proces skončil hned po neúspěchu
        val sc = phone.restartFrom(failed)
        assertWallets(sc, "c) po restartu ze starého stavu")
        assertFalse(sc.isSealed("seed"))
        tapSeal(sc)
        assertWallets(phone.restart(), "c) po novém zapečetění a restartu")
    }

    /**
     * DOKAZUJE: wrapCipher() nesmaže klíč sign_key_v1, kterým už je zabalený platný datový klíč – ani kdyby se
     * zavolal omylem. Kontrolní polovina: dokud nic zabaleno není, klíč se opravdu zakládá znovu (test tedy
     * rozdíl umí poznat).
     * OČEKÁVÁM: projde.
     */
    @Test fun wrapCipher_nesmazeKlicKterymUzJeNecoZabaleno() {
        val s = phone.store()
        addHot(s, "seed", SEED)
        s.wrapCipher(); val first = chip.keys.getValue("sign_key_v1").id
        s.wrapCipher(); val second = chip.keys.getValue("sign_key_v1").id
        assertNotEquals("bez zabaleného klíče se sign_key_v1 zakládá znovu", first, second)
        sealFirstTime(s, legacySlots(s))
        val used = chip.keys.getValue("sign_key_v1").id
        s.wrapCipher()
        phone.restart().wrapCipher()
        assertEquals("použitý klíč musí zůstat", used, chip.keys.getValue("sign_key_v1").id)
        assertWallets(phone.restart(), "po zbytečném wrapCipher")
    }

    /**
     * DOKAZUJE: po smazání zapečetěné peněženky (zatímco jiná zůstává) datový klíč i sign_key_v1 zůstávají a nově
     * přidaná kapesní peněženka se zapečetí jedním ověřením; nic se nezakládá znovu.
     * OČEKÁVÁM: projde.
     */
    @Test fun poSmazaniZapecetenePenezenkyZustavaKlicProOstatni() {
        val s = threeWallets()
        sealFirstTime(s, legacySlots(s))
        val used = chip.keys.getValue("sign_key_v1").id
        s.planRemoval("seed"); assertTrue(s.removeSeed()); hot.remove("seed")
        val s2 = phone.restart()
        assertWallets(s2, "po smazání první peněženky")
        addHot(s2, "wallet_w4", SEED3)
        tapSeal(s2)
        assertEquals(used, chip.keys.getValue("sign_key_v1").id)
        assertWallets(phone.restart(), "po zapečetění nové peněženky")
    }

    /**
     * DOKAZUJE: dva pokusy o první zapečetění spuštěné přes sebe (dvojí ťuknutí na tlačítko). Druhý pokus smaže
     * klíč prvního; první pak neprojde kontrolou „jde zabalený klíč zase rozbalit?“ a NIC nezapečetí. Druhý
     * pokus doběhne správně. V žádném okamžiku nejsou slova nečitelná.
     * OČEKÁVÁM: projde.
     */
    @Test fun dvaPokusyPresSebe_skonciBezpecne() {
        val s = threeWallets()
        val seeds = legacySlots(s)
        val dekA = SealBox.newKey(); val dekB = SealBox.newKey()
        val a1 = s.wrapCipher()                      // pokus A: klíč K1
        val b1 = s.wrapCipher()                      // pokus B: K1 smazán, vznikl K2
        s.storePendingDek(a1, dekA)                  // A uloží datový klíč zabalený K1 (skutečný čip by odmítl už tady)
        val a = runCatching {
            val a2 = s.unwrapCipher(pending = true)  // K2
            check(s.unwrapDek(a2, pending = true).contentEquals(dekA)) { "round trip" }
            s.sealSeeds(dekA, seeds, promote = true)
        }
        assertTrue("pokus A nesmí nic zapečetit", a.isFailure && !s.isSealed("seed") && !s.hasDek())
        sealFailed(s)
        assertWallets(s, "po neúspěšném pokusu A")
        // B pokračuje se svou šifrou (K2)
        s.storePendingDek(b1, dekB)
        val b2 = s.unwrapCipher(pending = true)
        check(s.unwrapDek(b2, pending = true).contentEquals(dekB))
        s.sealSeeds(dekB, seeds, promote = true)
        assertWallets(s, "po pokusu B")
        assertWallets(phone.restart(), "po pokusu B a restartu")
    }

    /**
     * DOKAZUJE (náhodná procházka, pevné semínko = stejný průběh při každém spuštění): 200 náhodných posloupností
     * po 30 krocích z operací přidat kapesní / sledovací peněženku / Lightning, zapečetit, přerušit zapečetění
     * v libovolném kroku (s úklidem i bez), smazat peněženku, restartovat, odemknout. Po KAŽDÉM kroku a po
     * restartu musí jít všechny existující peněženky otevřít se správnými slovy a po smazané peněžence nesmí
     * na disku zůstat žádný její záznam.
     * OČEKÁVÁM: projde. Selhání vypíše číslo procházky a celou posloupnost kroků, takže jde zopakovat.
     */
    @Test fun nahodnaProchazka_slovaJdouVzdyPrecist() {
        val rnd = java.util.Random(24)
        val words = listOf(SEED, SEED2, SEED3)
        repeat(200) { walk ->
            phone.reset(); hot.clear(); other.clear()
            val pool = ArrayList(listOf("wallet_w2", "wallet_w3", "wallet_w4", "wallet_w5"))
            val gone = ArrayList<String>()
            val trace = StringBuilder("procházka $walk:")
            var s = phone.store()
            addHot(s, "seed", SEED)
            for (step in 1..30) {
                when (rnd.nextInt(8)) {
                    0 -> if (pool.isNotEmpty()) { val slot = pool.removeAt(0); trace.append(" +$slot"); addHot(s, slot, words[rnd.nextInt(3)]) }
                    1 -> { val n = if (rnd.nextBoolean()) LND_KEY else "wallet_w7"; if (n !in gone) { trace.append(" +$n"); s.saveExtra(n, "záznam-$step"); other[n] = "záznam-$step" } }
                    2, 3 -> { trace.append(" zapečetit"); tapSeal(s) }
                    4 -> if (!s.hasDek() && legacySlots(s).isNotEmpty()) {
                        val k = 1 + rnd.nextInt(3); val tidy = rnd.nextBoolean()
                        trace.append(" přerušit($k,${if (tidy) "úklid" else "pád"})")
                        val dek = SealBox.newKey()
                        val c1 = s.wrapCipher()
                        if (k >= 2) s.storePendingDek(c1, dek)
                        if (k >= 3) check(s.unwrapDek(s.unwrapCipher(pending = true), pending = true).contentEquals(dek))
                        if (tidy) sealFailed(s) else s = phone.restart()
                    }
                    5 -> (hot.keys + other.keys).toList().let { all ->
                        if (hot.size + other.size > 1) {
                            val slot = all[rnd.nextInt(all.size)]
                            // poslední kapesní peněženku aplikace maže cestou „smazat vše“ – ta má vlastní test
                            if (!(slot in hot && hot.size == 1)) {
                                trace.append(" −$slot")
                                assertTrue(s.planRemoval(slot))
                                assertTrue(if (slot == "seed") s.removeSeed() else s.removeExtra(slot))
                                hot.remove(slot); other.remove(slot); gone += slot
                            }
                        }
                    }
                    6 -> { trace.append(" restart"); s = phone.restart() }
                    else -> { trace.append(" odemknout"); unlock(s) }
                }
                assertWallets(s, "$trace | běžící aplikace")
                s = phone.restart()
                assertWallets(s, "$trace | po restartu")
                gone.forEach { slot ->
                    val left = phone.disk.disk.keys.filter {
                        it == "x_$slot" || it == "x_${slot}_iv" || it == "s2_$slot" || it == "x_pub_$slot" ||
                            it == "x_pub_${slot}_iv" || (slot == "seed" && (it == "seed" || it == "iv"))
                    }
                    assertTrue("$trace | po smazané peněžence „$slot“ zůstalo na disku: $left", left.isEmpty())
                }
                assertTrue("$trace | plán smazání má být uklizený", s.pendingRemovals().isEmpty())
            }
        }
    }
}
