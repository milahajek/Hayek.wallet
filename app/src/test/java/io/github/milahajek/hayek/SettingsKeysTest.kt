package io.github.milahajek.hayek

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

// ===========================================================================================
// Pojistka fáze 3 refaktoru: klíče souboru „settings“ se nesmí změnit, jinak by aplikace po aktualizaci
// nepřečetla data uživatelů. Hodnoty jsou psané DOSLOVA tak, jak byly ve verzi 1.27.3 (tag pred-refaktorem).
// ===========================================================================================
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SettingsKeysTest {
    private val ctx: Application = ApplicationProvider.getApplicationContext()
    private fun raw(): SharedPreferences = ctx.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private lateinit var s: Settings

    @Before fun setUp() {
        raw().edit().clear().commit()
        s = Settings(ctx.getSharedPreferences(Settings.FILE, Context.MODE_PRIVATE))
    }

    @Test fun keysAreLiterallyTheSameAsIn1273() {
        val expected = mapOf(
            Settings.FILE to "settings",
            Settings.WALLETS to "wallets",
            Settings.ACTIVE_WALLET to "active_wallet",
            Settings.WALLET_SEQ to "wallet_seq",
            Settings.INTRO_SEEN to "intro_seen",
            Settings.SERVER_ASKED to "server_asked",
            Settings.SERVER to "server",
            Settings.LAST_OWN_SERVER to "last_own_server",
            Settings.PIN_PREFIX to "pin:",
            Settings.HIDE_BALANCE to "hide_balance",
            Settings.THEME to "theme",
            Settings.EXPLORER to "explorer",
            Settings.ALLOW_SCREENSHOTS to "allow_screenshots",
            Settings.LANG to "lang",
            Settings.CONTACTS to "contacts",
            Settings.REQUEST_PREFIX to "rq:",
            Settings.DUST_THRESHOLD to "dust_threshold",
            Settings.LN_LIMIT to "ln_limit",
            Settings.LN_BACKUP_SET to "ln_backup_set",
            Settings.LN_BACKUP_AT to "ln_backup_at",
            Settings.MINERS to "miners",
            Settings.LABEL_CHANGES to "label_changes",
            Settings.LABELS_BACKUP_AT to "labels_backup_at",
            Settings.DUST_SEEN to "dust_seen",
            Settings.DUST_IDS to "dust_ids",
            // Nový klíč ve verzi 1.29.0 (nepotvrzené urychlené transakce, jen v telefonu):
            Settings.BUMPED_TXIDS to "bumped_txids",
            // Nové klíče ve verzi 1.29.3:
            Settings.CLEAR_CLIPBOARD to "clear_clipboard",
            Settings.REQUIRE_COIN_CONTROL to "require_coin_control",
        )
        expected.forEach { (constant, literal) -> assertEquals(literal, constant) }
    }

    @Test fun defaultsOnEmptyFile() {
        assertNull(s.walletsJson()); assertFalse(s.hasWallets()); assertNull(s.activeWallet())
        assertEquals(1, s.walletSeq())
        assertFalse(s.introSeen()); assertFalse(s.serverAsked())
        assertEquals("", s.server()); assertNull(s.lastOwnServer()); assertNull(s.pin("h:1"))
        assertFalse(s.hideBalance()); assertEquals(0, s.theme()); assertEquals("", s.explorer())
        assertFalse(s.allowScreenshots())
        assertTrue("mazání schránky je výchozí zapnuté", s.clearClipboard()); assertFalse(s.requireCoinControl())
        assertNull(s.contactsJson()); assertNull(s.request("bc1q"))
        assertEquals(1_000L, s.dustThreshold()); assertEquals(100_000L, s.lnLimit())
        assertNull(s.lnBackupSet()); assertEquals(0L, s.lnBackupAt())
    }

    @Test fun writersUseTheLiteralKeys() {
        s.saveWalletsJson("[]"); s.setActiveWallet("w2"); s.setWalletSeq(5)
        s.setIntroSeen(); s.setServerAsked(); s.setServer("ssl://10.0.0.1:50002"); s.setLastOwnServer("ssl://own:1")
        s.setPin("10.0.0.1:50002", "AA"); s.setPin("ln:node:10009", "BB")
        s.setHideBalance(true); s.setTheme(2); s.setExplorer("https://m"); s.setAllowScreenshots(true)
        s.setContactsJson("[{}]"); s.setRequest("bc1qa", "Káva")
        s.setDustThreshold(500); s.setLnLimit(7); s.setLnBackedUp("cp1,cp2", 42)
        val r = raw()
        assertEquals("[]", r.getString("wallets", null))
        assertEquals("w2", r.getString("active_wallet", null))
        assertEquals(5, r.getInt("wallet_seq", -1))
        assertTrue(r.getBoolean("intro_seen", false))
        assertTrue(r.getBoolean("server_asked", false))
        assertEquals("ssl://10.0.0.1:50002", r.getString("server", null))
        assertEquals("ssl://own:1", r.getString("last_own_server", null))
        assertEquals("AA", r.getString("pin:10.0.0.1:50002", null))
        assertEquals("BB", r.getString("pin:ln:node:10009", null))
        assertTrue(r.getBoolean("hide_balance", false))
        assertEquals(2, r.getInt("theme", -1))
        assertEquals("https://m", r.getString("explorer", null))
        assertTrue(r.getBoolean("allow_screenshots", false))
        assertEquals("[{}]", r.getString("contacts", null))
        assertEquals("Káva", r.getString("rq:bc1qa", null))
        assertEquals(500L, r.getLong("dust_threshold", -1))
        assertEquals(7L, r.getLong("ln_limit", -1))
        assertEquals("cp1,cp2", r.getString("ln_backup_set", null))
        assertEquals(42L, r.getLong("ln_backup_at", -1))
        assertTrue(s.hasWallets())
    }

    @Test fun removersTouchOnlyTheirKeys() {
        raw().edit().putString("rq:a", "1").putString("rq:b", "2").putString("pin:h:1", "X").putString("theme_x", "keep")
            .putInt("label_changes", 3).putLong("labels_backup_at", 4).putStringSet("dust_seen", setOf("s"))
            .putStringSet("dust_ids", setOf("i")).putString("server", "ssl://keep:1")
            .putStringSet("bumped_txids", setOf("t")).commit()
        s.setRequest("a", null)
        assertFalse(raw().contains("rq:a")); assertTrue(raw().contains("rq:b"))
        s.removeAllRequests()
        assertFalse(raw().contains("rq:b"))
        s.removePin("h:1")
        assertFalse(raw().contains("pin:h:1"))
        s.removePrimaryWalletKeys()
        listOf("label_changes", "labels_backup_at", "dust_seen", "dust_ids", "bumped_txids")
            .forEach { assertFalse(it, raw().contains(it)) }
        assertEquals("ssl://keep:1", raw().getString("server", null))
        assertEquals("keep", raw().getString("theme_x", null))

        s.setLnBackedUp("x", 1); s.clearLnBackup()
        assertFalse(raw().contains("ln_backup_set")); assertFalse(raw().contains("ln_backup_at"))

        s.saveWalletsJson("[]"); s.setActiveWallet("w1"); s.setContactsJson("[]"); s.setLnLimit(1)
        s.setLnBackedUp("x", 1); s.setHideBalance(true); s.setTheme(2); s.setPin("h:2", "Y")
        raw().edit().putInt("label_changes", 1).putStringSet("bumped_txids", setOf("t")).commit()
        s.removeOnDeleteEverything()
        listOf("wallets", "active_wallet", "contacts", "ln_limit", "ln_backup_set", "ln_backup_at", "hide_balance",
            "label_changes", "labels_backup_at", "dust_seen", "dust_ids", "bumped_txids")
            .forEach { assertFalse(it, raw().contains(it)) }
        // Nastavení aplikace zůstává:
        assertEquals(2, raw().getInt("theme", -1))
        assertEquals("Y", raw().getString("pin:h:2", null))
        assertEquals("ssl://keep:1", raw().getString("server", null))
    }
}
