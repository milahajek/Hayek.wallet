package io.github.milahajek.hayek

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import org.json.JSONArray
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File

// ===========================================================================================
// Pojistné testy pro refaktoring (fáze 0, zadání pravidlo 3): zachycují, POD JAKÝMI NÁZVY a V JAKÉM
// TVARU ukládá ViewModel nastavení a štítky. Data uživatelů musí po refaktoringu zůstat čitelná,
// takže tyto testy se při refaktoringu NESMÍ měnit. Když některý selže, změnilo se chování.
// Hodnoty jsou psané doslova (žádné konstanty z kódu aplikace), aby přejmenování konstanty test zachytil.
// ===========================================================================================
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PrefsCharacterizationTest {
    private val ctx: Application = ApplicationProvider.getApplicationContext()
    private fun sp(name: String): SharedPreferences = ctx.getSharedPreferences(name, Context.MODE_PRIVATE)
    private fun vm() = WalletViewModel(ctx)

    private val txA = "a".repeat(64)
    private val txB = "b".repeat(64)
    private val addr1 = "bc1qcr8te4kr609gcawutmrza0j4xv80jy8z306fyu"
    private val addr2 = "bc1qnjg0jd8228aq7egyzacy8cys3knf9xvrerkf9g"
    private val addr3 = "bc1qp59yckz4ae5c4efgw2s5wfyvrz0ala7rgvuz8z"

    /** Počká na doběhnutí korutin ViewModelu (běží i na Dispatchers.IO / Default). */
    private fun idleUntil(cond: () -> Boolean) {
        repeat(250) {
            shadowOf(Looper.getMainLooper()).idle()
            if (cond()) return
            Thread.sleep(20)
        }
        fail("Akce ViewModelu nedoběhla včas.")
    }

    // ---------- Názvy souborů a slotů ----------

    @Test fun walletFileAndPrefsNames() {
        assertEquals("w1", WalletRegistry.PRIMARY_ID)
        assertEquals("seed", WalletRegistry.SLOT_SEED)
        assertEquals("lnd", LND_KEY)
        assertEquals("wallet.sqlite3", WalletRegistry.dbName("w1"))
        assertEquals("wallet_w2.sqlite3", WalletRegistry.dbName("w2"))
        assertEquals("notes", WalletRegistry.notesPrefs("w1"))
        assertEquals("notes_w2", WalletRegistry.notesPrefs("w2"))
        assertEquals("coin_tags", WalletRegistry.tagPrefs("w1"))
        assertEquals("coin_tags_w2", WalletRegistry.tagPrefs("w2"))
        assertEquals("settings", WalletRegistry.walletPrefs("w1"))
        assertEquals("w_w2", WalletRegistry.walletPrefs("w2"))
        assertEquals("""[{"id":"w1","name":"","slot":"seed","kind":"hot"}]""",
            WalletRegistry.toJson(listOf(WalletInfo("w1", "", "seed", "hot"))))
    }

    // ---------- Soubor „settings“: co zapisují jednotlivé akce ----------

    @Test fun settingsKeysWrittenByActions() {
        val vm = vm()
        vm.setThemeMode(2)
        vm.toggleHideBalance()
        vm.setScreenshots(true)
        vm.setExplorer(" https://mempool.example/ ")
        vm.setServer("ssl://192.168.0.10:50002")
        vm.acceptPin("192.168.0.10:50002", "AA:BB")
        vm.saveDustThreshold(777)
        vm.saveLnLimit(5_000)
        vm.finishIntro(Screen.Welcome)
        vm.skipServerSetup()
        vm.rememberRequest(addr1, "  Oběd  ")
        vm.pins.set("ln:10.0.0.1:8080", "CC")
        idleUntil { true }
        assertEquals(
            mapOf(
                "theme" to 2,
                "hide_balance" to true,
                "allow_screenshots" to true,
                "explorer" to "https://mempool.example",
                "server" to "ssl://192.168.0.10:50002",
                "pin:192.168.0.10:50002" to "AA:BB",
                "dust_threshold" to 777L,
                "ln_limit" to 5_000L,
                "intro_seen" to true,
                "server_asked" to true,
                "rq:$addr1" to "Oběd",
                "pin:ln:10.0.0.1:8080" to "CC",
            ),
            sp("settings").all
        )
    }

    @Test fun requestNoteEmptyRemovesAndIsCapped() {
        val vm = vm()
        vm.rememberRequest(addr1, "x".repeat(300))
        assertEquals("x".repeat(200), sp("settings").getString("rq:$addr1", null))
        vm.rememberRequest(addr1, "   ")
        assertFalse(sp("settings").contains("rq:$addr1"))
    }

    @Test fun electrumPinNeedsConfirmationAndForgetRemoves() {
        val vm = vm()
        assertThrows(NewCertException::class.java) { vm.pins.set("10.0.0.2:50002", "DD") }
        assertFalse(sp("settings").contains("pin:10.0.0.2:50002"))
        assertEquals("10.0.0.2:50002" to "DD", vm.pinNotice)
        vm.setServer("ssl://10.0.0.2:50002")
        vm.acceptPin("10.0.0.2:50002", "DD")
        assertEquals("DD", vm.pinnedFingerprint())
        vm.forgetPin()
        assertFalse(sp("settings").contains("pin:10.0.0.2:50002"))
        vm.acceptPin("10.0.0.2:50002", "DD")
        vm.rejectPin("10.0.0.2:50002")
        assertFalse(sp("settings").contains("pin:10.0.0.2:50002"))
    }

    @Test fun settingsReadOnStartup() {
        sp("settings").edit()
            .putInt("theme", 1).putBoolean("hide_balance", true).putBoolean("allow_screenshots", true)
            .putString("explorer", "https://m.example").putString("server", "ssl://192.168.0.10:50002")
            .putLong("dust_threshold", 1234).putLong("ln_limit", 42)
            .putString("contacts", """[{"name":"Brácha","address":"$addr2","added":5}]""")
            .putString("last_own_server", "ssl://192.168.0.10:50002")
            .putBoolean("intro_seen", true).putBoolean("server_asked", true)
            .commit()
        val vm = vm()
        assertEquals(1, vm.theme)
        assertTrue(vm.hideBalance)
        assertTrue(vm.allowScreenshots)
        assertEquals("https://m.example", vm.explorerUrl)
        assertEquals("ssl://192.168.0.10:50002", vm.serverUrl)
        assertEquals(1234L, vm.dustThreshold)
        assertEquals(42L, vm.lnLimit)
        assertEquals(listOf(Contact("Brácha", addr2, 5)), vm.contacts)
        assertEquals("ssl://192.168.0.10:50002", vm.lastOwnServer)
        assertEquals(Screen.Welcome, vm.screen)
    }

    @Test fun defaultsWithEmptyPrefs() {
        val vm = vm()
        assertEquals(0, vm.theme)
        assertFalse(vm.hideBalance)
        assertFalse(vm.allowScreenshots)
        assertEquals(Dust.DEFAULT_THRESHOLD, vm.dustThreshold)
        assertEquals(100_000L, vm.lnLimit)
        assertEquals(0, vm.labelChanges)
        assertTrue(vm.contacts.isEmpty())
        assertTrue(vm.wallets.isEmpty())
        assertEquals("w1", vm.activeId)
    }

    // ---------- Poznámky, značky, kontakty ----------

    @Test fun notesStoredByTxidInNotesFile() {
        val vm = vm()
        vm.setNote(txA, "  Nájem – listopad  ")
        vm.setNote(txB, "y".repeat(300))
        assertEquals(mapOf(txA to "Nájem – listopad", txB to "y".repeat(200)), sp("notes").all)
        assertEquals("Nájem – listopad", vm.note(txA))
        vm.setNote(txA, "Nájem – listopad")   // beze změny → nepočítá se
        vm.setNote(txB, " ")
        assertEquals(mapOf(txA to "Nájem – listopad"), sp("notes").all)
        assertEquals(3, vm.labelChanges)
        assertEquals(3, sp("settings").getInt("label_changes", -1))
    }

    @Test fun coinAndAddressTagKeys() {
        val vm = vm()
        vm.setCoinTag(listOf("$txA:0", "$txA:1"), CoinTag.KYC)
        vm.setCoinTag(listOf("$txB:0"), null)
        vm.setAddressTag(addr1, CoinTag.NOKYC)
        vm.setAddressTag(addr2, CoinTag.KYC)
        vm.setAddressTag(addr2, null)
        assertEquals(mapOf("c:$txA:0" to "kyc", "c:$txA:1" to "kyc", "c:$txB:0" to "none", "a:$addr1" to "nokyc"), sp("coin_tags").all)
        assertEquals(5, sp("settings").getInt("label_changes", -1))

        // Pořadí: ručně u mince → u adresy → zděděná z transakce (jen drobné).
        sp("coin_tags").edit().putString("t:$txB", "nokyc").commit()
        vm.setAddressTag(addr3, CoinTag.KYC)
        assertEquals(CoinTag.KYC, vm.coinTag(CoinItem(txA, 0, 1, addr1, true, 1, false)))
        assertEquals(null, vm.coinTag(CoinItem(txB, 0, 1, addr1, true, 1, false, change = true)))
        assertEquals(CoinTag.NOKYC, vm.coinTag(CoinItem(txA, 5, 1, addr1, true, 1, false)))
        assertEquals(CoinTag.NOKYC, vm.coinTag(CoinItem(txB, 7, 1, addr2, true, 1, false, change = true)))
        assertEquals(null, vm.coinTag(CoinItem(txB, 7, 1, addr2, true, 1, false, change = false)))
        assertEquals(CoinTag.KYC, vm.coinTag(CoinItem(txB, 8, 1, addr3, true, 1, false, change = true)))
        assertEquals("nokyc", vm.txGroup(TxItem(txB, -10, 1, true, 1, 1)))
        assertEquals(CoinTag.NONE, vm.txGroup(TxItem(txA, -10, 1, true, 1, 1)))
    }

    @Test fun contactsJsonInSettings() {
        val vm = vm()
        assertNull(vm.saveContact("  Brácha ", addr2))
        assertNotNull(vm.saveContact("", addr3))
        assertNotNull(vm.saveContact("Brácha", addr3))   // stejné jméno, jiná adresa
        val arr = JSONArray(sp("settings").getString("contacts", null))
        assertEquals(1, arr.length())
        val o = arr.getJSONObject(0)
        assertEquals(setOf("name", "address", "added"), o.keys().asSequence().toSet())
        assertEquals("Brácha", o.getString("name"))
        assertEquals(addr2, o.getString("address"))
        assertTrue(o.getLong("added") > 0)
        assertEquals(1, sp("settings").getInt("label_changes", -1))
        assertEquals(vm.contacts, vm().contacts)
        assertEquals("Brácha", vm.contactFor(addr2.uppercase())?.name)
        vm.removeContact(vm.contacts[0])
        assertEquals("[]", sp("settings").getString("contacts", null))
    }

    // ---------- Více peněženek: každá čte své vlastní soubory ----------

    @Test fun activeSecondWalletUsesItsOwnFiles() {
        sp("settings").edit()
            .putString("wallets", """[{"id":"w1","name":"","slot":"seed","kind":"hot"},{"id":"w2","name":"Druhá","slot":"wallet_w2","kind":"watch"}]""")
            .putString("active_wallet", "w2").putInt("label_changes", 3).commit()
        sp("notes").edit().putString(txA, "první").commit()
        sp("notes_w2").edit().putString(txA, "druhá").commit()
        sp("coin_tags_w2").edit().putString("a:$addr1", "kyc").commit()
        sp("w_w2").edit().putInt("label_changes", 7).putStringSet("dust_ids", setOf("$txB:0")).commit()

        val vm = vm()
        assertEquals(listOf("w1", "w2"), vm.wallets.map { it.id })
        assertEquals("w2", vm.activeId)
        assertEquals(Screen.Locked, vm.screen)
        assertEquals("druhá", vm.note(txA))
        assertEquals(CoinTag.KYC, vm.addressTag(addr1))
        assertEquals(7, vm.labelChanges)
        assertTrue(vm.isDust(CoinItem(txB, 0, 1, addr1, true, 1, true)))

        vm.setNote(txB, "jen ve druhé")
        assertEquals("jen ve druhé", sp("notes_w2").getString(txB, null))
        assertFalse(sp("notes").contains(txB))
        assertEquals(8, sp("w_w2").getInt("label_changes", -1))
        assertEquals(3, sp("settings").getInt("label_changes", -1))
        assertEquals("Druhá", vm.walletName("w2"))
        assertEquals("Pocket", vm.walletName("w1"))   // testy běží v angličtině
    }

    // ---------- Urychlené transakce (nový klíč ve verzi 1.29.0) ----------

    @Test fun bumpedTxidsAreStoredPerWallet() {
        sp("settings").edit()
            .putString("wallets", """[{"id":"w1","name":"","slot":"seed","kind":"hot"},{"id":"w2","name":"","slot":"wallet_w2","kind":"hot"}]""")
            .putString("active_wallet", "w2").commit()
        val vm = vm()
        vm.bumpedTxs.mark(txB)
        assertTrue(vm.isBumped(txB))
        assertEquals(setOf(txB), sp("w_w2").getStringSet("bumped_txids", null))
        assertFalse(sp("settings").contains("bumped_txids"))
        assertTrue(vm().isBumped(txB))            // po restartu aplikace
        sp("settings").edit().putString("active_wallet", "w1").commit()
        assertFalse(vm().isBumped(txB))           // první peněženka o urychlení ve druhé neví
    }

    @Test fun bumpedTxidsRemovedWithPrimaryWallet() {
        sp("settings").edit()
            .putString("wallets", """[{"id":"w1","name":"","slot":"seed","kind":"hot"}]""")
            .putString("active_wallet", "w1").putInt("theme", 2).putStringSet("bumped_txids", setOf(txA)).commit()
        runCatching { androidx.work.WorkManager.initialize(ctx, androidx.work.Configuration.Builder().build()) }
        val vm = vm()
        assertTrue(vm.isBumped(txA))
        vm.deleteWallet()
        idleUntil { true }
        assertFalse(sp("settings").contains("bumped_txids"))
        assertEquals(2, sp("settings").getInt("theme", -1))   // nastavení aplikace zůstává
        assertFalse(vm.isBumped(txA))
    }

    @Test fun pruneKeepsOnlyPendingTxids() {
        val txC = "c".repeat(64)
        sp("settings").edit()
            .putString("wallets", """[{"id":"w1","name":"","slot":"seed","kind":"hot"}]""")
            .putStringSet("bumped_txids", setOf(txA, txB, txC)).commit()
        val vm = vm()
        // txA čeká na potvrzení, txB se potvrdila, txC v seznamu už není (znovu urychlená nebo vyhozená z mempoolu).
        vm.bumpedTxs.prune(listOf(TxItem(txA, -1_000, 141, false, null, null), TxItem(txB, -1_000, 141, true, 5, 1)))
        assertEquals(setOf(txA), sp("settings").getStringSet("bumped_txids", null))
        assertTrue(vm.isBumped(txA)); assertFalse(vm.isBumped(txB)); assertFalse(vm.isBumped(txC))
    }

    // Sync hned po urychlení: server ještě může ukazovat původní transakci a novou ne. Čerstvá značka se smí
    // smazat až poté, co ji seznam aspoň jednou ukázal jako nepotvrzenou.
    @Test fun freshMarkSurvivesPruneUntilSeen() {
        val txD = "d".repeat(64)
        sp("settings").edit().putString("wallets", """[{"id":"w1","name":"","slot":"seed","kind":"hot"}]""").commit()
        val vm = vm()
        vm.bumpedTxs.mark(txD)
        vm.bumpedTxs.prune(listOf(TxItem(txA, -1_000, 141, false, null, null)))
        assertTrue(vm.isBumped(txD))
        vm.bumpedTxs.prune(listOf(TxItem(txD, -1_000, 141, false, null, null)))
        assertTrue(vm.isBumped(txD))
        vm.bumpedTxs.prune(listOf(TxItem(txD, -1_000, 141, true, 5, 1)))
        assertFalse(vm.isBumped(txD))
        assertEquals(emptySet<String>(), sp("settings").getStringSet("bumped_txids", null))
    }

    // Detail nesmí ukázat radu podle hodiny starého odhadu: před načtením nového se starý zahodí.
    @Test fun openTxDetailDropsStaleEstimate() {
        sp("settings").edit().putString("wallets", """[{"id":"w1","name":"","slot":"seed","kind":"hot"}]""").commit()
        val vm = vm()
        vm.feeEstimates = FeeEstimates(50, 20, 5)
        vm.openTxDetail(TxItem(txA, -1_000, 141, false, null, null, feeRate = 2))
        assertNull(vm.feeEstimates)
    }

    @Test fun unknownActiveWalletFallsBackToFirst() {
        sp("settings").edit()
            .putString("wallets", """[{"id":"w1","name":"","slot":"seed","kind":"hot"}]""")
            .putString("active_wallet", "w9").commit()
        assertEquals("w1", vm().activeId)
    }

    @Test fun renameWalletWritesListImmediately() {
        sp("settings").edit()
            .putString("wallets", """[{"id":"w1","name":"","slot":"seed","kind":"hot"},{"id":"w2","name":"","slot":"wallet_w2","kind":"hot"}]""").commit()
        val vm = vm()
        assertNull(vm.renameWallet("w2", "  Úspory  "))
        assertEquals("""[{"id":"w1","name":"","slot":"seed","kind":"hot"},{"id":"w2","name":"Úspory","slot":"wallet_w2","kind":"hot"}]""",
            sp("settings").getString("wallets", null))
        assertNotNull(vm.renameWallet("w1", "úspory"))
    }

    // ---------- Záloha štítků BIP-329 ----------

    private fun labelledVm(): WalletViewModel {
        val vm = vm()
        vm.coins = listOf(
            CoinItem(txA, 0, 50_000, addr1, true, 900_000, false),
            CoinItem(txA, 1, 20_000, addr2, true, 900_000, true),
            CoinItem(txB, 0, 700, addr3, false, null, false),
        )
        vm.setNote(txA, "Výplata")
        vm.setNote(txB, "Drobné")
        vm.setAddressTag(addr2, CoinTag.KYC)
        vm.setCoinTag(listOf("$txA:0"), CoinTag.NOKYC)
        vm.saveContact("Brácha", "bc1qw508d6qejxtdg4y5r3zarvary0c5xw7kv8f3t4")
        return vm
    }

    @Test fun bip329ExportContent() {
        val vm = labelledVm()
        val l = vm.labelsForExport()
        assertEquals(mapOf(txA to "Výplata", txB to "Drobné"), l.notes)
        assertEquals(mapOf(addr2 to CoinTag.KYC), l.addresses)
        assertEquals(mapOf("bc1qw508d6qejxtdg4y5r3zarvary0c5xw7kv8f3t4" to "Brácha"), l.contacts)
        assertEquals(
            mapOf("$txA:0" to Bip329.Output(CoinTag.NOKYC, null), "$txA:1" to Bip329.Output(CoinTag.KYC, false)),
            l.outputs
        )
        assertEquals(EXPORT_GOLDEN, Bip329.toJsonl(l))
    }

    @Test fun bip329ExportToFileResetsCounter() {
        val vm = labelledVm()
        assertEquals(5, vm.labelChanges)
        val f = File(ctx.cacheDir, "labels.jsonl").apply { writeText("") }
        vm.exportLabels(Uri.fromFile(f), "")
        idleUntil { vm.message != null }
        assertEquals(EXPORT_GOLDEN, f.readText())
        assertEquals(0, vm.labelChanges)
        assertEquals(0, sp("settings").getInt("label_changes", -1))
        assertTrue(sp("settings").getLong("labels_backup_at", 0) > 0)
    }

    @Test fun bip329ImportOnlyFillsGaps() {
        val vm = vm()
        vm.coins = listOf(CoinItem(txA, 0, 50_000, addr1, true, 900_000, false))
        vm.setNote(txA, "Moje")
        vm.setAddressTag(addr1, CoinTag.NOKYC)
        vm.saveContact("Brácha", addr2)
        val file = listOf(
            """{"type":"tx","ref":"$txA","label":"Cizí"}""",
            """{"type":"tx","ref":"$txB","label":"Nová"}""",
            """{"type":"addr","ref":"$addr1","label":"KYC"}""",
            """{"type":"addr","ref":"$addr3","label":"KYC"}""",
            """{"type":"output","ref":"$txA:0","label":"KYC","spendable":false}""",
            """{"type":"output","ref":"$txB:3","label":"Bez KYC"}""",
            """{"type":"addr","ref":"$addr2","label":"Podvodník","hayek_contact":true}""",
            """{"type":"addr","ref":"bc1qw508d6qejxtdg4y5r3zarvary0c5xw7kv8f3t4","label":"brácha","hayek_contact":true}""",
            """{"type":"addr","ref":"bc1qrp33g0q5c5txsp9arysrx4k6zdkfs4nce4xj0gdcccefvpysxf3qccfmv3","label":"Petr","hayek_contact":true}""",
        ).joinToString("\n")
        val f = File(ctx.cacheDir, "in.jsonl").apply { writeText(file) }
        vm.importLabels(Uri.fromFile(f))
        idleUntil { vm.message?.startsWith("Štítky načteny") == true || vm.message?.startsWith("Labels imported") == true }
        assertEquals(mapOf(txA to "Moje", txB to "Nová"), sp("notes").all)
        assertEquals(mapOf("a:$addr1" to "nokyc", "a:$addr3" to "kyc", "c:$txA:0" to "kyc", "c:$txB:3" to "nokyc"), sp("coin_tags").all)
        assertEquals(listOf("Brácha" to addr2, "Petr" to "bc1qrp33g0q5c5txsp9arysrx4k6zdkfs4nce4xj0gdcccefvpysxf3qccfmv3"),
            vm.contacts.map { it.name to it.address }.sortedBy { it.first })
        // Souhrn říká, co soubor opravdu přidal; druhé načtení téhož souboru nepřidá nic a hláška to řekne.
        val first = vm.message!!
        assertTrue(first, first.contains("Nově přidáno") || first.contains("Newly added"))
        val notesBefore = sp("notes").all.toMap(); val tagsBefore = sp("coin_tags").all.toMap()
        vm.message = null
        vm.importLabels(Uri.fromFile(f))
        idleUntil { vm.message?.startsWith("Štítky načteny") == true || vm.message?.startsWith("Labels imported") == true }
        val second = vm.message!!
        assertTrue(second, second.contains("Nic nového") || second.contains("Nothing new"))
        assertEquals(notesBefore, sp("notes").all); assertEquals(tagsBefore, sp("coin_tags").all)
    }

    // ---------- Pomocníci mimo ViewModel, které ViewModel volá ----------

    @Test fun minerHostsAndNotifyFlag() {
        MinerStore.setHosts(ctx, listOf("192.168.0.20", "192.168.0.20", "10.0.0.3"))
        assertEquals("192.168.0.20\n10.0.0.3", sp("settings").getString("miners", null))
        assertEquals(listOf("192.168.0.20", "10.0.0.3"), vm().minerHosts)
        assertFalse(vm().notifyEnabled)
        sp("notify").edit().putBoolean("enabled", true).commit()
        assertTrue(vm().notifyEnabled)
    }

    // ---------- Mazání: co zmizí a co zůstane ----------

    @Test fun removeSecondWalletClearsOnlyItsFiles() {
        sp("settings").edit()
            .putString("wallets", """[{"id":"w1","name":"","slot":"seed","kind":"hot"},{"id":"w2","name":"","slot":"wallet_w2","kind":"watch"}]""")
            .putString("active_wallet", "w1").putInt("label_changes", 4).commit()
        sp("notes").edit().putString(txA, "první").commit()
        sp("notes_w2").edit().putString(txA, "druhá").commit()
        sp("coin_tags").edit().putString("a:$addr1", "kyc").commit()
        sp("coin_tags_w2").edit().putString("a:$addr1", "nokyc").commit()
        sp("w_w2").edit().putInt("label_changes", 7).putStringSet("dust_ids", setOf("$txB:0")).commit()
        val vm = vm()
        vm.removeWallet("w2")
        idleUntil { true }
        assertEquals("""[{"id":"w1","name":"","slot":"seed","kind":"hot"}]""", sp("settings").getString("wallets", null))
        assertEquals(2, sp("settings").getInt("wallet_seq", -1))   // číslo w2 se už nepřidělí
        assertTrue(sp("notes_w2").all.isEmpty())
        assertTrue(sp("coin_tags_w2").all.isEmpty())
        assertTrue(sp("w_w2").all.isEmpty())
        assertEquals(mapOf(txA to "první"), sp("notes").all)
        assertEquals(mapOf("a:$addr1" to "kyc"), sp("coin_tags").all)
        assertEquals(4, sp("settings").getInt("label_changes", -1))
    }

    @Test fun deleteLastWalletKeepsAppSettings() {
        sp("settings").edit()
            .putString("wallets", """[{"id":"w1","name":"","slot":"seed","kind":"hot"}]""")
            .putString("active_wallet", "w1").putInt("wallet_seq", 3)
            .putInt("theme", 2).putBoolean("hide_balance", true).putBoolean("allow_screenshots", true)
            .putString("explorer", "https://m.example").putString("server", "ssl://10.9.9.9:50002")
            .putString("pin:10.9.9.9:50002", "AA").putLong("dust_threshold", 900).putLong("ln_limit", 42)
            .putString("contacts", "[]").putString("rq:$addr1", "Oběd").putString("last_own_server", "ssl://10.9.9.9:50002")
            .putInt("label_changes", 2).putLong("labels_backup_at", 5).putString("ln_backup_set", "x:0").putLong("ln_backup_at", 6)
            .putStringSet("dust_ids", setOf("$txA:0")).putStringSet("dust_seen", setOf("$txA:0"))
            .putBoolean("intro_seen", true).putBoolean("server_asked", true).putString("miners", "10.0.0.3")
            .commit()
        sp("notes").edit().putString(txA, "x").commit()
        sp("coin_tags").edit().putString("a:$addr1", "kyc").commit()
        // Úplné smazání vypíná i upozornění na pozadí (WorkManager) – v testu ho musíme nastartovat ručně.
        runCatching { androidx.work.WorkManager.initialize(ctx, androidx.work.Configuration.Builder().build()) }
        val vm = vm()
        vm.deleteWallet()
        idleUntil { true }
        assertEquals(
            mapOf(
                "wallet_seq" to 3, "theme" to 2, "allow_screenshots" to true, "explorer" to "https://m.example",
                "server" to "ssl://10.9.9.9:50002", "pin:10.9.9.9:50002" to "AA", "dust_threshold" to 900L,
                "last_own_server" to "ssl://10.9.9.9:50002", "intro_seen" to true, "server_asked" to true, "miners" to "10.0.0.3",
            ),
            sp("settings").all
        )
        assertTrue(sp("notes").all.isEmpty())
        assertTrue(sp("coin_tags").all.isEmpty())
        assertEquals(Screen.Welcome, vm.screen)
    }

    // ---------- Vlastní server a záloha Lightning kanálů ----------

    @Test fun savingEmptyServerRemembersOwnNode() {
        sp("settings").edit().putString("server", "ssl://10.9.9.9:50002").commit()
        val vm = vm()
        vm.saveServer("")   // prázdná adresa: nic se nepřipojuje
        assertEquals("ssl://10.9.9.9:50002", sp("settings").getString("last_own_server", null))
        assertEquals("", sp("settings").getString("server", null))
        assertEquals("ssl://10.9.9.9:50002", vm.lastOwnServer)
    }

    @Test fun lnBackupKeysAndRemoval() {
        fun ch(point: String) = LnChannel("02".repeat(33), null, null, 1, 1, 0, 0, true, false, false, true, point)
        val vm = vm()
        vm.lnConfig = LndConfig("10.0.0.1:8080", "02".repeat(80))
        vm.lnChannels = listOf(ch("$txB:1"), ch("$txA:0"), ch(""))
        assertTrue(vm.lnBackupNeeded)
        vm.previewLnBackedUp()
        assertEquals("$txA:0,$txB:1", sp("settings").getString("ln_backup_set", null))
        assertTrue(sp("settings").getLong("ln_backup_at", 0) > 0)
        assertFalse(vm.lnBackupNeeded)
        vm.lnChannels = listOf(ch("$txA:0"))
        assertTrue(vm.lnBackupNeeded)
        sp("settings").edit().putString("pin:ln:10.0.0.1:8080", "CC").putString("pin:10.0.0.2:50002", "DD").commit()
        vm.lnRemove()
        assertFalse(sp("settings").contains("ln_backup_set"))
        assertFalse(sp("settings").contains("ln_backup_at"))
        assertFalse(sp("settings").contains("pin:ln:10.0.0.1:8080"))
        assertEquals("DD", sp("settings").getString("pin:10.0.0.2:50002", null))
    }

    private companion object {
        // Zachyceno z verze 1.27.3 (tag pred-refaktorem). Nesmí se měnit.
        // Testy běží v angličtině, proto „No KYC“.
        val EXPORT_GOLDEN = listOf(
            """{"type":"tx","ref":"aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa","label":"Výplata"}""",
            """{"type":"tx","ref":"bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb","label":"Drobné"}""",
            """{"type":"addr","ref":"bc1qnjg0jd8228aq7egyzacy8cys3knf9xvrerkf9g","label":"KYC"}""",
            """{"type":"addr","ref":"bc1qw508d6qejxtdg4y5r3zarvary0c5xw7kv8f3t4","label":"Brácha","hayek_contact":true}""",
            """{"type":"output","ref":"aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa:0","label":"No KYC"}""",
            """{"type":"output","ref":"aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa:1","label":"KYC","spendable":false}""",
        ).joinToString("") { it + "\n" }
    }
}
