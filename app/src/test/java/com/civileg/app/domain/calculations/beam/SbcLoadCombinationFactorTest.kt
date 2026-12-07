package com.civileg.app.domain.calculations.beam

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The SBC dead+live combination, on the beam page path.
 *
 * SBC 304-CR-18 clause 5.3.1 (printed page 30) requires the required strength U to be at least the effects of the
 * factored loads in Table 5.3.1 (printed page 32), whose row for dead plus live is equation (5.3.1b):
 * U = 1.4D + 1.7L + 0.5(Lr or R). Footnote 1 to that table permits 1.2D + 1.6L only where a special inspection
 * professional is employed and approved by the authority having jurisdiction, a condition this app has no input
 * for. The beam page takes a dead load and a live load and no roof live or rain load, so the third term is zero and
 * the factored load is 1.4D + 1.7L.
 *
 * Hand check, D = 20 kN/m, L = 10 kN/m, simply supported span 6.0 m, self-weight excluded so the arithmetic is the
 * clause's alone:
 *   wu = 1.4 x 20 + 1.7 x 10 = 28 + 17 = 45 kN/m
 *   M  = wu L^2 / 8 = 45 x 36 / 8 = 202.5 kN.m
 *   V  = wu L / 2   = 45 x 6 / 2 = 135 kN
 * These expected values are the clause's factors worked by hand. They are not read off the app: under the old
 * 1.2D + 1.6L the same beam is 40 kN/m, 180 kN.m and 120 kN, so this test fails if the factors go back.
 */
class SbcLoadCombinationFactorTest {
    private val engine = CalculatorEngine(mockk(relaxed = true))

    private fun sbcBeam() = engine.designBeam(
        width = 300.0, height = 550.0, span = 6.0, fcu = 30.0, fy = 420.0,
        deadLoad = 20.0, liveLoad = 10.0, preferredDiameter = 16, code = DesignCode.SBC,
        autoIncludeSelfWeight = false
    )

    @Test
    fun `sbc simply supported beam is designed on 1_4D plus 1_7L`() {
        val r = sbcBeam()
        assertEquals(202.5, r.appliedMoment, 1e-6)
        assertEquals(135.0, r.appliedShear, 1e-6)
    }

    @Test
    fun `the result names the combination it was designed for`() {
        val r = sbcBeam()
        assertTrue(
            "the SBC note must name equation (5.3.1b) and its factors",
            r.codeNotes.any { it.contains("5.3.1(b)") && it.contains("1.4D + 1.7L") }
        )
        assertFalse(
            "no note may claim the footnote 1 exception, which this app does not offer",
            r.codeNotes.any { it.contains("1.2D + 1.6L") }
        )
    }
}
