package io.github.milahajek.hayek

// POZNÁMKA (1.30.6): testy pocházejí z kontroly s důkazy č. 24 (Claude Code). Nálezy A, B, C, E, F, G, H, I, J jsou od
// verze 1.30.6 opravené, takže i testy NALEZ_* označené níže „SELŽE“ teď MAJÍ PROJÍT a hlídají, aby se chyby nevrátily.

import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Random

// ===========================================================================================
// KONTROLA 24, část 1, bod 4 – SealBox (šifrování zapečetěných slov datovým klíčem).
// Doplňuje stávající testy, neopakuje je: HardeningTest (základní tam-a-zpět, jiný slot, jiný klíč, délka
// záznamu, 16bajtový klíč) a Bip329SealBoxPropertyTest (náhodné texty, změna slotu, převrácený bit, zkrácení).
// Tady jsou hraniční a „zlomyslné“ případy, které tam chybí.
//
// OČEKÁVANÝ VÝSLEDEK VŠECH TESTŮ V TOMTO SOUBORU: PROJDE (= SealBox drží). Selhání by znamenalo, že poškozený
// nebo přenesený záznam se dá otevřít, nebo že se opakuje náhodná hodnota šifry.
// ===========================================================================================
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class Testy12SealBoxTest {
    private val words = "abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon abandon about"
    private fun key(seed: Long) = ByteArray(32).also { Random(seed).nextBytes(it) }
    private fun rejected(key: ByteArray, slot: String, rec: ByteArray): Boolean =
        runCatching { SealBox.decrypt(key, slot, rec) }.isFailure

    /**
     * DOKAZUJE: záznam je svázaný s místem (slotem) přesně – nestačí podobné jméno. Zkouší všechny dvojice ze
     * seznamu záludných jmen (předpona, přípona, mezera, velikost písmen, nulový znak, w1 × w10, diakritika).
     * OČEKÁVÁM: projde.
     */
    @Test fun zaznamNejdeOtevritNaJinemMiste_aniSPodobnymJmenem() {
        val k = key(1)
        val slots = listOf(
            "seed", "seed ", " seed", "Seed", "seed\u0000", "see", "seedseed", "", "wallet_w1", "wallet_w10",
            "wallet_w1_", "pub_seed", "s2_seed", "šeed", "wallet_w１"
        )
        for (a in slots) {
            val rec = SealBox.encrypt(k, a, words)
            for (b in slots) {
                if (a == b) assertEquals(words, SealBox.decrypt(k, b, rec))
                else assertTrue("záznam ze slotu „$a“ se otevřel ve slotu „$b“", rejected(k, b, rec))
            }
        }
    }

    /**
     * DOKAZUJE: dva záznamy nejdou prohodit ani poskládat – cizí náhodná hodnota (IV) s vlastním tělem, tělo
     * jednoho s kontrolním součtem druhého, dva záznamy za sebou, bajt navíc na konci nebo na začátku.
     * OČEKÁVÁM: projde.
     */
    @Test fun zaznamyNejdouProhoditAniPoskladat() {
        val k = key(2)
        val r1 = SealBox.encrypt(k, "seed", words)
        val r2 = SealBox.encrypt(k, "seed", words)
        assertFalse("dva záznamy téhož textu se nesmí shodovat", r1.contentEquals(r2))
        val n = r1.size
        assertTrue("IV z druhého záznamu", rejected(k, "seed", r2.copyOfRange(0, 12) + r1.copyOfRange(12, n)))
        assertTrue("kontrolní součet z druhého záznamu", rejected(k, "seed", r1.copyOfRange(0, n - 16) + r2.copyOfRange(n - 16, n)))
        assertTrue("dva záznamy za sebou", rejected(k, "seed", r1 + r2))
        assertTrue("bajt navíc na konci", rejected(k, "seed", r1 + byteArrayOf(0)))
        assertTrue("bajt navíc na začátku", rejected(k, "seed", byteArrayOf(0) + r1))
        assertTrue("záznam pozpátku", rejected(k, "seed", r1.reversedArray()))
    }

    /**
     * DOKAZUJE: změna KTERÉHOKOLI jediného bajtu záznamu (náhodná hodnota, tělo i kontrolní součet) se pozná –
     * úplně, pro každou pozici a tři různé změny, ne jen namátkou.
     * OČEKÁVÁM: projde.
     */
    @Test fun kazdaZmenaJedinehoBajtuSePozna() {
        val k = key(3)
        val rec = SealBox.encrypt(k, "wallet_w2", words)
        for (i in rec.indices) for (x in intArrayOf(0x01, 0x80, 0xff)) {
            val bad = rec.clone(); bad[i] = (bad[i].toInt() xor x).toByte()
            assertTrue("změna bajtu $i (xor $x) prošla", rejected(k, "wallet_w2", bad))
        }
    }

    /**
     * DOKAZUJE: délky. Záznam kratší než náhodná hodnota + kontrolní součet + 1 bajt se odmítne (včetně přesně
     * 28 bajtů = zašifrovaný prázdný text), náhodný „šum“ libovolné délky se nikdy neotevře a klíč jiné délky
     * než 32 bajtů se odmítne při šifrování i dešifrování.
     * OČEKÁVÁM: projde.
     */
    @Test fun delkyZaznamuAKlice() {
        val k = key(4)
        val rnd = Random(4)
        for (len in 0..120) {
            val junk = ByteArray(len).also { rnd.nextBytes(it) }
            assertTrue("šum délky $len se otevřel", rejected(k, "seed", junk))
        }
        // Prázdný text: záznam má přesně 28 bajtů a dešifrování ho odmítá – „prázdná slova“ se tedy nikdy
        // nemohou tvářit jako platně uložená (sealSeeds si každý záznam před zápisem zkusí otevřít).
        val empty = SealBox.encrypt(k, "seed", "")
        assertEquals(28, empty.size)
        assertTrue(rejected(k, "seed", empty))
        assertEquals("a", SealBox.decrypt(k, "seed", SealBox.encrypt(k, "seed", "a")))
        val rec = SealBox.encrypt(k, "seed", words)
        for (size in listOf(0, 1, 16, 24, 31, 33, 64)) {
            val wrong = ByteArray(size) { 7 }
            assertTrue("dešifrování klíčem délky $size", rejected(wrong, "seed", rec))
            assertTrue("šifrování klíčem délky $size", runCatching { SealBox.encrypt(wrong, "seed", words) }.isFailure)
        }
        assertTrue("klíč lišící se jediným bitem", rejected(k.clone().also { it[31] = (it[31].toInt() xor 1).toByte() }, "seed", rec))
    }

    /**
     * DOKAZUJE: náhodná hodnota šifry (IV) se neopakuje – 5000 záznamů téhož textu stejným klíčem má 5000
     * různých IV a žádné IV není samé nuly. Opakované IV by u tohoto druhu šifry prozradilo obsah.
     * Dále: nové datové klíče jsou pokaždé jiné a mají 32 bajtů.
     * OČEKÁVÁM: projde.
     */
    @Test fun nahodnaHodnotaSeNeopakuje() {
        val k = key(5)
        val ivs = HashSet<String>()
        repeat(5000) {
            val iv = SealBox.encrypt(k, "seed", words).copyOfRange(0, 12)
            assertFalse(iv.all { it == 0.toByte() })
            assertTrue("IV se zopakovalo", ivs.add(iv.joinToString("") { "%02x".format(it) }))
        }
        val keys = (1..200).map { SealBox.newKey() }
        assertTrue(keys.all { it.size == 32 })
        assertEquals(200, keys.map { it.joinToString("") { b -> "%02x".format(b) } }.toSet().size)
    }

    /**
     * DOKAZUJE: text se vrátí bajt po bajtu stejný i s diakritikou, emoji, dlouhým heslem (passphrase)
     * a koncovými mezerami – nic se neořízne ani „neopraví“.
     * OČEKÁVÁM: projde.
     */
    @Test fun textSeVraciBeze_zmeny() {
        val k = key(6)
        val texts = listOf(
            "$words\u0000heslo s mezerou na konci ", "příliš žluťoučký kůň úpěl ďábelské ódy", "🔑⚡ 日本語 ß",
            "x".repeat(20_000), " ", "\n", "á", "﻿s BOM na začátku",
        )
        for (t in texts) assertEquals(t, SealBox.decrypt(k, "seed", SealBox.encrypt(k, "seed", t)))
    }
}
