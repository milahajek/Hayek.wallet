package io.github.milahajek.hayek

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.SecureRandom
import kotlin.random.Random

class DiceCheckTest {
    private fun random(n: Int, rnd: Random) = (1..n).map { '0' + rnd.nextInt(1, 7) }.joinToString("")

    @Test fun rejectsObviousFakes() {
        for (bad in listOf(
            "1".repeat(99), "6".repeat(120), "12".repeat(50), "123456".repeat(17), "654321".repeat(17),
            "112233445566".repeat(9), "135246".repeat(17), "1234565432".repeat(10),
            "16".repeat(30) + random(39, Random(1)),          // vzorec na začátku
        )) assertNotNull(bad.take(30), DiceCheck.problem(bad))
    }

    @Test fun rejectsLongRunAndSkew() {
        val base = random(99, Random(7))
        assertNotNull(DiceCheck.problem(base.substring(0, 40) + "55555555" + base.substring(48)))
        // Samé jedničky a dvojky střídané nepravidelně: jen dvě hodnoty.
        assertNotNull(DiceCheck.problem(random(99, Random(3)).map { if (it <= '3') '1' else '2' }.joinToString("")))
        // Jednička padla 40× místo zhruba 16×.
        val skewed = "213115126151113311153161161663111512315162511661215161614532464221111625424261153121431156222646411"   // 40× jednička
        assertTrue(DiceCheck.stats(skewed).chi2 > DiceCheck.CHI2_LIMIT)
        // Nerovnoměrnost jen varuje, neodmítá (uživatel může hody vědomě ponechat).
        assertNull(DiceCheck.problem(skewed))
        assertNotNull(DiceCheck.unevenWarning(skewed))
    }

    @Test fun unevenWarningOnlyForFullSetsThatPassTheHardChecks() {
        val skewed = "213115126151113311153161161663111512315162511661215161614532464221111625424261153121431156222646411"   // 40× jednička
        assertNull(DiceCheck.unevenWarning(skewed.take(98)))          // ještě není dost hodů
        assertNull(DiceCheck.unevenWarning("1".repeat(99)))           // to odmítá už problem()
        assertNull(DiceCheck.unevenWarning("123456".repeat(17)))      // dokonale rovnoměrné, ale vzorec → problem()
        assertNotNull(DiceCheck.problem("123456".repeat(17)))
    }

    /** Kontrola č. 21, nález 1: dvě čísla nepravidelně a jednou třetí – to nesmí jít „ponechat“. */
    @Test fun twoValuesPlusOneOddRollIsStillRefused() {
        for (seed in 1..200) {
            val r = Random(seed)
            val rolls = (1..98).map { if (r.nextBoolean()) '1' else '2' }.joinToString("") + "3"
            assertNotNull(rolls.take(20), DiceCheck.problem(rolls))
            assertNull(DiceCheck.unevenWarning(rolls))
        }
    }

    @Test fun honestRollsRarelyWarn() {
        val rnd = SecureRandom().let { s -> Random(s.nextLong()) }
        val warned = (1..5000).count { DiceCheck.unevenWarning(random(99, rnd)) != null }
        // Očekávání kolem 0,1 %; tolerance na náhodu.
        assertTrue("varováno $warned z 5000", warned < 30)
    }

    @Test fun acceptsAlmostAllHonestRolls() {
        val rnd = SecureRandom().let { s -> Random(s.nextLong()) }
        val rejected = (1..5000).count { DiceCheck.problem(random(99, rnd)) != null }
        // Očekávání kolem 0,2 %; tolerance na náhodu.
        assertTrue("odmítnuto $rejected z 5000", rejected < 40)
    }

    @Test fun shortInputIsNotJudged() {
        assertNull(DiceCheck.problem("11111111111"))
        assertEquals(8, DiceCheck.stats("12" + "3".repeat(8) + "45").longestRun)
    }
}
