package io.github.milahajek.hayek

import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

// ===========================================================================================
// Návrh testu (audit, část 3, F) – vlastnosti (property-based) v čistém JUnit4: smyčka
// s kotlin.random.Random s pevným seedem, bez nové závislosti. Při selhání assert vypíše
// seed a vstup, takže jde případ zopakovat.
//
// Pokrývá a zabíjí mutace (viz audit/12-testy.md):
//  - untrusted (K/Util.kt:72-78): výstup bez řídicích znaků, bez „://“, délka ≤ max+1,
//    idempotence. Zabije např. M-U1 (smazání `|| it == ' '`), M-U2 (max → max+50).
//  - untrustedRemovesBidiAndInvisible: DNES SELŽE – untrusted() nemaže znaky typu FORMAT
//    (U+202E obrácení směru textu, U+200B nulová šířka). Popisek z QR „‮…“ se pak zobrazí
//    pozpátku. Po opravě (filtrovat Character.getType == FORMAT) projde. Závažnost nízká.
//  - isPrivateHost / ServerAddr.parse (K/CertPinning.kt:101-126, :304-312):
//    tcp:// projde ⇔ isPrivateHost; IPv4 s nulou na začátku oktetu nikdy; hostPort roundtrip.
//    Zabije M-P3 (`p[1] in 64..127` → `64..128`) a M-P4 (`return host.contains(':')` → `return true`).
//  - DiceCheck (K/DiceCheck.kt): verdikt se nemění přeznačením stěn ani obrácením pořadí;
//    vložená série 8 stejných vždy odmítnuta. Zabije M-D1 (MAX_RUN 8 → 9) deterministicky.
//  - Passphrase (K/Passphrase.kt): pack/of/words roundtrip, hranice 100 znaků, '\r'.
//    Zabije M-PP1 (`> MAX` → `>= MAX`) a M-PP2 (smazání `|| it == '\r'`).
//
// Očekávaný výsledek: dnes projde vše kromě untrustedRemovesBidiAndInvisible.
// Bip21 a Bip174 vlastnosti tu záměrně nejsou (píše je jiný agent do Bip21Bip174PropertyTest.kt).
// ===========================================================================================
class SanitizeHostDicePropertyTest {
    private val seed = 20261202L
    private val alphabet = "abcXYZ019 .:/-_\n\r\t\u0000\u001b\u0085  ​‮ěš€😀[]%"

    private fun randomText(r: Random, max: Int) = buildString { repeat(r.nextInt(0, max)) {
        append(when (r.nextInt(6)) {
            0 -> "https://evil.example/x"; 1 -> "www.phish.io"; 2 -> " evil-site.com/restore "
            else -> alphabet[r.nextInt(alphabet.length)].toString()
        })
    } }

    @Test fun untrustedInvariants() {
        val r = Random(seed)
        repeat(3000) {
            val s = randomText(r, 60); val max = r.nextInt(1, 200)
            val out = untrusted(s, max)
            val ctx = "seed=$seed max=$max in=${s.map { it.code }}"
            assertTrue(ctx, out.none { it.isISOControl() || it == ' ' || it == ' ' })
            assertFalse(ctx, Regex("""\S+://\S+""").containsMatchIn(out))   // samotné „://“ bez okolí odkaz není
            assertTrue(ctx, out.length <= max + 1)
            assertEquals("idempotence $ctx", out, untrusted(out, max))
            assertEquals(ctx, out, out.trim())
        }
    }

    @Test fun untrustedRemovesBidiAndInvisible() {
        val out = untrusted("Faktura ‮ahcarb‬ a​hoj")
        assertTrue(out.map { it.code.toString(16) }.toString(), out.none { Character.getType(it) == Character.FORMAT.toInt() })
    }

    // ---------------------------------------------------------------- adresy serverů

    private fun privateOracle(o: IntArray) = o[0] == 10 || o[0] == 127 || (o[0] == 172 && o[1] in 16..31) ||
        (o[0] == 192 && o[1] == 168) || (o[0] == 100 && o[1] in 64..127)

