package io.github.milahajek.hayek

import org.junit.Assert.*
import org.junit.Test

/**
 * Hlášení z 15. 12. 2026: multisig šel přidat jako sledovací peněženku, ale odeslání pak vždy
 * odmítla kontrola SIGHASH (první prvek witness u CHECKMULTISIG je prázdný). Peněženka podporuje jen
 * jeden klíč, takže multisig, legacy a skripty odmítneme už při přidání.
 */
class SingleKeyOnlyTest {
    private val x = "xpub6CatWdiZiodmUeTDp8LT5or8nmbKNcuyvz7WyksVFkKB4RHwCD3XyuvPEbvqAQY3rAPshWcMLoP2fMFMKHPJ4ZeZXYVUhLv1VMrjPC7PW6V"

    private fun rejected(d: String) = runCatching { WatchOnly.descriptors(d) }.isFailure

    @Test fun multisigAndScriptsAreRefused() {
        assertTrue(rejected("wsh(sortedmulti(2,$x/0/*,$x/0/*))"))
        assertTrue(rejected("sh(wsh(multi(1,$x/0/*)))"))
        assertTrue(rejected("sh(multi(1,$x/0/*))"))
        assertTrue(rejected("pkh($x/0/*)"))
        assertTrue(rejected("tr($x/0/*,{pk($x/1/*)})"))
        assertTrue(rejected("wsh(pk($x/0/*))"))
    }

    @Test fun singleKeyDescriptorsStillWork() {
        assertFalse(rejected("wpkh([0f056943/84h/0h/0h]$x/<0;1>/*)"))
        assertFalse(rejected("wpkh($x/0/*)"))
        assertFalse(rejected("sh(wpkh($x/0/*))"))
        assertFalse(rejected("tr([0f056943/86h/0h/0h]$x/<0;1>/*)"))
        assertEquals("wpkh($x/1/*)", WatchOnly.descriptors("wpkh($x/0/*)").second)
    }
}
