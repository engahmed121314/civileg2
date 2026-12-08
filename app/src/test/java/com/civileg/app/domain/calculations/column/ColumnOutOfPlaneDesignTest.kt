package com.civileg.app.domain.calculations.column

import com.civileg.app.domain.calculations.testCalculatorEngine
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.ColumnBracing
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.SlendernessClass
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/**
 * The standalone columns page, through designColumn: the in-plane side is the depth, the out-of-plane side is the width
 * and its effective length is the one that was DECLARED, and a direction that was never entered holds no verdict and
 * names the field it needs.
 */
class ColumnOutOfPlaneDesignTest {

    // ── the page, through designColumn ─────────────────────────────────────────────────────────────────────────────

    private val engine = testCalculatorEngine()

    private fun design(
        width: Double = 400.0,
        depth: Double = 600.0,
        code: DesignCode = DesignCode.ECP,
        pu: Double = 1500.0,
        outHe: Double? = null,
        outBracing: ColumnBracing? = null,
        bracing: ColumnBracing? = ColumnBracing.Braced,
        inclinationDeg: Double = 0.0,
        circular: Boolean = false
    ): CalculatorEngine.ColumnResult = engine.designColumn(
        width = width, depth = depth, pu = pu, fcu = 30.0, fy = 420.0, code = code,
        isCircular = circular, clearHeight = 3000.0, bracing = bracing, alpha1 = 1.0, alpha2 = 1.0,
        inclinationDeg = inclinationDeg,
        outOfPlaneHeMm = outHe, outOfPlaneBracing = outBracing
    )

    /**
     * The in-plane side is the depth, the dimension the P-M diagram bends about: 400x600 braced with alpha 1/1 gives
     * He = 2400 mm and lambda = 4.0, and the same section turned through 90 degrees gives 6.0. The old min(width, depth)
     * gave 6.0 for both, so the second of these two numbers was the same for a section and its rotation.
     */
    @Test
    fun theInPlaneSideIsTheDepth() {
        val a = design(width = 400.0, depth = 600.0)
        assertEquals(2400.0, a.slendernessEffectiveLengthMm, 1e-6)
        assertEquals(4.0, a.slenderness, 1e-9)

        val b = design(width = 600.0, depth = 400.0)
        assertEquals(2400.0, b.slendernessEffectiveLengthMm, 1e-6)
        assertEquals(6.0, b.slenderness, 1e-9)
    }

    /** He_b blank: the direction was not checked, the result says which field is missing, and it carries no pass. */
    @Test
    fun aMissingLengthHoldsTheVerdictAndNamesTheField() {
        val r = design(outHe = null, outBracing = ColumnBracing.Braced)
        assertFalse(r.outOfPlaneAssessed)
        assertEquals(ColumnSlendernessInputs.KEY_OUT_OF_PLANE_HE, r.outOfPlaneNotAssessedInputs)
        assertNull(r.outOfPlaneClass)
        assertFalse(r.isSafe)
        // The in-plane numbers are still issued: the design is not withheld, only the verdict.
        assertEquals(4.0, r.slenderness, 1e-9)
        assertTrue(r.safetyChecks.any { it.name == "Slenderness" })
        assertFalse(r.safetyChecks.any { it.name == "Slenderness out of plane" })
    }

    /** He_b declared and short: the second direction has its own number, limit and band, and the verdict stands. */
    @Test
    fun aDeclaredShortDirectionIsCheckedOnItsOwnRow() {
        val r = design(outHe = 3000.0, outBracing = ColumnBracing.Braced)
        assertTrue(r.outOfPlaneAssessed)
        assertEquals(3000.0, r.outOfPlaneEffectiveLengthMm, 1e-6)
        assertEquals(7.5, r.lambdaOutOfPlane, 1e-9)
        assertEquals(15.0, r.outOfPlaneShortLimit, 0.0)
        assertEquals(30.0, r.outOfPlaneMaxLimit, 0.0)
        assertEquals(SlendernessClass.Short, r.outOfPlaneClass)
        assertFalse(r.outOfPlaneSlender)
        val row = r.safetyChecks.first { it.name == "Slenderness out of plane" }
        assertEquals(7.5, row.value, 1e-9)
        assertEquals(15.0, row.limit, 0.0)
        assertTrue(row.isSafe)
        // Both directions are on the sheet, each with its own number.
        assertTrue(r.safetyChecks.any { it.name == "Slenderness" })
        assertTrue(r.isSafe)
    }

