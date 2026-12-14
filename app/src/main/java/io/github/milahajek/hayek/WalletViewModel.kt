package io.github.milahajek.hayek

import android.app.Application
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

sealed interface Screen {
    data object Locked : Screen
    data object Welcome : Screen
    /** První spuštění: výběr serveru (vlastní uzel / veřejný). */
    data object ServerSetup : Screen
    /** Úvodní průvodce; [back] = kam se vrátit. */
    data class Intro(val back: Screen) : Screen
    data object Dice : Screen
    data class ShowSeed(val words: String) : Screen
    data class Verify(val words: String) : Screen
    data object Restore : Screen
    data object WatchImport : Screen
    data object Coins : Screen
    data object Export : Screen
    data object Home : Screen
    data object Receive : Screen
    data object Send : Screen
    data object Settings : Screen
    data object Seed : Screen
    /** Stav sítě: veřejné údaje z uzlu / serveru (bloky, těžba, poplatky). */
    data object Network : Screen
    /** Všechny transakce; [filter] = klíč značky (CoinTag / „none“), null = bez filtru. */
    data class History(val filter: String? = null) : Screen
    data object Lightning : Screen
    data object LnPay : Screen
    data object LnReceive : Screen
    data object LnSetup : Screen
}

const val TX_MIXED = "mixed"
const val LND_KEY = "lnd"
fun encodeLndSecret(c: LndConfig) = c.hostPort + "|" + c.macaroonHex
fun decodeLndSecret(s: String) = LndConfig(s.substringBefore("|"), s.substringAfter("|"))

class WalletViewModel(app: Application) : AndroidViewModel(app) {
    init { Lang.init(app) }


    private val prefs = app.getSharedPreferences(Settings.FILE, Context.MODE_PRIVATE)
    /** Soubor nastavení „settings“ – čtení a zápis jen přes Settings.kt (stejné klíče). */
    private val settings = Settings(prefs)
    val store = SecureStore(app)
    private val lock = Mutex()
    /** Aktivní (zobrazená) peněženka. */
    private var core: WalletCore? = null

    // ---------- Více peněženek ----------
    /** Seznam peněženek. Stávající jediná peněženka se stane první („Kapesní“) a její data zůstanou, kde byla. */
    var wallets by mutableStateOf(WalletRegistry.loadOrMigrate(settings.walletsJson(), store.hasSeed(), ""))
        private set
    var activeId by mutableStateOf(settings.activeWallet()?.takeIf { id -> wallets.any { it.id == id } }
        ?: wallets.firstOrNull()?.id ?: WalletRegistry.PRIMARY_ID)
        private set
    val activeWallet: WalletInfo? get() = wallets.find { it.id == activeId }
    /** Je v telefonu aspoň jedna peněženka (→ po spuštění zámek). */
    val hasWallet: Boolean get() = wallets.isNotEmpty() || store.hasSeed()
    /** Peněženky, které se po odemčení nepodařilo otevřít (lze je odebrat v Nastavení). */
    fun isBroken(id: String) = cores.isNotEmpty() && id !in cores
    /** Otevřené peněženky (jen v paměti, dokud je aplikace odemčená). */
    private val cores = mutableMapOf<String, WalletCore>()
    private val states = mutableMapOf<String, WalletState>()
    /** Zůstatky všech peněženek pro přehled (id → sat). */
    var balances by mutableStateOf<Map<String, Long>>(emptyMap())
        private set
    val totalAll: Long get() = wallets.sumOf { balances[it.id] ?: 0L }
    /** Peněženka, které patří zadaná adresa z tlačítka „Do mé peněženky“ (pro přenos značek). */
    var ownTarget by mutableStateOf<Pair<String, String>?>(null)
    /** true = zakládá se další peněženka (obrazovky založení mají cestu zpět do aplikace). */
    var adding by mutableStateOf(false)
        private set

    // ---------- Soubory vybrané uživatelem (systémový dialog) ----------
    private suspend fun writeUri(uri: android.net.Uri, bytes: ByteArray) = withContext(Dispatchers.IO) {
        val out = getApplication<Application>().contentResolver.openOutputStream(uri, "wt")
            ?: throw java.io.IOException(L("Soubor se nepodařilo otevřít.", "Couldn't open the file.", "Die Datei konnte nicht geöffnet werden.", "No se pudo abrir el archivo.", "Não foi possível abrir o arquivo.", "Impossibile aprire il file.", "Nie udało się otworzyć pliku.", "Impossible d'ouvrir le fichier."))
        out.use { it.write(bytes) }
    }

    /** Načte soubor, nejvýš [max] bajtů (větší soubor odmítne dřív, než ho celý načte do paměti). */
    private suspend fun readUri(uri: android.net.Uri, max: Int = 5_000_000): ByteArray = withContext(Dispatchers.IO) {
        val input = getApplication<Application>().contentResolver.openInputStream(uri)
            ?: throw java.io.IOException(L("Soubor se nepodařilo otevřít.", "Couldn't open the file.", "Die Datei konnte nicht geöffnet werden.", "No se pudo abrir el archivo.", "Não foi possível abrir o arquivo.", "Impossibile aprire il file.", "Nie udało się otworzyć pliku.", "Impossible d'ouvrir le fichier."))
        input.use { s ->
            val buf = java.io.ByteArrayOutputStream()
            val chunk = ByteArray(64 * 1024)
            while (true) {
                val n = s.read(chunk); if (n < 0) break
                buf.write(chunk, 0, n)
                require(buf.size() <= max) { L("Soubor je příliš velký.", "The file is too large.", "Die Datei ist zu groß.", "El archivo es demasiado grande.", "O arquivo é grande demais.", "Il file è troppo grande.", "Plik jest za duży.", "Le fichier est trop volumineux.") }
            }
            buf.toByteArray()
        }
    }

    private fun dbFile(id: String) = File(getApplication<Application>().filesDir, WalletRegistry.dbName(id))
    private fun sp(name: String) = getApplication<Application>().getSharedPreferences(name, Context.MODE_PRIVATE)
    /** Nastavení konkrétní peněženky (prach, počítadlo štítků). U první peněženky „settings“ jako dřív. */
    private var wPrefs = sp(WalletRegistry.walletPrefs(activeId))

    fun walletName(w: WalletInfo): String = w.name.ifBlank {
        val same = wallets.filter { it.kind == w.kind }
        val base = if (w.isWatch) L("Chlaďák", "Cold storage", "Cold Storage", "Almacenamiento en frío", "Armazenamento a frio", "Cassaforte", "Skarbiec", "Coffre") else L("Kapesní", "Pocket", "Unterwegs", "Bolsillo", "Bolso", "Tascabile", "Kieszonkowy", "Poche")
        if (same.size > 1 && same.indexOf(w) > 0) "$base ${same.indexOf(w) + 1}" else base
    }
    fun walletName(id: String): String = wallets.find { it.id == id }?.let { walletName(it) } ?: ""

    private fun saveWallets(list: List<WalletInfo>) {
        // commit: seznam musí být na disku dřív, než se smaže nebo přidá tajemství. Selhání zápisu je chyba,
        // ne tichý úspěch – jinak by po restartu peněženka „zmizela“ (kontrola 17, nález 3).
        if (!settings.saveWalletsJson(WalletRegistry.toJson(list))) throw StorageWriteException()
        wallets = list
    }

    /** Jen pro náhledy obrazovek v testech: kanály jsou zálohované. */
    internal fun previewLnBackedUp() {
        lnChannels?.let {
            settings.setLnBackedUp(channelSetKey(it), System.currentTimeMillis())
        }
    }

    /** Jen pro náhledy obrazovek v testech. */
    internal fun previewWallets(
        list: List<WalletInfo>, bal: Map<String, Long>, active: String, addingMode: Boolean = false
    ) {
        wallets = list; balances = bal; activeId = active; adding = addingMode
    }

    /** Vrací chybovou hlášku, nebo null. Dvě peněženky se stejným názvem by šly zaměnit (třeba na obrazovce Přijmout). */
    fun renameWallet(id: String, name: String): String? {
        if (wallets.any { it.id != id && walletName(it).trim().equals(name.trim(), ignoreCase = true) })
            return L("Peněženku s tímto názvem už máte.", "You already have a wallet with this name.", "Du hast bereits eine Wallet mit diesem Namen.", "Ya tienes una billetera con este nombre.", "Você já tem uma carteira com este nome.", "Hai già un portafoglio con questo nome.", "Masz już portfel o tej nazwie.", "Vous avez déjà un portefeuille portant ce nom.")
        runCatching { saveWallets(wallets.map { if (it.id == id) it.copy(name = name.trim().take(30)) else it }) }
            .onFailure { return it.message }
        refreshNotifyList()
        return null
    }

    /** Přepne zobrazenou peněženku. */
    fun switchWallet(id: String) {
        sendDraft = null
        if (id == activeId || id !in cores) return
        // Během rozpracované operace (příprava platby, synchronizace…) nepřepínat –
        // výsledek by se zapsal k jiné peněžence.
        if (busy) {
            message = L(
                "Chvilku – dokončuji předchozí akci. Pak můžete přepnout.",
                "One moment – finishing the previous action. Then you can switch.",
                "Einen Moment – die vorherige Aktion wird abgeschlossen. Danach kannst du wechseln.",
                "Un momento: se está terminando la acción anterior. Después podrás cambiar.",
                "Um momento: finalizando a ação anterior. Depois você poderá trocar.",
                "Un attimo – sto completando l'azione precedente. Poi potrai cambiare.",
                "Chwileczkę – kończę poprzednią czynność. Potem możesz przełączyć.",
                "Un instant – je termine l'action précédente. Ensuite, vous pourrez changer."
            )
            return
        }
        activate(id)
        screen = Screen.Home
        run { syncNow() }
    }

    private fun activate(id: String) {
        activeId = id
        settings.setActiveWallet(id)
        core = cores[id]
        state = states[id]
        coins = emptyList()
        chainProof = emptyMap(); verifyChain()
        notesPrefs = sp(WalletRegistry.notesPrefs(id)); notesVersion++
        tagPrefs = sp(WalletRegistry.tagPrefs(id)); tagsVersion++
        wPrefs = sp(WalletRegistry.walletPrefs(id))
        bumpedTxs.reload()
        dustIds = wPrefs.getStringSet("dust_ids", emptySet())!!.toSet()
        labelChanges = wPrefs.getInt("label_changes", 0)
        selected = emptySet(); prepared = null; payFrom = null; ownTarget = null
        txDetail = null; bumpPrepared = null; hideSeed(); offerLabelsImport = false
        // Import čekající na heslo patřil předchozí peněžence – do nové se nesmí dokončit (kontrola 19, A5).
        labelsImportNeedsPassword = null
        refreshWatchCheck(id)
    }

    // ---------- Kontrola sledovací peněženky proti Coldcardu ----------

    /** První přijímací adresa aktivní sledovací peněženky (null u peněženky s klíči nebo dokud se nespočítá). */
    var watchFirstAddress by mutableStateOf<String?>(null); internal set
    /** Uživatel potvrdil, že první adresa sedí s displejem Coldcardu. U peněženky s klíči vždy true. */
    var watchAddrConfirmed by mutableStateOf(true); internal set

    private fun refreshWatchCheck(id: String) {
        val c = core
        if (c == null || !c.watchOnly) { watchFirstAddress = null; watchAddrConfirmed = true; return }
        watchFirstAddress = null; watchAddrConfirmed = false
        val prefs = wPrefs
        viewModelScope.launch {
            val a = runCatching { lock.withLock { withContext(Dispatchers.IO) { c.firstAddress() } } }.getOrNull()
            if (activeId != id || core !== c) return@launch   // mezitím přepnuto na jinou peněženku
            watchFirstAddress = a
            watchAddrConfirmed = WatchCheck.isConfirmed(prefs, a)
        }
    }

    fun confirmWatchAddress() {
        val a = watchFirstAddress ?: return
        WatchCheck.confirm(wPrefs, a)
        watchAddrConfirmed = true
        message = L(
            "Potvrzeno ✔ Sledovací peněženka patří k vašemu Coldcardu.",
            "Confirmed ✔ This watch-only wallet belongs to your Coldcard.",
            "Bestätigt ✔ Diese Watch-only-Wallet gehört zu deiner Coldcard.",
            "Confirmado ✔ Esta billetera de solo lectura pertenece a tu Coldcard.",
            "Confirmado ✔ Esta carteira somente leitura pertence à sua Coldcard.",
            "Confermato ✔ Questo portafoglio in sola lettura appartiene alla tua Coldcard.",
            "Potwierdzono ✔ Ten portfel tylko do podglądu należy do twojego Coldcarda.",
            "Confirmé ✔ Ce portefeuille en lecture seule appartient à votre Coldcard."
        )
    }

    fun rejectWatchAddress() {
        message = L(
            "⚠ Adresy se neshodují. Na tuto peněženku nic neposílejte: Coldcard k ní nemusí mít klíče.\n\n" +
                "Častá příčina: na Coldcardu je zapnutá passphrase, nebo jste exportovali jiný účet či typ adres. " +
                "Peněženku smažte v ⚙ Nastavení a přidejte ji znovu ze správného exportu.",
            "⚠ The addresses don't match. Don't send anything to this wallet: the Coldcard may not hold its keys.\n\n" +
                "Common causes: a passphrase is active on the Coldcard, or you exported a different account or address type. " +
                "Delete the wallet in ⚙ Settings and add it again from the correct export.",
            "⚠ Die Adressen stimmen nicht überein. Sende nichts an diese Wallet: Die Coldcard hat dafür womöglich keine Schlüssel.\n\n" +
                "Häufige Ursache: Auf der Coldcard ist eine Passphrase aktiv, oder du hast ein anderes Konto oder einen anderen Adresstyp exportiert. " +
                "Lösche die Wallet unter ⚙ Einstellungen und füge sie aus dem richtigen Export neu hinzu.",
            "⚠ Las direcciones no coinciden. No envíes nada a esta billetera: puede que la Coldcard no tenga sus claves.\n\n" +
                "Causa habitual: hay una passphrase activa en la Coldcard, o exportaste otra cuenta u otro tipo de direcciones. " +
                "Borra la billetera en ⚙ Ajustes y vuelve a añadirla desde la exportación correcta.",
            "⚠ Os endereços não conferem. Não envie nada para esta carteira: a Coldcard pode não ter as chaves dela.\n\n" +
                "Causa comum: há uma passphrase ativa na Coldcard, ou você exportou outra conta ou outro tipo de endereço. " +
                "Apague a carteira em ⚙ Configurações e adicione-a de novo a partir da exportação correta.",
            "⚠ Gli indirizzi non corrispondono. Non inviare nulla a questo portafoglio: la Coldcard potrebbe non averne le chiavi.\n\nCause frequenti: sulla Coldcard è attiva una passphrase, oppure hai esportato un altro account o un altro tipo di indirizzi. Elimina il portafoglio in ⚙ Impostazioni e aggiungilo di nuovo dall'esportazione corretta.",
            "⚠ Adresy się nie zgadzają. Nic nie wysyłaj na ten portfel: Coldcard może nie mieć do niego kluczy.\n\nCzęste przyczyny: na Coldcard włączona jest passphrase albo wyeksportowałeś inne konto lub inny typ adresów. Usuń portfel w ⚙ Ustawieniach i dodaj go ponownie z poprawnego eksportu.",
            "⚠ Les adresses ne correspondent pas. N'envoyez rien à ce portefeuille : la Coldcard n'en détient peut-être pas les clés.\n\nCauses fréquentes : une phrase secrète est active sur la Coldcard, ou vous avez exporté un autre compte ou un autre type d'adresses. Supprimez le portefeuille dans ⚙ Réglages et ajoutez-le à nouveau à partir de l'export correct."
        )
    }

    private fun remember(id: String, s: WalletState) {
        if (wallets.none { it.id == id }) return   // mezitím smazaná
        states[id] = s
        balances = balances + (id to s.totalSat)
    }

    /** Ostatní peněženky se načtou potichu na pozadí (kvůli celkovému přehledu). */
    private fun syncOthersQuietly() {
        val others = cores.filterKeys { it != activeId }
        if (others.isEmpty()) return
        val epoch = lockEpoch
        viewModelScope.launch {
            others.forEach { (id, c) ->
                runCatching {
                    lock.withLock {
                        val s = withContext(Dispatchers.IO) { c.sync(); c.state() }
                        if (epoch == lockEpoch) remember(id, s)   // po zamčení už nic nedoplňovat
                    }
                }
            }
        }
    }

    /** Další přijímací adresa jiné vlastní peněženky (pro „Do mé peněženky“). */
    fun ownAddress(id: String): String? {
        val s = states[id] ?: return null
        ownTarget = id to s.address
        return s.address
    }

    /** Patří adresa některé z vašich peněženek? (vrací id) – podle adres, které už peněženky znají. */
    fun ownWalletOf(address: String): String? =
        ownTarget?.takeIf { it.second == address }?.first
            ?: states.entries.firstOrNull { (id, s) -> id != activeId && s.address == address }?.key

    var screen by mutableStateOf<Screen>(
        when {
            wallets.isNotEmpty() || store.hasSeed() -> Screen.Locked
            !settings.introSeen() -> Screen.Intro(Screen.Welcome)
            needServerSetup() -> Screen.ServerSetup
            else -> Screen.Welcome
        }
    )

    /** Nová instalace bez nastaveného serveru: než se založí peněženka, zeptáme se, kam se připojovat. */
    private fun needServerSetup() =
        settings.server().isNullOrBlank() && !settings.serverAsked()

    fun finishIntro(back: Screen) {
        settings.setIntroSeen()
        screen = if (back == Screen.Welcome && !hasWallet && needServerSetup()) Screen.ServerSetup else back
    }

    /** Volba serveru při prvním spuštění (peněženka ještě neexistuje, není co chránit ověřením). */
    fun chooseServer(url: String) {
        try { ServerAddr.parse(url) } catch (e: Exception) { message = e.message; return }
        setServer(url); skipServerSetup()
    }
    fun skipServerSetup() {
        settings.setServerAsked()
        screen = if (isOpen) Screen.Home else Screen.Welcome
    }

    // ---------- Vzhled: skrytí zůstatku, motiv, prohlížeč bloků, snímky obrazovky – viz Appearance.kt ----------
    private val appearance = Appearance(settings)
    var hideBalance: Boolean
        get() = appearance.hideBalance
        private set(v) { appearance.hideBalance = v }
    fun toggleHideBalance(): Unit = appearance.toggleHideBalance()
    /** Částka, nebo hvězdičky, pokud je zůstatek skrytý. */
    fun amount(sat: Long, sign: Boolean = false): String = appearance.amount(sat, sign)

    // ---------- Poznámky a značky mincí KYC / bez KYC (jen v telefonu) – viz LabelsModel.kt ----------
    // Soubory zobrazené peněženky; mění je activate() a deleteEverything(), LabelsModel je čte přes funkce.
    private var notesPrefs = sp(WalletRegistry.notesPrefs(activeId))
    private var tagPrefs = sp(WalletRegistry.tagPrefs(activeId))
    // Pozor na pořadí: { labelChanged() } a { refreshMiners() } míří na labelsBackup a minersModel, které vznikají
    // níž. Funkce, které je volají (setNote, setCoinTag, saveContact, refreshNetwork…), se proto nesmí volat
    // z inicializace vlastností ani z init { } nad jejich deklarací – spadlo by to na NullPointerException.
    private val labelsModel = LabelsModel({ notesPrefs }, { tagPrefs }, { state }, { prepared = null }, { labelChanged() })
    var notesVersion: Int
        get() = labelsModel.notesVersion
        private set(v) { labelsModel.notesVersion = v }
    fun note(txid: String): String = labelsModel.note(txid)
    fun setNote(txid: String, text: String): Unit = labelsModel.setNote(txid, text)

