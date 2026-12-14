package io.github.milahajek.hayek

import android.content.SharedPreferences

/**
 * Jedno místo pro čtení a zápis souboru nastavení „settings“ (fáze 3 refaktoru).
 *
 * Pravidla:
 * - Klíče jsou doslova stejné jako ve verzi 1.27.3 (hlídá SettingsKeysTest a PrefsCharacterizationTest).
 *   Data uživatelů tak zůstávají čitelná.
 * - Čtení vrací přesně to, co vrací SharedPreferences (včetně null a výchozí hodnoty). Další úpravy
 *   (např. „?: DEFAULT_SERVER“) dělá volající stejně jako dřív.
 * - Každý zápis je jedna transakce se stejnými klíči ve stejném pořadí a se stejným způsobem uložení
 *   jako dřív: commit() tam, kde musí být na disku hned (seznam peněženek, číslo peněženky), jinak apply().
 * - Tajemství (slova, klíče) sem nepatří – ta jsou v SecureStore.
 */
class Settings(val prefs: SharedPreferences) {
    companion object {
        /** Název souboru. */
        const val FILE = "settings"

        // Více peněženek
        const val WALLETS = "wallets"
        const val ACTIVE_WALLET = "active_wallet"
        const val WALLET_SEQ = "wallet_seq"

        // Úvod a server
        const val INTRO_SEEN = "intro_seen"
        const val SERVER_ASKED = "server_asked"
        const val SERVER = "server"
        const val LAST_OWN_SERVER = "last_own_server"
        /** Předpona otisku certifikátu: „pin:<host:port>“, u Lightningu „pin:ln:<host:port>“. */
        const val PIN_PREFIX = "pin:"

        // Vzhled
        const val HIDE_BALANCE = "hide_balance"
        const val THEME = "theme"
        const val EXPLORER = "explorer"
        const val ALLOW_SCREENSHOTS = "allow_screenshots"
        /** Nové v 1.29.3: smazat schránku při zamčení (výchozí zapnuto). */
        const val CLEAR_CLIPBOARD = "clear_clipboard"
        /** Nové v 1.29.3: platit jen z ručně vybraných mincí (výchozí vypnuto). */
        const val REQUIRE_COIN_CONTROL = "require_coin_control"
        /** Jazyk – zapisuje ho Lang.kt (beze změny). */
        const val LANG = "lang"

        // Adresář a žádosti o platbu
        const val CONTACTS = "contacts"
        /** Předpona popisu žádosti o platbu: „rq:<adresa>“. */
        const val REQUEST_PREFIX = "rq:"

        // Ochrana proti prachu, Lightning
        const val DUST_THRESHOLD = "dust_threshold"
        const val LN_LIMIT = "ln_limit"
        const val LN_BACKUP_SET = "ln_backup_set"
        const val LN_BACKUP_AT = "ln_backup_at"

        /** Domácí těžaři – zapisuje je MinerStore (beze změny). */
        const val MINERS = "miners"

        // Klíče jedné peněženky. U hlavní peněženky leží v souboru „settings“, u ostatních v „w_<id>“.
        const val LABEL_CHANGES = "label_changes"
        const val LABELS_BACKUP_AT = "labels_backup_at"
        const val DUST_SEEN = "dust_seen"
        const val DUST_IDS = "dust_ids"
        /** Nepotvrzené transakce, které tahle peněženka urychlila (verze 1.29.0). Jen v telefonu – obnova ze slov je nezná. */
        const val BUMPED_TXIDS = "bumped_txids"
    }

    // ---------- Více peněženek ----------
    fun walletsJson(): String? = prefs.getString(WALLETS, null)
    fun hasWallets(): Boolean = prefs.contains(WALLETS)
    /** commit: seznam musí být na disku dřív, než se smaže nebo přidá tajemství. */
    /** Vrací false, když úložiště zápis odmítlo. */
    fun saveWalletsJson(json: String): Boolean = commitOrRollback(prefs, mapOf(WALLETS to json))
    fun activeWallet(): String? = prefs.getString(ACTIVE_WALLET, null)
    fun setActiveWallet(id: String) { prefs.edit().putString(ACTIVE_WALLET, id).apply() }
    fun walletSeq(): Int = prefs.getInt(WALLET_SEQ, 1)
    /** commit: číslo se nesmí nikdy přidělit dvakrát. */
    fun setWalletSeq(n: Int) { prefs.edit().putInt(WALLET_SEQ, n).commit() }
    /** Smazání hlavní peněženky: její klíče v souboru „settings“. */
    fun removePrimaryWalletKeys() {
        prefs.edit().remove(LABEL_CHANGES).remove(LABELS_BACKUP_AT)
            .remove(DUST_SEEN).remove(DUST_IDS).remove(BUMPED_TXIDS).remove(WatchCheck.KEY).apply()
    }
    /** Úplné smazání: vše kromě nastavení aplikace (server, vzhled, otisky certifikátů…). */
    fun removeOnDeleteEverything() {
        prefs.edit().remove(WALLETS).remove(ACTIVE_WALLET).remove(CONTACTS).remove(LN_LIMIT)
            .remove(LN_BACKUP_SET).remove(LN_BACKUP_AT).remove(HIDE_BALANCE).remove(LABEL_CHANGES)
            .remove(LABELS_BACKUP_AT).remove(DUST_SEEN).remove(DUST_IDS).remove(BUMPED_TXIDS).remove(WatchCheck.KEY).apply()
    }

