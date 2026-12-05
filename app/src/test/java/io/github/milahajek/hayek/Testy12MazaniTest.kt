package io.github.milahajek.hayek

// POZNÁMKA (1.30.6): testy pocházejí z kontroly s důkazy č. 24 (Claude Code). Nálezy A, B, C, E, F, G, H, I, J jsou od
// verze 1.30.6 opravené, takže i testy NALEZ_* označené níže „SELŽE“ teď MAJÍ PROJÍT a hlídají, aby se chyby nevrátily.

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.*
import org.junit.Test
import java.security.KeyStoreException

// ===========================================================================================
// KONTROLA 24, část 1, bod 6 – MAZÁNÍ (wipe, removeSeed, removeExtra, planRemoval, deleteEverything).
// Otázka: zůstane po „smazat vše“ nebo po smazání jedné peněženky na disku či v čipu něco, z čeho jdou slova
// obnovit? Testy běží nad modelem telefonu z Testy12Model.kt.
//
// Očekávané výsledky:
//   NALEZ_F_*      SELŽE  – „smazat vše“ spadne dřív, než cokoli smaže, když nejde přečíst seznam pro upozornění
//                           na platby (klíč bg_key_v1 chybí). Postihuje právě tlačítko pro stav „klíč je pryč“.
//   ostatní testy  PROJDE – po smazání nezůstává nic, z čeho by šla slova obnovit.
// ===========================================================================================
class Testy12MazaniTest : Testy12Base() {

    private fun fullPhone(): SecureStore {
        val s = phone.store()
        s.saveSeed(SEED); s.saveExtra("pub_seed", PUB)
        s.saveExtra("wallet_w2", SEED2); s.saveExtra("pub_wallet_w2", PUB2)
        s.saveExtra("wallet_w3", WATCH); s.saveExtra(LND_KEY, LND)
        sealFirstTime(s, mapOf("wallet_w2" to SEED2))
        s.saveBg("watch_list", "[]")
        unlock(s)                                   // vytvoří hlídače otisků
        return s
    }

    /**
     * DOKAZUJE: po wipe() je soubor „secure“ prázdný (v paměti i na disku) a v čipu nezůstal ŽÁDNÝ klíč aplikace
     * (klíč k datům, klíč pro zapečetění, hlídač otisků, klíč pro upozornění). Z telefonu tedy slova obnovit nejdou.
     * OČEKÁVÁM: projde.
     */
    @Test fun wipe_nenechaNaDiskuAniVCipuNic() {
        val s = fullPhone()
        assertTrue(chip.seedKeys().size == 1 && chip.keys.keys.containsAll(listOf("sign_key_v1", "bio_canary_v1", "bg_key_v1")))
        s.wipe()
        assertTrue("disk: ${phone.disk.disk.keys}", phone.disk.disk.isEmpty())
        assertTrue("paměť: ${phone.disk.mem.keys}", phone.disk.mem.isEmpty())
        assertTrue("čip: ${chip.keys.keys}", chip.keys.isEmpty())
    }

    /**
     * DOKAZUJE: wipe() uklidí i klíče k datům pod VŠEMI jmény, která kdy peněženka použila – i když právě
     * používané jméno je jiné (zbytek po přerušeném přesunu klíče).
     * OČEKÁVÁM: projde.
     */
    @Test fun wipe_smazeKliceVsechJmen() {
        val s = fullPhone()
        chip.createKey("seed_key_v1", false); chip.createKey("seed_key_sb2", true)
        s.wipe()
        assertTrue("čip: ${chip.keys.keys}", chip.keys.isEmpty())
    }

    /**
     * DOKAZUJE: úložiště při „smazat vše“ odmítne zápis (plný disk). Šifrované záznamy na disku zůstanou, ale
     * klíče z čipu jsou pryč, takže slova přečíst NEJDOU (ani postaru uložená, ani zapečetěná). Po restartu
     * aplikace pozná „klíč je pryč“ a druhé smazání zbytek uklidí.
     * OČEKÁVÁM: projde. (Vada na kráse – uživatel se o nedokončeném smazání nedozví – je ve zprávě jako poznámka.)
     */
    @Test fun wipe_priSelhaniZapisuSlovaStejneNejdouPrecist() {
        val s = fullPhone()
        phone.disk.failWrites = true
        s.wipe()
        assertTrue("šifrované záznamy na disku zůstaly", phone.disk.disk.containsKey("seed"))
        assertTrue("čip: ${chip.keys.keys}", chip.keys.isEmpty())
        val n = phone.restart()
        assertTrue(n.keyUnusable())
        assertTrue(runCatching { n.loadSeed() }.isFailure)
        assertTrue(runCatching { n.loadExtra(LND_KEY) }.isFailure)
        assertTrue(runCatching { n.openSealed(n.unwrapDek(n.unwrapCipher()), "wallet_w2") }.isFailure)
        n.wipe()
        assertTrue(phone.disk.disk.isEmpty() && chip.keys.isEmpty())
    }

    /**
     * DOKAZUJE: čip odmítne mazat klíče (KeyStoreException), zápis na disk projde. Klíče sice zůstanou, ale na
     * disku už není nic, co by se jimi dalo otevřít.
     * OČEKÁVÁM: projde.
     */
    @Test fun wipe_kdyzCipNemaze_naDiskuUzNicNeni() {
        val s = fullPhone()
        chip.deleteError = { KeyStoreException("model") }
        s.wipe()
        assertTrue(phone.disk.disk.isEmpty())
        assertTrue(phone.restart().let { n -> !n.hasSeed() && n.extraNames().isEmpty() && !n.hasDek() })
    }