    var tagsVersion: Int
        get() = labelsModel.tagsVersion
        private set(v) { labelsModel.tagsVersion = v }
    private fun tagRaw(k: String): String? = labelsModel.tagRaw(k)
    fun coinTag(c: CoinItem): CoinTag? = labelsModel.coinTag(c)
    fun coinTagKey(c: CoinItem): String = labelsModel.coinTagKey(c)
    fun addressTag(address: String): CoinTag? = labelsModel.addressTag(address)
    fun setCoinTag(ids: Collection<String>, tag: CoinTag?): Unit = labelsModel.setCoinTag(ids, tag)
    fun setAddressTag(address: String, tag: CoinTag?): Unit = labelsModel.setAddressTag(address, tag)
    /** Ze které skupiny platit, když jsou v peněžence mince s různými značkami (klíč CoinTag nebo „none“). */
    var payFrom by mutableStateOf<String?>(null)
    /** Skupiny nezmrazených mincí: klíč → součet. */
    fun spendableGroups(): Map<String, Long> =
        coins.filter { !it.frozen }.groupBy { coinTagKey(it) }.mapValues { (_, v) -> v.sumOf { it.valueSat } }
    /**
     * Do které skupiny transakce patří: klíč CoinTag, [CoinTag.NONE], nebo [TX_MIXED].
     * Odeslaná platba podle utracených mincí (nebo uložené značky „t:“), přijatá podle vlastních výstupů.
     */
    fun txGroup(tx: TxItem): String = labelsModel.txGroup(tx)
    /** Patří transakce do filtru (null = všechny)? Smíšená transakce patří do obou značek. */
    fun txMatches(tx: TxItem, filter: String?): Boolean = labelsModel.txMatches(tx, filter)
    fun openHistory(filter: String?) { screen = Screen.History(filter) }

    // ---- Stav sítě – viz NetworkModel.kt ----
    private val networkModel = NetworkModel(
        getApplication(), { viewModelScope }, lock, { core }, { serverUrl }, { refreshMiners() }, { friendly(it) }
    )
    var netStats: NetworkStats?
        get() = networkModel.netStats
        set(v) { networkModel.netStats = v }
    var netLoading: Boolean
        get() = networkModel.netLoading
        set(v) { networkModel.netLoading = v }
    var netError: String?
        get() = networkModel.netError
        set(v) { networkModel.netError = v }
    var networkReturn: Screen = Screen.Home
    fun openNetwork() {
        if (screen != Screen.Network) networkReturn = screen
        screen = Screen.Network
        refreshNetwork()
    }
    // ---- Domácí těžaři (jen čtení, jen domácí síť) – viz MinersModel.kt ----
    private val minersModel = MinersModel(getApplication()) { viewModelScope }
    var minerHosts: List<String>
        get() = minersModel.minerHosts
        set(v) { minersModel.minerHosts = v }
    var miners: List<MinerStats>?
        get() = minersModel.miners
        set(v) { minersModel.miners = v }
    var minersLoading: Boolean
        get() = minersModel.minersLoading
        set(v) { minersModel.minersLoading = v }
    fun addMiner(input: String): Boolean = minersModel.addMiner(input)
    fun removeMiner(host: String): Unit = minersModel.removeMiner(host)
    fun refreshMiners(): Unit = minersModel.refreshMiners()

    /** Načte statistiky ze serveru. Neblokuje ostatní práci (nenastavuje busy), jen sdílí zámek spojení. */
    fun refreshNetwork(): Unit = networkModel.refreshNetwork()

    fun inputTags(p: PreparedTx): List<CoinTag?> =
        p.inputIds.map { id -> coins.find { it.id == id }?.let { coinTag(it) } }

    // ---------- Upozornění na příchozí platby (na pozadí) – viz NotifyModel.kt ----------
    private val notifyModel = NotifyModel(
        app, { viewModelScope }, { wallets }, { cores }, { walletName(it) }, { message = it }
    )
    var notifyEnabled: Boolean
        get() = notifyModel.notifyEnabled
        private set(v) { notifyModel.notifyEnabled = v }
    fun setNotify(on: Boolean): Unit = run { notifyModel.setNotify(on) }

    /** Po přidání / smazání / přejmenování peněženky aktualizuje hlídání na pozadí (bez ztráty už viděných plateb). */
    private fun refreshNotifyList(): Unit = notifyModel.refreshNotifyList()

    // ---------- Adresář a žádost o platbu – viz ContactsModel.kt ----------
    private val contactsModel = ContactsModel(
        settings, { state?.address }, { coins }, { note(it) }, { txid, text -> setNote(txid, text) }, { labelChanged() }
    )
    var contacts: List<Contact>
        get() = contactsModel.contacts
        private set(v) { contactsModel.contacts = v }
    fun contactFor(address: String): Contact? = contactsModel.contactFor(address)
    /** Vrací chybovou hlášku, nebo null při úspěchu. */
    fun saveContact(name: String, address: String, replacing: Contact? = null): String? =
        contactsModel.saveContact(name, address, replacing)
    fun removeContact(c: Contact): Unit = contactsModel.removeContact(c)

    /** Popis z žádosti o platbu se po příchodu peněz sám zapíše jako poznámka k transakci. */
    fun rememberRequest(address: String, label: String): Unit = contactsModel.rememberRequest(address, label)
    private fun applyRequestNotes(): Unit = contactsModel.applyRequestNotes()

    // ---------- Ochrana proti prachu (dust attack) ----------
    var dustThreshold by mutableStateOf(settings.dustThreshold())
        private set
    fun saveDustThreshold(v: Long) { dustThreshold = v; settings.setDustThreshold(v) }
    private var dustIds by mutableStateOf(wPrefs.getStringSet("dust_ids", emptySet())!!.toSet())
    fun isDust(c: CoinItem) = c.id in dustIds
    fun txHasDust(txid: String) = coins.any { it.txid == txid && it.id in dustIds }

    /** Volat uvnitř zámku po načtení mincí. Novou podezřelou minci jednou zmrazí; ručně rozmrazenou už nechá být. */
    private suspend fun guardDust(c: WalletCore) {
        val seen = wPrefs.getStringSet("dust_seen", emptySet())!!.toSet()
        val found = Dust.findNew(coins, dustThreshold, seen)
        if (found.isEmpty()) return
        val toFreeze = found.filter { !it.frozen }
        withContext(Dispatchers.IO) { toFreeze.forEach { c.setFrozen(it.txid, it.vout, true) } }
        dustIds = dustIds + found.map { it.id }
        wPrefs.edit().putStringSet("dust_seen", seen + found.map { it.id }).putStringSet("dust_ids", dustIds).apply()
        if (toFreeze.isNotEmpty()) {
            coins = withContext(Dispatchers.IO) { c.coins() }
            labelChanged()
            message = (
                if (toFreeze.size == 1) L(
                    "Přišla podezřelá drobná platba ${formatSat(toFreeze[0].valueSat)}.",
                    "A suspicious tiny payment arrived: ${formatSat(toFreeze[0].valueSat)}.",
                    "Eine verdächtige Kleinstzahlung ist eingegangen: ${formatSat(toFreeze[0].valueSat)}.",
                    "Ha llegado un pago minúsculo sospechoso: ${formatSat(toFreeze[0].valueSat)}.",
                    "Chegou um pagamento minúsculo suspeito: ${formatSat(toFreeze[0].valueSat)}.",
                    "È arrivato un pagamento minuscolo sospetto: ${formatSat(toFreeze[0].valueSat)}.",
                    "Przyszła podejrzana drobna płatność: ${formatSat(toFreeze[0].valueSat)}.",
                    "Un paiement minuscule suspect est arrivé : ${formatSat(toFreeze[0].valueSat)}."
                )
                else L(
                    "Přišlo ${toFreeze.size} podezřelých drobných plateb (celkem ${formatSat(toFreeze.sumOf { it.valueSat })}).",
                    "${toFreeze.size} suspicious tiny payments arrived (total ${formatSat(toFreeze.sumOf { it.valueSat })}).",
                    "${toFreeze.size} verdächtige Kleinstzahlungen sind eingegangen (gesamt ${formatSat(toFreeze.sumOf { it.valueSat })}).",
                    "Han llegado ${toFreeze.size} pagos minúsculos sospechosos (total ${formatSat(toFreeze.sumOf { it.valueSat })}).",
                    "Chegaram ${toFreeze.size} pagamentos minúsculos suspeitos (total ${formatSat(toFreeze.sumOf { it.valueSat })}).",
                    "Pagamenti minuscoli sospetti arrivati: ${toFreeze.size} (totale ${formatSat(toFreeze.sumOf { it.valueSat })}).",
                    "Przyszły podejrzane drobne płatności: ${toFreeze.size} (razem ${formatSat(toFreeze.sumOf { it.valueSat })}).",
                    "Paiements minuscules suspects arrivés : ${toFreeze.size} (total ${formatSat(toFreeze.sumOf { it.valueSat })})."
                )
            ) +
                L(
                    "\n\nZmrazil jsem ji, aby se při placení nepropojila s vašimi ostatními mincemi (ochrana proti „dust attacku“). ",
                    "\n\nI froze it so it won't get linked with your other coins when paying (protection against a „dust attack“). ",
                    "\n\nIch habe sie eingefroren, damit sie beim Bezahlen nicht mit deinen anderen Coins verknüpft wird (Schutz vor einem „Dust-Angriff“). ",
                    "\n\nLo he congelado para que no se vincule con tus otras monedas al pagar (protección contra un „dust attack“). ",
                    "\n\nEu o congelei para que não seja ligado às suas outras moedas ao pagar (proteção contra um „dust attack“). ",
                    "\n\nL'ho congelato perché non venga collegato alle tue altre monete quando paghi (protezione da un «attacco dust»). ",
                    "\n\nZamroziłem ją, żeby przy płaceniu nie została powiązana z twoimi innymi monetami (ochrona przed „atakiem pyłowym”). ",
                    "\n\nJe l'ai gelé pour qu'il ne soit pas lié à vos autres pièces lors d'un paiement (protection contre une « attaque par poussière »). "
                ) +
                L(
                    "Pokud jde o platbu, kterou čekáte, rozmrazíte ji v Mincích (❄).",
                    "If it's a payment you're expecting, unfreeze it in Coins (❄).",
                    "Wenn es eine Zahlung ist, die du erwartest, taue sie unter Coins (❄) auf.",
                    "Si es un pago que esperabas, descongélalo en Monedas (❄).",
                    "Se for um pagamento que você esperava, descongele-o em Moedas (❄).",
                    "Se è un pagamento che aspetti, scongelalo in Monete (❄).",
                    "Jeśli to płatność, na którą czekasz, odmroź ją w Monetach (❄).",
                    "Si c'est un paiement que vous attendez, dégelez-le dans Pièces (❄)."
                )
        }
    }

    // ---------- Záloha štítků (BIP-329) – viz LabelsBackup.kt ----------
    private val labelsBackup = LabelsBackup(
        settings, { wPrefs }, { notesPrefs }, { tagPrefs }, labelsModel, contactsModel,
        { coins }, { coins = it }, { state?.address }, { core }, lock, { prepared = null },
        { readUri(it) }, { uri, bytes -> writeUri(uri, bytes) }, { message = it }
    )
    /** Po obnově ze slov nabídnout načtení zálohy štítků. */
    var offerLabelsImport: Boolean
        get() = labelsBackup.offerLabelsImport
        set(v) { labelsBackup.offerLabelsImport = v }
    /** Počet změn štítků od poslední zálohy (poznámky, značky, zmrazení). */
    var labelChanges: Int
        get() = labelsBackup.labelChanges
        private set(v) { labelsBackup.labelChanges = v }
    val lastLabelsBackup: Long get() = labelsBackup.lastLabelsBackup
    private fun labelChanged(): Unit = labelsBackup.labelChanged()

    /** Sestaví zálohu: poznámky, značky adres, značky a zmrazení současných mincí. */
    fun labelsForExport(): Bip329.Labels = labelsBackup.labelsForExport()

    /** Uloží zálohu do souboru (uri ze systémového dialogu). Prázdné heslo = nešifrovaně (čitelné i ve Sparrow). */
    fun exportLabels(uri: android.net.Uri, password: String): Unit = run {
        core?.let { refreshCoins(it) }   // záloha musí obsahovat značky a zmrazení všech mincí, i bez spojení
        labelsBackup.exportLabels(uri, password)
    }

    var labelsImportNeedsPassword: android.net.Uri?
        get() = labelsBackup.labelsImportNeedsPassword
        set(v) { labelsBackup.labelsImportNeedsPassword = v }

    /** Načte zálohu. U šifrovaného souboru bez hesla si o heslo řekne. */
    fun importLabels(uri: android.net.Uri, password: String? = null): Unit = run { labelsBackup.importLabels(uri, password) }

    // ---------- Detail transakce a urychlení (RBF) ----------
    var txDetail by mutableStateOf<TxItem?>(null)
    var bumpPrepared by mutableStateOf<PreparedBump?>(null)
    var bumpSuggested by mutableStateOf<Long?>(null)
    /** Nepotvrzené transakce, které tahle peněženka urychlila (v seznamu „urychleno“). */
    val bumpedTxs = BumpedTxs { wPrefs }
    fun isBumped(txid: String): Boolean = bumpedTxs.isBumped(txid)

    /** Detail transakce se má zavřít (s uložením poznámky) a otevřít Nastavení u adresy Mempoolu. */
    var leaveForExplorerSettings by mutableStateOf(false)
    /** Nastavení má po otevření skočit na políčko s adresou Mempoolu. */
    var focusExplorerSetting by mutableStateOf(false)

    /**
     * Hlášku „Odkazy jsou vypnuté“ právě ukázala sama aplikace. Tlačítko „Otevřít nastavení“ se nabízí podle této
     * události, ne podle shody textu – stejnou větu by jinak mohl poslat i připojený uzel (kontrola 19, A11).
     */
    var explorerOffShown by mutableStateOf(false)
        private set
    fun showExplorerOff() { message = explorerOffMessage(); explorerOffShown = true }

    /** Z hlášky „Odkazy jsou vypnuté“ rovnou k políčku s adresou Mempoolu. */
    fun requestExplorerSettings() {
        explorerOffShown = false
        message = null
        if (txDetail != null) leaveForExplorerSettings = true   // detail se zavře sám, aby uložil poznámku
        else openExplorerSettings()
    }

    fun openExplorerSettings() {
        leaveForExplorerSettings = false
        focusExplorerSetting = true
        screen = Screen.Settings
    }

    fun openTxDetail(tx: TxItem) {
        txDetail = tx; bumpPrepared = null; bumpSuggested = null
        // Starý odhad (např. z obrazovky Odeslat) by v detailu dal radu podle neaktuálních čísel – raději žádnou.
        if (!tx.confirmed && tx.deltaSat < 0) feeEstimates = null
        val c = core ?: return
        // Odhad poplatků potřebuje každá nepotvrzená odchozí platba (rada „stačí / nestačí“ v detailu),
        // návrh sazby na urychlení jen ta, kterou jde urychlit.
        if (!tx.confirmed && tx.deltaSat < 0) viewModelScope.launch {
            val e = loadFeeEstimates()
            feeEstimates = e
            // Předvyplňuje se běžná sazba (ne „Rychle“): odhad dává server a přemrštěný by uživatel snadno odklikl.
            if (tx.canBump) bumpSuggested = maxOf(e?.normal ?: 2L, (tx.feeRate ?: 1) + 1)
        }
    }

    /** Potvrzené mince, jejichž blok (zatím) neprošel naším ověřením řetězu – výsledek chybí. */
    private fun unverifiedTxids(): Set<String> =
        coins.filter { it.confirmed && it.txid !in chainProof }.map { it.txid }.toSet()

    fun prepareBump(rate: String) = run {
        val c = core ?: return@run
        val tx = txDetail ?: return@run
        refreshCoins(c)
        val r = rate.trim().toLongOrNull() ?: throw IllegalArgumentException(
            L("Zadejte poplatek v sat/vB.", "Enter the fee in sat/vB.", "Gib die Gebühr in sat/vB ein.", "Introduce la comisión en sat/vB.", "Digite a taxa em sat/vB.", "Inserisci la commissione in sat/vB.", "Wpisz opłatę w sat/vB.", "Saisissez les frais en sat/vB.")
        )
        // Na vyšší poplatek se nemají přibírat mince jiné skupiny (KYC / bez KYC), než ze kterých se platilo.
        val group = tagRaw("t:${tx.txid}") ?: CoinTag.keyOf(null)
        // … ani mince, jejichž potvrzení neprošlo (nebo ještě neprošlo) ověřením řetězu bloků.
        // Při „Vždy vybírat mince ručně“ se nepřibere žádná jiná mince (jen drobné z této platby).
        val strict = requireCoinControl
        val others = coins.filter { !it.frozen && it.txid != tx.txid }
        // Mince s odmítnutým nebo neověřeným blokem se nepřiberou nikdy – ani po varování o propojení skupin,
        // které se týká jen soukromí (kontrola 17, nález 4).
        val never = others.filter { it.confirmed && chainProof[it.txid] != true }.map { it.id }.toSet()
        val avoid = never + others.filter { strict || coinTagKey(it) != group }.map { it.id }
        bumpPrepared = lock.withLock { withContext(Dispatchers.IO) { c.prepareBump(tx.txid, r, avoid, strict, never) } }
    }

    /** Volat až po ověření otiskem. */
    fun broadcastBump(seed: String? = null) = run {
        val c = core ?: return@run
        val b = bumpPrepared ?: return@run
        val newId = lock.withLock { withContext(Dispatchers.IO) { c.signAndBroadcastBump(b, seed) } }
        bumpedTxs.mark(newId)
        note(b.oldTxid).takeIf { it.isNotBlank() }?.let { setNote(newId, it) }
        // Drobné zdědí značku původní platby; když se musely přibrat mince jiné skupiny, platí značka směsi.
        val tags = listOf(CoinTag.of(tagRaw("t:${b.oldTxid}"))) +
            b.mixedInputIds.map { id -> coins.find { it.id == id }?.let { coinTag(it) } }
        val newTag = if (b.mixedInputIds.isEmpty()) tags[0] else combineTags(tags)
        newTag?.let { tagPrefs.edit().putString("t:$newId", it.key).apply(); tagsVersion++; labelChanged() }
        bumpPrepared = null; txDetail = null
        success = Success(L("Poplatek zvýšen", "Fee raised", "Gebühr erhöht", "Comisión subida", "Taxa aumentada", "Commissione aumentata", "Opłata podniesiona", "Frais augmentés"))
        message = L(
            "Poplatek zvýšen ✔\nNová transakce nahradila původní.\nTXID: $newId",
            "Fee raised ✔\nThe new transaction replaced the original.\nTXID: $newId",
            "Gebühr erhöht ✔\nDie neue Transaktion hat die ursprüngliche ersetzt.\nTXID: $newId",
            "Comisión subida ✔\nLa nueva transacción sustituyó a la original.\nTXID: $newId",
            "Taxa aumentada ✔\nA nova transação substituiu a original.\nTXID: $newId",
            "Commissione aumentata ✔\nLa nuova transazione ha sostituito l'originale.\nTXID: $newId",
            "Opłata podniesiona ✔\nNowa transakcja zastąpiła pierwotną.\nTXID: $newId",
            "Frais augmentés ✔\nLa nouvelle transaction a remplacé l'originale.\nTXID : $newId"
        )
        syncAfterBroadcast()
    }

