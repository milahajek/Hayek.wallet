package io.github.milahajek.hayek

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Kontrola sledovací peněženky proti Coldcardu: potvrzení platí jen pro adresu, pro kterou bylo dané.
 * Adresa z oficiálního vektoru BIP84 (stejný zpub jako v Bip84VectorsTest).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class WatchCheckTest {
    @get:Rule val tmp = TemporaryFolder()
    private val ctx: Application = ApplicationProvider.getApplicationContext()
    private fun prefs(name: String) = ctx.getSharedPreferences(name, Context.MODE_PRIVATE).also { it.edit().clear().commit() }

    private val zpub = "zpub6rFR7y4Q2AijBEqTUquhVz398htDFrtymD9xYYfG1m4wAcvPhXNfE3EfH1r1ADqtfSdVCToUG868RvUUkgDKf31mGDtKsAYz2oz2AGutZYs"
    private val receive0 = "bc1qcr8te4kr609gcawutmrza0j4xv80jy8z306fyu"
    private val noPins = object : PinStore {
        override fun get(hostPort: String): String? = null
        override fun set(hostPort: String, fingerprint: String) {}
    }

    @Test fun watchWalletFirstAddressIsTheOneShownForComparison() {
        val w = WalletCore(tmp.newFile(), WalletCore.WATCH_PREFIX + zpub, "", noPins)
        assertTrue(w.watchOnly)
        assertEquals(receive0, w.firstAddress())
        assertEquals("bc1q", WatchCheck.prefix(w.firstAddress()))
    }

    @Test fun notConfirmedUntilUserConfirms() {
        val p = prefs("wc_a")
        assertFalse(WatchCheck.isConfirmed(p, receive0))
        assertFalse(WatchCheck.isConfirmed(p, null))
        WatchCheck.confirm(p, receive0)
        assertTrue(WatchCheck.isConfirmed(p, receive0))
    }

    /** Potvrzení jiné peněženky (např. dřív smazané se stejným souborem nastavení) neplatí. */
    @Test fun confirmationOfAnotherAddressDoesNotCount() {
        val p = prefs("wc_b")
        WatchCheck.confirm(p, "bc1qnjg0jd8228aq7egyzacy8cys3knf9xvrerkf9g")
        assertFalse(WatchCheck.isConfirmed(p, receive0))
    }

    @Test fun prefixTellsTheAddressType() {
        assertEquals("bc1q", WatchCheck.prefix("bc1qcr8te4kr609gcawutmrza0j4xv80jy8z306fyu"))
        assertEquals("bc1p", WatchCheck.prefix("bc1p5d7rjq7g6rdk2yhzks9smlaqtedr4dekq08ge8ztwac72sfr9rusxg3297"))
        assertEquals("3", WatchCheck.prefix("37VucYSaXLCAsxYyAPfbSi9eh4iEcbShgf"))
        assertEquals("1", WatchCheck.prefix("1BvBMSEYstWetqTFn5Au4m4GFg7xJaNVN2"))
    }
    /** Kontrola 20, N1: hlavní peněženka sdílí soubor s nastavením – po smazání nesmí potvrzení zůstat. */
    @Test fun deletingPrimaryWalletOrEverythingForgetsTheConfirmation() {
        val p = prefs("wc_n1")
        val s = Settings(p)
        WatchCheck.confirm(p, receive0)
        s.removePrimaryWalletKeys()
        assertFalse(WatchCheck.isConfirmed(p, receive0))
        WatchCheck.confirm(p, receive0)
        s.removeOnDeleteEverything()
        assertFalse(WatchCheck.isConfirmed(p, receive0))
    }
}
