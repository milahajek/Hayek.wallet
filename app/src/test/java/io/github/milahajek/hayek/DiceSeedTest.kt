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
import java.security.MessageDigest

/**
 * Hody kostkou → slova → peněženka, celá cesta aplikace (Seed.fromDice → WalletCore).
 *
 * Metoda je stejná jako u Coldcardu: entropie = SHA-256 z hodů zapsaných jako ASCII text („1“–„6“, bez oddělovačů),
 * z 32 bajtů pak BIP39 24 slov. Zdroje:
 *  - dokumentace Coldcard „Verifying Dice Roll Math“ (https://coldcard.com/docs/verifying-dice-roll-math/):
 *    SHA-256 z ASCII textu hodů, příklad sha256("123456") = 8d969eef…6c92 → „mirror reject rookie …“,
 *  - firmware Coldcard, shared/seed.py, add_dice_rolls(): md = sha256(b''); md.update(ch) pro každý hod z '123456'.
 *
 * Očekávané hodnoty spočítala nezávislá implementace v Pythonu (jen standardní knihovna: hashlib, vlastní
 * BIP39/BIP32/secp256k1/bech32, tools/overeni_seedu.py). Ta sama nejdřív projde všemi 24 vektory BIP39
 * (trezor/python-mnemonic) i vektorem BIP84, teprve pak počítá z hodů.
 */
class DiceSeedTest {
    @get:Rule val tmp = TemporaryFolder()

    private val noPins = object : PinStore {
        override fun get(hostPort: String): String? = null
        override fun set(hostPort: String, fingerprint: String) {}
    }

    private class Case(
        val rolls: String, val sha256: String, val words: String,
        val fingerprint: String, val receive0: String, val receive1: String, val change0: String,
    )

    /** Pevná sekvence 99 hodů (jednou vygenerovaná, dál jen konstanta). */
    private val real99 = "416235215362441365251346623145526313462514253616234152463152643512365142536241653214563251436125463"

    private val cases = listOf(
        Case(
            real99, "92736b06e05a748f82046d46326e410af9190fa76050cfcabb7425416c0dc199",
            "mystery opera script scheme point elephant amount misery economy nature motion bicycle muscle march outside anxiety sound fiction tackle enhance bitter alone all city",
            "f3ead8f9", "bc1qxaxd3ewmwvcz53yx9eum9m59s5g8c7j7rg6g26", "bc1qpdqdx3c05e4slla5yw27qsad0xst7mdrajlr7v",
            "bc1qum9j67pf9dylprg3mc5h5x3cnf770hpa89phnp",
        ),
        Case(
            real99 + "5", "ef02c72edbd315b9de9f260a88574c43c7aa2d4ebb8c264330970c90cdf9dccb",
            "upper bike slight response course table kidney tooth appear dress spread maple kingdom birth depend immense chaos book chair bomb art woman industry icon",
            "740810e6", "bc1q2tmxh326c4qwjx8r5ydl6a2wcjk5pxa737dzg0", "bc1qvmh9hz7utk5eyy0mlzc3uemsrkkq6su5t8h94c",
            "bc1qevl9sagddjlkjhd4fagmgv3emyxw829ddyhldc",
        ),
        Case(
            (real99 + real99 + real99).take(200), "3e4cb89191d9804872b45a9a069db70cfe06968bdbe1bef6b85f9970d679dce1",
            "dinner grape caught casual object category skull mercy old crunch horse boring there ensure control label same remind blood cream aspect diagram inform confirm",
            "b2addfa8", "bc1qsefc6asdejhf80ff7ahrjpgppxe54c5qvzr8mw", "bc1qn0ysd35t3wzzhxk5ukum6jwuk42ry9c7zd65mq",
            "bc1qpncjka6zrxglt9kfkp8qweg8fs738fe0khmqzh",
        ),
        Case(
            "1".repeat(99), "fa098eb852b2660348b21bb00ad03a49cc177ea07ebe34f46b40baa85313525e",
            "wheel erase puppy pistol chapter accuse carpet drop quote final attend near scrap satisfy limit style crunch person south inspire lunch meadow enact tattoo",
            "b3fa00fd", "bc1q65hx7kkx8qalwzhyx32n8yw2mus04l7rygllk8", "bc1qyf49rkp7djsv82dmqy4j0vugqzq76483mvfjnp",
            "bc1q2lqvy002yqlqel6xqqdj9phw66ayvkmkma240q",
        ),
    )