    /**
     * Načtení z uzlu hned po odeslání. Server (electrs) ještě chvíli nabízí právě nahrazenou transakci, uzel ji už
     * nezná a načtení na tom selže. Odeslání přitom proběhlo: chyba načtení proto nesmí přepsat hlášku o úspěchu
     * (dřív se po urychlení ukázalo „nepodařilo se spojit s uzlem“). Zkusí se jednou znovu po krátké pauze.
     */
    private suspend fun syncAfterBroadcast() {
        if (runCatching { syncNow() }.isSuccess) return
        kotlinx.coroutines.delay(3000)
        runCatching { syncNow() }
    }
    var state by mutableStateOf<WalletState?>(null)
    var busy by mutableStateOf(false)
    var message by mutableStateOf<String?>(null)
    /** Krátká animace úspěchu (zobrazí se před zprávou). */
    var success by mutableStateOf<Success?>(null)
    var prepared by mutableStateOf<PreparedTx?>(null)
    var feeRate by mutableStateOf("2")
    var feeEstimates by mutableStateOf<FeeEstimates?>(null)
    var feeChoice by mutableStateOf(FeeChoice.NORMAL)

    fun chooseFee(choice: FeeChoice) {
        feeChoice = choice
        feeEstimates?.rate(choice)?.let { feeRate = it.toString() }
        prepared = null
    }

    private suspend fun loadFeeEstimates(): FeeEstimates? {
        val c = core ?: return null
        return try { lock.withLock { withContext(Dispatchers.IO) { c.feeEstimates() } } } catch (_: Exception) { null }
    }
    var rolls by mutableStateOf("")
    /** Uživatel vědomě ponechal nerovnoměrné rozložení hodů (DiceCheck.unevenWarning). Každá změna hodů ho zruší. */
    var unevenKept by mutableStateOf(false)
        private set
    var revealSeed by mutableStateOf(false)
    var connected by mutableStateOf<Boolean?>(null)
    /** 0 = podle telefonu, 1 = světlý, 2 = tmavý */
    var theme: Int
        get() = appearance.theme
        private set(v) { appearance.theme = v }
    var coins by mutableStateOf<List<CoinItem>>(emptyList())
    var selected by mutableStateOf<Set<String>>(emptySet())
    var explorerUrl: String
        get() = appearance.explorerUrl
        private set(v) { appearance.explorerUrl = v }

    fun setExplorer(url: String): Unit = appearance.setExplorer(url)

    /** Adresa transakce ve vlastním Mempoolu, nebo null, když není nastaven. */
    fun txLink(txid: String, vout: Int? = null): String? = appearance.txLink(txid, vout)

    /** Adresa, kterou se má předvyplnit obrazovka Odeslat (např. dar). */
    var sendPrefill: String = ""
    /** Rozepsaná platba po dobu, kdy je uživatel ve výběru mincí. Zamčením a opuštěním výběru jinam zaniká. */
    var sendDraft: SendDraft? = null

    /** Kam se vrátit z obrazovky mincí. */
    var coinsReturn: Screen = Screen.Home
    var serverUrl by mutableStateOf(settings.server() ?: DEFAULT_SERVER)
        private set

    // ---------- Potvrzení / odmítnutí / zapomenutí certifikátu – viz PinsModel.kt ----------
    private val pinsModel = PinsModel(
        settings,
        afterAccept = { if (announceConnect) connectAndAnnounce() else if (isOpen) sync() },
        disconnectAll = {
            connected = false
            announceConnect = false
            cores.values.forEach { it.disconnect() }
        },
        setMessage = { message = it },
    )
    /** Uložené otisky certifikátů uzlů (veřejné údaje, nejsou tajné). */
    val pins = object : PinStore {
        override fun get(hostPort: String) = settings.pin(hostPort)
        override fun set(hostPort: String, fingerprint: String) {
            // Lightning má vlastní potvrzení otisku předem (lnProbe) – sem přichází až potvrzený.
            // Klíč Lightningu má tvar ln:host:port; Electrum server pojmenovaný „ln“ (ln:50002) sem nepatří.
            if (hostPort.startsWith("ln:") && hostPort.count { it == ':' } >= 2) {
                settings.setPin(hostPort, fingerprint)
                return
            }
            // Electrum uzel: certifikát se uloží až po potvrzení uživatelem a do té doby se nic neposílá
            // (jinak by server, který se za uzel jen vydává, dostal všechny adresy peněženky dřív,
            // než to někdo zkontroluje).
            pinNotice = hostPort to fingerprint
            throw NewCertException(hostPort, fingerprint)
        }
    }
    /** Uživatel otisk potvrdil – uložíme ho a připojíme se. */
    fun acceptPin(hostPort: String, fingerprint: String): Unit = pinsModel.acceptPin(hostPort, fingerprint)
    /** Právě nově uložený certifikát uzlu (adresa, otisk) – zobrazí se k porovnání. */
    var pinNotice: Pair<String, String>?
        get() = pinsModel.pinNotice
        set(v) { pinsModel.pinNotice = v }
    fun rejectPin(hostPort: String): Unit = pinsModel.rejectPin(hostPort)

    /** Otisk certifikátu uloženého pro aktuální server (null = zatím žádný nebo tcp). */
    fun pinnedFingerprint(url: String = serverUrl): String? =
        runCatching { ServerAddr.parse(url) }.getOrNull()?.takeIf { it.ssl }?.let { pins.get(it.hostPort) }

    /** Zapomene uložený certifikát – při příštím spojení se uloží nový. */
    fun forgetPin(url: String = serverUrl): Unit = pinsModel.forgetPin(url)
    var pinVersion: Int
        get() = pinsModel.pinVersion
        set(v) { pinsModel.pinVersion = v }

    /** Slova rozšifrovaná jen pro zobrazení (zapečetěná peněženka); mizí se zavřením obrazovky i se zamčením. */
    var shownSecret by mutableStateOf<String?>(null)
    fun showSeed(seed: String?) { shownSecret = seed; revealSeed = true }
    fun hideSeed() { revealSeed = false; shownSecret = null }
    val seedWords: String? get() = shownSecret?.let { Passphrase.words(it) } ?: core?.mnemonicWords
    val seedPassphrase: String? get() = if (shownSecret != null) Passphrase.of(shownSecret!!) else core?.passphrase

    // ---------- Zapečetěná slova (rozšifrují se jen na jeden podpis) ----------
    private fun slotOf(id: String) = wallets.find { it.id == id }?.slot
    /** true = slova téhle peněženky nejsou v paměti; k podpisu je vydá až čip telefonu po ověření. */
    fun isSealed(id: String = activeId) = cores[id]?.sealed == true
    /** Kapesní peněženky, jejichž slova jsou ještě uložená postaru (po odemčení jsou celou dobu v paměti). */
    private fun legacyHot() = wallets.filter { cores[it.id]?.let { c -> !c.watchOnly && !c.sealed } == true }
    val allSealed get() = legacyHot().isEmpty()
    /** Nabídnout zapnutí ochrany slov čipem (jednou po odemčení / po založení peněženky). */
    var sealPending by mutableStateOf(false)
    private fun offerSeal() { sealPending = legacyHot().isNotEmpty() && store.sealError == null }

    /** Po ověření v dialogu: rozbalí datový klíč a vrátí slova žádaných peněženek (id → slova). */
    fun unsealSeeds(cipher: javax.crypto.Cipher, ids: List<String>): Map<String, String> {
        val dek = store.unwrapDek(cipher)
        try { return ids.mapNotNull { id -> slotOf(id)?.let { id to store.openSealed(dek, it) } }.toMap() } finally {
            dek.fill(0)
        }
    }

    /** Zapečetí slova všech kapesních peněženek datovým klíčem [dek] a otevře je znovu už jen z veřejných klíčů. */
    fun finishSeal(dek: ByteArray, promote: Boolean) = run {
        try {
            val todo = legacyHot().filter { store.hasExtra(store.pubName(it.slot)) }
            if (todo.isEmpty()) { sealPending = false; return@run }
            var failure: String? = null
            lock.withLock {
                withContext(Dispatchers.IO) {
                    try { store.sealSeeds(dek, todo.associate { it.slot to cores[it.id]!!.secret }, promote) }
                    catch (e: Exception) { failure = e.message ?: e.javaClass.simpleName; return@withContext }
                    todo.forEach { w ->
                        val old = cores[w.id]!!
                        runCatching {
                            WalletCore(dbFile(w.id), old.sealedSecret(), serverUrl, pins).also { it.state() }
                        }.getOrNull()?.let { cores[w.id] = it }
                    }
                }
            }
            core = cores[activeId]
            failure?.let { sealFailed(it); return@run }
            store.sealError = null
            keyLevel = withContext(Dispatchers.IO) { store.keyLevel() }
            sealPending = false
            message = L(
                "🔐 Hotovo. Slova jsou teď zamčená klíčem v čipu telefonu a rozšifrují se jen na okamžik podpisu – po odemčení aplikace už nejsou v paměti.",
                "🔐 Done. The words are now locked with a key in the phone's chip and are decrypted only for the moment of signing – after unlocking the app they are no longer in memory.",
                "🔐 Fertig. Die Wörter sind jetzt mit einem Schlüssel im Chip des Telefons eingeschlossen und werden nur für den Moment des Signierens entschlüsselt – nach dem Entsperren der App liegen sie nicht mehr im Speicher.",
                "🔐 Listo. Las palabras están ahora bloqueadas con una clave del chip del teléfono y solo se descifran en el momento de firmar; tras desbloquear la app ya no están en la memoria.",
                "🔐 Pronto. As palavras agora estão trancadas com uma chave no chip do telefone e só são descriptografadas no momento de assinar; depois de desbloquear o app, elas não ficam mais na memória.",
                "🔐 Fatto. Le parole ora sono bloccate con una chiave nel chip del telefono e vengono decifrate solo nel momento della firma – dopo lo sblocco dell'app non sono più in memoria.",
                "🔐 Gotowe. Słowa są teraz zablokowane kluczem w chipie telefonu i odszyfrowywane tylko na chwilę podpisywania – po odblokowaniu aplikacji nie ma ich już w pamięci.",
                "🔐 C'est fait. Les mots sont maintenant verrouillés par une clé dans la puce du téléphone et ne sont déchiffrés qu'au moment de signer – après le déverrouillage de l'appli, ils ne sont plus en mémoire."
            )
        } finally { dek.fill(0) }
    }

    /** Ochranu se nepodařilo zapnout – peněženka funguje dál postaru, chyba se ukáže v Nastavení. */
    fun sealFailed(detail: String) {
        runCatching { if (!store.hasDek()) store.clearPendingDek() }
        store.sealError = detail; sealPending = false
        message = L(
            "Ochranu slov čipem se v tomto telefonu nepodařilo zapnout. Peněženka funguje dál jako dosud, o nic jste nepřišli.\n\nDetail: $detail",
            "Couldn't turn on chip protection of the words on this phone. The wallet keeps working as before, nothing is lost.\n\nDetail: $detail",
            "Der Chip-Schutz der Wörter ließ sich auf diesem Telefon nicht einschalten. Die Wallet funktioniert wie bisher, nichts ist verloren.\n\nDetail: $detail",
            "No se pudo activar la protección de las palabras por chip en este teléfono. La billetera sigue funcionando como antes, no se pierde nada.\n\nDetalle: $detail",
            "Não foi possível ativar a proteção das palavras pelo chip neste telefone. A carteira continua funcionando como antes, nada se perde.\n\nDetalhe: $detail",
            "Non è stato possibile attivare su questo telefono la protezione delle parole nel chip. Il portafoglio funziona come prima, non si è perso nulla.\n\nDettaglio: $detail",
            "Nie udało się włączyć ochrony słów w chipie tego telefonu. Portfel działa jak dotąd, nic nie zostało utracone.\n\nSzczegóły: $detail",
            "Impossible d'activer la protection des mots dans la puce de ce téléphone. Le portefeuille fonctionne comme avant, rien n'est perdu.\n\nDétail : $detail"
        )
    }
    /** Otisk zobrazené peněženky (u hesla se podle něj pozná, že je zadané správně). */
    val walletFingerprint: String? get() = Passphrase.fingerprint(runCatching { core?.publicDescriptor() }.getOrNull())
    /** Heslo navíc pro právě zakládanou peněženku z kostek (jen v paměti do uložení). */
    var newPassphrase by mutableStateOf<String?>(null)
    /**
     * Peněženka, jejíž slova se ověřují po změně otisků: vždy NEJSTARŠÍ kapesní. Ne zobrazená – jinak by si zloděj
     * se znalostí PINu přidal vlastní peněženku a „prokázal se“ jejími slovy.
     */
    val checkWalletId: String? get() = wallets.firstOrNull { cores[it.id]?.let { c -> !c.watchOnly } == true }?.id
    /** Slova zapečetěné peněženky rozšifrovaná jen pro kontrolu po změně otisků. */
    var checkSeedTemp: String? = null
    val checkWords: String? get() = checkWalletId?.let { cores[it]?.mnemonicWords ?: checkSeedTemp }
    fun cancelFingerprintCheck() { fingerprintCheck = null; checkSeedTemp = null }
    val isOpen get() = core != null
    val watchOnly get() = core?.watchOnly == true
    val publicDescriptor: String? get() = core?.publicDescriptor()

    fun setThemeMode(t: Int): Unit = appearance.setThemeMode(t)

    /** Uživatel povolil snímky obrazovky (mimo obrazovky se slovy a klíči – tam jsou zakázané vždy). */
    var allowScreenshots: Boolean
        get() = appearance.allowScreenshots
        private set(v) { appearance.allowScreenshots = v }
    fun setScreenshots(on: Boolean): Unit = appearance.setScreenshots(on)
    val clearClipboard: Boolean get() = appearance.clearClipboard
    fun setClearClipboard(on: Boolean): Unit = appearance.changeClearClipboard(on)
    val requireCoinControl: Boolean get() = appearance.requireCoinControl
    fun setRequireCoinControl(on: Boolean) {
        appearance.changeRequireCoinControl(on)
        // Platba připravená ještě s automatickým výběrem se po zapnutí nesmí dát podepsat.
        if (on) { prepared = null; bumpPrepared = null }
    }
    /** Má být okno právě chráněné proti snímkům a nahrávání? */
    val screenProtected: Boolean get() = !allowScreenshots || isSecretScreen(screen) || fingerprintCheck != null

    /**
     * Počítadlo zamčení. Akce, která začala před zamčením a doběhla až po něm, by jinak peněženku zase „otevřela“
     * (přepnula obrazovku, doplnila zůstatky). Každá akce si proto pamatuje hodnotu ze začátku, a když se mezitím
     * zamklo, po doběhnutí se zamkne znovu (kontrola 10 P3-06, kontrola 20 nález 1).
     */
    private var lockEpoch = 0
    /** Hodnota [lockEpoch] ve chvíli, kdy začalo poslední řádné odemykání (po ověření otiskem / PINem). */
    private var unlockEpoch = -1
    /**
     * Výsledek akce, která doběhla až po zamčení (odesláno, „platba mohla odejít“, chyba). Nesmí se ztratit –
     * ukáže se po příštím odemčení, tedy až po ověření (kontrola 22, nález 2).
     */
    internal var pendingNotice: String? = null
        private set

    private fun relockIfStale(startedAt: Int) {
        if (startedAt == lockEpoch) return
        // Mezitím se uživatel řádně znovu odemkl: stará akce už nic nezamyká (kontrola 22, nález 1).
        if (unlockEpoch == lockEpoch) return
        val notice = message
        lockApp()
        if (notice != null && hasWallet) pendingNotice = notice
    }
    /** Jen pro testy: spustí akci stejnou cestou jako tlačítka aplikace. */
    internal fun runAction(block: suspend () -> Unit) = run(block)

    private fun run(block: suspend () -> Unit) {
        viewModelScope.launch {
            val epoch = lockEpoch
            busy = true
            try {
                block()
            } catch (e: Exception) {
                // Nový certifikát: místo chyby se ukáže dialog s otiskem k potvrzení.
                if (isNewCert(e) == null) message = friendly(e) else connected = null
            } finally {
                busy = false
                relockIfStale(epoch)
            }
        }
    }

