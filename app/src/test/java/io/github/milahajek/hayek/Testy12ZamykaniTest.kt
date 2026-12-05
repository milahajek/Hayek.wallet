package io.github.milahajek.hayek

// POZNÁMKA (1.30.6): testy pocházejí z kontroly s důkazy č. 24 (Claude Code). Nálezy A, B, C, E, F, G, H, I, J jsou od
// verze 1.30.6 opravené, takže i testy NALEZ_* označené níže „SELŽE“ teď MAJÍ PROJÍT a hlídají, aby se chyby nevrátily.

import android.app.Application
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration
import java.util.Random

// ===========================================================================================
// KONTROLA 24, část 2 (body 1, 3 a 4) a část 3 – ZAMYKÁNÍ, HLÁŠKY ZA ZÁMKEM, JINÉ APLIKACE, FAKTURA LIGHTNING.
// Stejný způsob jako Audit17Test: akce se pouští cestou tlačítek (runAction), čas posouvá test.
//
// Očekávané výsledky:
//   NALEZ_H_*   SELŽE  – „oslavná“ obrazovka s částkou platby přežije zamčení a ukáže se nad zámkem.
//   NALEZ_I_*   SELŽE  – hláška akce doběhlé za zámkem přežije „smazat vše“ (zbytek ze zprávy 23).
//   NALEZ_J_*   SELŽE  – po NEÚSPĚŠNÉM odemčení stará akce přepne na prázdnou hlavní obrazovku (zpráva 23).
//   ostatní     PROJDE – exportované součásti jsou chráněné, zálohování vypnuté, faktura se platí ta, která
//                        se ukázala.
// ===========================================================================================
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class Testy12ZamykaniTest {
    private val ctx: Application = ApplicationProvider.getApplicationContext()
    private val looper get() = shadowOf(Looper.getMainLooper())
    private fun oneWallet(vm: WalletViewModel) =
        vm.previewWallets(listOf(WalletInfo("w1", "", "seed", "hot")), mapOf("w1" to 1L), "w1")

    /** Počká na práci ViewModelu běžící mimo hlavní vlákno; čas aplikace (zpožděné akce) při tom neposouvá. */
    private fun idleUntil(cond: () -> Boolean) {
        repeat(250) {
            looper.idle()
            if (cond()) return
            Thread.sleep(20)
        }
        fail("Akce ViewModelu nedoběhla včas.")
    }

    /**
     * NÁLEZ H – lockApp() (WalletViewModel.kt:1420–1440) maže hlášky, ale ne `success`; a MainActivity.kt:468
     * kreslí „oslavnou“ obrazovku (Odesláno / Zaplaceno + ČÁSTKA) nad jakoukoli obrazovkou, tedy i nad zámkem.
     * Postup: uživatel potvrdí platbu a hned zhasne telefon (nebo aplikaci opustí). Platba doběhne za zámkem,
     * nastaví `success`, aplikace se znovu zamkne – a `success` zůstane. Kdokoli pak telefon rozsvítí, uvidí na
     * zamčené aplikaci „Odesláno 50 000 sat“, bez ověření.
     * DOKAZUJE: po zamčení zůstává `success` nastavené.
     * OČEKÁVÁM: SELŽE na posledním řádku. Jde jen o soukromí (částka poslední platby), ne o peníze.
     */
    @Test fun NALEZ_H_castkaPosledniPlatbyZustaneNadZamkem() {
        val vm = WalletViewModel(ctx)
        oneWallet(vm)
        // konec sendWith (:1286–1288): přepne na hlavní obrazovku, nastaví oslavnou obrazovku a hlášku
        vm.runAction {
            kotlinx.coroutines.delay(50)
            vm.success = Success("Odesláno", "50 000 sat"); vm.message = "Odesláno ✔"
        }
        vm.lockApp()                                   // zhasnutí obrazovky
        looper.idleFor(Duration.ofMillis(200))         // platba doběhne za zámkem
        assertEquals(Screen.Locked, vm.screen)
        assertNull("hláška nad zámkem být nesmí (to už hlídá Audit17Test)", vm.message)
        assertNull("NÁLEZ H – nad zámkem zůstala obrazovka „${vm.success?.title} ${vm.success?.detail}“", vm.success)
    }

    /**
     * NÁLEZ I (část 3, zbytek ze zprávy 23) – deleteEverything() (WalletViewModel.kt:1503) nemaže pendingNotice.
     * Postup: platba doběhne za zámkem → hláška se uloží stranou. Uživatel odemkne jen proto, aby peněženku
     * smazal (nebo ji smaže tlačítkem po ztrátě klíče, kde se řádné odemčení vůbec nekoná). Založí novou
     * peněženku; při jejím prvním odemčení se ukáže „Odesláno ✔ TXID …“ platby SMAZANÉ peněženky.
     * DOKAZUJE: po „smazat vše“ pendingNotice zůstává.
     * OČEKÁVÁM: SELŽE. Zneužít to nejde (text vidí jen ověřený uživatel), jen mate; nejhůř prozradí novému
     * majiteli telefonu TXID poslední platby – a to jen dokud aplikace od smazání nepřestala běžet.
     */
    @Test fun NALEZ_I_hlaskaZaZamkemPreziveSmazatVse() {
        runCatching { androidx.work.WorkManager.initialize(ctx, androidx.work.Configuration.Builder().build()) }
        val vm = WalletViewModel(ctx)
        oneWallet(vm)
        vm.runAction { kotlinx.coroutines.delay(50); vm.message = "Odesláno ✔ TXID: zkušební" }
        vm.lockApp()
        looper.idleFor(Duration.ofMillis(200))
        assertEquals("Odesláno ✔ TXID: zkušební", vm.pendingNotice)
        vm.deleteWallet()                              // poslední peněženka → smazat vše
        idleUntil { vm.screen == Screen.Welcome }
        assertNull("NÁLEZ I – hláška smazané peněženky čeká na příští odemčení", vm.pendingNotice)
    }

    /**
     * NÁLEZ J (část 3, zbytek ze zprávy 23) – unlocked() nastaví unlockEpoch hned na prvním řádku
     * (WalletViewModel.kt:844), tedy i když se pak nic otevřít nepodaří. Stará akce, která doběhne potom,
     * si myslí, že proběhlo řádné odemčení, a aplikaci už nezamkne.
     * Postup: 1) běží platba, 2) aplikace se zamkne, 3) uživatel se ověří, ale otevření selže (zde: v úložišti
     * nic čitelného není), 4) platba doběhne a přepne na hlavní obrazovku – prázdnou, bez otevřené peněženky,
     * a ta se sama už nezamkne.
     * DOKAZUJE: po kroku 4 není vidět zámek.
     * OČEKÁVÁM: SELŽE. Zneužít to nejde: ke kroku 3 je potřeba otisk nebo PIN a prázdná obrazovka nic neukazuje
     * ani neumí podepsat. Jen mate.
     */
    @Test fun NALEZ_J_poNeuspesnemOdemceniStaraAkceOdemkneNaPrazdno() {
        val vm = WalletViewModel(ctx)
        oneWallet(vm)
        vm.runAction { kotlinx.coroutines.delay(300); vm.screen = Screen.Home; vm.message = "Odesláno ✔" }   // 1
        vm.lockApp()                                                                                          // 2
        assertEquals(Screen.Locked, vm.screen)
        vm.unlocked()                                                                                         // 3
        idleUntil { vm.message != null }
        assertEquals("odemčení selhalo, zámek zůstává", Screen.Locked, vm.screen)
        assertFalse(vm.isOpen)
        looper.idleFor(Duration.ofMillis(600))                                                                // 4
        idleUntil { !vm.busy }
        assertFalse("žádná peněženka otevřená není", vm.isOpen)
        assertEquals("NÁLEZ J – stará akce po neúspěšném odemčení zrušila zámek", Screen.Locked, vm.screen)
    }

    // ------------------------------------------------------------------ část 2, bod 3: jiná aplikace v telefonu

    /**
     * DOKAZUJE: ve SLOUČENÉM manifestu (i s tím, co přidávají knihovny WorkManager a Glance – ten jsem čtením
     * ověřit nemohl) smí cizí aplikace bez zvláštního systémového oprávnění oslovit jen dvě součásti: hlavní okno
     * (spuštění z plochy) a přijímač widgetu. Žádná služba ani poskytovatel dat není volně přístupný.
     * OČEKÁVÁM: projde. Selhání vypíše součást, kterou je třeba prověřit.
     */
    @Test fun manifest_cizimAplikacimJsouOtevreneJenOknoAWidget() {
        val pm = ctx.packageManager
        val info = pm.getPackageInfo(
            ctx.packageName,
            PackageManager.GET_ACTIVITIES or PackageManager.GET_RECEIVERS or PackageManager.GET_SERVICES or PackageManager.GET_PROVIDERS
        )
        val open = ArrayList<String>()
        info.activities?.forEach { if (it.exported && it.permission == null) open += it.name }
        info.receivers?.forEach { if (it.exported && it.permission == null) open += it.name }
        info.services?.forEach { if (it.exported && it.permission == null) open += it.name }
        info.providers?.forEach { if (it.exported && it.readPermission == null && it.writePermission == null) open += it.name }
        // Poslední dvě jména patří jen zkušebnímu (debug) sestavení – nástroje Compose; ve vydané aplikaci nejsou.
        val allowed = setOf(
            MainActivity::class.java.name, HayekWidgetReceiver::class.java.name,
            "androidx.compose.ui.tooling.PreviewActivity", "androidx.activity.ComponentActivity",
        )
        assertTrue("hlavní okno musí jít spustit", MainActivity::class.java.name in open)
        assertEquals("volně přístupné součásti navíc", emptyList<String>(), open.filter { it !in allowed })
    }

    /** DOKAZUJE: zálohování dat aplikace (do cloudu i přes kabel) je v manifestu vypnuté. OČEKÁVÁM: projde. */
    @Test fun manifest_zalohovaniJeVypnute() {
        assertEquals(0, ctx.applicationInfo.flags and ApplicationInfo.FLAG_ALLOW_BACKUP)
    }

    /**
     * DOKAZUJE: hodnota ukládaná do nastavení „povolit snímky obrazovky“ nikdy neodemkne obrazovky s tajemstvím:
     * i s povolenými snímky hlásí ViewModel na každé tajné obrazovce a při kontrole slov „chránit okno“.
     * (Seznam tajných obrazovek hlídá HardeningTest; tady jde o to, že volba uživatele ho nepřebije.)
     * OČEKÁVÁM: projde.
     */
    @Test fun snimkyObrazovky_volbaUzivateleNeodemkneTajneObrazovky() {
        val vm = WalletViewModel(ctx)
        vm.setScreenshots(true)
        vm.screen = Screen.Home
        assertFalse("na běžné obrazovce jsou snímky povolené", vm.screenProtected)
        val w = "abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon about"
        for (s in listOf(Screen.Dice, Screen.Restore, Screen.LnSetup, Screen.Export, Screen.Seed, Screen.ShowSeed(w), Screen.Verify(w))) {
            vm.screen = s
            assertTrue("tajná obrazovka $s musí být chráněná", vm.screenProtected)
        }
        vm.screen = Screen.Home
        vm.fingerprintCheck = {}
        assertTrue("kontrola slov po změně otisků musí být chráněná", vm.screenProtected)
    }

    // ------------------------------------------------------------------ část 2, bod 1: faktura Lightning

    /**
     * DOKAZUJE: faktura, kterou uzel rozebral a aplikace ukázala, je znak po znaku ta, která se pak platí.
     * lnDecode i pay volají cleanInvoice; kdyby druhé „čištění“ z už vyčištěné faktury udělalo jiný text
     * (předpona lightning:, sjednocený odkaz bitcoin:…?lightning=…, mezery, velká písmena), zaplatilo by se
     * něco jiného, než co uživatel viděl. Zkouší ruční záludnosti i 20 000 náhodných vstupů.
     * OČEKÁVÁM: projde.
     */
    @Test fun faktura_platiSePresneTaKteraSeUkazala() {
        val inv = "lnbc" + "1p".repeat(40)
        fun stable(raw: String) {
            val shown = LndClient.cleanInvoice(raw)
            // Uzel rozebere jen text začínající „ln“; cokoli jiného odmítne a k platbě nedojde.
            if (shown.startsWith("ln")) assertEquals("vstup: $raw", shown, LndClient.cleanInvoice(shown))
        }
        listOf(
            inv, inv.uppercase(), "lightning:$inv", "LIGHTNING:${inv.uppercase()}", " $inv\n", inv.chunked(4).joinToString(" "),
            "bitcoin:bc1qcr8te4kr609gcawutmrza0j4xv80jy8z306fyu?amount=0.1&lightning=$inv",
            "bitcoin:bc1qcr8te4kr609gcawutmrza0j4xv80jy8z306fyu?lightning=$inv&lightning=lnbc2",
            "BITCOIN:BC1QCR8TE4KR609GCAWUTMRZA0J4XV80JY8Z306FYU?LIGHTNING=${inv.uppercase()}",
            "lightning:lightning:$inv", "lightning: bitcoin:x?lightning=$inv", "lnbitcoin:?lightning=lnbc1",
            "lightning:bitcoin:?lightning=lightning:$inv",
        ).forEach(::stable)
        val parts = listOf("lightning:", "bitcoin:", "?lightning=", "&lightning=", "LIGHTNING:", "ln", "lnbc", " ", "\n", "&", "=", "x", "1")
        val rnd = Random(12)
        repeat(20_000) { stable((1..(1 + rnd.nextInt(7))).joinToString("") { parts[rnd.nextInt(parts.size)] }) }
    }
}
