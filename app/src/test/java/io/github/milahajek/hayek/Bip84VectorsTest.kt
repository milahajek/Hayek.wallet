package io.github.milahajek.hayek

import org.bitcoindevkit.Descriptor
import org.bitcoindevkit.KeychainKind
import org.bitcoindevkit.NetworkKind
import org.bitcoindevkit.Persister
import org.bitcoindevkit.Wallet
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * Oficiální testovací vektor BIP84: https://github.com/bitcoin/bips/blob/master/bip-0084.mediawiki („Test vectors“).
 * Ze slov „abandon … about“ (bez hesla) musí vyjít oficiální zpub účtu m/84'/0'/0' a oficiální adresy.
 *
 * Aplikace ukládá klíč účtu jako xpub (v deskriptoru). Hodnota xpub níže je oficiální zpub s přepsanou hlavičkou
 * (verze 0x04b24746 → 0x0488b21e, klíč beze změny), spočítaná nezávislou implementací v Pythonu (tools/overeni_seedu.py).
 */
class Bip84VectorsTest {
    @get:Rule val tmp = TemporaryFolder()

    private val noPins = object : PinStore {
        override fun get(hostPort: String): String? = null
        override fun set(hostPort: String, fingerprint: String) {}
    }

    // --- bitcoin/bips, bip-0084.mediawiki
    private val mnemonic = "abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon about"
    private val zpub = "zpub6rFR7y4Q2AijBEqTUquhVz398htDFrtymD9xYYfG1m4wAcvPhXNfE3EfH1r1ADqtfSdVCToUG868RvUUkgDKf31mGDtKsAYz2oz2AGutZYs"
    private val receive0 = "bc1qcr8te4kr609gcawutmrza0j4xv80jy8z306fyu"   // m/84'/0'/0'/0/0
    private val receive1 = "bc1qnjg0jd8228aq7egyzacy8cys3knf9xvrerkf9g"   // m/84'/0'/0'/0/1
    private val change0 = "bc1q8c6fshw2dlwun7ekn9qwf37cu2rn755upcp6el"    // m/84'/0'/0'/1/0
    // --- odvozeno z oficiálního zpub (jen jiná hlavička), nezávisle v Pythonu
    private val xpub = "xpub6CatWdiZiodmUeTDp8LT5or8nmbKNcuyvz7WyksVFkKB4RHwCD3XyuvPEbvqAQY3rAPshWcMLoP2fMFMKHPJ4ZeZXYVUhLv1VMrjPC7PW6V"
    private val fingerprint = "73c5da0a"

    private fun core(secret: String) = WalletCore(tmp.newFile(), secret, "", noPins)

    /** Změnovou adresu WalletCore navenek nevydává: vezme se z jeho vlastních veřejných deskriptorů (sealedSecret). */
    private fun changeAddress(w: WalletCore, index: Int): String {
        val (ext, int) = w.sealedSecret().removePrefix(WalletCore.HOT_PREFIX).split("\n")
        val bdk = Wallet(Descriptor(ext, NetworkKind.MAIN), Descriptor(int, NetworkKind.MAIN), NETWORK, Persister.newInMemory())
        return bdk.peekAddress(KeychainKind.INTERNAL, index.toUInt()).address.toString()
    }

    @Test fun zpubConvertsToExpectedXpub() = assertEquals(xpub, WatchOnly.toXpub(zpub))

    @Test fun walletFromWordsHasOfficialAccountKey() {
        val w = core(mnemonic)
        val d = w.publicDescriptor()
        assertTrue(d, d.startsWith("wpkh([$fingerprint/84'/0'/0']$xpub/0/*)"))
        assertEquals(fingerprint, Passphrase.fingerprint(d))
    }

    @Test fun walletFromWordsHasOfficialAddresses() {
        val w = core(mnemonic)
        assertEquals(receive0, w.firstAddress())
        assertEquals(receive0, w.state().address)
        assertEquals(receive1, w.newAddress())
        assertEquals(change0, changeAddress(w, 0))
    }

    /** Sledovací peněženka z oficiálního zpub musí vidět přesně tytéž adresy jako peněženka ze slov. */
    @Test fun watchOnlyFromOfficialZpubHasOfficialAddresses() {
        val w = core(WalletCore.WATCH_PREFIX + zpub)
        assertTrue(w.watchOnly)
        assertEquals(receive0, w.firstAddress())
        assertEquals(receive0, w.state().address)
        assertEquals(receive1, w.newAddress())
        assertEquals(change0, changeAddress(w, 0))
    }

    /** Zapečetěná kapesní peněženka (jen veřejné deskriptory) dává totéž co peněženka ze slov. */
    @Test fun sealedWalletKeepsOfficialAddresses() {
        val sealed = core(core(mnemonic).sealedSecret())
        assertTrue(sealed.sealed)
        assertEquals(receive0, sealed.firstAddress())
        assertEquals(change0, changeAddress(sealed, 0))
        assertTrue(sealed.matchesSeed(mnemonic))
        assertFalse(sealed.matchesSeed(Passphrase.pack(mnemonic, "TREZOR")))
    }
}