    private fun friendly(e: Exception): String {
        if (e is CertMismatchException) {
            return L(
                "⚠ CERTIFIKÁT UZLU SE ZMĚNIL – spojení odmítnuto.\n\n",
                "⚠ THE NODE CERTIFICATE CHANGED – connection refused.\n\n",
                "⚠ DAS ZERTIFIKAT DER NODE HAT SICH GEÄNDERT – Verbindung verweigert.\n\n",
                "⚠ EL CERTIFICADO DEL NODO HA CAMBIADO: conexión rechazada.\n\n",
                "⚠ O CERTIFICADO DO NÓ MUDOU: conexão recusada.\n\n",
                "⚠ IL CERTIFICATO DEL NODO È CAMBIATO – connessione rifiutata.\n\n",
                "⚠ CERTYFIKAT WĘZŁA SIĘ ZMIENIŁ – połączenie odrzucone.\n\n",
                "⚠ LE CERTIFICAT DU NŒUD A CHANGÉ – connexion refusée.\n\n"
            ) +
                L(
                    "Server ${e.hostPort} se prokázal jiným certifikátem než minule. Může to znamenat, že se někdo v síti vydává za váš uzel.\n\n",
                    "Server ${e.hostPort} presented a different certificate than last time. Someone on the network may be impersonating your node.\n\n",
                    "Der Server ${e.hostPort} hat ein anderes Zertifikat vorgelegt als beim letzten Mal. Jemand im Netz gibt sich möglicherweise als deine Node aus.\n\n",
                    "El servidor ${e.hostPort} presentó un certificado distinto al de la última vez. Puede que alguien en la red esté suplantando tu nodo.\n\n",
                    "O servidor ${e.hostPort} apresentou um certificado diferente do da última vez. Alguém na rede pode estar se passando pelo seu nó.\n\n",
                    "Il server ${e.hostPort} ha presentato un certificato diverso dall'ultima volta. Qualcuno nella rete potrebbe spacciarsi per il tuo nodo.\n\n",
                    "Serwer ${e.hostPort} przedstawił inny certyfikat niż ostatnio. Ktoś w sieci może podszywać się pod twój węzeł.\n\n",
                    "Le serveur ${e.hostPort} a présenté un autre certificat que la dernière fois. Quelqu'un sur le réseau se fait peut-être passer pour votre nœud.\n\n"
                ) +
                L(
                    "Pokud jste na uzlu certifikát sami změnili (reinstalace, aktualizace Fulcrumu/RaspiBlitzu), můžete v ⚙ Nastavení zvolit „Zapomenout certifikát“. Jinak se nepřipojujte.\n\n",
                    "If you changed the certificate on the node yourself (reinstall, Fulcrum/RaspiBlitz update), choose „Forget certificate“ in ⚙ Settings. Otherwise don't connect.\n\n",
                    "Wenn du das Zertifikat auf der Node selbst geändert hast (Neuinstallation, Update von Fulcrum/RaspiBlitz), wähle „Zertifikat vergessen“ unter ⚙ Einstellungen. Andernfalls verbinde dich nicht.\n\n",
                    "Si has cambiado tú el certificado en el nodo (reinstalación, actualización de Fulcrum/RaspiBlitz), elige „Olvidar certificado“ en ⚙ Ajustes. Si no, no te conectes.\n\n",
                    "Se você mesmo trocou o certificado no nó (reinstalação, atualização do Fulcrum/RaspiBlitz), escolha „Esquecer certificado“ em ⚙ Configurações. Caso contrário, não conecte.\n\n",
                    "Se hai cambiato tu il certificato sul nodo (reinstallazione, aggiornamento di Fulcrum/RaspiBlitz), scegli «Dimentica il certificato» in ⚙ Impostazioni. Altrimenti non connetterti.\n\n",
                    "Jeśli sam zmieniłeś certyfikat na węźle (reinstalacja, aktualizacja Fulcrum/RaspiBlitz), wybierz „Zapomnij certyfikat” w ⚙ Ustawieniach. W przeciwnym razie nie łącz się.\n\n",
                    "Si vous avez vous-même changé le certificat sur le nœud (réinstallation, mise à jour de Fulcrum/RaspiBlitz), choisissez « Oublier le certificat » dans ⚙ Réglages. Sinon, ne vous connectez pas.\n\n"
                ) +
                L("Uložený:\n${e.expected}\n\nNový:\n${e.actual}", "Saved:\n${e.expected}\n\nNew:\n${e.actual}", "Gespeichert:\n${e.expected}\n\nNeu:\n${e.actual}", "Guardado:\n${e.expected}\n\nNuevo:\n${e.actual}", "Salvo:\n${e.expected}\n\nNovo:\n${e.actual}", "Salvato:\n${e.expected}\n\nNuovo:\n${e.actual}", "Zapisany:\n${e.expected}\n\nNowy:\n${e.actual}", "Enregistré :\n${e.expected}\n\nNouveau :\n${e.actual}")
        }
        val raw = e.message.orEmpty()
        val cls = e::class.simpleName.orEmpty()
        // Výjimky z knihovny BDK nesou text, který poslal server – ten se nikdy nezobrazí jako text aplikace.
        val fromServer = e::class.qualifiedName.orEmpty().contains("Electrum")
        val m = if (fromServer) untrusted(raw) else raw
        val tcpOnTls = serverUrl.trim().startsWith("tcp://") && m.contains("unexpected EOF", true)
        return when {
            tcpOnTls -> L(
                "Spojení se hned přerušilo. Nejspíš jste zadali tcp:// na šifrovaný port.\n\n",
                "The connection dropped immediately. You probably entered tcp:// for an encrypted port.\n\n",
                "Die Verbindung brach sofort ab. Vermutlich hast du tcp:// für einen verschlüsselten Port eingegeben.\n\n",
                "La conexión se cortó de inmediato. Probablemente introdujiste tcp:// para un puerto cifrado.\n\n",
                "A conexão caiu imediatamente. Você provavelmente digitou tcp:// para uma porta criptografada.\n\n",
                "La connessione si è interrotta subito. Probabilmente hai inserito tcp:// per una porta cifrata.\n\n",
                "Połączenie od razu zostało przerwane. Prawdopodobnie wpisałeś tcp:// dla szyfrowanego portu.\n\n",
                "La connexion a été coupée immédiatement. Vous avez probablement saisi tcp:// pour un port chiffré.\n\n"
            ) +
                L(
                    "Na RaspiBlitzu: šifrovaně ssl://IP:50022 (Fulcrum) nebo ssl://IP:50002 (ElectRS), ",
                    "On RaspiBlitz: encrypted ssl://IP:50022 (Fulcrum) or ssl://IP:50002 (ElectRS), ",
                    "Auf dem RaspiBlitz: verschlüsselt ssl://IP:50022 (Fulcrum) oder ssl://IP:50002 (ElectRS), ",
                    "En RaspiBlitz: cifrado ssl://IP:50022 (Fulcrum) o ssl://IP:50002 (ElectRS), ",
                    "No RaspiBlitz: criptografado ssl://IP:50022 (Fulcrum) ou ssl://IP:50002 (ElectRS), ",
                    "Su RaspiBlitz: cifrato ssl://IP:50022 (Fulcrum) o ssl://IP:50002 (ElectRS), ",
                    "Na RaspiBlitz: szyfrowane ssl://IP:50022 (Fulcrum) lub ssl://IP:50002 (ElectRS), ",
                    "Sur RaspiBlitz : chiffré ssl://IP:50022 (Fulcrum) ou ssl://IP:50002 (ElectRS), "
                ) +
                L(
                    "nešifrovaně tcp://IP:50021 (Fulcrum) nebo tcp://IP:50001 (ElectRS).\n\nDetail: $m",
                    "unencrypted tcp://IP:50021 (Fulcrum) or tcp://IP:50001 (ElectRS).\n\nDetail: $m",
                    "unverschlüsselt tcp://IP:50021 (Fulcrum) oder tcp://IP:50001 (ElectRS).\n\nDetail: $m",
                    "sin cifrar tcp://IP:50021 (Fulcrum) o tcp://IP:50001 (ElectRS).\n\nDetalle: $m",
                    "sem criptografia tcp://IP:50021 (Fulcrum) ou tcp://IP:50001 (ElectRS).\n\nDetalhe: $m",
                    "non cifrato tcp://IP:50021 (Fulcrum) o tcp://IP:50001 (ElectRS).\n\nDettaglio: $m",
                    "nieszyfrowane tcp://IP:50021 (Fulcrum) lub tcp://IP:50001 (ElectRS).\n\nSzczegóły: $m",
                    "non chiffré tcp://IP:50021 (Fulcrum) ou tcp://IP:50001 (ElectRS).\n\nDétail : $m"
                )
            m == NO_SERVER -> L(
                "Peněženka ještě neví, kam se připojit.\n\nV ⚙ Nastavení zadejte adresu svého Electrum serveru (Fulcrum nebo ElectRS), např. ssl://192.168.0.10:50002 – nebo tam zvolte veřejný server, pokud vlastní uzel nemáte.",
                "The wallet doesn't know where to connect yet.\n\nIn ⚙ Settings enter your Electrum server address (Fulcrum or ElectRS), e.g. ssl://192.168.0.10:50002 – or choose a public server there if you don't have your own node.",
                "Die Wallet weiß noch nicht, wohin sie sich verbinden soll.\n\nGib unter ⚙ Einstellungen die Adresse deines Electrum-Servers (Fulcrum oder ElectRS) ein, z. B. ssl://192.168.0.10:50002 – oder wähle dort einen öffentlichen Server, wenn du keine eigene Node hast.",
                "La billetera aún no sabe a dónde conectarse.\n\nEn ⚙ Ajustes introduce la dirección de tu servidor Electrum (Fulcrum o ElectRS), p. ej. ssl://192.168.0.10:50002, o elige allí un servidor público si no tienes nodo propio.",
                "A carteira ainda não sabe aonde se conectar.\n\nEm ⚙ Configurações, digite o endereço do seu servidor Electrum (Fulcrum ou ElectRS), ex.: ssl://192.168.0.10:50002, ou escolha lá um servidor público se você não tiver um nó próprio.",
                "Il portafoglio non sa ancora dove connettersi.\n\nIn ⚙ Impostazioni inserisci l'indirizzo del tuo server Electrum (Fulcrum o ElectRS), es. ssl://192.168.0.10:50002 – oppure scegli lì un server pubblico se non hai un tuo nodo.",
                "Portfel jeszcze nie wie, dokąd się łączyć.\n\nW ⚙ Ustawieniach wpisz adres swojego serwera Electrum (Fulcrum lub ElectRS), np. ssl://192.168.0.10:50002 – albo wybierz tam serwer publiczny, jeśli nie masz własnego węzła.",
                "Le portefeuille ne sait pas encore où se connecter.\n\nDans ⚙ Réglages, saisissez l'adresse de votre serveur Electrum (Fulcrum ou ElectRS), p. ex. ssl://192.168.0.10:50002 – ou choisissez-y un serveur public si vous n'avez pas votre propre nœud."
            )
            m.contains("Insufficient funds", true) ->
                L("Nedostatek prostředků (včetně poplatku).", "Insufficient funds (including the fee).", "Nicht genug Guthaben (einschließlich Gebühr).", "Fondos insuficientes (incluida la comisión).", "Fundos insuficientes (incluindo a taxa).", "Fondi insufficienti (commissione inclusa).", "Za mało środków (wraz z opłatą).", "Fonds insuffisants (frais compris).")
            m.contains("dust", true) ->
                L("Částka je příliš malá (pod limitem sítě).", "The amount is too small (below the network limit).", "Der Betrag ist zu klein (unter dem Limit des Netzwerks).", "El importe es demasiado pequeño (por debajo del límite de la red).", "O valor é pequeno demais (abaixo do limite da rede).", "L'importo è troppo piccolo (sotto il limite della rete).", "Kwota jest za mała (poniżej limitu sieci).", "Le montant est trop faible (sous la limite du réseau).")
            fromServer || m.contains("connection", true) || m.contains("timed out", true) ||
                m.contains("refused", true) || m.contains("unreachable", true) || m.isBlank() ->
                L(
                    "Nepodařilo se spojit s vaším uzlem ($serverUrl).\n\n",
                    "Couldn't connect to your node ($serverUrl).\n\n",
                    "Verbindung zu deiner Node ($serverUrl) fehlgeschlagen.\n\n",
                    "No se pudo conectar con tu nodo ($serverUrl).\n\n",
                    "Não foi possível conectar ao seu nó ($serverUrl).\n\n",
                    "Impossibile connettersi al tuo nodo ($serverUrl).\n\n",
                    "Nie udało się połączyć z twoim węzłem ($serverUrl).\n\n",
                    "Impossible de se connecter à votre nœud ($serverUrl).\n\n"
                ) +
                    L(
                        "• Je telefon ve stejné Wi-Fi síti jako uzel (nebo připojený přes VPN domů)?\n",
                        "• Is the phone on the same Wi-Fi as the node (or connected home via VPN)?\n",
                        "• Ist das Telefon im selben WLAN wie die Node (oder per VPN nach Hause verbunden)?\n",
                        "• ¿Está el teléfono en la misma Wi-Fi que el nodo (o conectado a casa por VPN)?\n",
                        "• O telefone está no mesmo Wi-Fi do nó (ou conectado à sua casa por VPN)?\n",
                        "• Il telefono è sulla stessa rete Wi-Fi del nodo (o collegato a casa tramite VPN)?\n",
                        "• Czy telefon jest w tej samej sieci Wi-Fi co węzeł (albo połączony z domem przez VPN)?\n",
                        "• Le téléphone est-il sur le même Wi-Fi que le nœud (ou connecté à la maison via VPN) ?\n"
                    ) +
                    L(
                        "• Běží na RaspiBlitzu Electrum server (Electrs/Fulcrum)?\n\n",
                        "• Is the Electrum server (Electrs/Fulcrum) running on RaspiBlitz?\n\n",
                        "• Läuft der Electrum-Server (Electrs/Fulcrum) auf dem RaspiBlitz?\n\n",
                        "• ¿Está funcionando el servidor Electrum (Electrs/Fulcrum) en RaspiBlitz?\n\n",
                        "• O servidor Electrum (Electrs/Fulcrum) está rodando no RaspiBlitz?\n\n",
                        "• Il server Electrum (Electrs/Fulcrum) è in esecuzione su RaspiBlitz?\n\n",
                        "• Czy serwer Electrum (Electrs/Fulcrum) działa na RaspiBlitz?\n\n",
                        "• Le serveur Electrum (Electrs/Fulcrum) tourne-t-il sur RaspiBlitz ?\n\n"
                    ) +
                    "Detail: ${if (m.isBlank()) cls else m}"
            else -> if (fromServer && raw.isNotBlank()) serverSays(raw) else m.ifBlank { cls }
        }
    }