    /** A slender second direction is not designed on this page, so the result carries no pass even though the in-plane
     *  direction is short. */
    @Test
    fun aSlenderSecondDirectionFailsTheVerdict() {
        val r = design(outHe = 7000.0, outBracing = ColumnBracing.Braced)
        assertTrue(r.outOfPlaneAssessed)
        assertEquals(17.5, r.lambdaOutOfPlane, 1e-9)
        assertEquals(SlendernessClass.Slender, r.outOfPlaneClass)
        assertTrue(r.outOfPlaneSlender)
        assertFalse(r.isSafe)
        assertFalse(r.safetyChecks.first { it.name == "Slenderness out of plane" }.isSafe)
    }

    /** Under ECP the Table pair needs the minor-axis bracing condition too: the length alone is not enough. */
    @Test
    fun ecpNeedsTheMinorAxisBracing() {
        val r = design(outHe = 3000.0, outBracing = null)
        assertFalse(r.outOfPlaneAssessed)
        assertEquals(ColumnSlendernessInputs.KEY_OUT_OF_PLANE_BRACING, r.outOfPlaneNotAssessedInputs)
        assertFalse(r.isSafe)
    }

    /** ACI and SBC compare with 22 whatever the bracing, so the length alone is the whole input there. */
    @Test
    fun aciAndSbcNeedOnlyTheLength() {
        for (code in listOf(DesignCode.ACI, DesignCode.SBC)) {
            val r = design(code = code, outHe = 3000.0, outBracing = null, bracing = null)
            assertTrue(r.outOfPlaneAssessed)
            assertEquals(22.0, r.outOfPlaneShortLimit, 0.0)
            // 3000/(400/root12) = 25.98 is above 22: the direction is slender and this page does not design it.
            assertTrue(abs(r.lambdaOutOfPlane - 25.98) < 0.01)
            assertTrue(r.outOfPlaneSlender)
            assertFalse(r.isSafe)
            // In plane the depth is 600, so the same 3000 mm gives 17.32, under 22.
            assertTrue(abs(r.slenderness - 17.32) < 0.01)
        }
    }

    /** 6-4-1 (ج): below 0.04 fcu Ac the Tables do not apply, so a blank He_b does not hold the verdict. */
    @Test
    fun theLowAxialExemptionDoesNotHoldTheVerdict() {
        val blank = design(pu = 100.0, outHe = null, outBracing = ColumnBracing.Braced)
        val declared = design(pu = 100.0, outHe = 3000.0, outBracing = ColumnBracing.Braced)
        assertFalse(blank.outOfPlaneAssessed)
        // The exemption is the only difference the gate could see: with it, the missing length changes nothing.
        assertEquals(declared.isSafe, blank.isSafe)
    }

    /** An inclined member: the declared He_b is used as declared, while the in-plane He follows the axis length. */
    @Test
    fun anInclinedMemberKeepsTheDeclaredLength() {
        val r = design(inclinationDeg = 15.0, outHe = 3000.0, outBracing = ColumnBracing.Braced)
        assertEquals(7.5, r.lambdaOutOfPlane, 1e-9)
        // He in plane = 0.8 x (3000 / cos 15) = 2484.66 mm, over the 600 depth = 4.14. The axis length is not carried
        // into the other direction.
        assertEquals(4.14, r.slenderness, 0.01)
        assertTrue(r.axisLengthMm > 3000.0)
    }
}