    @Test fun ipv4DecimalMatchesPrivateRanges() {
        val r = Random(seed)
        val interesting = intArrayOf(0, 9, 10, 11, 99, 100, 101, 126, 127, 128, 171, 172, 173, 191, 192, 193, 255)
        repeat(5000) {
            val o = IntArray(4) { i -> if (i < 2 && r.nextBoolean()) interesting[r.nextInt(interesting.size)] else r.nextInt(0, 256) }
            if (r.nextInt(4) == 0) o[1] = listOf(15, 16, 31, 32, 63, 64, 127, 128, 167, 168, 169)[r.nextInt(11)]
            val host = o.joinToString(".")
            assertEquals(host, privateOracle(o), isPrivateHost(host))
            // tcp:// projde právě tehdy, když je host soukromý
            val tcp = runCatching { ServerAddr.parse("tcp://$host:50001") }
            assertEquals(host, privateOracle(o), tcp.isSuccess)
            // ssl:// projde vždy a hostPort jde znovu načíst na totéž
            val a = ServerAddr.parse("ssl://$host:50002")
            assertEquals(a, ServerAddr.parse("ssl://" + a.hostPort))
            // nula na začátku oktetu (osmičkový zápis) nikdy
            val k = r.nextInt(4)
            val padded = o.mapIndexed { i, v -> if (i == k) "0$v" else "$v" }.joinToString(".")
            assertFalse(padded, isPrivateHost(padded))
        }
    }

    @Test fun ulaPrefixNeedsColon() {
        val r = Random(seed)
        repeat(500) {
            val name = (if (r.nextBoolean()) "fc" else "fd") + (1..r.nextInt(1, 12)).map { "abcdefxyz0189-."[r.nextInt(15)] }.joinToString("")
            if (!name.contains(':') && !name.endsWith(".local") && !name.endsWith(".lan") && !name.endsWith(".onion"))
                assertFalse(name, isPrivateHost(name))
        }
        assertTrue(isPrivateHost("fd00::1")); assertTrue(isPrivateHost("[fe80::1]"))
    }

    // ---------------------------------------------------------------- kostky

    private fun rolls(r: Random, n: Int) = (1..n).map { '0' + r.nextInt(1, 7) }.joinToString("")

    @Test fun diceVerdictIsSymmetric() {
        val r = Random(seed)
        repeat(1500) {
            val s = if (r.nextInt(5) == 0) "123456".repeat(17).substring(0, 99 + r.nextInt(3)) else rolls(r, 99 + r.nextInt(40))
            val perm = (1..6).shuffled(r)
            val relabeled = s.map { '0' + perm[it - '1'] }.joinToString("")
            val ok = DiceCheck.problem(s) == null
            assertEquals("přeznačení stěn: $s", ok, DiceCheck.problem(relabeled) == null)
            assertEquals("obrácené pořadí: $s", ok, DiceCheck.problem(s.reversed()) == null)
        }
    }

    @Test fun insertedRunOfEightIsAlwaysRejected() {
        val r = Random(seed)
        repeat(1000) {
            val s = rolls(r, 99); val at = r.nextInt(0, 92); val face = '0' + r.nextInt(1, 7)
            val bad = s.substring(0, at) + face.toString().repeat(DiceCheck.MAX_RUN) + s.substring(at + DiceCheck.MAX_RUN)
            assertNotNull(bad, DiceCheck.problem(bad))
            assertTrue(DiceCheck.stats(bad).longestRun >= 8)
        }
        assertEquals("pevný práh 8 (README / komentář DiceCheck)", 8, DiceCheck.MAX_RUN)
    }

    // ---------------------------------------------------------------- heslo navíc

    @Test fun passphrasePackRoundTripAndLimits() {
        val r = Random(seed)
        val w = "abandon ".repeat(11) + "about"
        repeat(2000) {
            val p = (1..r.nextInt(1, 120)).map { " aZ9ž😀\t#".random(r) }.joinToString("")
            val s = Passphrase.pack(w, p)
            assertEquals(w, Passphrase.words(s)); assertEquals(p, Passphrase.of(s))
            assertEquals(p.length > Passphrase.MAX, Passphrase.problem(p) != null)
        }
        assertNull(Passphrase.problem("x".repeat(100)))
        assertNotNull(Passphrase.problem("x".repeat(101)))
        assertNotNull(Passphrase.problem("abc\rdef"))
    }
}