    // ---------- Úvod a server ----------
    fun introSeen(): Boolean = prefs.getBoolean(INTRO_SEEN, false)
    fun setIntroSeen() { prefs.edit().putBoolean(INTRO_SEEN, true).apply() }
    fun serverAsked(): Boolean = prefs.getBoolean(SERVER_ASKED, false)
    fun setServerAsked() { prefs.edit().putBoolean(SERVER_ASKED, true).apply() }
    fun server(): String? = prefs.getString(SERVER, DEFAULT_SERVER)
    fun setServer(url: String) { prefs.edit().putString(SERVER, url).apply() }
    fun lastOwnServer(): String? = prefs.getString(LAST_OWN_SERVER, null)
    fun setLastOwnServer(url: String) { prefs.edit().putString(LAST_OWN_SERVER, url).apply() }

    // ---------- Otisky certifikátů uzlů (veřejné údaje, nejsou tajné) ----------
    fun pin(hostPort: String): String? = prefs.getString("$PIN_PREFIX$hostPort", null)
    fun setPin(hostPort: String, fingerprint: String) { prefs.edit().putString("$PIN_PREFIX$hostPort", fingerprint).apply() }
    fun removePin(hostPort: String) { prefs.edit().remove("$PIN_PREFIX$hostPort").apply() }

    // ---------- Vzhled ----------
    fun hideBalance(): Boolean = prefs.getBoolean(HIDE_BALANCE, false)
    fun setHideBalance(on: Boolean) { prefs.edit().putBoolean(HIDE_BALANCE, on).apply() }
    fun theme(): Int = prefs.getInt(THEME, 0)
    fun setTheme(t: Int) { prefs.edit().putInt(THEME, t).apply() }
    fun explorer(): String? = prefs.getString(EXPLORER, DEFAULT_EXPLORER)
    fun setExplorer(url: String) { prefs.edit().putString(EXPLORER, url).apply() }
    fun allowScreenshots(): Boolean = prefs.getBoolean(ALLOW_SCREENSHOTS, false)
    fun setAllowScreenshots(on: Boolean) { prefs.edit().putBoolean(ALLOW_SCREENSHOTS, on).apply() }
    fun clearClipboard(): Boolean = prefs.getBoolean(CLEAR_CLIPBOARD, true)
    fun setClearClipboard(on: Boolean) { prefs.edit().putBoolean(CLEAR_CLIPBOARD, on).apply() }
    fun requireCoinControl(): Boolean = prefs.getBoolean(REQUIRE_COIN_CONTROL, false)
    fun setRequireCoinControl(on: Boolean) { prefs.edit().putBoolean(REQUIRE_COIN_CONTROL, on).apply() }

    // ---------- Adresář a žádosti o platbu ----------
    fun contactsJson(): String? = prefs.getString(CONTACTS, null)
    fun setContactsJson(json: String) { prefs.edit().putString(CONTACTS, json).apply() }
    fun request(address: String): String? = prefs.getString("$REQUEST_PREFIX$address", null)
    /** [label] null = smazat. */
    fun setRequest(address: String, label: String?) {
        prefs.edit().apply {
            if (label == null) remove("$REQUEST_PREFIX$address") else putString("$REQUEST_PREFIX$address", label)
        }.apply()
    }
    fun removeAllRequests() {
        prefs.edit().apply { prefs.all.keys.filter { it.startsWith(REQUEST_PREFIX) }.forEach { remove(it) } }.apply()
    }

    // ---------- Ochrana proti prachu ----------
    fun dustThreshold(): Long = prefs.getLong(DUST_THRESHOLD, Dust.DEFAULT_THRESHOLD)
    fun setDustThreshold(v: Long) { prefs.edit().putLong(DUST_THRESHOLD, v).apply() }

    // ---------- Lightning ----------
    fun lnLimit(): Long = prefs.getLong(LN_LIMIT, 100_000L)
    fun setLnLimit(sat: Long) { prefs.edit().putLong(LN_LIMIT, sat).apply() }
    fun lnBackupSet(): String? = prefs.getString(LN_BACKUP_SET, null)
    fun lnBackupAt(): Long = prefs.getLong(LN_BACKUP_AT, 0)
    fun setLnBackedUp(channelSet: String, at: Long) {
        prefs.edit().putString(LN_BACKUP_SET, channelSet)
            .putLong(LN_BACKUP_AT, at)
            .apply()
    }
    fun clearLnBackup() { prefs.edit().remove(LN_BACKUP_SET).remove(LN_BACKUP_AT).apply() }
}
