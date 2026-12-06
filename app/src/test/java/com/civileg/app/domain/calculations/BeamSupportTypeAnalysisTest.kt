package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.utils.CalculatorEngine.SupportType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Every support type the app offers gets its own answer, and a propped cantilever's midspan moment is the
 * exact one.
 *
 * The analysis used to end in an `else` that returned simply-supported values, so a support type with no
 * branch was analysed as simply supported and reported as if it had been analysed. Roller-hinged is such a
 * type, and its numbers happened to be right - a roller is a vertical restraint - which is exactly what
 * made the silence dangerous: the next type added would have looked analysed too.
 *
 * The propped cantilever's midspan moment was `maxMomentPos * 0.85`, an app factor: the exact value with
 * R_left = 5wL/8 and M_fixed = wL^2/8 is M(L/2) = 5wL^2/16 - wL^2/8 - wL^2/8 = wL^2/16.
 */
class BeamSupportTypeAnalysisTest {

    private val span = 6.0
    private val wu = 20.0

    @Test
    fun `every support type the app offers is analysed`() {
        for (type in SupportType.values()) {
            val r = BeamDesignEngine.analyzeBeam(span, wu, type.name)
            assertTrue("${type.name} must produce a positive max moment", r.maxMoment > 0.0)
        }
    }

    @Test
    fun `an unknown support type is refused rather than analysed as simply supported`() {
        val e = assertThrows(IllegalArgumentException::class.java) {
            BeamDesignEngine.analyzeBeam(span, wu, "SOMETHING_NEW")
        }
        assertTrue(e.message!!.contains("SOMETHING_NEW"))
    }

    @Test
    fun `a roller-hinged span is the simply-supported case, and says so by matching it`() {
        val roller = BeamDesignEngine.analyzeBeam(span, wu, SupportType.ROLLER_HINGED.name)
        val hinged = BeamDesignEngine.analyzeBeam(span, wu, SupportType.HINGED_HINGED.name)
        assertEquals(hinged.maxMoment, roller.maxMoment, 1e-9)
        assertEquals(hinged.maxShear, roller.maxShear, 1e-9)
        assertEquals(wu * span * span / 8.0, roller.maxMoment, 1e-9)
    }

    @Test
    fun `the propped cantilever midspan moment is wL2 over 16, not a factor on the maximum`() {
        val r = BeamDesignEngine.analyzeBeam(span, wu, SupportType.FIXED_HINGED.name)
        assertEquals(wu * span * span / 16.0, r.midspanMoment, 1e-9)
        assertEquals(9.0 * wu * span * span / 128.0, r.maxMomentPos, 1e-9)
        // The two are different quantities. The old factor printed 0.85 x 9wL^2/128 = 0.0598 wL^2 where
        // the midspan moment is wL^2/16 = 0.0625 wL^2, about 4.4% low, so the check is that they differ.
        assertTrue(
            "midspan and maximum positive moment must not be the same quantity",
            r.midspanMoment - 0.85 * r.maxMomentPos > 0.03 * r.midspanMoment
        )
    }

    @Test
    fun `the cantilever midspan moment is wL2 over 8`() {
        val r = BeamDesignEngine.analyzeBeam(span, wu, SupportType.CANTILEVER.name)
        assertEquals(wu * span * span / 8.0, r.midspanMoment, 1e-9)
        assertEquals(wu * span * span / 2.0, r.maxMoment, 1e-9)
    }
}
