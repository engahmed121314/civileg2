package com.civileg.app.domain.calculations.beam

import com.civileg.app.domain.calculations.aci.ACIAdvancedBeam
import com.civileg.app.domain.calculations.sbc.SBCAdvancedBeam
import com.civileg.app.domain.entities.BeamSectionType
import com.civileg.app.domain.entities.BeamType
import com.civileg.app.domain.entities.LoadCombination
import com.civileg.app.domain.entities.ReinforcementResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt

/**
 * A section whose demand has no singly reinforced solution must not print its minimum steel as the required area.
 *
 * The row that carries the capped area is not "As required" any more: it is the section's singly reinforced limit, and
 * the demand and the limit moment are printed beside it. The arithmetic below is unchanged - it was always right; the
 * label over it was the thing that named a requirement where the number is a limit.
 *
 * 300 x 300, 6 m span, fcu 30, fy 420, dead 25, live 15 is the case that printed 238 mm2 beside a utilization of
 * 1.97: 238 mm2 is the minimum steel of that section, and a minimum printed beside a failing utilization is a number
 * an engineer can carry onto a sheet. The demand is past the peak of the section's moment-steel curve, so no tension
 * steel carries it; the result now says so, flags compression steel, and carries the capped area instead.
 *
 * The expected areas are derived here from the formulas and the effective depths the two engines pass, not read
 * back from the result: SBC uses d = h - 40 cover - 10 stirrup - 12 half bar, ACI uses h - 40 - 10 - 8.
 */
class MinimumSteelOnAnUndesignableSectionTest {

    private val fc = 0.8 * 30.0
    private val fy = 420.0
    private val b = 300.0
    private val h = 300.0

    private fun sbc(): ReinforcementResult = SBCAdvancedBeam().designBeam(
        BeamType.SimplySupported(6.0), BeamSectionType.RECTANGULAR,
        fcu = 30.0, fy = fy, deadLoad = 25.0, liveLoad = 15.0,
        width = b, depth = h, inventory = null, loadCombination = LoadCombination.DEAD_LIVE
    ).flexureResult

    private fun aci(): ReinforcementResult = ACIAdvancedBeam().designBeam(
        BeamType.SimplySupported(6.0), BeamSectionType.RECTANGULAR,
        fcu = 30.0, fy = fy, deadLoad = 25.0, liveLoad = 15.0,
        width = b, depth = h, inventory = null, loadCombination = LoadCombination.DEAD_LIVE
    ).flexureResult

    private fun minSteel(d: Double) = max(0.25 * sqrt(fc) / fy, 1.4 / fy) * b * d

    /** The most tension steel a singly reinforced section may use and stay tension-controlled. */
    private fun cappedSteel(d: Double) = 0.85 * 0.85 * (fc / fy) * 0.375 * b * d

    @Test
    fun sbcDoesNotPrintTheMinimumAreaOnASectionItCannotDesign() {
        val r = sbc()
        val d = 238.0   // 300 - 40 cover - 10 stirrup - 12 half bar, the depth SBCAdvancedBeam passes
        assertFalse("a section that cannot be designed is not safe", r.isSafe)
        assertTrue("the result must say compression steel is required", r.compressionSteelRequired)
        assertNotNull("the demand must travel with the limit area", r.demandMomentKnm)
        assertNotNull("the limit moment must travel with the limit area", r.limitMomentKnm)
        assertTrue(
            "the demand must be past the limit this row prints",
            r.demandMomentKnm!! > r.limitMomentKnm!!
        )
        assertTrue("the utilization must read above 1", r.utilizationRatio > 1.0)
        assertTrue(
            "The printed area ${r.astRequired} mm2 must not be the minimum area ${minSteel(d)} mm2 of a section it cannot design",
            abs(r.astRequired - minSteel(d)) > minSteel(d) * 0.01
        )
        assertEquals(
            "The printed area is the singly reinforced limit, not the demand and not the minimum",
            cappedSteel(d), r.astRequired, cappedSteel(d) * 0.05
        )
        assertTrue("the result must say the section cannot be designed", r.warnings.any { it.contains("cannot be designed") })
        assertFalse(
            "the minimum-steel note must not be on this result",
            r.codeNotes.any { it.contains("التسليح الأدنى مطبق") }
        )
    }

    @Test
    fun aciDoesNotPrintTheMinimumAreaOnASectionItCannotDesign() {
        val r = aci()
        val d = 242.0   // 300 - 40 cover - 10 stirrup - 8 half of the estimated 16 mm bar
        assertFalse("a section that cannot be designed is not safe", r.isSafe)
        assertTrue("the result must say compression steel is required", r.compressionSteelRequired)
        assertNotNull("the demand must travel with the limit area", r.demandMomentKnm)
        assertNotNull("the limit moment must travel with the limit area", r.limitMomentKnm)
        assertTrue(
            "the demand must be past the limit this row prints",
            r.demandMomentKnm!! > r.limitMomentKnm!!
        )
        assertTrue("the utilization must read above 1", r.utilizationRatio > 1.0)
        assertTrue(
            "The printed area ${r.astRequired} mm2 must not be the minimum area ${minSteel(d)} mm2 of a section it cannot design",
            abs(r.astRequired - minSteel(d)) > minSteel(d) * 0.01
        )
        assertEquals(
            "The printed area is the singly reinforced limit, not the demand and not the minimum",
            cappedSteel(d), r.astRequired, cappedSteel(d) * 0.05
        )
        assertTrue("the result must say the section cannot be designed", r.warnings.any { it.contains("cannot be designed") })
        assertFalse(
            "the minimum-steel warning must not be on this result",
            r.warnings.any { it.startsWith("Minimum reinforcement applied") }
        )
    }
}