    // ---------- Úložiště klíče (StrongBox / TEE) ----------
    private val hasStrongBox =
        app.packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_STRONGBOX_KEYSTORE)
    var keyLevel by mutableStateOf<String?>(null)
        private set

    // ---------- Odemknutí a založení ----------

    /** Volat až po úspěšném ověření otiskem/PINem. */
    fun unlocked() = run {
        val epoch = lockEpoch
        unlockEpoch = epoch
        try { openAfterAuth(epoch) } catch (e: Throwable) {
            // Odemčení se nepovedlo: starší akce, která teprve doběhne, se nesmí chovat, jako by aplikace byla
            // řádně odemčená (kontrola 24, nález J).
            // Když se peněženka otevřela a selhalo až něco potom (třeba načtení z uzlu), odemčení platí.
            if (unlockEpoch == epoch && core == null) unlockEpoch = -1
            throw e
        }
    }

    private suspend fun openAfterAuth(epoch: Int) {
        // Aplikace se mohla zamknout, zatímco odemykání běží (zhasnutí displeje). Pak se nesmí nic otevřít ani
        // ukázat – jinak by peněženka byla vidět, dokud nedoběhne načítání z uzlu (kontrola 25, nález Z1).
        fun lockedMeanwhile(): Boolean {
            if (lockEpoch == epoch) return false
            // Uklízí se jen po sobě: když už běží novější řádné odemčení, jeho stav se nechá být.
            if (unlockEpoch == epoch) { cores.clear(); states.clear(); core = null; state = null; lnConfig = null }
            return true
        }
        // Všechna tajemství se dešifrují hned v 60s okně po ověření; přepínání je pak okamžité.
        val secrets = withContext(Dispatchers.IO) {
            wallets.mapNotNull { w ->
                val sec = runCatching {
                    // Zapečetěná peněženka: načtou se jen veřejné klíče, slova zůstávají zamčená v čipu.
                    if (store.isSealed(w.slot)) store.loadExtra(store.pubName(w.slot))
                    else if (w.slot == WalletRegistry.SLOT_SEED) store.loadSeed() else store.loadExtra(w.slot)
                }.getOrNull()
                sec?.let { w.id to it }
            }.toMap()
        }
        withContext(Dispatchers.IO) { store.ensureBioCanary() }
        // Jednorázově přesunout šifrovací klíč do StrongBoxu (jsme v 60s okně po ověření).
        val moved = withContext(Dispatchers.IO) {
            runCatching { store.migrateToStrongBox(hasStrongBox) }.getOrDefault(false)
        }
        keyLevel = withContext(Dispatchers.IO) { store.keyLevel() }
        if (moved) message = L(
            "🔐 Šifrovací klíč peněženky je teď ve StrongBoxu – samostatném bezpečnostním čipu telefonu.",
            "🔐 The wallet's encryption key is now in StrongBox – the phone's separate security chip.",
            "🔐 Der Verschlüsselungsschlüssel der Wallet liegt jetzt in StrongBox – dem separaten Sicherheitschip des Telefons.",
            "🔐 La clave de cifrado de la billetera está ahora en StrongBox, el chip de seguridad independiente del teléfono.",
            "🔐 A chave de criptografia da carteira agora está no StrongBox, o chip de segurança separado do telefone.",
            "🔐 La chiave di cifratura del portafoglio ora è in StrongBox – il chip di sicurezza separato del telefono.",
            "🔐 Klucz szyfrowania portfela jest teraz w StrongBox – osobnym chipie bezpieczeństwa telefonu.",
            "🔐 La clé de chiffrement du portefeuille est maintenant dans StrongBox – la puce de sécurité séparée du téléphone."
        )
        lnConfig = withContext(Dispatchers.IO) {
            runCatching { store.loadExtra(LND_KEY)?.let(::decodeLndSecret) }.getOrNull()
        }
        // Typ peněženky podle skutečného obsahu (u převedené staré instalace ho předem neznáme).
        val fixed = wallets.map { w ->
            secrets[w.id]?.let { sec ->
                w.copy(kind = if (sec.startsWith(WalletCore.WATCH_PREFIX)) "watch" else "hot")
            } ?: w
        }
        fun savePubs() = legacyHot().forEach { w ->
            // Veřejné klíče pro pozdější otevření bez slov (jsme v okně po ověření, kdy jde ukládat).
            if (!store.hasExtra(store.pubName(w.slot))) runCatching {
                store.saveExtra(store.pubName(w.slot), cores[w.id]!!.sealedSecret())
            }
        }
        // Oprava seznamu při odemčení není nutná k otevření – když zápis selže, zkusí se příště.
        if (fixed != wallets || !settings.hasWallets()) runCatching { saveWallets(fixed) }
        // Úklid po nedokončeném mazání (pád mezi uložením seznamu a smazáním tajemství):
        // záznamy, které už žádné peněžence nepatří.
        // Maže se jen to, co bylo výslovně určeno ke smazání a co už v seznamu peněženek není – nikdy „cokoli navíc“.
        withContext(Dispatchers.IO) {
            runCatching {
                val used = wallets.map { it.slot }.toSet()
                store.pendingRemovals().forEach { slot ->
                    if (slot in used) store.cancelRemoval(slot)
                    else if (slot == WalletRegistry.SLOT_SEED) store.removeSeed() else store.removeExtra(slot)
                }
            }
        }
        var resetNote: String? = null
        if (lockedMeanwhile()) return
        for (w in wallets) {
            if (lockedMeanwhile()) return
            val sec = secrets[w.id] ?: continue
            val c = withContext(Dispatchers.IO) {
                runCatching { WalletCore(dbFile(w.id), sec, serverUrl, pins).also { it.state() } }.getOrNull()
            } ?: continue
            if (c.dbReset) {
                // Zmrazení mincí bylo v poškozené databázi: prach se při načtení zmrazí znovu,
                // ruční zmrazení musí uživatel obnovit.
                sp(WalletRegistry.walletPrefs(w.id)).edit().remove("dust_seen").apply()
                resetNote = L(
                    "ℹ Místní data peněženky „${walletName(w)}“ byla poškozená, načítám je znovu z uzlu. O peníze ani slova nejde. Pokud jste měli ručně zmrazené mince, zmrazte je prosím znovu (Mince ❄).",
                    "ℹ The local data of wallet „${walletName(w)}“ was damaged and is being reloaded from the node. Your money and words are safe. If you had manually frozen coins, please freeze them again (Coins ❄).",
                    "ℹ Die lokalen Daten der Wallet „${walletName(w)}“ waren beschädigt und werden neu von der Node geladen. Dein Geld und deine Wörter sind sicher. Falls du Coins manuell eingefroren hattest, friere sie bitte erneut ein (Coins ❄).",
                    "ℹ Los datos locales de la billetera „${walletName(w)}“ estaban dañados y se están recargando desde el nodo. Tu dinero y tus palabras están a salvo. Si tenías monedas congeladas a mano, congélalas de nuevo (Monedas ❄).",
                    "ℹ Os dados locais da carteira „${walletName(w)}“ estavam danificados e estão sendo recarregados a partir do nó. Seu dinheiro e suas palavras estão seguros. Se você tinha moedas congeladas manualmente, congele-as de novo (Moedas ❄).",
                    "ℹ I dati locali del portafoglio «${walletName(w)}» erano danneggiati e vengono ricaricati dal nodo. Il tuo denaro e le parole sono al sicuro. Se avevi congelato monete a mano, congelale di nuovo (Monete ❄).",
                    "ℹ Lokalne dane portfela „${walletName(w)}” były uszkodzone i są wczytywane ponownie z węzła. Twoje pieniądze i słowa są bezpieczne. Jeśli ręcznie zamroziłeś monety, zamroź je ponownie (Monety ❄).",
                    "ℹ Les données locales du portefeuille « ${walletName(w)} » étaient endommagées et sont rechargées depuis le nœud. Votre argent et vos mots sont en sécurité. Si vous aviez gelé des pièces à la main, gelez-les à nouveau (Pièces ❄)."
                )
            }
            if (lockedMeanwhile()) return
            cores[w.id] = c
            remember(w.id, withContext(Dispatchers.IO) { c.state() })
        }
        if (lockedMeanwhile()) return
        if (cores.isEmpty()) {
            lnConfig = null
            if (withContext(Dispatchers.IO) { store.keyUnusable() }) {
                keyLost = true
                throw IllegalStateException(
                    L(
                        "Android zneplatnil šifrovací klíč peněženky – obvykle po zrušení zámku obrazovky. Uložená slova už v telefonu nejdou přečíst.\n\nPeníze jsou v pořádku: peněženku smažte z telefonu (tlačítko níže) a obnovte ji ze svých slov.",
                        "Android invalidated the wallet's encryption key – usually after the screen lock was removed. The stored words can no longer be read on this phone.\n\nYour money is safe: delete the wallet from the phone (button below) and restore it from your words.",
                        "Android hat den Verschlüsselungsschlüssel der Wallet ungültig gemacht – meist nach dem Entfernen der Bildschirmsperre. Die gespeicherten Wörter lassen sich auf diesem Telefon nicht mehr lesen.\n\nDein Geld ist sicher: Lösche die Wallet vom Telefon (Schaltfläche unten) und stelle sie aus deinen Wörtern wieder her.",
                        "Android invalidó la clave de cifrado de la billetera, normalmente tras quitar el bloqueo de pantalla. Las palabras guardadas ya no se pueden leer en este teléfono.\n\nTu dinero está a salvo: elimina la billetera del teléfono (botón de abajo) y restáurala con tus palabras.",
                        "O Android invalidou a chave de criptografia da carteira, normalmente depois que o bloqueio de tela foi removido. As palavras salvas não podem mais ser lidas neste telefone.\n\nSeu dinheiro está seguro: exclua a carteira do telefone (botão abaixo) e restaure-a com as suas palavras.",
                        "Android ha invalidato la chiave di cifratura del portafoglio – di solito dopo la rimozione del blocco schermo. Le parole salvate non si possono più leggere su questo telefono.\n\nIl tuo denaro è al sicuro: elimina il portafoglio dal telefono (pulsante qui sotto) e ripristinalo dalle tue parole.",
                        "Android unieważnił klucz szyfrowania portfela – zwykle po usunięciu blokady ekranu. Zapisanych słów nie da się już odczytać w tym telefonie.\n\nTwoje pieniądze są bezpieczne: usuń portfel z telefonu (przycisk poniżej) i odtwórz go ze swoich słów.",
                        "Android a invalidé la clé de chiffrement du portefeuille – généralement après la suppression du verrouillage d'écran. Les mots enregistrés ne peuvent plus être lus sur ce téléphone.\n\nVotre argent est en sécurité : supprimez le portefeuille du téléphone (bouton ci-dessous) et restaurez-le à partir de vos mots."
                    )
                )
            }
            throw IllegalStateException(
                L(
                    "Peněženku se nepodařilo otevřít. Zkuste aplikaci zavřít a odemknout znovu.",
                    "Couldn't open the wallet. Try closing the app and unlocking again.",
                    "Die Wallet konnte nicht geöffnet werden. Schließe die App und entsperre sie erneut.",
                    "No se pudo abrir la billetera. Prueba a cerrar la app y desbloquear de nuevo.",
                    "Não foi possível abrir a carteira. Tente fechar o app e desbloquear de novo.",
                    "Impossibile aprire il portafoglio. Prova a chiudere l'app e a sbloccarla di nuovo.",
                    "Nie udało się otworzyć portfela. Spróbuj zamknąć aplikację i ponownie ją odblokować.",
                    "Impossible d'ouvrir le portefeuille. Essayez de fermer l'appli et de déverrouiller à nouveau."
                )
            )
        }
        withContext(Dispatchers.IO) { savePubs() }
        offerSeal()
        if (cores.size < wallets.size) message = L(
            "⚠ Peněženku „${wallets.filter { it.id !in cores }.joinToString { walletName(it) }}“ se nepodařilo otevřít. Ostatní fungují; nefunkční můžete odebrat v ⚙ Nastavení → Peněženky.",
            "⚠ Couldn't open wallet „${wallets.filter { it.id !in cores }.joinToString { walletName(it) }}“. The others work; you can remove it in ⚙ Settings → Wallets.",
            "⚠ Die Wallet „${wallets.filter { it.id !in cores }.joinToString { walletName(it) }}“ konnte nicht geöffnet werden. Die anderen funktionieren; du kannst sie unter ⚙ Einstellungen → Wallets entfernen.",
            "⚠ No se pudo abrir la billetera „${wallets.filter { it.id !in cores }.joinToString { walletName(it) }}“. Las demás funcionan; puedes quitarla en ⚙ Ajustes → Billeteras.",
            "⚠ Não foi possível abrir a carteira „${wallets.filter { it.id !in cores }.joinToString { walletName(it) }}“. As outras funcionam; você pode removê-la em ⚙ Configurações → Carteiras.",
            "⚠ Impossibile aprire il portafoglio «${wallets.filter { it.id !in cores }.joinToString { walletName(it) }}». Gli altri funzionano; puoi rimuoverlo in ⚙ Impostazioni → Portafogli.",
            "⚠ Nie udało się otworzyć portfela „${wallets.filter { it.id !in cores }.joinToString { walletName(it) }}”. Pozostałe działają; możesz go usunąć w ⚙ Ustawienia → Portfele.",
            "⚠ Impossible d'ouvrir le portefeuille « ${wallets.filter { it.id !in cores }.joinToString { walletName(it) }} ». Les autres fonctionnent ; vous pouvez le retirer dans ⚙ Réglages → Portefeuilles."
        )
        else resetNote?.let { message = it }
        if (activeId !in cores) cores.keys.firstOrNull()?.let { activeId = it }
        if (lockedMeanwhile()) return
        activate(activeId)
        screen = Screen.Home
        // Výsledek akce, která doběhla za zámkem (viz pendingNotice), má přednost před běžnými poznámkami.
        pendingNotice?.let { message = it; pendingNotice = null }
        if (lnConfig != null) viewModelScope.launch { lnRefreshQuiet() }
        try { syncNow() } finally { syncOthersQuietly() }
    }

    fun startDice() { rolls = ""; unevenKept = false; newPassphrase = null; screen = Screen.Dice }
    fun addRoll(n: Int) { rolls += n.toString(); unevenKept = false }
    fun undoRoll() { rolls = rolls.dropLast(1); unevenKept = false }
    fun clearRolls() { rolls = ""; unevenKept = false }
    fun keepUnevenRolls() { unevenKept = true }

    fun finishDice() {
        try {
            DiceCheck.problem(rolls)?.let { throw IllegalArgumentException(it) }
            DiceCheck.unevenWarning(rolls)?.let { if (!unevenKept) throw IllegalArgumentException(it) }
            val words = Seed.fromDice(rolls)
            rolls = ""
            unevenKept = false
            screen = Screen.ShowSeed(words)
        } catch (e: Exception) {
            message = e.message
        }
    }

    /** Kontrola zálohy: zadává se všech 24 slov (překlep v kterémkoli by se jinak projevil až při obnově). */
    fun goVerify(words: String) { screen = Screen.Verify(words) }

    /** Začít zakládat další peněženku (zpět se jde do aplikace). */
    fun startAddWallet() { adding = true; screen = Screen.Welcome }
    fun cancelAddWallet() {
        adding = false
        rolls = ""
        newPassphrase = null
        screen = if (isOpen) Screen.Home else Screen.Welcome
    }

    /** Volat až po ověření – uloží zašifrovanou frázi (nebo sledovací klíč) a otevře peněženku. */
    fun saveAndOpen(words: String, restored: Boolean = false) = run {
        val first = wallets.isEmpty()
        // Číslo se nikdy nepoužije dvakrát (ani po smazání), aby se data staré a nové peněženky nemohla potkat.
        val id = if (first) WalletRegistry.PRIMARY_ID
        else WalletRegistry.newId(wallets, settings.walletSeq()).also {
            settings.setWalletSeq(it.removePrefix("w").toIntOrNull() ?: 1)
        }
        val kind = if (words.startsWith(WalletCore.WATCH_PREFIX)) "watch" else "hot"
        val slot = if (first) WalletRegistry.SLOT_SEED else "wallet_$id"
        val db = dbFile(id)
        val c = withContext(Dispatchers.IO) {
            WalletCore.files(db).forEach { it.delete() }
            WalletCore(db, words, serverUrl, pins)
        }
        // Stejnou peněženku dvakrát nepřidáme (stejná slova nebo stejný klíč).
        val dup = withContext(Dispatchers.IO) {
            val mine = c.firstAddress()
            lock.withLock {
                cores.entries.find { (_, o) -> runCatching { o.firstAddress() == mine }.getOrDefault(false) }?.key
            }
        }
        if (dup != null) {
            withContext(Dispatchers.IO) { WalletCore.files(db).forEach { it.delete() } }
            adding = false
            if (dup != activeId) activate(dup)
            screen = Screen.Home
            message = L(
                "Tahle peněženka už v aplikaci je („${walletName(dup)}“).",
                "This wallet is already in the app („${walletName(dup)}“).",
                "Diese Wallet ist bereits in der App („${walletName(dup)}“).",
                "Esta billetera ya está en la app („${walletName(dup)}“).",
                "Esta carteira já está no app („${walletName(dup)}“).",
                "Questo portafoglio è già nell'app («${walletName(dup)}»).",
                "Ten portfel już jest w aplikacji („${walletName(dup)}”).",
                "Ce portefeuille est déjà dans l'appli (« ${walletName(dup)} »)."
            )
            return@run
        }
        withContext(Dispatchers.IO) { if (first) store.saveSeed(words) else store.saveExtra(slot, words) }
        keyLevel = withContext(Dispatchers.IO) { store.keyLevel() }
        val base = if (kind == "watch") L("Chlaďák", "Cold storage", "Cold Storage", "Almacenamiento en frío", "Armazenamento a frio", "Cassaforte", "Skarbiec", "Coffre") else L("Kapesní", "Pocket", "Unterwegs", "Bolsillo", "Bolso", "Tascabile", "Kieszonkowy", "Poche")
        val taken = wallets.map { walletName(it) }.toSet()
        val name = if (first) "" else generateSequence(1) { it + 1 }.map { if (it == 1) base else "$base $it" }
            .first { it !in taken }
        // Nová peněženka začíná s čistými poznámkami a značkami.
        if (first) {
            sp(WalletRegistry.notesPrefs(id)).edit().clear().apply()
            sp(WalletRegistry.tagPrefs(id)).edit().clear().apply()
        }
        else listOf(WalletRegistry.notesPrefs(id), WalletRegistry.tagPrefs(id), WalletRegistry.walletPrefs(id))
            .forEach { sp(it).edit().clear().apply() }
        saveWallets((if (first) emptyList() else wallets.filter { it.id != id }) + WalletInfo(id, name, slot, kind))
        cores[id] = c
        if (kind == "hot") withContext(Dispatchers.IO) {
            runCatching { store.saveExtra(store.pubName(slot), c.sealedSecret()) }
        }
        remember(id, withContext(Dispatchers.IO) { c.state() })
        adding = false
        activate(id)
        screen = Screen.Home
        if (restored) offerLabelsImport = true
        refreshNotifyList()
        newPassphrase = null
        offerSeal()
        if (Passphrase.of(words) != null) {
            val fp = Passphrase.fingerprint(withContext(Dispatchers.IO) { c.publicDescriptor() }) ?: "?"
            message = L(
                "🔑 Peněženka s heslem (passphrase) je uložená.\n\nOtisk peněženky: $fp\nZapište si ho k heslu. Když později zadáte heslo s překlepem, uvidíte jiný otisk a prázdnou peněženku – to je znamení, že heslo nesedí.",
                "🔑 The wallet with a passphrase is saved.\n\nWallet fingerprint: $fp\nWrite it down next to the passphrase. If you later enter the passphrase with a typo, you'll see a different fingerprint and an empty wallet – that's the sign the passphrase is wrong.",
                "🔑 Die Wallet mit Passphrase ist gespeichert.\n\nWallet-Fingerabdruck: $fp\nSchreibe ihn neben die Passphrase. Gibst du die Passphrase später mit einem Tippfehler ein, siehst du einen anderen Fingerabdruck und eine leere Wallet – das ist das Zeichen, dass die Passphrase falsch ist.",
                "🔑 La billetera con passphrase está guardada.\n\nHuella de la billetera: $fp\nAnótala junto a la passphrase. Si más adelante introduces la passphrase con una errata, verás otra huella y una billetera vacía: esa es la señal de que la passphrase es incorrecta.",
                "🔑 A carteira com passphrase foi salva.\n\nImpressão digital da carteira: $fp\nAnote-a ao lado da passphrase. Se mais tarde você digitar a passphrase com um erro, verá outra impressão digital e uma carteira vazia: esse é o sinal de que a passphrase está errada.",
                "🔑 Il portafoglio con passphrase è salvato.\n\nImpronta del portafoglio: $fp\nAnnotala accanto alla passphrase. Se in futuro inserisci la passphrase con un errore, vedrai un'impronta diversa e un portafoglio vuoto – è il segno che la passphrase è sbagliata.",
                "🔑 Portfel z passphrase jest zapisany.\n\nOdcisk portfela: $fp\nZapisz go obok passphrase. Jeśli kiedyś wpiszesz passphrase z literówką, zobaczysz inny odcisk i pusty portfel – to znak, że passphrase jest zła.",
                "🔑 Le portefeuille avec phrase secrète est enregistré.\n\nEmpreinte du portefeuille : $fp\nNotez-la à côté de la phrase secrète. Si plus tard vous saisissez la phrase secrète avec une faute, vous verrez une autre empreinte et un portefeuille vide – c'est le signe que la phrase secrète est fausse."
            ) +
                if (restored) L(
                    "\n\nPokud je obnovená peněženka prázdná, nejspíš nesedí heslo (velká/malá písmena, mezery). Smažte ji a obnovte znovu.",
                    "\n\nIf the restored wallet is empty, the passphrase most likely doesn't match (upper/lower case, spaces). Delete it and restore again.",
                    "\n\nIst die wiederhergestellte Wallet leer, stimmt höchstwahrscheinlich die Passphrase nicht (Groß-/Kleinschreibung, Leerzeichen). Lösche sie und stelle sie erneut wieder her.",
                    "\n\nSi la billetera restaurada está vacía, lo más probable es que la passphrase no coincida (mayúsculas y minúsculas, espacios). Elimínala y restaura de nuevo.",
                    "\n\nSe a carteira restaurada estiver vazia, o mais provável é que a passphrase não confira (maiúsculas e minúsculas, espaços). Exclua-a e restaure de novo.",
                    "\n\nSe il portafoglio ripristinato è vuoto, molto probabilmente la passphrase non corrisponde (maiuscole/minuscole, spazi). Eliminalo e ripristinalo di nuovo.",
                    "\n\nJeśli odtworzony portfel jest pusty, najpewniej passphrase się nie zgadza (wielkie/małe litery, spacje). Usuń go i odtwórz ponownie.",
                    "\n\nSi le portefeuille restauré est vide, la phrase secrète ne correspond très probablement pas (majuscules/minuscules, espaces). Supprimez-le et restaurez-le à nouveau."
                ) else ""
        } else if (!first) message = L(
            "Peněženka „${walletName(id)}“ přidána ✔\nMezi peněženkami přepínáte nahoře na hlavní obrazovce. Přejmenovat ji můžete v ⚙ Nastavení.",
            "Wallet „${walletName(id)}“ added ✔\nSwitch between wallets at the top of the home screen. You can rename it in ⚙ Settings.",
            "Wallet „${walletName(id)}“ hinzugefügt ✔\nZwischen den Wallets wechselst du oben auf dem Startbildschirm. Umbenennen kannst du sie unter ⚙ Einstellungen.",
            "Billetera „${walletName(id)}“ añadida ✔\nCambia de billetera en la parte superior de la pantalla principal. Puedes cambiarle el nombre en ⚙ Ajustes.",
            "Carteira „${walletName(id)}“ adicionada ✔\nTroque de carteira no topo da tela inicial. Você pode renomeá-la em ⚙ Configurações.",
            "Portafoglio «${walletName(id)}» aggiunto ✔\nPassi da un portafoglio all'altro in alto nella schermata principale. Puoi rinominarlo in ⚙ Impostazioni.",
            "Dodano portfel „${walletName(id)}” ✔\nMiędzy portfelami przełączasz u góry ekranu głównego. Nazwę zmienisz w ⚙ Ustawieniach.",
            "Portefeuille « ${walletName(id)} » ajouté ✔\nPassez d'un portefeuille à l'autre en haut de l'écran d'accueil. Vous pouvez le renommer dans ⚙ Réglages."
        )
        syncNow()
    }

    /** Ověří vstup pro sledovací peněženku; vrací tajemství k uložení, nebo null. */
    fun checkWatch(input: String): String? = try {
        val clean = input.trim()
        WatchOnly.validate(clean)
        WalletCore.WATCH_PREFIX + clean
    } catch (e: Exception) {
        message = e.message ?: L("Neplatný klíč", "Invalid key", "Ungültiger Schlüssel", "Clave no válida", "Chave inválida", "Chiave non valida", "Nieprawidłowy klucz", "Clé invalide")
        null
    }

    fun checkRestore(input: String): String? = try {
        Seed.normalize(input)
    } catch (e: Exception) {
        message = L(
            "Neplatná slova obnovovací fráze. Zkontrolujte pravopis, pořadí a počet slov.",
            "Invalid recovery phrase words. Check the spelling, order and number of words.",
            "Ungültige Wiederherstellungswörter. Prüfe Schreibweise, Reihenfolge und Anzahl der Wörter.",
            "Palabras de la frase de recuperación no válidas. Revisa la ortografía, el orden y el número de palabras.",
            "Palavras da frase de recuperação inválidas. Confira a grafia, a ordem e o número de palavras.",
            "Parole della frase di recupero non valide. Controlla l'ortografia, l'ordine e il numero delle parole.",
            "Nieprawidłowe słowa frazy odzyskiwania. Sprawdź pisownię, kolejność i liczbę słów.",
            "Mots de la phrase de récupération invalides. Vérifiez l'orthographe, l'ordre et le nombre de mots."
        )
        null
    }

    // ---------- Peněženka ----------

    private suspend fun syncNow() {
        val c = core ?: return
        val wid = activeId
        val epoch = lockEpoch
        try {
            lock.withLock {
                withContext(Dispatchers.IO) { c.sync() }
                val s = withContext(Dispatchers.IO) { c.state() }
                val cs = withContext(Dispatchers.IO) { c.coins() }
                if (epoch != lockEpoch) return@withLock   // mezitím zamčeno: do paměti už nic nedoplňovat
                remember(wid, s)
                // Mezitím mohl uživatel přepnout na jinou peněženku – pak se zobrazení nemění.
                if (activeId == wid) {
                    state = s; coins = cs
                    bumpedTxs.prune(s.txs)
                    guardDust(c)
                    applyRequestNotes()
                    selected = selected.filter { id -> coins.any { it.id == id && !it.frozen } }.toSet()
                }
            }
            connected = true
            pinVersion++
            verifyChain()
        } catch (e: Exception) {
            connected = false
            throw e
        }
    }

    // ---------- Vlastní ověření bloků (proof-of-work) ----------
    /** txid → true (blok s platbou patří do skutečného řetězu bloků) / false (neodpovídá). Chybí = zatím neověřeno. */
    var chainProof by mutableStateOf<Map<String, Boolean>>(emptyMap())

    /** Jak se má platba popsat v seznamu – ze stejného výsledku kontroly jako detail a varování na úvodní obrazovce. */
    fun confirmState(tx: TxItem): ConfirmState =
        confirmStateOf(tx.confirmed, chainProof[tx.txid], proofDone)

    /** Totéž pro minci (obrazovka Mince). */
    fun coinConfirmState(c: CoinItem): ConfirmState = confirmStateOf(c.confirmed, chainProof[c.txid], proofDone)

    /** Mince: její blok kontrola řetězu odmítla. */
    fun blockRejected(txid: String): Boolean = chainProof[txid] == false
    /** Ověřování pro zobrazenou peněženku doběhlo (ať už úspěšně, nebo ne). Dokud ne, ukazuje se „ověřuji“. */
    var proofDone by mutableStateOf(false)
    private var proofJob: kotlinx.coroutines.Job? = null
    private fun verifyChain() {
        val c = core ?: return
        val wid = activeId
        proofJob?.cancel()
        proofDone = false
        proofJob = viewModelScope.launch {
            val res = runCatching {
                withContext(Dispatchers.IO) {
                    val blocks = lock.withLock { c.confirmedBlocks() }
                    ChainVerifier.verify(
                        ChainVerifier.chain(java.io.File(getApplication<Application>().filesDir, "chain")), blocks
                    ) { c.openRaw() }
                }
            }
            // Zrušená úloha nesmí nic přepsat. A když ověření spadne, dřívější „neodpovídá“ zůstává v platnosti.
            (res.exceptionOrNull() as? kotlinx.coroutines.CancellationException)?.let { throw it }
            val out = res.getOrNull() ?: chainProof.filterValues { !it }
            if (activeId == wid && core === c) { chainProof = out; proofDone = true }
        }
    }

    fun sync() = run {
        try {
            syncNow()
            if (feeEstimates == null) feeEstimates = loadFeeEstimates()
        } finally { syncOthersQuietly() }
    }

    fun newAddress() = run {
        val c = core ?: return@run
        lock.withLock {
            withContext(Dispatchers.IO) { c.newAddress() }
            state = withContext(Dispatchers.IO) { c.state() }.also { remember(activeId, it) }
        }
    }

    /** Sazba zvolená na obrazovce Mince pro výpočet ceny utracení (null = běžný odhad). */
    var spendRateChoice by mutableStateOf<Long?>(null)
    fun openCoins(from: Screen) = run {
        if (from != Screen.Send) sendDraft = null
        coinsReturn = from
        screen = Screen.Coins
        val c = core ?: return@run
        coins = lock.withLock { withContext(Dispatchers.IO) { c.coins() } }
        if (feeEstimates == null) feeEstimates = loadFeeEstimates()
    }

    fun toggleSelect(id: String) {
        prepared = null
        selected = if (id in selected) selected - id else selected + id
    }

    fun setFrozen(coin: CoinItem, frozen: Boolean) = run {
        val c = core ?: return@run
        lock.withLock {
            withContext(Dispatchers.IO) { c.setFrozen(coin.txid, coin.vout, frozen) }
            coins = withContext(Dispatchers.IO) { c.coins() }
        }
        labelChanged()
        if (frozen) selected = selected - coin.id
        prepared = null
    }

    fun openSend() {
        prepared = null
        payFrom = null
        screen = Screen.Send
        val c = core ?: return
        viewModelScope.launch {
            val e = loadFeeEstimates()
            feeEstimates = e
            if (e == null) { feeChoice = FeeChoice.CUSTOM; feeRate = "2" }
            else {
                if (feeChoice == FeeChoice.CUSTOM) feeChoice = FeeChoice.NORMAL
                feeRate = e.rate(feeChoice).toString()
            }
        }
    }

    /**
     * Seznam mincí pro obrazovku je po odemčení nebo přepnutí prázdný, dokud neproběhne synchronizace. Rozhodnutí
     * o skupinách (KYC / bez KYC), o neověřených mincích i záloha štítků se z něj ale odvozují – před nimi se proto
     * vždy načte skutečný stav z databáze peněženky. Prázdný seznam nesmí znamenat „použij cokoli“ (kontrola 19, A2 a A6).
     */
    /** Vrací true, když z ručního výběru vypadla mince, která už není k dispozici (utracená nebo zmrazená). */
    private suspend fun refreshCoins(c: WalletCore): Boolean {
        val cs = lock.withLock { withContext(Dispatchers.IO) { c.coins() } }
        if (core !== c) return false
        val kept = selected.filter { id -> cs.any { it.id == id && !it.frozen } }.toSet()
        val shrunk = kept.size < selected.size
        coins = cs; selected = kept
        return shrunk
    }

    /**
     * Coins of the other tag groups, which an automatic payment must not touch. Empty with a manual selection
     * or a single group; null when there are several groups and none is chosen yet.
     */
    private fun otherGroupCoins(): Set<String>? {
        val groups = spendableGroups()
        if (selected.isNotEmpty() || groups.size <= 1) return emptySet()
        val from = payFrom?.takeIf { it in groups } ?: return null
        return coins.filter { !it.frozen && coinTagKey(it) != from }.map { it.id }.toSet()
    }

    /**
     * What "send all" will spend, before the fee is taken off – shown in the amount field so it is not left blank.
     * Null when it cannot be told yet (no coin group chosen, or manual coin choice is required and nothing is picked).
     */
    fun sendAllTotal(): Long? {
        val c = core ?: return null
        if (requireCoinControl && selected.isEmpty()) return null
        val avoid = otherGroupCoins() ?: return null
        return c.sendAllCoins(coins, selected, avoid, chainProof.filterValues { !it }.keys.toSet(), unverifiedTxids())
            .sumOf { it.valueSat }
    }

    fun prepare(to: String, amount: String, sendAll: Boolean) = run {
        // Volba „Vždy vybírat mince ručně“: bez výběru platba nevznikne (ani „poslat vše“).
        if (requireCoinControl && selected.isEmpty()) throw IllegalArgumentException(COIN_CONTROL_REQUIRED)
        val c = core ?: return@run
        // Ručně vybraná mince, která mezitím zmizela, se nesmí potichu nahradit automatickým výběrem
        // (kontrola 22, nález 5).
        if (refreshCoins(c)) throw IllegalArgumentException(
            L(
                "Některá z vybraných mincí už není k dispozici (byla utracena nebo zmrazena). Zkontrolujte výběr v Mincích a připravte platbu znovu.",
                "One of the selected coins is no longer available (it was spent or frozen). Check your selection in Coins and prepare the payment again.",
                "Einer der gewählten Coins ist nicht mehr verfügbar (er wurde ausgegeben oder eingefroren). Prüfe deine Auswahl unter Coins und bereite die Zahlung erneut vor.",
                "Una de las monedas seleccionadas ya no está disponible (se gastó o se congeló). Revisa tu selección en Monedas y prepara el pago de nuevo.",
                "Uma das moedas selecionadas não está mais disponível (foi gasta ou congelada). Confira a sua seleção em Moedas e prepare o pagamento de novo.",
                "Una delle monete selezionate non è più disponibile (è stata spesa o congelata). Controlla la selezione in Monete e prepara di nuovo il pagamento.",
                "Jedna z wybranych monet nie jest już dostępna (została wydana lub zamrożona). Sprawdź wybór w Monetach i przygotuj płatność ponownie.",
                "L'une des pièces sélectionnées n'est plus disponible (elle a été dépensée ou gelée). Vérifiez votre sélection dans Pièces et préparez à nouveau le paiement."
            )
        )
        if (requireCoinControl && selected.isEmpty()) throw IllegalArgumentException(COIN_CONTROL_REQUIRED)
        val sats = if (sendAll) 0L else amount.trim().toLongOrNull()
            ?: throw IllegalArgumentException(
                L("Zadejte částku v satoshi (celé číslo).", "Enter the amount in satoshi (a whole number).", "Gib den Betrag in Satoshi ein (eine ganze Zahl).", "Introduce el importe en satoshis (un número entero).", "Digite o valor em satoshis (um número inteiro).", "Inserisci l'importo in satoshi (un numero intero).", "Wpisz kwotę w satoshi (liczbę całkowitą).", "Saisissez le montant en satoshis (un nombre entier).")
            )
        val rate = feeRate.trim().toLongOrNull()
            ?: throw IllegalArgumentException(L("Zadejte poplatek v sat/vB.", "Enter the fee in sat/vB.", "Gib die Gebühr in sat/vB ein.", "Introduce la comisión en sat/vB.", "Digite a taxa em sat/vB.", "Inserisci la commissione in sat/vB.", "Wpisz opłatę w sat/vB.", "Saisissez les frais en sat/vB."))
        val avoid = otherGroupCoins() ?: throw IllegalArgumentException(
            L(
                "V peněžence máte mince s různými značkami. Vyberte nahoře, ze kterých chcete platit (např. jen Bez KYC).",
                "Your wallet has coins with different tags. Choose above which ones to pay from (e.g. only No KYC).",
                "Deine Wallet hat Coins mit unterschiedlichen Markierungen. Wähle oben, mit welchen du bezahlen willst (z. B. nur No-KYC).",
                "Tu billetera tiene monedas con etiquetas distintas. Elige arriba con cuáles pagar (p. ej. solo Sin KYC).",
                "A sua carteira tem moedas com etiquetas diferentes. Escolha acima com quais pagar (ex.: apenas Sem KYC).",
                "Il tuo portafoglio ha monete con etichette diverse. Scegli qui sopra da quali pagare (es. solo Senza KYC).",
                "Twój portfel ma monety z różnymi oznaczeniami. Wybierz powyżej, z których zapłacić (np. tylko Bez KYC).",
                "Votre portefeuille contient des pièces aux étiquettes différentes. Choisissez ci-dessus avec lesquelles payer (p. ex. seulement Sans KYC)."
            )
        )
        prepared = lock.withLock {
            withContext(Dispatchers.IO) {
                c.prepare(
                    to, sats, rate, sendAll, selected, avoid,
                    chainProof.filterValues { !it }.keys.toSet(), unverifiedTxids()
                )
            }
        }
    }

    /** Volat až po ověření. */
    fun broadcast(seed: String? = null) = run {
        val c = core ?: return@run
        val p = prepared ?: return@run
        sendWith(p) { lock.withLock { withContext(Dispatchers.IO) { c.signAndBroadcast(p, seed) } } }
    }

    /** Odeslání transakce podepsané hardwarovou peněženkou (Coldcard) – ověří se, že je to přesně připravená platba. */
    fun broadcastSigned(data: ByteArray) = run {
        val c = core ?: return@run
        val p = prepared ?: return@run
        sendWith(p) { lock.withLock { withContext(Dispatchers.IO) { c.broadcastSigned(p, data) } } }
    }

    private suspend fun sendWith(p: PreparedTx, send: suspend () -> String) {
        try {
            val txid = send()
            // Drobné zdědí značku použitých mincí.
            val tag = combineTags(inputTags(p))
            tag?.let { tagPrefs.edit().putString("t:$txid", it.key).apply(); tagsVersion++; labelChanged() }
            // Platba do vlastní peněženky: značka KYC / bez KYC a poznámka „odkud“ přejdou s penězi.
            ownWalletOf(p.to)?.let { to ->
                if (tag != null) sp(WalletRegistry.tagPrefs(to)).edit().putString("a:${p.to}", tag.key).apply()
                val from = walletName(activeId)
                sp(WalletRegistry.notesPrefs(to)).edit().putString(txid, L("Z peněženky $from", "From wallet $from", "Von Wallet $from", "De la billetera $from", "Da carteira $from", "Dal portafoglio $from", "Z portfela $from", "Depuis le portefeuille $from"))
                    .apply()
                if (note(txid).isBlank()) setNote(
                    txid, L("Do peněženky ${walletName(to)}", "To wallet ${walletName(to)}", "An Wallet ${walletName(to)}", "A la billetera ${walletName(to)}", "Para a carteira ${walletName(to)}", "Al portafoglio ${walletName(to)}", "Do portfela ${walletName(to)}", "Vers le portefeuille ${walletName(to)}")
                )
                sp(WalletRegistry.walletPrefs(to)).let { wp ->
                    wp.edit().putInt("label_changes", wp.getInt("label_changes", 0) + 1).apply()
                }
            }
            ownTarget = null
            selected = emptySet()
            screen = Screen.Home
            success = Success(L("Odesláno", "Sent", "Gesendet", "Enviado", "Enviado", "Inviato", "Wysłano", "Envoyé"), formatSat(p.amountSat))
            message = L("Odesláno ✔\nTXID: $txid", "Sent ✔\nTXID: $txid", "Gesendet ✔\nTXID: $txid", "Enviado ✔\nTXID: $txid", "Enviado ✔\nTXID: $txid", "Inviato ✔\nTXID: $txid", "Wysłano ✔\nTXID: $txid", "Envoyé ✔\nTXID : $txid")
        } finally {
            // Ať to dopadlo jakkoli, nepřipravená transakce se nesmí odeslat podruhé a stav se musí načíst z uzlu.
            prepared = null
            syncAfterBroadcast()
            syncOthersQuietly()
        }
    }

    /** Nepodepsaná transakce pro Coldcard (binární PSBT). */
    fun psbtForSigning(): ByteArray? = prepared?.let { p -> core?.psbtBytes(p) }

    /** Má sledovací peněženka „otisk“ hardwarové peněženky? Bez něj Coldcard transakci nepozná jako svou. */
    val hasKeyOrigin: Boolean get() = runCatching { core?.publicDescriptor()?.contains("[") }.getOrNull() == true

    fun savePsbtFile(uri: android.net.Uri) = run {
        val data = psbtForSigning() ?: return@run
        writeUri(uri, data)
        message = L(
            "PSBT uloženo ✔\nNa Coldcardu: Ready To Sign. Podepsaný soubor (.txn nebo -signed.psbt) pak načtěte tlačítkem „Načíst podepsaný soubor“.",
            "PSBT saved ✔\nOn the Coldcard: Ready To Sign. Then load the signed file (.txn or -signed.psbt) with „Load signed file“.",
            "PSBT gespeichert ✔\nAuf der Coldcard: Ready To Sign. Lade dann die signierte Datei (.txn oder -signed.psbt) mit „Signierte laden“.",
            "PSBT guardado ✔\nEn la Coldcard: Ready To Sign. Después carga el archivo firmado (.txn o -signed.psbt) con „Cargar firmada“.",
            "PSBT salvo ✔\nNa Coldcard: Ready To Sign. Depois carregue o arquivo assinado (.txn ou -signed.psbt) com „Carregar assinada“.",
            "PSBT salvato ✔\nSulla Coldcard: Ready To Sign. Poi carica il file firmato (.txn o -signed.psbt) con «Carica firmata».",
            "Zapisano PSBT ✔\nNa Coldcard: Ready To Sign. Potem wczytaj podpisany plik (.txn lub -signed.psbt) przyciskiem „Wczytaj podpisaną”.",
            "PSBT enregistré ✔\nSur la Coldcard : Ready To Sign. Puis chargez le fichier signé (.txn ou -signed.psbt) avec « Charger la signée »."
        )
    }

    fun loadSignedFile(uri: android.net.Uri) {
        viewModelScope.launch {
            val data = try { readUri(uri, max = 1_000_000) } catch (e: Exception) { message = e.message; return@launch }
            broadcastSigned(data)
        }
    }

    /** Ověří slova po změně otisků; při úspěchu znovu „uvěří“ otiskům a pokračuje. */
    fun confirmFingerprintCheck(answers: Map<Int, String>): Boolean {
        val words = checkWords?.split(" ") ?: return false
        val ok = answers.size >= 3 && answers.all { (i, w) ->
            w.isNotBlank() && words.getOrNull(i)?.equals(w.trim(), ignoreCase = true) == true
        }
        if (ok) {
            store.resetBioCanary()
            val next = fingerprintCheck
            fingerprintCheck = null; checkSeedTemp = null
            next?.invoke()
        }
        return ok
    }

    // ---------- Nastavení ----------

    fun setServer(url: String) {
        serverUrl = normalizeServerUrl(url)
        settings.setServer(serverUrl)
        cores.values.forEach { it.serverUrl = serverUrl }
        core?.serverUrl = serverUrl
    }

    /** Naposledy použitý vlastní (neveřejný) server – aby se k němu šlo po vyzkoušení veřejného vrátit jedním klepnutím. */
    val lastOwnServer: String? get() = settings.lastOwnServer()
    private fun rememberOwn(u: String) {
        if (u.isNotBlank() && !isPublicServer(u)) settings.setLastOwnServer(u)
    }
    private var announceConnect = false

    /** Uloží server, hned se k němu zkusí připojit a napíše, jak to dopadlo. */
    fun saveServer(url: String) {
        rememberOwn(serverUrl)           // dosavadní vlastní uzel si zapamatujeme, než ho přepíšeme
        setServer(url)
        rememberOwn(serverUrl)
        if (serverUrl.isBlank()) { message = L("Uloženo.", "Saved.", "Gespeichert.", "Guardado.", "Salvo.", "Salvato.", "Zapisano.", "Enregistré."); return }
        announceConnect = true
        connectAndAnnounce()
    }

    private fun connectAndAnnounce() = run {
        val warn = if (serverUrl.startsWith("tcp://", true)) L(
            "\n\n⚠ Spojení tcp:// není šifrované. V cizí síti (kavárna, hotel) může stejnou adresu nebo jméno mít kdokoli a uvidí adresy peněženky. Mimo domov raději peněženku neotvírejte, nebo použijte ssl://.",
            "\n\n⚠ A tcp:// connection isn't encrypted. On a foreign network (café, hotel) anyone can take the same address or name and see the wallet's addresses. Don't open the wallet away from home, or use ssl://.",
            "\n\n⚠ Eine tcp://-Verbindung ist nicht verschlüsselt. In einem fremden Netz (Café, Hotel) kann jeder dieselbe Adresse oder denselben Namen annehmen und die Adressen der Wallet sehen. Öffne die Wallet nicht außer Haus oder verwende ssl://.",
            "\n\n⚠ Una conexión tcp:// no está cifrada. En una red ajena (cafetería, hotel) cualquiera puede tomar la misma dirección o nombre y ver las direcciones de la billetera. No abras la billetera fuera de casa, o usa ssl://.",
            "\n\n⚠ Uma conexão tcp:// não é criptografada. Em uma rede de terceiros (café, hotel) qualquer pessoa pode assumir o mesmo endereço ou nome e ver os endereços da carteira. Não abra a carteira fora de casa, ou use ssl://.",
            "\n\n⚠ Una connessione tcp:// non è cifrata. In una rete altrui (bar, hotel) chiunque può prendere lo stesso indirizzo o nome e vedere gli indirizzi del portafoglio. Non aprire il portafoglio fuori casa, oppure usa ssl://.",
            "\n\n⚠ Połączenie tcp:// nie jest szyfrowane. W obcej sieci (kawiarnia, hotel) każdy może przejąć ten sam adres lub nazwę i zobaczyć adresy portfela. Nie otwieraj portfela poza domem albo użyj ssl://.",
            "\n\n⚠ Une connexion tcp:// n'est pas chiffrée. Sur un réseau étranger (café, hôtel), n'importe qui peut prendre la même adresse ou le même nom et voir les adresses du portefeuille. N'ouvrez pas le portefeuille hors de chez vous, ou utilisez ssl://."
        ) else ""
        try {
            if (isOpen) syncNow()
            else withContext(Dispatchers.IO) { io.github.milahajek.hayek.testServer(serverUrl, pins) }
            announceConnect = false
            message = (
                if (connected != false) L("Uloženo a připojeno ✔", "Saved and connected ✔", "Gespeichert und verbunden ✔", "Guardado y conectado ✔", "Salvo e conectado ✔", "Salvato e connesso ✔", "Zapisano i połączono ✔", "Enregistré et connecté ✔")
                else L(
                    "Uloženo, ale připojit se nepodařilo. Zkuste „Vyzkoušet“.",
                    "Saved, but the connection failed. Try “Test”.",
                    "Gespeichert, aber die Verbindung ist fehlgeschlagen. Versuche „Testen“.",
                    "Guardado, pero la conexión falló. Prueba con “Probar”.",
                    "Salvo, mas a conexão falhou. Tente “Testar”.",
                    "Salvato, ma la connessione non è riuscita. Prova «Prova».",
                    "Zapisano, ale połączenie się nie udało. Spróbuj „Sprawdź”.",
                    "Enregistré, mais la connexion a échoué. Essayez « Tester »."
                )
            ) + warn
        } catch (e: Exception) {
            if (isNewCert(e) != null) throw e      // ukáže se okno s certifikátem; hláška přijde po jeho potvrzení
            announceConnect = false
            message = L("Uloženo, ale připojit se nepodařilo.\n\n", "Saved, but the connection failed.\n\n", "Gespeichert, aber die Verbindung ist fehlgeschlagen.\n\n", "Guardado, pero la conexión falló.\n\n", "Salvo, mas a conexão falhou.\n\n", "Salvato, ma la connessione non è riuscita.\n\n", "Zapisano, ale połączenie się nie udało.\n\n", "Enregistré, mais la connexion a échoué.\n\n") +
                friendly(e) + warn
        }
    }

    fun testServer(url: String) = run {
        message = withContext(Dispatchers.IO) {
            try {
                io.github.milahajek.hayek.testServer(normalizeServerUrl(url), pins).also { pinVersion++ }
            } catch (e: Exception) {
                if (isNewCert(e) != null) null
                else friendly(e) + L("\n\n— Podrobná diagnostika —\n", "\n\n— Detailed diagnostics —\n", "\n\n— Ausführliche Diagnose —\n", "\n\n— Diagnóstico detallado —\n", "\n\n— Diagnóstico detalhado —\n", "\n\n— Diagnostica dettagliata —\n", "\n\n— Szczegółowa diagnostyka —\n", "\n\n— Diagnostic détaillé —\n") +
                    diagnoseConnection(normalizeServerUrl(url), pins)
            }
        }
    }

    /** Je otevřený systémový výběr souboru – appka je kvůli němu „na pozadí“, ale uživatel v ní pracuje. */
    var pickerOpen = false

    /** Kdy aplikace odešla na pozadí (pro zámek po 2 minutách). Ve ViewModelu, aby přežil otočení displeje. */
    var backgroundSince = 0L

    /** Akce čekající na ověření slov poté, co se v telefonu změnily otisky prstů. */
    var fingerprintCheck by mutableStateOf<(() -> Unit)?>(null)

    /** Obrazovky, na kterých jsou vidět hody nebo slova nové peněženky. */
    val inSecretSetup: Boolean get() = isSecretStep(screen)

    /**
     * Průvodce „O aplikaci“ si pamatuje obrazovku, na kterou se má vrátit. Kdyby to byl krok se slovy, nesl by
     * je s sebou a pojistky (nečinnost, pozadí, zhasnutí) by ho minuly – proto se počítá jako citlivý i on
     * (kontrola 17, nález 1). Z citlivého kroku se průvodce navíc vůbec neotevírá, viz [openIntro].
     */
    private fun isSecretStep(s: Screen): Boolean =
        s == Screen.Dice || s == Screen.Restore || s is Screen.ShowSeed || s is Screen.Verify ||
            (s is Screen.Intro && isSecretStep(s.back))

    /** Otevře průvodce s návratem na současnou obrazovku. Z kroků se slovy nebo hody se neotevře. */
    fun openIntro() { if (screen !is Screen.Intro && !inSecretSetup) screen = Screen.Intro(screen) }

    fun lockApp() {
        lockEpoch++
        // Rozdělané přechody a čekající import nesmí přežít zamčení (kontrola 19, A5 a A13).
        labelsImportNeedsPassword = null; leaveForExplorerSettings = false; focusExplorerSetting = false
        explorerOffShown = false
        if (clearClipboard) ClipGuard.clearIfOurs(getApplication())
        lnClear()
        core = null
        cores.clear(); states.clear(); balances = emptyMap(); ownTarget = null
        if (adding) adding = false
        newPassphrase = null
        coins = emptyList(); selected = emptySet()
        state = null
        hideSeed(); checkSeedTemp = null; sealPending = false
        proofJob?.cancel(); chainProof = emptyMap(); proofDone = false
        prepared = null
        // Nic citlivého nesmí zůstat vidět nad zámkem ani se po odemčení vrátit.
        message = null; txDetail = null; bumpPrepared = null; rolls = ""; fingerprintCheck = null; pinNotice = null
        sendDraft = null
        // Ani oslavná obrazovka s částkou poslední platby (kontrola 24, nález H). Výsledek počká v pendingNotice.
        success = null
        // Ani při zakládání úplně první peněženky nesmí hody a slova zůstat na obrazovce donekonečna.
        if (hasWallet) screen = Screen.Locked else if (inSecretSetup) screen = Screen.Welcome
    }

    /**
     * Smaže zobrazenou peněženku z telefonu (volat po ověření otiskem). Když jsou v aplikaci další peněženky,
     * ostatní zůstanou beze změny; smazáním poslední se aplikace vrátí do výchozího stavu.
     */
    fun deleteWallet() {
        if (wallets.size > 1) { removeWallet(activeId); return }
        deleteEverything()
    }

    /** Odebere jednu peněženku (i nefunkční). Volat po ověření otiskem. */
    fun removeWallet(id: String) {
        val w = wallets.find { it.id == id } ?: return
        val newList = wallets.filter { it.id != id }
        val name = walletName(w)
        if (newList.isEmpty()) { deleteEverything(); return }
        if (busy) {
            message = L("Chvilku – dokončuji předchozí akci.", "One moment – finishing the previous action.", "Einen Moment – die vorherige Aktion wird abgeschlossen.", "Un momento: se está terminando la acción anterior.", "Um momento: finalizando a ação anterior.", "Un attimo – sto completando l'azione precedente.", "Chwileczkę – kończę poprzednią czynność.", "Un instant – je termine l'action précédente.")
            return
        }
        // Číslo smazané peněženky se už nepřidělí znovu.
        id.removePrefix("w").toIntOrNull()?.let { n ->
            if (n > settings.walletSeq()) settings.setWalletSeq(n)
        }
        // Nejdřív seznam (commit), pak tajemství: při pádu uprostřed zůstane nanejvýš nepoužitý šifrovaný záznam
        // (uklidí se při příštím odemčení), nikdy záměna.
        if (!store.planRemoval(w.slot)) { message = StorageWriteException().message; return }
        // Když se seznam nepodaří uložit, nic se nemaže (jinak by tajemství zmizelo a peněženka v seznamu zůstala).
        runCatching { saveWallets(newList) }.onFailure { message = it.message; return }
        val erased = try {
            if (w.slot == WalletRegistry.SLOT_SEED) store.removeSeed() else store.removeExtra(w.slot)
        } catch (_: Exception) { false }
        cores.remove(id); states.remove(id); balances = balances - id
        sp(WalletRegistry.notesPrefs(id)).edit().clear().apply()
        sp(WalletRegistry.tagPrefs(id)).edit().clear().apply()
        if (id == WalletRegistry.PRIMARY_ID) settings.removePrimaryWalletKeys()
        else sp(WalletRegistry.walletPrefs(id)).edit().clear().apply()
        val db = dbFile(id)
        WalletCore.files(db).forEach { it.delete() }
        if (notifyEnabled) {
            val ctx = getApplication<Application>()
            viewModelScope.launch(Dispatchers.IO) { runCatching { IncomingNotifier.removeWallet(ctx, id) } }
        }
        if (id == activeId || activeId !in cores) (newList.firstOrNull { it.id in cores } ?: newList.first())
            .let { activate(it.id) }
        refreshNotifyList()
        screen = Screen.Home
        message = if (erased) L(
            "Peněženka „$name“ smazána z telefonu. Ostatní peněženky zůstaly beze změny.",
            "Wallet „$name“ deleted from the phone. The other wallets are unchanged.",
            "Wallet „$name“ vom Telefon gelöscht. Die anderen Wallets sind unverändert.",
            "Billetera „$name“ eliminada del teléfono. Las demás billeteras no cambian.",
            "Carteira „$name“ excluída do telefone. As outras carteiras não mudam.",
            "Portafoglio «$name» eliminato dal telefono. Gli altri portafogli restano invariati.",
            "Portfel „$name” usunięty z telefonu. Pozostałe portfele są bez zmian.",
            "Portefeuille « $name » supprimé du téléphone. Les autres portefeuilles sont inchangés."
        ) else L(
            "Peněženka „$name“ zmizela ze seznamu, ale její zašifrovaná slova se z úložiště telefonu smazat nepodařilo (plné nebo poškozené úložiště). Smazání se zopakuje při příštím odemčení aplikace.",
            "Wallet „$name“ was removed from the list, but its encrypted words could not be erased from the phone's storage (storage full or damaged). The erase will be retried the next time you unlock the app.",
            "Die Wallet „$name“ wurde aus der Liste entfernt, aber ihre verschlüsselten Wörter ließen sich nicht aus dem Speicher des Telefons löschen (Speicher voll oder beschädigt). Das Löschen wird beim nächsten Entsperren der App wiederholt.",
            "La billetera „$name“ se quitó de la lista, pero sus palabras cifradas no se pudieron borrar del almacenamiento del teléfono (almacenamiento lleno o dañado). El borrado se reintentará la próxima vez que desbloquees la app.",
            "A carteira „$name“ foi removida da lista, mas as palavras criptografadas dela não puderam ser apagadas do armazenamento do telefone (armazenamento cheio ou danificado). A remoção será tentada de novo na próxima vez que você desbloquear o app.",
            "Il portafoglio «$name» è stato tolto dall'elenco, ma le sue parole cifrate non si sono potute cancellare dalla memoria del telefono (memoria piena o danneggiata). La cancellazione verrà ritentata al prossimo sblocco dell'app.",
            "Portfel „$name” usunięto z listy, ale jego zaszyfrowanych słów nie udało się wymazać z pamięci telefonu (pamięć pełna lub uszkodzona). Wymazanie zostanie ponowione przy następnym odblokowaniu aplikacji.",
            "Le portefeuille « $name » a été retiré de la liste, mais ses mots chiffrés n'ont pas pu être effacés de la mémoire du téléphone (mémoire pleine ou endommagée). L'effacement sera retenté au prochain déverrouillage de l'appli."
        )
        run { syncNow() }
    }

    /** Šifrovací klíč je pryč – na zamčené obrazovce se nabídne smazání a obnova ze slov. */
    var keyLost by mutableStateOf(false)
    /** Smaže z telefonu peněženky, které už nejde dešifrovat (klíč zneplatněn). Peníze zůstávají na slovech. */
    fun wipeAfterKeyLoss() { if (keyLost) { deleteEverything(); keyLost = false } }

    private fun deleteEverything() {
        lnClear()
        // Nejdřív tajemství, potom úklid. Vypnutí upozornění čte zašifrovaný seznam a po ztrátě klíčů může selhat –
        // mazání kvůli tomu nesmí skončit dřív, než začalo (kontrola 24, nález F).
        store.wipe()
        runCatching { IncomingNotifier.disable(getApplication()) }; notifyEnabled = false
        // Výsledek akce smazané peněženky nesmí počkat na první odemčení nové (nález I).
        pendingNotice = null; success = null
        notesPrefs.edit().clear().apply(); notesVersion++
        tagPrefs.edit().clear().apply(); tagsVersion++; payFrom = null
        labelChanges = 0; offerLabelsImport = false; dustIds = emptySet()
        contacts = emptyList()
        settings.removeAllRequests()
        wallets.forEach { w ->
            val names = listOf(WalletRegistry.notesPrefs(w.id), WalletRegistry.tagPrefs(w.id)) +
                if (w.id == WalletRegistry.PRIMARY_ID) emptyList() else listOf(WalletRegistry.walletPrefs(w.id))
            names.forEach { sp(it).edit().clear().apply() }
            dbFile(w.id).let { db -> WalletCore.files(db).forEach { it.delete() } }
        }
        wallets = emptyList()
        cores.clear()
        states.clear()
        balances = emptyMap()
        adding = false
        activeId = WalletRegistry.PRIMARY_ID
        notesPrefs = sp("notes"); tagPrefs = sp("coin_tags"); wPrefs = prefs
        settings.removeOnDeleteEverything()
        bumpedTxs.reload()
        dbFile(WalletRegistry.PRIMARY_ID).let { db -> WalletCore.files(db).forEach { it.delete() } }
        core = null
        state = null
        coins = emptyList(); selected = emptySet()
        screen = Screen.Welcome
    }

    // ---------- Lightning (vlastní LND uzel) ----------

    /** Připojení k LND – jen v paměti, dokud je peněženka odemčená. */
    var lnConfig by mutableStateOf<LndConfig?>(null)
        internal set
    val lnConfigured get() = store.hasExtra(LND_KEY)
    var lnInfo by mutableStateOf<LnInfo?>(null)
    var lnBalance by mutableStateOf<LnBalance?>(null)
    var lnHistory by mutableStateOf<List<LnHistoryItem>>(emptyList())
    var lnChannels by mutableStateOf<List<LnChannel>?>(null)
    var lnError by mutableStateOf<String?>(null)
    var lnDecoded by mutableStateOf<LnDecoded?>(null)
    var lnInvoice by mutableStateOf<LnInvoice?>(null)
    var lnInvoicePaid by mutableStateOf(false)
    var lnPrefill: String = ""
    var lnLimit by mutableStateOf(settings.lnLimit())
        private set
    private var pollJob: Job? = null

    fun saveLnLimit(sat: Long) { lnLimit = sat; settings.setLnLimit(sat) }

    private fun lnClient(cfg: LndConfig? = lnConfig) =
        LndClient(
            cfg ?: throw IllegalStateException(
                L(
                    "Lightning není připojený. Nastavte ho v ⚙ Nastavení.",
                    "Lightning is not connected. Set it up in ⚙ Settings.",
                    "Lightning ist nicht verbunden. Richte es unter ⚙ Einstellungen ein.",
                    "Lightning no está conectado. Configúralo en ⚙ Ajustes.",
                    "A Lightning não está conectada. Configure-a em ⚙ Configurações.",
                    "Lightning non è collegato. Configuralo in ⚙ Impostazioni.",
                    "Lightning nie jest połączony. Skonfiguruj go w ⚙ Ustawieniach.",
                    "Lightning n'est pas connecté. Configurez-le dans ⚙ Réglages."
                )
            ),
            pins
        )

    fun lnPinned(): String? = lnConfig?.let { pins.get("ln:${it.hostPort}") }

    private fun lnFriendly(e: Exception): String {
        if (e is CertMismatchException) return L(
            "⚠ CERTIFIKÁT LIGHTNING UZLU SE ZMĚNIL – spojení odmítnuto.\n\n",
            "⚠ THE LIGHTNING NODE CERTIFICATE CHANGED – connection refused.\n\n",
            "⚠ DAS ZERTIFIKAT DER LIGHTNING-NODE HAT SICH GEÄNDERT – Verbindung verweigert.\n\n",
            "⚠ EL CERTIFICADO DEL NODO LIGHTNING HA CAMBIADO: conexión rechazada.\n\n",
            "⚠ O CERTIFICADO DO NÓ LIGHTNING MUDOU: conexão recusada.\n\n",
            "⚠ IL CERTIFICATO DEL NODO LIGHTNING È CAMBIATO – connessione rifiutata.\n\n",
            "⚠ CERTYFIKAT WĘZŁA LIGHTNING SIĘ ZMIENIŁ – połączenie odrzucone.\n\n",
            "⚠ LE CERTIFICAT DU NŒUD LIGHTNING A CHANGÉ – connexion refusée.\n\n"
        ) +
            L(
                "Uzel ${e.hostPort} se prokázal jiným certifikátem než minule. Může to znamenat, že se někdo v síti vydává za váš uzel.\n\n",
                "Node ${e.hostPort} presented a different certificate than last time. Someone on the network may be impersonating your node.\n\n",
                "Die Node ${e.hostPort} hat ein anderes Zertifikat vorgelegt als beim letzten Mal. Jemand im Netz gibt sich möglicherweise als deine Node aus.\n\n",
                "El nodo ${e.hostPort} presentó un certificado distinto al de la última vez. Puede que alguien en la red esté suplantando tu nodo.\n\n",
                "O nó ${e.hostPort} apresentou um certificado diferente do da última vez. Alguém na rede pode estar se passando pelo seu nó.\n\n",
                "Il nodo ${e.hostPort} ha presentato un certificato diverso dall'ultima volta. Qualcuno nella rete potrebbe spacciarsi per il tuo nodo.\n\n",
                "Węzeł ${e.hostPort} przedstawił inny certyfikat niż ostatnio. Ktoś w sieci może podszywać się pod twój węzeł.\n\n",
                "Le nœud ${e.hostPort} a présenté un autre certificat que la dernière fois. Quelqu'un sur le réseau se fait peut-être passer pour votre nœud.\n\n"
            ) +
            L(
                "Pokud se certifikát LND na RaspiBlitzu změnil (reset LND, aktualizace), v ⚙ Nastavení → Lightning zvolte „Odpojit“ a připojte se znovu.\n\n",
                "If the LND certificate on RaspiBlitz changed (LND reset, update), choose „Disconnect“ in ⚙ Settings → Lightning and connect again.\n\n",
                "Wenn sich das LND-Zertifikat auf dem RaspiBlitz geändert hat (LND-Reset, Update), wähle „Trennen“ unter ⚙ Einstellungen → Lightning und verbinde dich erneut.\n\n",
                "Si el certificado de LND en RaspiBlitz ha cambiado (reinicio de LND, actualización), elige „Desconectar“ en ⚙ Ajustes → Lightning y conecta de nuevo.\n\n",
                "Se o certificado do LND no RaspiBlitz mudou (reset do LND, atualização), escolha „Desconectar“ em ⚙ Configurações → Lightning e conecte de novo.\n\n",
                "Se il certificato LND su RaspiBlitz è cambiato (reset di LND, aggiornamento), scegli «Scollega» in ⚙ Impostazioni → Lightning e collegati di nuovo.\n\n",
                "Jeśli certyfikat LND na RaspiBlitz się zmienił (reset LND, aktualizacja), wybierz „Rozłącz” w ⚙ Ustawienia → Lightning i połącz ponownie.\n\n",
                "Si le certificat LND sur RaspiBlitz a changé (réinitialisation de LND, mise à jour), choisissez « Déconnecter » dans ⚙ Réglages → Lightning et reconnectez-vous.\n\n"
            ) +
            L(
                "Uložený: ${e.expected.take(23)}…\nNový:      ${e.actual.take(23)}…",
                "Saved: ${e.expected.take(23)}…\nNew:   ${e.actual.take(23)}…",
                "Gespeichert: ${e.expected.take(23)}…\nNeu:         ${e.actual.take(23)}…",
                "Guardado: ${e.expected.take(23)}…\nNuevo:    ${e.actual.take(23)}…",
                "Salvo: ${e.expected.take(23)}…\nNovo:  ${e.actual.take(23)}…",
                "Salvato: ${e.expected.take(23)}…\nNuovo:   ${e.actual.take(23)}…",
                "Zapisany: ${e.expected.take(23)}…\nNowy:     ${e.actual.take(23)}…",
                "Enregistré : ${e.expected.take(23)}…\nNouveau :    ${e.actual.take(23)}…"
            )
        if (e is LndException || e is StorageWriteException || e is LnPayUnknownException) return e.message.orEmpty()
        val m = e.message.orEmpty()
        return if (e is java.io.IOException || m.contains("timed out", true) || m.contains("refused", true) ||
            m.contains("unreachable", true))
            L(
                "Nepodařilo se spojit s Lightning uzlem (${lnConfig?.hostPort ?: ""}).\n\n• Je telefon ve stejné Wi-Fi jako uzel?\n• Běží na RaspiBlitzu LND (a je odemčené)?\n\nDetail: ${m.ifBlank { e::class.simpleName }}",
                "Couldn't connect to the Lightning node (${lnConfig?.hostPort ?: ""}).\n\n• Is the phone on the same Wi-Fi as the node?\n• Is LND running on RaspiBlitz (and unlocked)?\n\nDetail: ${m.ifBlank { e::class.simpleName }}",
                "Verbindung zur Lightning-Node (${lnConfig?.hostPort ?: ""}) fehlgeschlagen.\n\n• Ist das Telefon im selben WLAN wie die Node?\n• Läuft LND auf dem RaspiBlitz (und ist es entsperrt)?\n\nDetail: ${m.ifBlank { e::class.simpleName }}",
                "No se pudo conectar con el nodo Lightning (${lnConfig?.hostPort ?: ""}).\n\n• ¿Está el teléfono en la misma Wi-Fi que el nodo?\n• ¿Está LND funcionando en RaspiBlitz (y desbloqueado)?\n\nDetalle: ${m.ifBlank { e::class.simpleName }}",
                "Não foi possível conectar ao nó Lightning (${lnConfig?.hostPort ?: ""}).\n\n• O telefone está no mesmo Wi-Fi do nó?\n• O LND está rodando no RaspiBlitz (e desbloqueado)?\n\nDetalhe: ${m.ifBlank { e::class.simpleName }}",
                "Impossibile connettersi al nodo Lightning (${lnConfig?.hostPort ?: ""}).\n\n• Il telefono è sulla stessa rete Wi-Fi del nodo?\n• LND è in esecuzione su RaspiBlitz (e sbloccato)?\n\nDettaglio: ${m.ifBlank { e::class.simpleName }}",
                "Nie udało się połączyć z węzłem Lightning (${lnConfig?.hostPort ?: ""}).\n\n• Czy telefon jest w tej samej sieci Wi-Fi co węzeł?\n• Czy LND działa na RaspiBlitz (i jest odblokowany)?\n\nSzczegóły: ${m.ifBlank { e::class.simpleName }}",
                "Impossible de se connecter au nœud Lightning (${lnConfig?.hostPort ?: ""}).\n\n• Le téléphone est-il sur le même Wi-Fi que le nœud ?\n• LND tourne-t-il sur RaspiBlitz (et est-il déverrouillé) ?\n\nDétail : ${m.ifBlank { e::class.simpleName }}"
            )
        else m.ifBlank { e::class.simpleName.orEmpty() }
    }

    private fun lnRun(block: suspend () -> Unit) {
        viewModelScope.launch {
            val epoch = lockEpoch
            busy = true
            try { block() } catch (e: Exception) { message = lnFriendly(e) } finally { busy = false; relockIfStale(epoch) }
        }
    }

    // ---------- Záloha Lightning kanálů ----------
    private fun channelSetKey(ch: List<LnChannel>) =
        ch.map { it.channelPoint }.filter { it.isNotBlank() }.sorted().joinToString(",")
    /** Kanály se od poslední zálohy změnily (otevření / zavření) – nebo ještě nikdy nebyly zálohované. */
    val lnBackupNeeded: Boolean get() {
        val ch = lnChannels ?: return false
        val saved = settings.lnBackupSet()
        return if (saved == null) ch.isNotEmpty() else saved != channelSetKey(ch)
    }
    val lnLastBackup: Long get() = settings.lnBackupAt()
    var lnBackupVersion by mutableIntStateOf(0)
        private set

    /** Stáhne zálohu kanálů z uzlu, nechá ji uzlem ověřit a uloží do souboru. */
    fun lnExportBackup(uri: android.net.Uri) = lnRun {
        val cfg = lnConfig ?: return@lnRun
        val c = lnClient(cfg)
        val (data, chans) = withContext(Dispatchers.IO) {
            val ch = c.channels()
            val d = c.channelBackup()
            c.verifyChannelBackup(d)
            d to ch
        }
        writeUri(uri, data)
        lnChannels = chans
        settings.setLnBackedUp(channelSetKey(chans), System.currentTimeMillis())
        lnBackupVersion++
        message = L(
            "Záloha kanálů uložena ✔\nUzel ji ověřil (kanálů: ${chans.size}).\n\nObnova: na uzlu z 24 slov LND + tohoto souboru (RaspiBlitz ho chce pod názvem channel.backup).",
            "Channel backup saved ✔\nThe node verified it (channels: ${chans.size}).\n\nRestore: on the node from the 24 LND words + this file (RaspiBlitz wants it named channel.backup).",
            "Kanal-Backup gespeichert ✔\nDie Node hat es geprüft (Kanäle: ${chans.size}).\n\nWiederherstellung: auf der Node aus den 24 LND-Wörtern + dieser Datei (der RaspiBlitz erwartet den Namen channel.backup).",
            "Copia de seguridad de canales guardada ✔\nEl nodo la verificó (canales: ${chans.size}).\n\nRestauración: en el nodo con las 24 palabras de LND + este archivo (RaspiBlitz lo quiere con el nombre channel.backup).",
            "Backup dos canais salvo ✔\nO nó o verificou (canais: ${chans.size}).\n\nRestauração: no nó, com as 24 palavras do LND + este arquivo (o RaspiBlitz quer que ele se chame channel.backup).",
            "Backup dei canali salvato ✔\nIl nodo l'ha verificato (canali: ${chans.size}).\n\nRipristino: sul nodo dalle 24 parole LND + questo file (RaspiBlitz lo vuole chiamato channel.backup).",
            "Zapisano kopię kanałów ✔\nWęzeł ją zweryfikował (kanały: ${chans.size}).\n\nOdtwarzanie: na węźle z 24 słów LND + tego pliku (RaspiBlitz chce, żeby nazywał się channel.backup).",
            "Sauvegarde des canaux enregistrée ✔\nLe nœud l'a vérifiée (canaux : ${chans.size}).\n\nRestauration : sur le nœud à partir des 24 mots LND + ce fichier (RaspiBlitz le veut nommé channel.backup)."
        )
    }

    private suspend fun lnRefreshQuiet() {
        val cfg = lnConfig ?: return
        val epoch = lockEpoch
        try {
            val c = lnClient(cfg)
            val (i, b, h) = withContext(Dispatchers.IO) {
                Triple(c.info(), c.balance(), runCatching { c.history() }.getOrDefault(emptyList()))
            }
            if (epoch != lockEpoch) return   // mezitím zamčeno: do paměti už nic nedoplňovat
            lnInfo = i; lnBalance = b; lnHistory = h; lnError = null
            val ch = withContext(Dispatchers.IO) { runCatching { c.channels() }.getOrNull() }
            if (epoch != lockEpoch) return
            lnChannels = ch ?: lnChannels
        } catch (e: Exception) {
            lnError = lnFriendly(e)
        }
    }

    fun lnRefresh() = lnRun { lnRefreshQuiet(); lnError?.let { message = it } }

    fun openLightning() { screen = Screen.Lightning; viewModelScope.launch { lnRefreshQuiet() } }

    /**
     * Krok 1 nastavení: zjistí otisk certifikátu uzlu BEZ odeslání klíče.
     * Když QR obsahoval otisk (certfp) a souhlasí, rovnou ho připne a otestuje spojení.
     * @param onNeedConfirm otisk z QR chybí – uživatel ho musí potvrdit (porovnat s uzlem).
     */
    fun lnProbe(cfg: LndConfig, onNeedConfirm: (String) -> Unit, onOk: (LnInfo) -> Unit) = lnRun {
        val fp = withContext(Dispatchers.IO) { LndClient.probeFingerprint(cfg.hostPort) }
        when {
            cfg.certFp == null -> onNeedConfirm(fp)
            cfg.certFp.equals(fp, ignoreCase = true) -> {
                pins.set("ln:${cfg.hostPort}", fp); pinVersion++
                onOk(withContext(Dispatchers.IO) { lnClient(cfg).info() })
            }
            else -> throw IllegalStateException(
                L(
                    "⚠ Certifikát serveru NESOUHLASÍ s otiskem z QR kódu – připojení zastaveno, klíč nebyl odeslán.\n\n",
                    "⚠ The server certificate DOES NOT match the fingerprint in the QR code – connection stopped, the key was not sent.\n\n",
                    "⚠ Das Zertifikat des Servers stimmt NICHT mit dem Fingerabdruck im QR-Code überein – Verbindung gestoppt, der Schlüssel wurde nicht gesendet.\n\n",
                    "⚠ El certificado del servidor NO coincide con la huella del código QR: conexión detenida, la clave no se envió.\n\n",
                    "⚠ O certificado do servidor NÃO confere com a impressão digital do código QR: conexão interrompida, a chave não foi enviada.\n\n",
                    "⚠ Il certificato del server NON corrisponde all'impronta nel codice QR – connessione interrotta, la chiave non è stata inviata.\n\n",
                    "⚠ Certyfikat serwera NIE zgadza się z odciskiem w kodzie QR – połączenie przerwane, klucz nie został wysłany.\n\n",
                    "⚠ Le certificat du serveur NE correspond PAS à l'empreinte du code QR – connexion arrêtée, la clé n'a pas été envoyée.\n\n"
                ) +
                    L(
                        "Možná se někdo v síti vydává za váš uzel. Zkontrolujte, že jste ve své domácí síti, a zkuste to znovu.\n\n",
                        "Someone on the network may be impersonating your node. Make sure you're on your home network and try again.\n\n",
                        "Jemand im Netz gibt sich möglicherweise als deine Node aus. Stelle sicher, dass du in deinem Heimnetz bist, und versuche es erneut.\n\n",
                        "Puede que alguien en la red esté suplantando tu nodo. Asegúrate de estar en tu red doméstica e inténtalo de nuevo.\n\n",
                        "Alguém na rede pode estar se passando pelo seu nó. Verifique se você está na sua rede doméstica e tente de novo.\n\n",
                        "Qualcuno nella rete potrebbe spacciarsi per il tuo nodo. Assicurati di essere nella rete di casa e riprova.\n\n",
                        "Ktoś w sieci może podszywać się pod twój węzeł. Upewnij się, że jesteś w sieci domowej, i spróbuj ponownie.\n\n",
                        "Quelqu'un sur le réseau se fait peut-être passer pour votre nœud. Vérifiez que vous êtes sur votre réseau domestique et réessayez.\n\n"
                    ) +
                    L(
                        "V QR: ${cfg.certFp.take(23)}…\nServer: ${fp.take(23)}…",
                        "In QR: ${cfg.certFp.take(23)}…\nServer: ${fp.take(23)}…",
                        "Im QR:   ${cfg.certFp.take(23)}…\nServer: ${fp.take(23)}…",
                        "En el QR: ${cfg.certFp.take(23)}…\nServidor: ${fp.take(23)}…",
                        "No QR: ${cfg.certFp.take(23)}…\nServidor: ${fp.take(23)}…",
                        "Nel QR: ${cfg.certFp.take(23)}…\nServer: ${fp.take(23)}…",
                        "W QR: ${cfg.certFp.take(23)}…\nSerwer: ${fp.take(23)}…",
                        "Dans le QR : ${cfg.certFp.take(23)}…\nServeur : ${fp.take(23)}…"
                    )
            )
        }
    }

    /** Krok 2 (bez otisku v QR): uživatel potvrdil otisk – připnout a otestovat. */
    fun lnTrustAndTest(cfg: LndConfig, fp: String, onOk: (LnInfo) -> Unit) = lnRun {
        pins.set("ln:${cfg.hostPort}", fp); pinVersion++
        onOk(withContext(Dispatchers.IO) { lnClient(cfg).info() })
    }

    /** Volat až po ověření (otisk) – uloží šifrovaně přístupový klíč. */
    fun lnSave(cfg: LndConfig) = lnRun {
        withContext(Dispatchers.IO) { store.saveExtra(LND_KEY, encodeLndSecret(cfg)) }
        lnConfig = cfg
        lnRefreshQuiet()
        screen = Screen.Lightning
        message = L("Lightning připojen ✔", "Lightning connected ✔", "Lightning verbunden ✔", "Lightning conectado ✔", "Lightning conectada ✔", "Lightning collegato ✔", "Połączono Lightning ✔", "Lightning connecté ✔") + (lnInfo?.let {
            L(
                "\nUzel: ${it.alias}, aktivní kanály: ${it.activeChannels}",
                "\nNode: ${it.alias}, active channels: ${it.activeChannels}",
                "\nNode: ${it.alias}, aktive Kanäle: ${it.activeChannels}",
                "\nNodo: ${it.alias}, canales activos: ${it.activeChannels}",
                "\nNó: ${it.alias}, canais ativos: ${it.activeChannels}",
                "\nNodo: ${it.alias}, canali attivi: ${it.activeChannels}",
                "\nWęzeł: ${it.alias}, aktywne kanały: ${it.activeChannels}",
                "\nNœud : ${it.alias}, canaux actifs : ${it.activeChannels}"
            )
        } ?: "")
    }

    fun lnRemove() {
        lnConfig?.let { settings.removePin("ln:${it.hostPort}") }
        settings.clearLnBackup()
        val erased = store.removeExtra(LND_KEY)
        lnClear()
        pinVersion++
        if (!erased) message = L(
            "Lightning uzel je odpojen, ale jeho zašifrovaný přístupový klíč se z úložiště telefonu smazat nepodařilo (plné nebo poškozené úložiště). Uvolněte místo, aplikaci úplně zavřete a znovu otevřete a odpojení zopakujte.",
            "The Lightning node is disconnected, but its encrypted access key could not be erased from the phone's storage (storage full or damaged). Free up space, close the app completely, reopen it and disconnect again.",
            "Die Lightning-Node ist getrennt, aber ihr verschlüsselter Zugangsschlüssel ließ sich nicht aus dem Speicher des Telefons löschen (Speicher voll oder beschädigt). Schaffe Platz, schließe die App vollständig, öffne sie erneut und trenne noch einmal.",
            "El nodo Lightning está desconectado, pero su clave de acceso cifrada no se pudo borrar del almacenamiento del teléfono (almacenamiento lleno o dañado). Libera espacio, cierra la app del todo, ábrela de nuevo y desconecta otra vez.",
            "O nó Lightning foi desconectado, mas a chave de acesso criptografada dele não pôde ser apagada do armazenamento do telefone (armazenamento cheio ou danificado). Libere espaço, feche o app completamente, abra-o de novo e desconecte outra vez.",
            "Il nodo Lightning è scollegato, ma la sua chiave di accesso cifrata non si è potuta cancellare dalla memoria del telefono (memoria piena o danneggiata). Libera spazio, chiudi del tutto l'app, riaprila e scollega di nuovo.",
            "Węzeł Lightning jest rozłączony, ale jego zaszyfrowanego klucza dostępu nie udało się wymazać z pamięci telefonu (pamięć pełna lub uszkodzona). Zwolnij miejsce, całkowicie zamknij aplikację, otwórz ją ponownie i rozłącz jeszcze raz.",
            "Le nœud Lightning est déconnecté, mais sa clé d'accès chiffrée n'a pas pu être effacée de la mémoire du téléphone (mémoire pleine ou endommagée). Libérez de l'espace, fermez complètement l'appli, rouvrez-la et déconnectez à nouveau."
        )
    }

    private fun lnClear() {
        pollJob?.cancel(); pollJob = null
        lnConfig = null; lnInfo = null; lnBalance = null; lnHistory = emptyList(); lnChannels = null
        lnDecoded = null; lnInvoice = null; lnInvoicePaid = false; lnError = null
    }

    fun openLnPay(prefill: String = "") { lnPrefill = prefill; lnDecoded = null; screen = Screen.LnPay }

    fun lnDecode(raw: String) = lnRun {
        lnDecoded = null
        val d = withContext(Dispatchers.IO) { lnClient().decode(raw) }
        if (d.expired()) throw IllegalArgumentException(
            L(
                "Faktura vypršela. Požádejte příjemce o novou.",
                "The invoice has expired. Ask the recipient for a new one.",
                "Die Rechnung ist abgelaufen. Bitte den Empfänger um eine neue.",
                "La factura ha caducado. Pide una nueva al destinatario.",
                "A fatura expirou. Peça uma nova ao destinatário.",
                "La fattura è scaduta. Chiedine una nuova al destinatario.",
                "Faktura wygasła. Poproś odbiorcę o nową.",
                "La facture a expiré. Demandez-en une nouvelle au destinataire."
            )
        )
        lnDecoded = d
    }

    fun lnFeeLimit(amountSat: Long) = maxOf(10L, amountSat / 100)  // max 1 % (min. 10 sat)

    /** Volat až po ověření otiskem. */
    fun lnPay(amountOverride: Long?) = lnRun {
        val d = lnDecoded ?: return@lnRun
        val amount = if (d.amountSat > 0) d.amountSat else amountOverride ?: throw IllegalArgumentException(
            L("Zadejte částku.", "Enter an amount.", "Gib einen Betrag ein.", "Introduce un importe.", "Digite um valor.", "Inserisci un importo.", "Wpisz kwotę.", "Saisissez un montant.")
        )
        if (amount > lnLimit) throw IllegalArgumentException(
            L(
                "Částka ${amount} sat je nad vaším limitem ${lnLimit} sat na jednu platbu (⚙ Nastavení → Lightning).",
                "Amount ${amount} sat is above your limit of ${lnLimit} sat per payment (⚙ Settings → Lightning).",
                "Der Betrag ${amount} sat liegt über deinem Limit von ${lnLimit} sat pro Zahlung (⚙ Einstellungen → Lightning).",
                "El importe de ${amount} sat supera tu límite de ${lnLimit} sat por pago (⚙ Ajustes → Lightning).",
                "O valor de ${amount} sat está acima do seu limite de ${lnLimit} sat por pagamento (⚙ Configurações → Lightning).",
                "L'importo di ${amount} sat supera il tuo limite di ${lnLimit} sat per pagamento (⚙ Impostazioni → Lightning).",
                "Kwota ${amount} sat przekracza twój limit ${lnLimit} sat na płatność (⚙ Ustawienia → Lightning).",
                "Le montant de ${amount} sat dépasse votre limite de ${lnLimit} sat par paiement (⚙ Réglages → Lightning)."
            )
        )
        val r = withContext(Dispatchers.IO) {
            lnClient().pay(d.paymentRequest, lnFeeLimit(amount), amountOverride.takeIf { d.amountSat == 0L })
        }
        if (r.ok) {
            lnDecoded = null
            screen = Screen.Lightning
            success = Success(L("Zaplaceno", "Paid", "Bezahlt", "Pagado", "Pago", "Pagato", "Zapłacono", "Payé"), formatSat(amount), lightning = true)
            message = L(
                "Zaplaceno ⚡ ✔\n${amount} sat, poplatek ${r.feeSat} sat", "Paid ⚡ ✔\n${amount} sat, fee ${r.feeSat} sat",
                "Bezahlt ⚡ ✔\n${amount} sat, Gebühr ${r.feeSat} sat",
                "Pagado ⚡ ✔\n${amount} sat, comisión ${r.feeSat} sat",
                "Pago ⚡ ✔\n${amount} sat, taxa ${r.feeSat} sat",
                "Pagato ⚡ ✔\n${amount} sat, commissione ${r.feeSat} sat",
                "Zapłacono ⚡ ✔\n${amount} sat, opłata ${r.feeSat} sat",
                "Payé ⚡ ✔\n${amount} sat, frais ${r.feeSat} sat"
            )
        } else message = r.failure
        lnRefreshQuiet()
    }

    fun openLnReceive() { pollJob?.cancel(); lnInvoice = null; lnInvoicePaid = false; screen = Screen.LnReceive }

    fun lnCreateInvoice(amountSat: Long, memo: String) = lnRun {
        val inv = withContext(Dispatchers.IO) { lnClient().addInvoice(amountSat, memo) }
        lnInvoice = inv; lnInvoicePaid = false
        pollJob?.cancel()
        pollJob = viewModelScope.launch {
            val until = System.currentTimeMillis() + 3_600_000
            while (System.currentTimeMillis() < until && lnInvoice == inv && screen == Screen.LnReceive) {
                delay(2_500)
                val paid = try {
                    withContext(Dispatchers.IO) { lnClient().isSettled(inv.rHashHex) }
                } catch (_: Exception) { false }
                if (paid && lnInvoice == inv) {
                    lnInvoicePaid = true
                    success = Success(
                        L("Přijato", "Received", "Empfangen", "Recibido", "Recebido", "Ricevuto", "Odebrano", "Reçu"),
                        inv.amountSat.takeIf { it > 0 }?.let { formatSat(it) }, lightning = true
                    )
                    lnRefreshQuiet()
                    break
                }
            }
        }
    }
}

/**
 * Obrazovky, na kterých jsou vidět slova, hody kostkou nebo přístupové klíče. Snímky obrazovky jsou na nich
 * zakázané vždy, i když je uživatel jinde povolil.
 */
fun isSecretScreen(s: Screen): Boolean =
    s == Screen.Dice || s == Screen.Restore || s is Screen.ShowSeed || s is Screen.Verify || s == Screen.Seed ||
        s == Screen.LnSetup || s == Screen.Export

/** Pole obrazovky Poslat odložená při odskoku do výběru mincí. */
data class SendDraft(val to: String, val amount: String, val all: Boolean, val note: String?)
