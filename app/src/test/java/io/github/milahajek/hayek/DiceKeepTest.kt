package io.github.milahajek.hayek

import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Nerovnoměrné hody: slova vzniknou až po vědomém „Ponechat hody“ a každá změna hodů souhlas zruší. */
@RunWith(RobolectricTestRunner::class)
class DiceKeepTest {
    private val skewed = "213115126151113311153161161663111512315162511661215161614532464221111625424261153121431156222646411"   // 40× jednička

    private fun type(vm: WalletViewModel, rolls: String) = rolls.forEach { vm.addRoll(it - '0') }

    @Test fun unevenRollsNeedExplicitKeep() {
        assertNotNull(DiceCheck.unevenWarning(skewed))
        val vm = WalletViewModel(ApplicationProvider.getApplicationContext())
        vm.startDice(); type(vm, skewed)
        vm.finishDice()
        assertEquals(Screen.Dice, vm.screen)
        assertNotNull(vm.message)

        vm.keepUnevenRolls()
        vm.undoRoll(); vm.addRoll(skewed.last() - '0')       // změna hodů souhlas ruší
        assertFalse(vm.unevenKept)
        vm.message = null
        vm.finishDice()
        assertEquals(Screen.Dice, vm.screen)

        vm.keepUnevenRolls()
        vm.finishDice()
        assertTrue(vm.screen is Screen.ShowSeed)
        assertEquals("", vm.rolls)
        assertEquals(Seed.fromDice(skewed), (vm.screen as Screen.ShowSeed).words)
    }
}
