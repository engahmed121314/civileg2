package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.entities.DesignCode
import io.mockk.mockk
import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The second-order magnifier for a circular column, formed on the circle.
 *
 * EI is (0.2 Ec Ig + Es Ise) / (1 + beta_dns) (ACI 318M-14 6.6.4.4.4b; SBC 304-CR-18 the same clause). Both second
 * moments used to be an equal-area square's: Ig = b h^3 / 12 with b = h = D sqrt(pi/4), and Ise from two faces at d'
 * and d. The square's Ig is 4.7 per cent above pi D^4 / 64 and its Ise 43.9 per cent above As rs^2 / 2, so EI was
 * overstated, Pc overstated with it and the magnifier understated: a slender circular column's design moment was too
 * small. This file pins the magnifier to the circle's own second moments and pins that it is no longer the square's.
 */
class CircularColumnMagnifierTest {

    // CalculatorEngine takes a SettingsManager; a relaxed mock is what the rest of this package constructs
    // (CalculatorEngineInputGuardTest:20, ColumnDesignEntryTest:24).
    private val engine = CalculatorEngine(mockk(relaxed = true))

    private val diameterMm = 400.0
    private val fcu = 30.0
    private val steelMm2 = 2513.0        // 8 T20
    private val clearHeightMm = 4000.0
    private val puKn = 800.0

    private fun magnifier(): Double = engine.columnMomentMagnifier(
        DesignCode.ACI, puKn, clearHeightMm, fcu, diameterMm, diameterMm, steelMm2, true
    )

    /** The magnifier formed on the circle's own Ig = pi D^4 / 64 and Ise = As rs^2 / 2. */
    private fun onTheCircle(): Double {
        val ig = PI * diameterMm.pow(4) / 64.0
        val rs = diameterMm / 2.0 - (40.0 + 10.0)
        val ise = steelMm2 * rs * rs / 2.0
        val ec = 4700.0 * sqrt(0.8 * fcu)
        val ei = (0.2 * ec * ig + 200000.0 * ise) / 2.0
        val pcKn = PI * PI * ei / (clearHeightMm * clearHeightMm) / 1000.0
        return 1.0 / (1.0 - puKn / (0.75 * pcKn))
    }

    /** The magnifier as it was formed before this fix: on a square of equal area. */
    private fun onTheSquare(): Double {
        val side = diameterMm * sqrt(PI / 4.0)
        val dPrime = 40.0 + 10.0
        val ig = side * side * side * side / 12.0
        val d = side - dPrime
        val ise = steelMm2 * ((d - dPrime) / 2.0) * ((d - dPrime) / 2.0)
        val ec = 4700.0 * sqrt(0.8 * fcu)
        val ei = (0.2 * ec * ig + 200000.0 * ise) / 2.0
        val pcKn = PI * PI * ei / (clearHeightMm * clearHeightMm) / 1000.0
        return 1.0 / (1.0 - puKn / (0.75 * pcKn))
    }

    @Test
    fun `the magnifier is formed on the circle's own second moments`() {
        val expected = onTheCircle()
        // The case has to be slender for the magnifier to be above 1 at all, or the test would pin 1.0 against 1.0.
        assertTrue("the case is slender: delta = $expected must be above 1.02", expected > 1.02)
        assertEquals("the magnifier is formed on the circle", expected, magnifier(), 1e-9)
    }

    @Test
    fun `the magnifier is no longer the equal-area square's`() {
        val circle = magnifier()
        val square = onTheSquare()
        // The square overstates EI, so it understates the magnifier: the fix moves the number up, not down.
        assertTrue("the square's magnifier must be the smaller one: $square against $circle", square < circle)
        assertTrue(
            "and by more than a rounding: ${"%.1f".format((circle / square - 1.0) * 100.0)} per cent",
            circle / square > 1.05
        )
    }
}
