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


    private val prefs = app.getSharedPreferences("settings", Context.MODE_PRIVATE)
    val store = SecureStore(app)
    private val lock = Mutex()
    /** Aktivní (zobrazená) peněženka. */
    private var core: WalletCore? = null

    // ---------- Více peněženek ----------
    /** Seznam peněženek. Stávající jediná peněženka se stane první („Kapesní“) a její data zůstanou, kde byla. */
    var wallets by mutableStateOf(WalletRegistry.loadOrMigrate(prefs.getString("wallets", null), store.hasSeed(), ""))
        private set
    var activeId by mutableStateOf(prefs.getString("active_wallet", null)?.takeIf { id -> wallets.any { it.id == id } }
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
            ?: throw java.io.IOException(L("Soubor se nepodařilo otevřít.", "Couldn't open the file."))
        out.use { it.write(bytes) }
    }

    /** Načte soubor, nejvýš [max] bajtů (větší soubor odmítne dřív, než ho celý načte do paměti). */
    private suspend fun readUri(uri: android.net.Uri, max: Int = 5_000_000): ByteArray = withContext(Dispatchers.IO) {
        val input = getApplication<Application>().contentResolver.openInputStream(uri)
            ?: throw java.io.IOException(L("Soubor se nepodařilo otevřít.", "Couldn't open the file."))
        input.use { s ->
            val buf = java.io.ByteArrayOutputStream()
            val chunk = ByteArray(64 * 1024)
            while (true) {
                val n = s.read(chunk); if (n < 0) break
                buf.write(chunk, 0, n)
                require(buf.size() <= max) { L("Soubor je příliš velký.", "The file is too large.") }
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
        val base = if (w.isWatch) L("Chlaďák", "Cold storage") else L("Kapesní", "Pocket")
        if (same.size > 1 && same.indexOf(w) > 0) "$base ${same.indexOf(w) + 1}" else base
    }
    fun walletName(id: String): String = wallets.find { it.id == id }?.let { walletName(it) } ?: ""

    private fun saveWallets(list: List<WalletInfo>) {
        wallets = list
        // commit: seznam musí být na disku dřív, než se smaže nebo přidá tajemství
        prefs.edit().putString("wallets", WalletRegistry.toJson(list)).commit()
    }

    /** Jen pro náhledy obrazovek v testech: kanály jsou zálohované. */
    internal fun previewLnBackedUp() {
        lnChannels?.let {
            prefs.edit().putString("ln_backup_set", channelSetKey(it))
                .putLong("ln_backup_at", System.currentTimeMillis())
                .apply()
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
            return L("Peněženku s tímto názvem už máte.", "You already have a wallet with this name.")
        saveWallets(wallets.map { if (it.id == id) it.copy(name = name.trim().take(30)) else it })
        refreshNotifyList()
        return null
    }

    /** Přepne zobrazenou peněženku. */
    fun switchWallet(id: String) {
        if (id == activeId || id !in cores) return
        // Během rozpracované operace (příprava platby, synchronizace…) nepřepínat –
        // výsledek by se zapsal k jiné peněžence.
        if (busy) {
            message = L(
                "Chvilku – dokončuji předchozí akci. Pak můžete přepnout.",
                "One moment – finishing the previous action. Then you can switch."
            )
            return
        }
        activate(id)
        screen = Screen.Home
        run { syncNow() }
    }

    private fun activate(id: String) {
        activeId = id
        prefs.edit().putString("active_wallet", id).apply()
        core = cores[id]
        state = states[id]
        coins = emptyList()
        chainProof = emptyMap(); verifyChain()
        notesPrefs = sp(WalletRegistry.notesPrefs(id)); notesVersion++
        tagPrefs = sp(WalletRegistry.tagPrefs(id)); tagsVersion++
        wPrefs = sp(WalletRegistry.walletPrefs(id))
        dustIds = wPrefs.getStringSet("dust_ids", emptySet())!!.toSet()
        labelChanges = wPrefs.getInt("label_changes", 0)
        selected = emptySet(); prepared = null; payFrom = null; ownTarget = null
        txDetail = null; bumpPrepared = null; hideSeed(); offerLabelsImport = false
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
        viewModelScope.launch {
            others.forEach { (id, c) ->
                runCatching { lock.withLock { withContext(Dispatchers.IO) { c.sync(); remember(id, c.state()) } } }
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
            !prefs.getBoolean("intro_seen", false) -> Screen.Intro(Screen.Welcome)
            needServerSetup() -> Screen.ServerSetup
            else -> Screen.Welcome
        }
    )

    /** Nová instalace bez nastaveného serveru: než se založí peněženka, zeptáme se, kam se připojovat. */
    private fun needServerSetup() =
        prefs.getString("server", DEFAULT_SERVER).isNullOrBlank() && !prefs.getBoolean("server_asked", false)

    fun finishIntro(back: Screen) {
        prefs.edit().putBoolean("intro_seen", true).apply()
        screen = if (back == Screen.Welcome && !hasWallet && needServerSetup()) Screen.ServerSetup else back
    }

    /** Volba serveru při prvním spuštění (peněženka ještě neexistuje, není co chránit ověřením). */
    fun chooseServer(url: String) {
        try { ServerAddr.parse(url) } catch (e: Exception) { message = e.message; return }
        setServer(url); skipServerSetup()
    }
    fun skipServerSetup() {
        prefs.edit().putBoolean("server_asked", true).apply()
        screen = if (isOpen) Screen.Home else Screen.Welcome
    }

    // ---------- Skrytí zůstatku ----------
    var hideBalance by mutableStateOf(prefs.getBoolean("hide_balance", false))
        private set
    fun toggleHideBalance() { hideBalance = !hideBalance; prefs.edit().putBoolean("hide_balance", hideBalance).apply() }
    /** Částka, nebo hvězdičky, pokud je zůstatek skrytý. */
    fun amount(sat: Long, sign: Boolean = false): String =
        if (hideBalance) "••••• sat" else (if (sign && sat >= 0) "+" else "") + formatSat(sat)

    // ---------- Poznámky k transakcím (jen v telefonu) ----------
    private var notesPrefs = sp(WalletRegistry.notesPrefs(activeId))
    var notesVersion by mutableIntStateOf(0)
        private set
    fun note(txid: String): String = notesPrefs.getString(txid, "").orEmpty()
    fun setNote(txid: String, text: String) {
        if (note(txid) == text.trim().take(200)) return
        notesPrefs.edit().apply { if (text.isBlank()) remove(txid) else putString(txid, text.trim().take(200)) }.apply()
        notesVersion++; labelChanged()
    }

    // ---------- Značky mincí KYC / bez KYC (jen v telefonu) ----------
    private var tagPrefs = sp(WalletRegistry.tagPrefs(activeId))
    var tagsVersion by mutableIntStateOf(0)
        private set
    private fun tagRaw(k: String): String? = tagPrefs.getString(k, null)
    fun coinTag(c: CoinItem): CoinTag? { tagsVersion; return resolveTag(c, ::tagRaw) }
    fun coinTagKey(c: CoinItem): String = CoinTag.keyOf(coinTag(c))
    fun addressTag(address: String): CoinTag? { tagsVersion; return CoinTag.of(tagRaw("a:$address")) }
    fun setCoinTag(ids: Collection<String>, tag: CoinTag?) {
        tagPrefs.edit().apply { ids.forEach { putString("c:$it", CoinTag.keyOf(tag)) } }.apply()
        tagsVersion++; prepared = null; labelChanged()
    }
    fun setAddressTag(address: String, tag: CoinTag?) {
        if (addressTag(address) == tag) return
        tagPrefs.edit().apply { if (tag == null) remove("a:$address") else putString("a:$address", tag.key) }.apply()
        tagsVersion++; labelChanged()
    }
    /** Ze které skupiny platit, když jsou v peněžence mince s různými značkami (klíč CoinTag nebo „none“). */
    var payFrom by mutableStateOf<String?>(null)
    /** Skupiny nezmrazených mincí: klíč → součet. */
    fun spendableGroups(): Map<String, Long> =
        coins.filter { !it.frozen }.groupBy { coinTagKey(it) }.mapValues { (_, v) -> v.sumOf { it.valueSat } }
    /**
     * Do které skupiny transakce patří: klíč CoinTag, [CoinTag.NONE], nebo [TX_MIXED].
     * Odeslaná platba podle utracených mincí (nebo uložené značky „t:“), přijatá podle vlastních výstupů.
     * Funguje i u mincí, které už jsou utracené (značky zůstávají uložené u txid:vout a adres).
     */
    fun txGroup(tx: TxItem): String {
        tagsVersion
        tagRaw("t:${tx.txid}")?.let { return it }
        val index = ownOutIndex()
        val src = if (tx.deltaSat < 0 && tx.ins.isNotEmpty()) tx.ins.mapNotNull { index[it] } else tx.outs
        val tags = src.map { CoinTag.keyOf(resolveTag(it.asCoin(), ::tagRaw)) }.distinct().filter { it != CoinTag.NONE }
        return when (tags.size) { 0 -> CoinTag.NONE; 1 -> tags[0]; else -> TX_MIXED }
    }
    /** Patří transakce do filtru (null = všechny)? Smíšená transakce patří do obou značek. */
    fun txMatches(tx: TxItem, filter: String?): Boolean =
        filter == null || txGroup(tx).let { it == filter || (it == TX_MIXED && filter != CoinTag.NONE) }
    private var outIndexState: WalletState? = null
    private var outIndex: Map<String, OwnOut> = emptyMap()
    private fun ownOutIndex(): Map<String, OwnOut> {
        val st = state
        if (st !== outIndexState) {
            outIndex = st?.txs.orEmpty().flatMap { it.outs }.associateBy { it.id }
            outIndexState = st
        }
        return outIndex
    }
    fun openHistory(filter: String?) { screen = Screen.History(filter) }

    // ---- Stav sítě ----
    var netStats by mutableStateOf<NetworkStats?>(NetworkCache.load(getApplication()))
    var netLoading by mutableStateOf(false)
    var netError by mutableStateOf<String?>(null)
    var networkReturn: Screen = Screen.Home
    fun openNetwork() {
        if (screen != Screen.Network) networkReturn = screen
        screen = Screen.Network
        refreshNetwork()
    }
    // ---- Domácí těžaři (jen čtení, jen domácí síť) ----
    var minerHosts by mutableStateOf(MinerStore.hosts(getApplication()))
    var miners by mutableStateOf<List<MinerStats>?>(null)
    var minersLoading by mutableStateOf(false)
    fun addMiner(input: String): Boolean {
        val h = input.trim()
        if (!MinerMath.isLanHost(h)) return false
        minerHosts = (minerHosts + h).distinct()
        MinerStore.setHosts(getApplication(), minerHosts)
        refreshMiners()
        return true
    }
    fun removeMiner(host: String) {
        minerHosts = minerHosts - host
        MinerStore.setHosts(getApplication(), minerHosts)
        miners = miners?.filter { it.host != host }
        refreshMiners()
    }
    fun refreshMiners() {
        if (minersLoading) return
        if (minerHosts.isEmpty()) {
            miners = null
            viewModelScope.launch {
                MinerStore.refresh(getApplication())
                HayekWidget.updateAll(getApplication())
            }
            return
        }
        minersLoading = true
        viewModelScope.launch {
            try {
                miners = MinerStore.refresh(getApplication())
                HayekWidget.updateAll(getApplication())
            } finally { minersLoading = false }
        }
    }

    /** Načte statistiky ze serveru. Neblokuje ostatní práci (nenastavuje busy), jen sdílí zámek spojení. */
    fun refreshNetwork() {
        refreshMiners()
        val c = core ?: return
        if (netLoading) return
        netLoading = true
        viewModelScope.launch {
            try {
                val s = lock.withLock { withContext(Dispatchers.IO) { c.networkStats() } }
                netStats = s; netError = null
                withContext(Dispatchers.IO) {
                    NetworkCache.save(getApplication(), s, isPublicServer(serverUrl))
                    HayekWidget.updateAll(getApplication())
                }
            } catch (e: Exception) {
                netError = if (isNewCert(e) != null) L(
                    "Nejdřív potvrďte certifikát uzlu.", "First confirm the node certificate."
                )
                else friendly(e)
            } finally { netLoading = false }
        }
    }

    fun inputTags(p: PreparedTx): List<CoinTag?> =
        p.inputIds.map { id -> coins.find { it.id == id }?.let { coinTag(it) } }

    // ---------- Upozornění na příchozí platby (na pozadí) ----------
    var notifyEnabled by mutableStateOf(IncomingNotifier.enabled(app))
        private set
    fun setNotify(on: Boolean) = run {
        val ctx = getApplication<Application>()
        if (on) {
            if (cores.isEmpty()) return@run
            withContext(Dispatchers.IO) { IncomingNotifier.enable(ctx, notifyEntries(), reset = true) }
            notifyEnabled = true
            message = L(
                "Upozornění zapnuta ✔\nTelefon se zhruba každých 15 minut podívá na váš uzel. ",
                "Alerts on ✔\nAbout every 15 minutes the phone will check your node. "
            ) +
                L(
                    "Mimo domácí síť to funguje jen se zapnutou VPN (Teleport).",
                    "Away from your home network it only works with VPN (Teleport) on."
                )
        } else {
            withContext(Dispatchers.IO) { IncomingNotifier.disable(ctx) }
            notifyEnabled = false
        }
    }

    private fun notifyEntries(): List<IncomingNotifier.Entry> =
        wallets.mapNotNull { w ->
            cores[w.id]?.let { IncomingNotifier.Entry(w.id, walletName(w), it.publicDescriptor()) }
        }

    /** Po přidání / smazání / přejmenování peněženky aktualizuje hlídání na pozadí (bez ztráty už viděných plateb). */
    private fun refreshNotifyList() {
        if (!notifyEnabled || cores.isEmpty()) return
        val ctx = getApplication<Application>()
        val list = notifyEntries()
        viewModelScope.launch(Dispatchers.IO) { runCatching { IncomingNotifier.enable(ctx, list, reset = false) } }
    }

    // ---------- Adresář ----------
    var contacts by mutableStateOf(Contacts.fromJson(prefs.getString("contacts", null)))
        private set
    private fun saveContacts(list: List<Contact>) {
        contacts = list; prefs.edit().putString("contacts", Contacts.toJson(list)).apply(); labelChanged()
    }
    fun contactFor(address: String): Contact? =
        Contacts.normalize(address)?.let { a -> contacts.find { it.address == a } }
    /** Vrací chybovou hlášku, nebo null při úspěchu. */
    fun saveContact(name: String, address: String): String? {
        val a = Contacts.normalize(address) ?: return L("Neplatná bitcoinová adresa.", "Invalid bitcoin address.")
        val n = name.trim().takeIf { it.isNotEmpty() } ?: return L("Zadejte jméno.", "Enter a name.")
        if (state?.address == a || coins.any { it.address == a }) return L(
            "Tohle je adresa vaší vlastní peněženky.", "This is an address of your own wallet."
        )
        if (Contacts.nameTaken(contacts, n, a)) return L(
            "Kontakt „$n“ už máte s jinou adresou. Zvolte jiné jméno.",
            "You already have a contact „$n“ with a different address. Choose another name."
        )
        val existing = contacts.find { it.address == a }
        saveContacts(Contacts.upsert(contacts, Contact(n.take(60), a, existing?.added ?: System.currentTimeMillis())))
        return null
    }
    fun removeContact(c: Contact) = saveContacts(contacts - c)

    // ---------- Žádost o platbu ----------
    /** Popis z žádosti o platbu se po příchodu peněz sám zapíše jako poznámka k transakci. */
    fun rememberRequest(address: String, label: String) {
        val l = label.trim()
        prefs.edit().apply { if (l.isEmpty()) remove("rq:$address") else putString("rq:$address", l.take(200)) }.apply()
    }
    private fun applyRequestNotes() {
        coins.forEach { c ->
            val l = prefs.getString("rq:${c.address}", null) ?: return@forEach
            if (note(c.txid).isBlank()) setNote(c.txid, l)
        }
    }

    // ---------- Ochrana proti prachu (dust attack) ----------
    var dustThreshold by mutableStateOf(prefs.getLong("dust_threshold", Dust.DEFAULT_THRESHOLD))
        private set
    fun saveDustThreshold(v: Long) { dustThreshold = v; prefs.edit().putLong("dust_threshold", v).apply() }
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
                    "A suspicious tiny payment arrived: ${formatSat(toFreeze[0].valueSat)}."
                )
                else L(
                    "Přišlo ${toFreeze.size} podezřelých drobných plateb (celkem ${formatSat(toFreeze.sumOf { it.valueSat })}).",
                    "${toFreeze.size} suspicious tiny payments arrived (total ${formatSat(toFreeze.sumOf { it.valueSat })})."
                )
            ) +
                L(
                    "\n\nZmrazil jsem ji, aby se při placení nepropojila s vašimi ostatními mincemi (ochrana proti „dust attacku“). ",
                    "\n\nI froze it so it won't get linked with your other coins when paying (protection against a „dust attack“). "
                ) +
                L(
                    "Pokud jde o platbu, kterou čekáte, rozmrazíte ji v Mincích (❄).",
                    "If it's a payment you're expecting, unfreeze it in Coins (❄)."
                )
        }
    }

    // ---------- Záloha štítků (BIP-329) ----------
    /** Po obnově ze slov nabídnout načtení zálohy štítků. */
    var offerLabelsImport by mutableStateOf(false)
    /** Počet změn štítků od poslední zálohy (poznámky, značky, zmrazení). */
    var labelChanges by mutableIntStateOf(wPrefs.getInt("label_changes", 0))
        private set
    val lastLabelsBackup: Long get() { labelChanges; return wPrefs.getLong("labels_backup_at", 0) }
    private fun labelChanged() { labelChanges++; wPrefs.edit().putInt("label_changes", labelChanges).apply() }

    /** Sestaví zálohu: poznámky, značky adres, značky a zmrazení současných mincí. */
    fun labelsForExport(): Bip329.Labels {
        val notes = notesPrefs.all.mapNotNull { (k, v) -> (v as? String)?.takeIf { it.isNotBlank() }?.let { k to it } }
            .toMap()
        val addrs = tagPrefs.all.mapNotNull { (k, v) ->
            if (k.startsWith("a:")) CoinTag.of(v as? String)?.let { k.removePrefix("a:") to it } else null
        }.toMap()
        val outs = coins.mapNotNull { c ->
            val t = coinTag(c)
            if (t == null && !c.frozen) null else c.id to Bip329.Output(t, if (c.frozen) false else null)
        }.toMap()
        return Bip329.Labels(notes, outs, addrs, contacts.associate { it.address to it.name })
    }

    /** Uloží zálohu do souboru (uri ze systémového dialogu). Prázdné heslo = nešifrovaně (čitelné i ve Sparrow). */
    fun exportLabels(uri: android.net.Uri, password: String) = run {
        val text = Bip329.toJsonl(labelsForExport())
        val bytes = withContext(Dispatchers.Default) {
            if (password.isEmpty()) text.toByteArray() else Bip329.encrypt(text, password)
        }
        writeUri(uri, bytes)
        labelChanges = 0
        wPrefs.edit().putInt("label_changes", 0).putLong("labels_backup_at", System.currentTimeMillis()).apply()
        message = L("Štítky uloženy ✔\n", "Labels saved ✔\n") + (
            if (password.isEmpty()) L(
                "Soubor není šifrovaný – uložte ho na bezpečné místo.",
                "The file is not encrypted – keep it somewhere safe."
            )
            else L(
                "Soubor je zašifrovaný heslem. Bez hesla ho nikdo nepřečte.",
                "The file is encrypted with a password. Without the password nobody can read it."
            )
        )
    }

    var labelsImportNeedsPassword by mutableStateOf<android.net.Uri?>(null)

    /** Načte zálohu. U šifrovaného souboru bez hesla si o heslo řekne. */
    fun importLabels(uri: android.net.Uri, password: String? = null) = run {
        val data = readUri(uri)
        val text = if (Bip329.isEncrypted(data)) {
            if (password == null) { labelsImportNeedsPassword = uri; return@run }
            withContext(Dispatchers.Default) { Bip329.decrypt(data, password) }
        } else String(data)
        labelsImportNeedsPassword = null; offerLabelsImport = false
        val l = Bip329.parse(text)
        require(l.size > 0) {
            L(
                "V souboru nejsou žádné štítky, které by Hayek Wallet znala.",
                "The file contains no labels Hayek Wallet understands."
            )
        }
        // Soubor jen doplňuje, co chybí: existující poznámky a značky (KYC / Bez KYC) nepřepíše. Jinak by cizí
        // „záloha“ potichu přeznačila mince a příští platba by propojila obě skupiny.
        notesPrefs.edit().apply { l.notes.forEach { (k, v) -> if (!notesPrefs.contains(k)) putString(k, v) } }.apply()
        notesVersion++
        // Kontakty ze souboru nesmí podvrhnout adresu známému jménu („Brácha“ s cizí adresou) ani přejmenovat
        // existující kontakt – takové se přeskočí. Nové kontakty se vypíšou, aby je šlo zkontrolovat.
        val added = mutableListOf<String>(); var skipped = 0
        if (l.contacts.isNotEmpty()) {
            val ownAddrs = coins.map { it.address }.toSet() + listOfNotNull(state?.address)
            val merged = l.contacts.entries.fold(contacts) { acc, (a, n) ->
                val addr = Contacts.normalize(a) ?: return@fold acc
                val name = n.trim().take(60)
                val existing = acc.find { it.address == addr }
                when {
                    name.isEmpty() || addr in ownAddrs -> { skipped++; acc }
                    existing != null -> { if (existing.name != name) skipped++; acc }
                    acc.any { it.name.trim().equals(name, ignoreCase = true) } -> { skipped++; acc }
                    else -> { added += name; Contacts.upsert(acc, Contact(name, addr, System.currentTimeMillis())) }
                }
            }
            contacts = merged; prefs.edit().putString("contacts", Contacts.toJson(merged)).apply()
        }
        tagPrefs.edit().apply {
            l.addresses.forEach { (a, t) -> if (!tagPrefs.contains("a:$a")) putString("a:$a", t.key) }
            l.outputs.forEach { (id, o) -> o.tag?.let { if (!tagPrefs.contains("c:$id")) putString("c:$id", it.key) } }
        }.apply(); tagsVersion++
        var frozen = 0
        val c = core
        // Soubor smí mince jen zmrazit, nikdy rozmrazit – rozmrazit třeba prachovou minci (dust útok) jde jen ručně.
        if (c != null) l.outputs.filter { it.value.spendable == false }.forEach { (id, _) ->
            val coin = coins.find { it.id == id } ?: return@forEach
            if (!coin.frozen) {
                lock.withLock { withContext(Dispatchers.IO) { c.setFrozen(coin.txid, coin.vout, true) } }
                frozen++
            }
        }
        if (frozen > 0 && c != null) coins = lock.withLock { withContext(Dispatchers.IO) { c.coins() } }
        prepared = null
        message = L(
            "Štítky načteny ✔\nPoznámky: ${l.notes.size} · značky mincí: ${l.outputs.count { it.value.tag != null }} · značky adres: ${l.addresses.size} · kontakty: ${l.contacts.size}",
            "Labels imported ✔\nNotes: ${l.notes.size} · coin tags: ${l.outputs.count { it.value.tag != null }} · address tags: ${l.addresses.size} · contacts: ${l.contacts.size}"
        ) +
            (if (frozen > 0) L(" · zmrazeno mincí: $frozen", " · coins frozen: $frozen") else "") +
            (if (added.isNotEmpty()) L(
                "\n\nNové kontakty – zkontrolujte jejich adresy: ", "\n\nNew contacts – check their addresses: "
            ) + added.joinToString(", ") else "") +
            (if (skipped > 0) L(
                "\n⚠ Přeskočeno kontaktů: $skipped (stejné jméno s jinou adresou, nebo by přejmenovaly existující kontakt).",
                "\n⚠ Contacts skipped: $skipped (same name with a different address, or they would rename an existing contact)."
            ) else "")
    }

    // ---------- Detail transakce a urychlení (RBF) ----------
    var txDetail by mutableStateOf<TxItem?>(null)
    var bumpPrepared by mutableStateOf<PreparedBump?>(null)
    var bumpSuggested by mutableStateOf<Long?>(null)

    fun openTxDetail(tx: TxItem) {
        txDetail = tx; bumpPrepared = null; bumpSuggested = null
        val c = core ?: return
        if (tx.canBump) viewModelScope.launch {
            val e = loadFeeEstimates()
            feeEstimates = e
            // Předvyplňuje se běžná sazba (ne „Rychle“): odhad dává server a přemrštěný by uživatel snadno odklikl.
            bumpSuggested = maxOf(e?.normal ?: 2L, (tx.feeRate ?: 1) + 1)
        }
    }

    /** Potvrzené mince, jejichž blok (zatím) neprošel naším ověřením řetězu – výsledek chybí. */
    private fun unverifiedTxids(): Set<String> =
        coins.filter { it.confirmed && it.txid !in chainProof }.map { it.txid }.toSet()

    fun prepareBump(rate: String) = run {
        val c = core ?: return@run
        val tx = txDetail ?: return@run
        val r = rate.trim().toLongOrNull() ?: throw IllegalArgumentException(
            L("Zadejte poplatek v sat/vB.", "Enter the fee in sat/vB.")
        )
        // Na vyšší poplatek se nemají přibírat mince jiné skupiny (KYC / bez KYC), než ze kterých se platilo.
        val group = tagRaw("t:${tx.txid}") ?: CoinTag.keyOf(null)
        // … ani mince, jejichž potvrzení neprošlo (nebo ještě neprošlo) ověřením řetězu bloků.
        val avoid = coins.filter {
            !it.frozen && it.txid != tx.txid &&
                (coinTagKey(it) != group || (it.confirmed && chainProof[it.txid] != true))
        }.map { it.id }.toSet()
        bumpPrepared = lock.withLock { withContext(Dispatchers.IO) { c.prepareBump(tx.txid, r, avoid) } }
    }

    /** Volat až po ověření otiskem. */
    fun broadcastBump(seed: String? = null) = run {
        val c = core ?: return@run
        val b = bumpPrepared ?: return@run
        val newId = lock.withLock { withContext(Dispatchers.IO) { c.signAndBroadcastBump(b, seed) } }
        note(b.oldTxid).takeIf { it.isNotBlank() }?.let { setNote(newId, it) }
        // Drobné zdědí značku původní platby; když se musely přibrat mince jiné skupiny, platí značka směsi.
        val tags = listOf(CoinTag.of(tagRaw("t:${b.oldTxid}"))) +
            b.mixedInputIds.map { id -> coins.find { it.id == id }?.let { coinTag(it) } }
        val newTag = if (b.mixedInputIds.isEmpty()) tags[0] else combineTags(tags)
        newTag?.let { tagPrefs.edit().putString("t:$newId", it.key).apply(); tagsVersion++; labelChanged() }
        bumpPrepared = null; txDetail = null
        success = Success(L("Poplatek zvýšen", "Fee raised"))
        message = L(
            "Poplatek zvýšen ✔\nNová transakce nahradila původní.\nTXID: $newId",
            "Fee raised ✔\nThe new transaction replaced the original.\nTXID: $newId"
        )
        syncNow()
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
    var revealSeed by mutableStateOf(false)
    var connected by mutableStateOf<Boolean?>(null)
    /** 0 = podle telefonu, 1 = světlý, 2 = tmavý */
    var theme by mutableIntStateOf(prefs.getInt("theme", 0))
        private set
    var coins by mutableStateOf<List<CoinItem>>(emptyList())
    var selected by mutableStateOf<Set<String>>(emptySet())
    var explorerUrl by mutableStateOf(prefs.getString("explorer", DEFAULT_EXPLORER) ?: DEFAULT_EXPLORER)
        private set

    fun setExplorer(url: String) {
        explorerUrl = url.trim().trimEnd('/')
        prefs.edit().putString("explorer", explorerUrl).apply()
    }

    /** Adresa transakce ve vlastním Mempoolu, nebo null, když není nastaven. */
    fun txLink(txid: String, vout: Int? = null): String? =
        explorerUrl.takeIf { it.isNotBlank() }?.let { "$it/tx/$txid" + (vout?.let { v -> "#vout=$v" } ?: "") }

    /** Adresa, kterou se má předvyplnit obrazovka Odeslat (např. dar). */
    var sendPrefill: String = ""

    /** Kam se vrátit z obrazovky mincí. */
    var coinsReturn: Screen = Screen.Home
    var serverUrl by mutableStateOf(prefs.getString("server", DEFAULT_SERVER) ?: DEFAULT_SERVER)
        private set

    /** Uložené otisky certifikátů uzlů (veřejné údaje, nejsou tajné). */
    val pins = object : PinStore {
        override fun get(hostPort: String) = prefs.getString("pin:$hostPort", null)
        override fun set(hostPort: String, fingerprint: String) {
            // Lightning má vlastní potvrzení otisku předem (lnProbe) – sem přichází až potvrzený.
            // Klíč Lightningu má tvar ln:host:port; Electrum server pojmenovaný „ln“ (ln:50002) sem nepatří.
            if (hostPort.startsWith("ln:") && hostPort.count { it == ':' } >= 2) {
                prefs.edit().putString("pin:$hostPort", fingerprint).apply()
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
    fun acceptPin(hostPort: String, fingerprint: String) {
        prefs.edit().putString("pin:$hostPort", fingerprint).apply(); pinVersion++; pinNotice = null
        if (announceConnect) connectAndAnnounce() else if (isOpen) sync()
    }
    /** Právě nově uložený certifikát uzlu (adresa, otisk) – zobrazí se k porovnání. */
    var pinNotice by mutableStateOf<Pair<String, String>?>(null)
    fun rejectPin(hostPort: String) {
        prefs.edit().remove("pin:$hostPort").apply()
        pinVersion++
        pinNotice = null
        connected = false
        announceConnect = false
        // Odmítnutý server se nesmí dál používat přes už otevřené spojení.
        cores.values.forEach { it.disconnect() }
        PinnedRelay.forget(hostPort)
        message = L(
            "Nepřipojeno.\n\nZkontrolujte, že jste ve vlastní síti (ne na cizí Wi-Fi) a že adresa uzlu v Nastavení je správná. Při dalším spojení vám aplikace certifikát znovu ukáže k porovnání.",
            "Not connected.\n\nMake sure you're on your own network (not a foreign Wi-Fi) and that the node address in Settings is correct. On the next connection the app shows you the certificate again for comparison."
        )
    }

    /** Otisk certifikátu uloženého pro aktuální server (null = zatím žádný nebo tcp). */
    fun pinnedFingerprint(url: String = serverUrl): String? =
        runCatching { ServerAddr.parse(url) }.getOrNull()?.takeIf { it.ssl }?.let { pins.get(it.hostPort) }

    /** Zapomene uložený certifikát – při příštím spojení se uloží nový. */
    fun forgetPin(url: String = serverUrl) {
        runCatching { ServerAddr.parse(url) }.getOrNull()?.let { prefs.edit().remove("pin:${it.hostPort}").apply() }
        pinVersion++
    }
    var pinVersion by mutableIntStateOf(0)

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
                "🔐 Done. The words are now locked with a key in the phone's chip and are decrypted only for the moment of signing – after unlocking the app they are no longer in memory."
            )
        } finally { dek.fill(0) }
    }

    /** Ochranu se nepodařilo zapnout – peněženka funguje dál postaru, chyba se ukáže v Nastavení. */
    fun sealFailed(detail: String) {
        runCatching { if (!store.hasDek()) store.clearPendingDek() }
        store.sealError = detail; sealPending = false
        message = L(
            "Ochranu slov čipem se v tomto telefonu nepodařilo zapnout. Peněženka funguje dál jako dosud, o nic jste nepřišli.\n\nDetail: $detail",
            "Couldn't turn on chip protection of the words on this phone. The wallet keeps working as before, nothing is lost.\n\nDetail: $detail"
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

    fun setThemeMode(t: Int) { theme = t; prefs.edit().putInt("theme", t).apply() }

    /** Uživatel povolil snímky obrazovky (mimo obrazovky se slovy a klíči – tam jsou zakázané vždy). */
    var allowScreenshots by mutableStateOf(prefs.getBoolean("allow_screenshots", false))
        private set
    fun setScreenshots(on: Boolean) { allowScreenshots = on; prefs.edit().putBoolean("allow_screenshots", on).apply() }
    /** Má být okno právě chráněné proti snímkům a nahrávání? */
    val screenProtected: Boolean get() = !allowScreenshots || isSecretScreen(screen) || fingerprintCheck != null

    private fun run(block: suspend () -> Unit) {
        viewModelScope.launch {
            busy = true
            try {
                block()
            } catch (e: Exception) {
                // Nový certifikát: místo chyby se ukáže dialog s otiskem k potvrzení.
                if (isNewCert(e) == null) message = friendly(e) else connected = null
            } finally {
                busy = false
            }
        }
    }

    private fun friendly(e: Exception): String {
        if (e is CertMismatchException) {
            return L(
                "⚠ CERTIFIKÁT UZLU SE ZMĚNIL – spojení odmítnuto.\n\n",
                "⚠ THE NODE CERTIFICATE CHANGED – connection refused.\n\n"
            ) +
                L(
                    "Server ${e.hostPort} se prokázal jiným certifikátem než minule. Může to znamenat, že se někdo v síti vydává za váš uzel.\n\n",
                    "Server ${e.hostPort} presented a different certificate than last time. Someone on the network may be impersonating your node.\n\n"
                ) +
                L(
                    "Pokud jste na uzlu certifikát sami změnili (reinstalace, aktualizace Fulcrumu/RaspiBlitzu), můžete v ⚙ Nastavení zvolit „Zapomenout certifikát“. Jinak se nepřipojujte.\n\n",
                    "If you changed the certificate on the node yourself (reinstall, Fulcrum/RaspiBlitz update), choose „Forget certificate“ in ⚙ Settings. Otherwise don't connect.\n\n"
                ) +
                L("Uložený:\n${e.expected}\n\nNový:\n${e.actual}", "Saved:\n${e.expected}\n\nNew:\n${e.actual}")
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
                "The connection dropped immediately. You probably entered tcp:// for an encrypted port.\n\n"
            ) +
                L(
                    "Na RaspiBlitzu: šifrovaně ssl://IP:50022 (Fulcrum) nebo ssl://IP:50002 (ElectRS), ",
                    "On RaspiBlitz: encrypted ssl://IP:50022 (Fulcrum) or ssl://IP:50002 (ElectRS), "
                ) +
                L(
                    "nešifrovaně tcp://IP:50021 (Fulcrum) nebo tcp://IP:50001 (ElectRS).\n\nDetail: $m",
                    "unencrypted tcp://IP:50021 (Fulcrum) or tcp://IP:50001 (ElectRS).\n\nDetail: $m"
                )
            m == NO_SERVER -> L(
                "Peněženka ještě neví, kam se připojit.\n\nV ⚙ Nastavení zadejte adresu svého Electrum serveru (Fulcrum nebo ElectRS), např. ssl://192.168.0.10:50002 – nebo tam zvolte veřejný server, pokud vlastní uzel nemáte.",
                "The wallet doesn't know where to connect yet.\n\nIn ⚙ Settings enter your Electrum server address (Fulcrum or ElectRS), e.g. ssl://192.168.0.10:50002 – or choose a public server there if you don't have your own node."
            )
            m.contains("Insufficient funds", true) ->
                L("Nedostatek prostředků (včetně poplatku).", "Insufficient funds (including the fee).")
            m.contains("dust", true) ->
                L("Částka je příliš malá (pod limitem sítě).", "The amount is too small (below the network limit).")
            fromServer || m.contains("connection", true) || m.contains("timed out", true) ||
                m.contains("refused", true) || m.contains("unreachable", true) || m.isBlank() ->
                L(
                    "Nepodařilo se spojit s vaším uzlem ($serverUrl).\n\n",
                    "Couldn't connect to your node ($serverUrl).\n\n"
                ) +
                    L(
                        "• Je telefon ve stejné Wi-Fi síti jako uzel (nebo připojený přes VPN domů)?\n",
                        "• Is the phone on the same Wi-Fi as the node (or connected home via VPN)?\n"
                    ) +
                    L(
                        "• Běží na RaspiBlitzu Electrum server (Electrs/Fulcrum)?\n\n",
                        "• Is the Electrum server (Electrs/Fulcrum) running on RaspiBlitz?\n\n"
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
            "🔐 The wallet's encryption key is now in StrongBox – the phone's separate security chip."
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
        if (fixed != wallets || !prefs.contains("wallets")) saveWallets(fixed)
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
        for (w in wallets) {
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
                    "ℹ The local data of wallet „${walletName(w)}“ was damaged and is being reloaded from the node. Your money and words are safe. If you had manually frozen coins, please freeze them again (Coins ❄)."
                )
            }
            cores[w.id] = c
            remember(w.id, withContext(Dispatchers.IO) { c.state() })
        }
        if (cores.isEmpty()) {
            lnConfig = null
            if (withContext(Dispatchers.IO) { store.keyUnusable() }) {
                keyLost = true
                throw IllegalStateException(
                    L(
                        "Android zneplatnil šifrovací klíč peněženky – obvykle po zrušení zámku obrazovky. Uložená slova už v telefonu nejdou přečíst.\n\nPeníze jsou v pořádku: peněženku smažte z telefonu (tlačítko níže) a obnovte ji ze svých slov.",
                        "Android invalidated the wallet's encryption key – usually after the screen lock was removed. The stored words can no longer be read on this phone.\n\nYour money is safe: delete the wallet from the phone (button below) and restore it from your words."
                    )
                )
            }
            throw IllegalStateException(
                L(
                    "Peněženku se nepodařilo otevřít. Zkuste aplikaci zavřít a odemknout znovu.",
                    "Couldn't open the wallet. Try closing the app and unlocking again."
                )
            )
        }
        withContext(Dispatchers.IO) { savePubs() }
        offerSeal()
        if (cores.size < wallets.size) message = L(
            "⚠ Peněženku „${wallets.filter { it.id !in cores }.joinToString { walletName(it) }}“ se nepodařilo otevřít. Ostatní fungují; nefunkční můžete odebrat v ⚙ Nastavení → Peněženky.",
            "⚠ Couldn't open wallet „${wallets.filter { it.id !in cores }.joinToString { walletName(it) }}“. The others work; you can remove it in ⚙ Settings → Wallets."
        )
        else resetNote?.let { message = it }
        if (activeId !in cores) cores.keys.firstOrNull()?.let { activeId = it }
        activate(activeId)
        screen = Screen.Home
        if (lnConfig != null) viewModelScope.launch { lnRefreshQuiet() }
        try { syncNow() } finally { syncOthersQuietly() }
    }

    fun startDice() { rolls = ""; newPassphrase = null; screen = Screen.Dice }
    fun addRoll(n: Int) { rolls += n.toString() }
    fun undoRoll() { rolls = rolls.dropLast(1) }
    fun clearRolls() { rolls = "" }

    fun finishDice() {
        try {
            DiceCheck.problem(rolls)?.let { throw IllegalArgumentException(it) }
            val words = Seed.fromDice(rolls)
            rolls = ""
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
        else WalletRegistry.newId(wallets, prefs.getInt("wallet_seq", 1)).also {
            prefs.edit().putInt("wallet_seq", it.removePrefix("w").toIntOrNull() ?: 1).commit()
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
                "This wallet is already in the app („${walletName(dup)}“)."
            )
            return@run
        }
        withContext(Dispatchers.IO) { if (first) store.saveSeed(words) else store.saveExtra(slot, words) }
        keyLevel = withContext(Dispatchers.IO) { store.keyLevel() }
        val base = if (kind == "watch") L("Chlaďák", "Cold storage") else L("Kapesní", "Pocket")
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
                "🔑 The wallet with a passphrase is saved.\n\nWallet fingerprint: $fp\nWrite it down next to the passphrase. If you later enter the passphrase with a typo, you'll see a different fingerprint and an empty wallet – that's the sign the passphrase is wrong."
            ) +
                if (restored) L(
                    "\n\nPokud je obnovená peněženka prázdná, nejspíš nesedí heslo (velká/malá písmena, mezery). Smažte ji a obnovte znovu.",
                    "\n\nIf the restored wallet is empty, the passphrase most likely doesn't match (upper/lower case, spaces). Delete it and restore again."
                ) else ""
        } else if (!first) message = L(
            "Peněženka „${walletName(id)}“ přidána ✔\nMezi peněženkami přepínáte nahoře na hlavní obrazovce. Přejmenovat ji můžete v ⚙ Nastavení.",
            "Wallet „${walletName(id)}“ added ✔\nSwitch between wallets at the top of the home screen. You can rename it in ⚙ Settings."
        )
        syncNow()
    }

    /** Ověří vstup pro sledovací peněženku; vrací tajemství k uložení, nebo null. */
    fun checkWatch(input: String): String? = try {
        val clean = input.trim()
        WatchOnly.validate(clean)
        WalletCore.WATCH_PREFIX + clean
    } catch (e: Exception) {
        message = e.message ?: L("Neplatný klíč", "Invalid key")
        null
    }

    fun checkRestore(input: String): String? = try {
        Seed.normalize(input)
    } catch (e: Exception) {
        message = L(
            "Neplatná slova obnovovací fráze. Zkontrolujte pravopis, pořadí a počet slov.",
            "Invalid recovery phrase words. Check the spelling, order and number of words."
        )
        null
    }

    // ---------- Peněženka ----------

    private suspend fun syncNow() {
        val c = core ?: return
        val wid = activeId
        try {
            lock.withLock {
                withContext(Dispatchers.IO) { c.sync() }
                val s = withContext(Dispatchers.IO) { c.state() }
                val cs = withContext(Dispatchers.IO) { c.coins() }
                remember(wid, s)
                // Mezitím mohl uživatel přepnout na jinou peněženku – pak se zobrazení nemění.
                if (activeId == wid) {
                    state = s; coins = cs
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

    fun prepare(to: String, amount: String, sendAll: Boolean) = run {
        val c = core ?: return@run
        val sats = if (sendAll) 0L else amount.trim().toLongOrNull()
            ?: throw IllegalArgumentException(
                L("Zadejte částku v satoshi (celé číslo).", "Enter the amount in satoshi (a whole number).")
            )
        val rate = feeRate.trim().toLongOrNull()
            ?: throw IllegalArgumentException(L("Zadejte poplatek v sat/vB.", "Enter the fee in sat/vB."))
        val groups = spendableGroups()
        val avoid = if (selected.isEmpty() && groups.size > 1) {
            val from = payFrom?.takeIf { it in groups }
                ?: throw IllegalArgumentException(
                    L(
                        "V peněžence máte mince s různými značkami. Vyberte nahoře, ze kterých chcete platit (např. jen Bez KYC).",
                        "Your wallet has coins with different tags. Choose above which ones to pay from (e.g. only No KYC)."
                    )
                )
            coins.filter { !it.frozen && coinTagKey(it) != from }.map { it.id }.toSet()
        } else emptySet()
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
                sp(WalletRegistry.notesPrefs(to)).edit().putString(txid, L("Z peněženky $from", "From wallet $from"))
                    .apply()
                if (note(txid).isBlank()) setNote(
                    txid, L("Do peněženky ${walletName(to)}", "To wallet ${walletName(to)}")
                )
                sp(WalletRegistry.walletPrefs(to)).let { wp ->
                    wp.edit().putInt("label_changes", wp.getInt("label_changes", 0) + 1).apply()
                }
            }
            ownTarget = null
            selected = emptySet()
            screen = Screen.Home
            success = Success(L("Odesláno", "Sent"), formatSat(p.amountSat))
            message = L("Odesláno ✔\nTXID: $txid", "Sent ✔\nTXID: $txid")
        } finally {
            // Ať to dopadlo jakkoli, nepřipravená transakce se nesmí odeslat podruhé a stav se musí načíst z uzlu.
            prepared = null
            runCatching { syncNow() }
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
            "PSBT saved ✔\nOn the Coldcard: Ready To Sign. Then load the signed file (.txn or -signed.psbt) with „Load signed file“."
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
        prefs.edit().putString("server", serverUrl).apply()
        cores.values.forEach { it.serverUrl = serverUrl }
        core?.serverUrl = serverUrl
    }

    /** Naposledy použitý vlastní (neveřejný) server – aby se k němu šlo po vyzkoušení veřejného vrátit jedním klepnutím. */
    val lastOwnServer: String? get() = prefs.getString("last_own_server", null)
    private fun rememberOwn(u: String) {
        if (u.isNotBlank() && !isPublicServer(u)) prefs.edit().putString("last_own_server", u).apply()
    }
    private var announceConnect = false

    /** Uloží server, hned se k němu zkusí připojit a napíše, jak to dopadlo. */
    fun saveServer(url: String) {
        rememberOwn(serverUrl)           // dosavadní vlastní uzel si zapamatujeme, než ho přepíšeme
        setServer(url)
        rememberOwn(serverUrl)
        if (serverUrl.isBlank()) { message = L("Uloženo.", "Saved."); return }
        announceConnect = true
        connectAndAnnounce()
    }

    private fun connectAndAnnounce() = run {
        val warn = if (serverUrl.startsWith("tcp://", true)) L(
            "\n\n⚠ Spojení tcp:// není šifrované. V cizí síti (kavárna, hotel) může stejnou adresu nebo jméno mít kdokoli a uvidí adresy peněženky. Mimo domov raději peněženku neotvírejte, nebo použijte ssl://.",
            "\n\n⚠ A tcp:// connection isn't encrypted. On a foreign network (café, hotel) anyone can take the same address or name and see the wallet's addresses. Don't open the wallet away from home, or use ssl://."
        ) else ""
        try {
            if (isOpen) syncNow()
            else withContext(Dispatchers.IO) { io.github.milahajek.hayek.testServer(serverUrl, pins) }
            announceConnect = false
            message = (
                if (connected != false) L("Uloženo a připojeno ✔", "Saved and connected ✔")
                else L(
                    "Uloženo, ale připojit se nepodařilo. Zkuste „Vyzkoušet“.",
                    "Saved, but the connection failed. Try “Test”."
                )
            ) + warn
        } catch (e: Exception) {
            if (isNewCert(e) != null) throw e      // ukáže se okno s certifikátem; hláška přijde po jeho potvrzení
            announceConnect = false
            message = L("Uloženo, ale připojit se nepodařilo.\n\n", "Saved, but the connection failed.\n\n") +
                friendly(e) + warn
        }
    }

    fun testServer(url: String) = run {
        message = withContext(Dispatchers.IO) {
            try {
                io.github.milahajek.hayek.testServer(normalizeServerUrl(url), pins).also { pinVersion++ }
            } catch (e: Exception) {
                if (isNewCert(e) != null) null
                else friendly(e) + L("\n\n— Podrobná diagnostika —\n", "\n\n— Detailed diagnostics —\n") +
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
    val inSecretSetup: Boolean get() =
        screen == Screen.Dice || screen == Screen.Restore || screen is Screen.ShowSeed || screen is Screen.Verify

    fun lockApp() {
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
            message = L("Chvilku – dokončuji předchozí akci.", "One moment – finishing the previous action.")
            return
        }
        // Číslo smazané peněženky se už nepřidělí znovu.
        id.removePrefix("w").toIntOrNull()?.let { n ->
            if (n > prefs.getInt("wallet_seq", 1)) prefs.edit().putInt("wallet_seq", n).commit()
        }
        // Nejdřív seznam (commit), pak tajemství: při pádu uprostřed zůstane nanejvýš nepoužitý šifrovaný záznam
        // (uklidí se při příštím odemčení), nikdy záměna.
        store.planRemoval(w.slot)
        saveWallets(newList)
        try {
            if (w.slot == WalletRegistry.SLOT_SEED) store.removeSeed() else store.removeExtra(w.slot)
        } catch (_: Exception) {}
        cores.remove(id); states.remove(id); balances = balances - id
        sp(WalletRegistry.notesPrefs(id)).edit().clear().apply()
        sp(WalletRegistry.tagPrefs(id)).edit().clear().apply()
        if (id == WalletRegistry.PRIMARY_ID) prefs.edit().remove("label_changes").remove("labels_backup_at")
            .remove("dust_seen").remove("dust_ids").apply()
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
        message = L(
            "Peněženka „$name“ smazána z telefonu. Ostatní peněženky zůstaly beze změny.",
            "Wallet „$name“ deleted from the phone. The other wallets are unchanged."
        )
        run { syncNow() }
    }

    /** Šifrovací klíč je pryč – na zamčené obrazovce se nabídne smazání a obnova ze slov. */
    var keyLost by mutableStateOf(false)
    /** Smaže z telefonu peněženky, které už nejde dešifrovat (klíč zneplatněn). Peníze zůstávají na slovech. */
    fun wipeAfterKeyLoss() { if (keyLost) { deleteEverything(); keyLost = false } }

    private fun deleteEverything() {
        lnClear()
        IncomingNotifier.disable(getApplication()); notifyEnabled = false
        store.wipe()
        notesPrefs.edit().clear().apply(); notesVersion++
        tagPrefs.edit().clear().apply(); tagsVersion++; payFrom = null
        labelChanges = 0; offerLabelsImport = false; dustIds = emptySet()
        contacts = emptyList()
        prefs.edit().apply { prefs.all.keys.filter { it.startsWith("rq:") }.forEach { remove(it) } }.apply()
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
        prefs.edit().remove("wallets").remove("active_wallet").remove("contacts").remove("ln_limit")
            .remove("ln_backup_set").remove("ln_backup_at").remove("hide_balance").remove("label_changes")
            .remove("labels_backup_at").remove("dust_seen").remove("dust_ids").apply()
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
    var lnLimit by mutableStateOf(prefs.getLong("ln_limit", 100_000L))
        private set
    private var pollJob: Job? = null

    fun saveLnLimit(sat: Long) { lnLimit = sat; prefs.edit().putLong("ln_limit", sat).apply() }

    private fun lnClient(cfg: LndConfig? = lnConfig) =
        LndClient(
            cfg ?: throw IllegalStateException(
                L(
                    "Lightning není připojený. Nastavte ho v ⚙ Nastavení.",
                    "Lightning is not connected. Set it up in ⚙ Settings."
                )
            ),
            pins
        )

    fun lnPinned(): String? = lnConfig?.let { pins.get("ln:${it.hostPort}") }

    private fun lnFriendly(e: Exception): String {
        if (e is CertMismatchException) return L(
            "⚠ CERTIFIKÁT LIGHTNING UZLU SE ZMĚNIL – spojení odmítnuto.\n\n",
            "⚠ THE LIGHTNING NODE CERTIFICATE CHANGED – connection refused.\n\n"
        ) +
            L(
                "Uzel ${e.hostPort} se prokázal jiným certifikátem než minule. Může to znamenat, že se někdo v síti vydává za váš uzel.\n\n",
                "Node ${e.hostPort} presented a different certificate than last time. Someone on the network may be impersonating your node.\n\n"
            ) +
            L(
                "Pokud se certifikát LND na RaspiBlitzu změnil (reset LND, aktualizace), v ⚙ Nastavení → Lightning zvolte „Odpojit“ a připojte se znovu.\n\n",
                "If the LND certificate on RaspiBlitz changed (LND reset, update), choose „Disconnect“ in ⚙ Settings → Lightning and connect again.\n\n"
            ) +
            L(
                "Uložený: ${e.expected.take(23)}…\nNový:      ${e.actual.take(23)}…",
                "Saved: ${e.expected.take(23)}…\nNew:   ${e.actual.take(23)}…"
            )
        if (e is LndException) return e.message.orEmpty()
        val m = e.message.orEmpty()
        return if (e is java.io.IOException || m.contains("timed out", true) || m.contains("refused", true) ||
            m.contains("unreachable", true))
            L(
                "Nepodařilo se spojit s Lightning uzlem (${lnConfig?.hostPort ?: ""}).\n\n• Je telefon ve stejné Wi-Fi jako uzel?\n• Běží na RaspiBlitzu LND (a je odemčené)?\n\nDetail: ${m.ifBlank { e::class.simpleName }}",
                "Couldn't connect to the Lightning node (${lnConfig?.hostPort ?: ""}).\n\n• Is the phone on the same Wi-Fi as the node?\n• Is LND running on RaspiBlitz (and unlocked)?\n\nDetail: ${m.ifBlank { e::class.simpleName }}"
            )
        else m.ifBlank { e::class.simpleName.orEmpty() }
    }

    private fun lnRun(block: suspend () -> Unit) {
        viewModelScope.launch {
            busy = true
            try { block() } catch (e: Exception) { message = lnFriendly(e) } finally { busy = false }
        }
    }

    // ---------- Záloha Lightning kanálů ----------
    private fun channelSetKey(ch: List<LnChannel>) =
        ch.map { it.channelPoint }.filter { it.isNotBlank() }.sorted().joinToString(",")
    /** Kanály se od poslední zálohy změnily (otevření / zavření) – nebo ještě nikdy nebyly zálohované. */
    val lnBackupNeeded: Boolean get() {
        val ch = lnChannels ?: return false
        val saved = prefs.getString("ln_backup_set", null)
        return if (saved == null) ch.isNotEmpty() else saved != channelSetKey(ch)
    }
    val lnLastBackup: Long get() = prefs.getLong("ln_backup_at", 0)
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
        prefs.edit().putString("ln_backup_set", channelSetKey(chans))
            .putLong("ln_backup_at", System.currentTimeMillis())
            .apply()
        lnBackupVersion++
        message = L(
            "Záloha kanálů uložena ✔\nUzel ji ověřil (kanálů: ${chans.size}).\n\nObnova: na uzlu z 24 slov LND + tohoto souboru (RaspiBlitz ho chce pod názvem channel.backup).",
            "Channel backup saved ✔\nThe node verified it (channels: ${chans.size}).\n\nRestore: on the node from the 24 LND words + this file (RaspiBlitz wants it named channel.backup)."
        )
    }

    private suspend fun lnRefreshQuiet() {
        val cfg = lnConfig ?: return
        try {
            val c = lnClient(cfg)
            val (i, b, h) = withContext(Dispatchers.IO) {
                Triple(c.info(), c.balance(), runCatching { c.history() }.getOrDefault(emptyList()))
            }
            lnInfo = i; lnBalance = b; lnHistory = h; lnError = null
            lnChannels = withContext(Dispatchers.IO) { runCatching { c.channels() }.getOrNull() } ?: lnChannels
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
                    "⚠ The server certificate DOES NOT match the fingerprint in the QR code – connection stopped, the key was not sent.\n\n"
                ) +
                    L(
                        "Možná se někdo v síti vydává za váš uzel. Zkontrolujte, že jste ve své domácí síti, a zkuste to znovu.\n\n",
                        "Someone on the network may be impersonating your node. Make sure you're on your home network and try again.\n\n"
                    ) +
                    L(
                        "V QR: ${cfg.certFp.take(23)}…\nServer: ${fp.take(23)}…",
                        "In QR: ${cfg.certFp.take(23)}…\nServer: ${fp.take(23)}…"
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
        message = L("Lightning připojen ✔", "Lightning connected ✔") + (lnInfo?.let {
            L(
                "\nUzel: ${it.alias}, aktivní kanály: ${it.activeChannels}",
                "\nNode: ${it.alias}, active channels: ${it.activeChannels}"
            )
        } ?: "")
    }

    fun lnRemove() {
        lnConfig?.let { prefs.edit().remove("pin:ln:${it.hostPort}").apply() }
        prefs.edit().remove("ln_backup_set").remove("ln_backup_at").apply()
        store.removeExtra(LND_KEY)
        lnClear()
        pinVersion++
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
                "The invoice has expired. Ask the recipient for a new one."
            )
        )
        lnDecoded = d
    }

    fun lnFeeLimit(amountSat: Long) = maxOf(10L, amountSat / 100)  // max 1 % (min. 10 sat)

    /** Volat až po ověření otiskem. */
    fun lnPay(amountOverride: Long?) = lnRun {
        val d = lnDecoded ?: return@lnRun
        val amount = if (d.amountSat > 0) d.amountSat else amountOverride ?: throw IllegalArgumentException(
            L("Zadejte částku.", "Enter an amount.")
        )
        if (amount > lnLimit) throw IllegalArgumentException(
            L(
                "Částka ${amount} sat je nad vaším limitem ${lnLimit} sat na jednu platbu (⚙ Nastavení → Lightning).",
                "Amount ${amount} sat is above your limit of ${lnLimit} sat per payment (⚙ Settings → Lightning)."
            )
        )
        val r = withContext(Dispatchers.IO) {
            lnClient().pay(d.paymentRequest, lnFeeLimit(amount), amountOverride.takeIf { d.amountSat == 0L })
        }
        if (r.ok) {
            lnDecoded = null
            screen = Screen.Lightning
            success = Success(L("Zaplaceno", "Paid"), formatSat(amount), lightning = true)
            message = L(
                "Zaplaceno ⚡ ✔\n${amount} sat, poplatek ${r.feeSat} sat", "Paid ⚡ ✔\n${amount} sat, fee ${r.feeSat} sat"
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
                        L("Přijato", "Received"),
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
