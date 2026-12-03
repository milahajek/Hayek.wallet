package io.github.milahajek.hayek

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Texty „urychleno“ a rada k poplatku v detailu nepotvrzené odeslané transakce (verze 1.29.0). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class UrychlenoTest {
    private val ctx: Application = ApplicationProvider.getApplicationContext()
    private val est = FeeEstimates(fast = 12, normal = 6, slow = 2)

    @After fun resetLang() = Lang.set(ctx, "auto")

    @Test fun suffixOnlyForPending() {
        Lang.set(ctx, "cs")
        assertEquals(" · urychleno", pendingSuffix(canBump = true, bumped = true))
        assertEquals(" · urychleno", pendingSuffix(canBump = false, bumped = true))
        assertEquals(" · lze urychlit", pendingSuffix(canBump = true, bumped = false))
        assertEquals("", pendingSuffix(canBump = false, bumped = false))
        Lang.set(ctx, "en")
        assertEquals(" · sped up", pendingSuffix(canBump = true, bumped = true))
        assertEquals(" · can be sped up", pendingSuffix(canBump = true, bumped = false))
    }

    @Test fun adviceLowFee() {
        val a = feeAdvice(2, est)!!
        assertFalse(a.enough)
        Lang.set(ctx, "cs")
        assertEquals("Poplatek je nižší než aktuální doporučení (12 sat/vB), urychlení může pomoct.", a.text())
        assertEquals("Doporučení sítě pro rychlé potvrzení: 12 sat/vB", a.recommendation())
        Lang.set(ctx, "en")
        assertEquals("The fee is lower than the current recommendation (12 sat/vB), speeding up may help.", a.text())
        assertEquals("Network recommendation for fast confirmation: 12 sat/vB", a.recommendation())
    }

    @Test fun adviceEnough() {
        val a = feeAdvice(14, est)!!
        assertTrue(a.enough)
        Lang.set(ctx, "cs")
        assertEquals("Poplatek stačí na rychlé potvrzení, urychlovat není potřeba.", a.text())
        Lang.set(ctx, "en")
        assertEquals("The fee is enough for fast confirmation, no need to speed it up.", a.text())
    }

    @Test fun adviceEqualIsEnough() {
        assertTrue(feeAdvice(12, est)!!.enough)
        assertFalse(feeAdvice(11, est)!!.enough)
    }

    @Test fun adviceNeedsBothValues() {
        assertNull(feeAdvice(null, est))
        assertNull(feeAdvice(5, null))
    }

    // WalletCore.feeEstimates() při chybějícím odhadu ze serveru (-1) dosadí 1/1/1 – to není doporučení sítě.
    @Test fun adviceHiddenWhenServerHasNoEstimate() {
        assertNull(feeAdvice(5, FeeEstimates(1, 1, 1)))
        assertNotNull(feeAdvice(5, FeeEstimates(2, 1, 1)))
    }

    private val pending = TxItem("a".repeat(64), -40_281, 281, false, null, 1, feeRate = 2, canBump = true)

    @Test fun adviceOnlyForPendingOutgoingWithoutChild() {
        assertNotNull(txFeeAdvice(pending, est))
        assertNull(txFeeAdvice(pending.copy(confirmed = true, height = 5), est))
        assertNull(txFeeAdvice(pending.copy(deltaSat = 40_000), est))
        // Na platbu navazuje další (CPFP): sazba samotné platby není sazba celku, rada by mohla lhát.
        assertNull(txFeeAdvice(pending.copy(hasChild = true), est))
    }
}