    /**
     * DOKAZUJE: smazání JEDNÉ peněženky (zapečetěné druhé, pak první uložené postaru). Z disku zmizí všechny
     * její záznamy – slova, zapečetěná slova i veřejné klíče – a ostatní peněženky a Lightning se dál otevřou.
     * OČEKÁVÁM: projde.
     */
    @Test fun smazaniJednePenezenky_nezustaneZNiNic() {
        val s = fullPhone()
        assertTrue(s.planRemoval("wallet_w2")); assertTrue(s.removeExtra("wallet_w2"))
        assertTrue(phone.disk.disk.keys.none { it.contains("wallet_w2") })
        assertTrue(s.pendingRemovals().isEmpty())
        assertOpens(phone.restart(), Expect(SEED, mapOf("pub_seed" to PUB, "wallet_w3" to WATCH, LND_KEY to LND)), "po smazání druhé")
        val n = phone.restart()
        assertTrue(n.planRemoval("seed")); assertTrue(n.removeSeed())
        assertTrue(phone.disk.disk.keys.none { it == "seed" || it == "iv" || it.contains("pub_seed") || it == "s2_seed" })
        assertOpens(phone.restart(), Expect(null, mapOf("wallet_w3" to WATCH, LND_KEY to LND)), "po smazání první")
    }

    /**
     * DOKAZUJE: pád mezi „záměr smazat“ a smazáním. Úklid při příštím odemčení (WalletViewModel.kt:886–894,
     * zde opsaný) záznam dosmaže; kdyby peněženka byla pořád v seznamu, jen zruší záměr a nic nesmaže.
     * Totéž, když smazání odmítne úložiště.
     * OČEKÁVÁM: projde.
     */
    @Test fun nedokonceneSmazani_seDokonciPriOdemceni() {
        fun cleanup(s: SecureStore, used: Set<String>) = s.pendingRemovals().forEach { slot ->
            if (slot in used) s.cancelRemoval(slot) else if (slot == "seed") s.removeSeed() else s.removeExtra(slot)
        }
        val s = fullPhone()
        assertTrue(s.planRemoval("wallet_w2"))
        // a) pád hned po zapsání záměru; peněženka už v seznamu není → dosmazat
        var n = phone.restart()
        cleanup(n, setOf("seed", "wallet_w3"))
        assertTrue(phone.disk.disk.keys.none { it.contains("wallet_w2") })
        assertTrue(n.pendingRemovals().isEmpty())
        // b) záměr zapsán, ale seznam peněženek se uložit nepodařilo → peněženka zůstává, nic se nemaže
        assertTrue(n.planRemoval("wallet_w3"))
        n = phone.restart()
        cleanup(n, setOf("seed", "wallet_w3"))
        assertEquals(WATCH, n.loadExtra("wallet_w3"))
        assertTrue(n.pendingRemovals().isEmpty())
        // c) úložiště smazání odmítne → záměr zůstane a příště se to zkusí znovu
        assertTrue(n.planRemoval("wallet_w3"))
        phone.disk.failWrites = true
        assertFalse(n.removeExtra("wallet_w3"))
        n = phone.restart()
        assertEquals(setOf("wallet_w3"), n.pendingRemovals())
        cleanup(n, setOf("seed"))
        assertTrue(phone.disk.disk.keys.none { it.contains("wallet_w3") })
    }

    /**
     * NÁLEZ F – WalletViewModel.kt:1505: deleteEverything() volá IncomingNotifier.disable() JEŠTĚ PŘED store.wipe()
     * a bez ošetření chyby. disable() (IncomingNotifier.kt:77) čte zašifrovaný seznam hlídaných peněženek; když
     * klíč bg_key_v1 v čipu chybí (data aplikace se ocitla na telefonu bez původních klíčů – např. přenos
     * nástrojem výrobce – nebo čip klíče ztratil), čtení skončí výjimkou a „smazat vše“ spadne dřív, než cokoli
     * smaže. Je to přesně ten stav, kdy aplikace na zamčené obrazovce nabízí jediné tlačítko: smazat a obnovit.
     * DOKAZUJE: wipeAfterKeyLoss() v takovém stavu vyhodí výjimku a nic nesmaže.
     * OČEKÁVÁM: SELŽE. Po opravě (chybu při vypínání upozornění ignorovat a mazat dál) má projít.
     * Podmínka: uživatel měl zapnutá upozornění na příchozí platby.
     */
    @Test fun NALEZ_F_smazatVseSpadne_kdyzChybiKlicProUpozorneni() {
        val ctx: Application = ApplicationProvider.getApplicationContext()
        runCatching { androidx.work.WorkManager.initialize(ctx, androidx.work.Configuration.Builder().build()) }
        val real = SecureStore(ctx)
        real.saveSeed(SEED)
        real.saveBg("watch_list", "[]")                 // upozornění na platby byla zapnutá
        chip.keys.clear()                               // klíče z čipu jsou pryč (jiný telefon / ztráta klíčů)
        val vm = WalletViewModel(ctx)
        assertTrue(vm.hasWallet)
        vm.keyLost = true                               // to nastaví unlocked(), když nejde nic otevřít
        val r = runCatching { vm.wipeAfterKeyLoss() }
        val left = ctx.getSharedPreferences("secure", Context.MODE_PRIVATE).all.keys
        assertTrue("NÁLEZ F – „smazat vše“ spadlo (${r.exceptionOrNull()}) a v úložišti zůstalo: $left", r.isSuccess)
        assertTrue("úložiště má být prázdné, zůstalo: $left", left.isEmpty())
        assertEquals(Screen.Welcome, vm.screen)
    }
}