    private fun sha256Hex(s: String) =
        MessageDigest.getInstance("SHA-256").digest(s.toByteArray(Charsets.US_ASCII)).joinToString("") { "%02x".format(it) }

    private fun change0(w: WalletCore): String {
        val (ext, int) = w.sealedSecret().removePrefix(WalletCore.HOT_PREFIX).split("\n")
        return Wallet(Descriptor(ext, NetworkKind.MAIN), Descriptor(int, NetworkKind.MAIN), NETWORK, Persister.newInMemory())
            .peekAddress(KeychainKind.INTERNAL, 0u).address.toString()
    }

    /** Coldcard docs: sha256("123456") a slova z rolls.py. */
    @Test fun coldcardDocumentationExample() {
        assertEquals("8d969eef6ecad3c29a3a629280e686cf0c3f5d5a86aff3ca12020c923adc6c92", sha256Hex("123456"))
        assertEquals(
            "mirror reject rookie talk pudding throw happy era myth already payment own sentence push head sting video explain letter bomb casual hotel rather garment",
            Seed.wordsFromRolls("123456"),
        )
    }

    @Test fun rollsToWordsMatchIndependentImplementation() {
        for (c in cases) {
            assertEquals(c.sha256, sha256Hex(c.rolls))
            assertEquals("${c.rolls.length} hodů", c.words, Seed.fromDice(c.rolls))
        }
    }

    @Test fun rollsToAddressesMatchIndependentImplementation() {
        for (c in cases) {
            val w = WalletCore(tmp.newFile(), Seed.fromDice(c.rolls), "", noPins)
            assertEquals(c.fingerprint, Passphrase.fingerprint(w.publicDescriptor()))
            assertEquals(c.receive0, w.state().address)
            assertEquals(c.receive1, w.newAddress())
            assertEquals(c.change0, change0(w))
        }
    }

    /** Stejné hody → vždy stejná slova (opakovaně, i po „obnově“ ze slov). */
    @Test fun sameRollsAlwaysGiveSameWords() {
        val first = Seed.fromDice(real99)
        repeat(20) { assertEquals(first, Seed.fromDice(String(real99.toCharArray()))) }
        assertEquals(first, Seed.normalize(first))
        assertEquals(24, first.split(" ").size)
    }

    /** Pořadí hodů rozhoduje (jde o text, ne o součet ani četnosti). */
    @Test fun orderOfRollsMatters() {
        assertNotEquals(Seed.fromDice(real99), Seed.fromDice(real99.reversed()))
        assertNotEquals(Seed.fromDice("12" + "3".repeat(97)), Seed.fromDice("21" + "3".repeat(97)))
    }

    @Test fun minimumIsExactly99Rolls() {
        assertEquals(99, MIN_ROLLS)
        assertThrows(IllegalArgumentException::class.java) { Seed.fromDice(real99.dropLast(1)) }
        Seed.fromDice(real99)   // 99 projde
    }

    @Test fun rejectsTooFewRolls() {
        for (n in listOf(0, 1, 6, 50, 98)) {
            assertThrows("$n hodů", IllegalArgumentException::class.java) { Seed.fromDice(real99.take(n)) }
        }
    }

    /** Neplatné hodnoty kdekoli v sekvenci (i při dostatečném počtu platných hodů) se odmítnou, nic se potichu nezahodí. */
    @Test fun rejectsInvalidValues() {
        val bad = listOf(
            "0", "7", "8", "9", "a", "A", "x", " ", "\n", "\t", "-", "+", ",", ".",
            "１",        // plnošířková jednička (U+FF11)
            "١",         // arabsko-indická jednička (U+0661)
            "⚀",         // symbol kostky (U+2680)
        )
        for (b in bad) {
            assertThrows("'$b' na konci", IllegalArgumentException::class.java) { Seed.fromDice(real99 + b) }
            assertThrows("'$b' na začátku", IllegalArgumentException::class.java) { Seed.fromDice(b + real99) }
            assertThrows("'$b' uprostřed", IllegalArgumentException::class.java) {
                Seed.fromDice(real99.take(50) + b + real99.drop(50))
            }
        }
        assertThrows(IllegalArgumentException::class.java) { Seed.fromDice(real99.toList().joinToString(" ")) }
        assertThrows(IllegalArgumentException::class.java) { Seed.fromDice("7".repeat(99)) }
        assertThrows(IllegalArgumentException::class.java) { Seed.fromDice("0".repeat(99)) }
        assertThrows(IllegalArgumentException::class.java) { Seed.fromDice("abc".repeat(40)) }
    }
}
