package io.github.milahajek.hayek

import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.random.Random

// ===========================================================================================
// Návrh testu (audit, část 3, F) – roundtrip vlastnosti pro zálohu štítků (K/Bip329.kt) a pro
// pečetění slov (K/SealBox.kt), v čistém JUnit4 se seedovaným Random (Robolectric jen kvůli
// shodě s Bip329Test – org.json je v testImplementation, možná by šel i čistý JUnit).
//
// Zabíjí mutace:
//  - M-B1 K/Bip329.kt:67 smazání `.take(200)` a M-B2 :68 smazání `.take(60)` (limitsAreEnforced;
//    dnešní Bip329Test délky nehlídá). Zkrácení limitu (take(20)) zabije i roundtrip.
//  - M-B5 K/Bip329.kt:64 smazání `it.length <= 200` u ref (limitsAreEnforced).
//  - (M-B3 :73 a M-B4 :71 zabíjí už dnešní Bip329Test.roundTrip – Output(null, false); tady jen posíleno.)
//  - M-S1 K/SealBox.kt:21 nebo :29 smazané updateAAD – změna slotu o jediný znak musí selhat.
//  - M-S2 K/SealBox.kt:28 IV z jiné části záznamu – každá změna libovolného bajtu musí selhat.
// NEZABIJE (zbytek, ekvivalentní z pohledu roundtripu): ITER 310_000 → 1 (K/Bip329.kt:82),
// délka tagu GCM 128 → 96 (K/SealBox.kt:20+28 zároveň). Ty hlídá jen kontrola kódu nebo
// pevný testovací vektor (doporučeno: zašifrovat známým heslem+solí a porovnat s uloženým výstupem
// – vyžaduje ale přístup k soli/IV, Bip329.encrypt je generuje uvnitř; potřeba malý refaktor).
//
// Očekávaný výsledek: dnes PROJDE.
// Pozn.: import BEZ PŘEPSÁNÍ (WalletViewModel.importLabels, K/WalletViewModel.kt:469-519) testovat
// nejde – logika je ve ViewModelu s SharedPreferences. Doporučení: vytáhnout čistou funkci
// merge(existující, ze souboru) a testovat vlastnost „merge(e, f) ⊇ e a hodnoty z e se nezmění“.
// ===========================================================================================
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class Bip329SealBoxPropertyTest {
    private val seed = 329L
    private fun hex64(r: Random) = (1..64).map { "0123456789abcdef"[r.nextInt(16)] }.joinToString("")
    private fun text(r: Random, n: Int): String {
        val chars = "abcXYZ 019ěščřžý\"\\{}:,#"   // bez emoji: náhodný výběr UTF-16 jednotky by dal osamocenou půlku páru
        val s = (1..n).map { chars[r.nextInt(chars.length)] }.joinToString("").trim()
        return s.ifEmpty { "x" }
    }

    @Test fun labelsRoundTrip() {
        val r = Random(seed)
        repeat(300) {
            val tags = CoinTag.values()
            val l = Bip329.Labels(
                notes = (0 until r.nextInt(5)).associate { hex64(r) to text(r, r.nextInt(1, 200)) },
                outputs = (0 until r.nextInt(5)).associate {
                    "${hex64(r)}:${r.nextInt(0, 999_999)}" to when (r.nextInt(3)) {
                        0 -> Bip329.Output(tags.random(r), null)
                        1 -> Bip329.Output(null, r.nextBoolean())
                        else -> Bip329.Output(tags.random(r), r.nextBoolean())
                    }
                },
                addresses = (0 until r.nextInt(3)).associate { "bc1q" + hex64(r).take(38) to tags.random(r) },
                contacts = (0 until r.nextInt(3)).associate { "bc1q" + hex64(r).take(38) + "c" to text(r, r.nextInt(1, 60)) },
            )
            val back = Bip329.parse(Bip329.toJsonl(l))
            assertEquals("seed=$seed iterace=$it", l, back)
        }
    }

    @Test fun limitsAreEnforced() {
        val tx = "c".repeat(64)
        val text = """
            {"type":"tx","ref":"$tx","label":"${"n".repeat(5000)}"}
            {"type":"addr","ref":"bc1qkontakt","label":"${"j".repeat(500)}","hayek_contact":true}
            {"type":"addr","ref":"${"a".repeat(201)}","label":"KYC"}
        """.trimIndent()
        val l = Bip329.parse(text)
        assertEquals(200, l.notes[tx]!!.length)
        assertEquals(60, l.contacts["bc1qkontakt"]!!.length)
        assertTrue("ref delší než 200 se zahodí", l.addresses.isEmpty())
    }

    @Test fun parseNeverThrowsOnJunk() {
        val r = Random(seed)
        repeat(2000) {
            val a = "{}[]\":,0123abc tx output addr ref label spendable true null \\\n"
            val line = (1..r.nextInt(0, 80)).map { a[r.nextInt(a.length)] }.joinToString("")
            Bip329.parse(line)   // nesmí spadnout
        }
    }

    @Test fun encryptedLabelsRoundTripAndWrongPasswordFails() {
        val r = Random(seed)
        repeat(5) {   // PBKDF2 s 310 000 iteracemi je pomalé – jen pár běhů
            val t = text(r, r.nextInt(1, 300)); val pw = text(r, r.nextInt(1, 30))
            val enc = Bip329.encrypt(t, pw)
            assertEquals(t, Bip329.decrypt(enc, pw))
            assertThrows(IllegalArgumentException::class.java) { Bip329.decrypt(enc, pw + "x") }
            val i = r.nextInt(enc.size)
            val bad = enc.clone().also { b -> b[i] = (b[i].toInt() xor (1 shl r.nextInt(8))).toByte() }
            assertThrows("bajt $i", IllegalArgumentException::class.java) { Bip329.decrypt(bad, pw) }
        }
    }

    @Test fun sealBoxRoundTripAndEveryChangeFails() {
        val r = Random(seed)
        repeat(300) {
            val k = SealBox.newKey()
            val slot = listOf("seed", "wallet_w2", "w" + r.nextInt(1000)).random(r)
            val secret = text(r, r.nextInt(1, 250))
            val rec = SealBox.encrypt(k, slot, secret)
            assertEquals(secret, SealBox.decrypt(k, slot, rec))
            // jiný slot – i jen o jeden znak
            val otherSlot = slot.dropLast(1) + (slot.last() + 1)
            assertThrows(Exception::class.java) { SealBox.decrypt(k, otherSlot, rec) }
            // změna kteréhokoli bitu kdekoli v záznamu (IV, šifrový text, tag)
            val i = r.nextInt(rec.size)
            val bad = rec.clone().also { b -> b[i] = (b[i].toInt() xor (1 shl r.nextInt(8))).toByte() }
            assertThrows("bajt $i", Exception::class.java) { SealBox.decrypt(k, slot, bad) }
            // zkrácený záznam
            assertThrows(Exception::class.java) { SealBox.decrypt(k, slot, rec.copyOf(rec.size - 1)) }
        }
    }
}
