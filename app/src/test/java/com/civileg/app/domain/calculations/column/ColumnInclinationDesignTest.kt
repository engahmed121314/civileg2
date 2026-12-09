package com.civileg.app.domain.calculations.column

import com.civileg.app.domain.calculations.ecp.EcpColumnRules
import com.civileg.app.domain.calculations.testCalculatorEngine
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.ColumnBracing
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin

/**
 * The inclination input as designColumn takes it: the page enters a VERTICAL load and a VERTICAL clear height, and the
 * engine resolves both onto the member axis. theta = 0 must leave every number exactly as it was before this input.
 */
class ColumnInclinationDesignTest {

    private val engine = testCalculatorEngine()

    private fun design(
        pu: Double = 1500.0,
        clearHeight: Double = 3000.0,
        inclinationDeg: Double = 0.0,
        leanAgainstH: Boolean = false
    ): CalculatorEngine.ColumnResult = engine.designColumn(
        width = 400.0, depth = 400.0, pu = pu, fcu = 30.0, fy = 420.0, code = DesignCode.ECP,
        isCircular = true, clearHeight = clearHeight,
        bracing = ColumnBracing.Braced, alpha1 = 1.0, alpha2 = 1.0,
        inclinationDeg = inclinationDeg, leanAgainstH = leanAgainstH
    )

    private fun selfWeightKn(axisLengthMm: Double): Double =
        25.0 * Math.PI * 400.0 * 400.0 / 4.0 * axisLengthMm / 1e9


    private fun designRect(
        pu: Double = 1500.0,
        clearHeight: Double = 3000.0,
        inclinationDeg: Double = 0.0,
        horizontalKn: Double = 0.0
    ): CalculatorEngine.ColumnResult = engine.designColumn(
        width = 300.0, depth = 600.0, pu = pu, fcu = 30.0, fy = 420.0, code = DesignCode.ECP,
        isCircular = false, clearHeight = clearHeight,
        bracing = ColumnBracing.Braced, alpha1 = 1.0, alpha2 = 1.0,
        inclinationDeg = inclinationDeg, horizontalKn = horizontalKn
    )

    private fun selfWeightRectKn(axisLengthMm: Double): Double = 25.0 * 300.0 * 600.0 * axisLengthMm / 1e9

    @Test
    fun aVerticalColumnWithNoHorizontalForceIsUnchanged() {
        val r = designRect()
        assertEquals(0.0, r.shearOnAxisKn, 0.0)
        assertEquals(0.0, r.horizontalKn, 0.0)
        assertTrue("nothing to design without a shear", r.shearDesign == null)
    }

    @Test
    fun aVerticalColumnWithAHorizontalForceDesignsThatShear() {
        val r = designRect(horizontalKn = 200.0)
        assertEquals(0.0, r.inclinationDeg, 0.0)
        assertEquals(200.0, r.shearOnAxisKn, 1e-9)
        assertTrue("a vertical column with a horizontal force must design its shear", r.shearDesign != null)
        assertEquals(200.0, r.shearDesign!!.shearKn, 1e-9)
    }

    @Test
    fun anInclinedColumnPutsTheHorizontalComponentOnTheSectionToo() {
        val theta = Math.toRadians(10.0)
        val r = designRect(inclinationDeg = 10.0, horizontalKn = 200.0)
        assertEquals(200.0 * cos(theta) + 1500.0 * sin(theta), r.shearOnAxisKn, 1e-6)
        assertEquals(
            1500.0 * cos(theta) - 200.0 * sin(theta) + 1.4 * selfWeightRectKn(3000.0 / cos(theta)),
            r.appliedAxial, 1e-6
        )
    }

    @Test
    fun aVerticalColumnCarriesNoShearDesign() {
        assertTrue("a vertical column has no shear to design", designRect().shearDesign == null)
    }

    @Test
    fun aCircularInclinedColumnIsLeftAsReported() {
        // 4-2-2-1 forms q = Q/(b·d) from a rectangular b and d; no circular equivalent is derived, so the shear is
        // reported and marked as not designed rather than designed against a section shape the clause does not describe.
        assertTrue(design(inclinationDeg = 10.0).shearDesign == null)
    }

    @Test
    fun anInclinedRectangularColumnDesignsTheShearItReports() {
        val r = designRect(inclinationDeg = 10.0)
        val shear = r.shearDesign
        assertTrue("an inclined ECP rectangular column must carry a shear design", shear != null)
        shear!!
        assertEquals("the designed force is the reported force", r.shearOnAxisKn, shear.shearKn, 1e-9)
        // The axial factor is the code's own: 1 + 0.07 (Pu/Ac), capped at 1.5 by Eq [4-31].
        val expectedDelta = minOf(1.5, 1.0 + 0.07 * r.appliedAxial * 1000.0 / (300.0 * 600.0))
        assertEquals(expectedDelta, shear.deltaC, 1e-9)
        // Eq [4-30] q_cu,cracked = 0.12 sqrt(fcu/gamma_c) = 0.12 x sqrt(30/1.5) = 0.12 x 4.472 = 0.5367 MPa,
        // and Eq [4-31] multiplies it by delta_c = 1.5 at this axial load: q_cu = 0.8050 MPa.
        assertEquals(0.5367, shear.qCuCracked, 1e-4)
        assertEquals(0.8050, shear.qCu, 1e-4)
        assertTrue("q_u must be positive for a positive shear", shear.qU > 0.0)
        assertTrue("the minimum ratio is always required", shear.requiredSteelPerSpacingMm2PerMm > 0.0)
    }

    @Test
    fun aSteeperColumnDesignsAHigherShearStress() {
        val ten = designRect(inclinationDeg = 10.0).shearDesign!!
        val twenty = designRect(inclinationDeg = 20.0).shearDesign!!
        assertTrue("q_u must rise with the inclination", twenty.qU > ten.qU)
    }

    @Test
    fun aVerticalColumnIsUnchanged() {
        val r = design()
        assertEquals(0.0, r.inclinationDeg, 0.0)
        assertEquals(0.0, r.axisLengthMm, 0.0)
        assertEquals(0.0, r.shearOnAxisKn, 0.0)
        // Pu plus the factored self-weight of the 3000 mm member, exactly as before the input existed.
        assertEquals(1500.0 + 1.4 * selfWeightKn(3000.0), r.appliedAxial, 1e-6)
    }

    @Test
    fun tenDegreesResolvesTheLoadAndLengthensTheMember() {
        val theta = Math.toRadians(10.0)
        val r = design(inclinationDeg = 10.0)
        val axis = 3000.0 / cos(theta)
        assertEquals(10.0, r.inclinationDeg, 1e-9)
        assertEquals(axis, r.axisLengthMm, 1e-6)
        // N = Nv cos(theta) on the axis, plus the factored self-weight of the LONGER member.
        assertEquals(1500.0 * cos(theta) + 1.4 * selfWeightKn(axis), r.appliedAxial, 1e-6)
        // The vertical load alone puts Nv sin(theta) of shear on the section.
        assertEquals(1500.0 * sin(theta), r.shearOnAxisKn, 1e-6)
    }

    @Test
    fun theLeanDirectionChangesOnlyTheSignOfTheShear() {
        val withH = design(inclinationDeg = 10.0, leanAgainstH = false)
        val againstH = design(inclinationDeg = 10.0, leanAgainstH = true)
        assertEquals(withH.shearOnAxisKn, againstH.shearOnAxisKn, 1e-9)
        assertEquals(withH.appliedAxial, againstH.appliedAxial, 1e-9)
    }

    @Test
    fun hoIsTakenAlongTheAxis() {
        val theta = Math.toRadians(10.0)
        val axis = 3000.0 / cos(theta)
        val r = design(inclinationDeg = 10.0)
        // The slenderness effective length is built from the member length, not from the vertical clear height.
        assertEquals(EcpColumnRules.effectiveLengthBraced(axis, 1.0, 1.0), r.slendernessEffectiveLengthMm, 1e-6)
        assertTrue(r.warnings.any { it.contains("Inclined column") && it.contains("along the axis") })
    }

    @Test(expected = IllegalArgumentException::class)
    fun ninetyDegreesIsRefused() {
        design(inclinationDeg = 90.0)
    }

    @Test
    fun anInclinedRectangularColumnCarriesItsEndDetailing() {
        val theta = Math.toRadians(10.0)
        val r = designRect(inclinationDeg = 10.0)
        val d = r.detailing
        assertTrue("an inclined ECP rectangular column must carry its detailing", d != null)
        val axis = 3000.0 / cos(theta)
        // L0 = the largest of Ho/6, the larger section side (600 mm here) and 500 mm; the axis length is 3046.3 mm, so
        // Ho/6 = 507.7 mm and the section side governs.
        assertEquals(maxOf(axis / 6.0, 600.0, 500.0), d!!.criticalLengthMm, 1e-9)
        assertEquals(InclinedColumnDetailing.CriticalBasis.SECTION_SIDE, d.criticalBasis)
        // 6-8-2-2-6(a): the first tie sits half the critical-region spacing from the face, and that spacing is
        // itself capped at 150 mm, so the first tie is at most 75 mm in. The bar and tie sizes behind the exact
        // half spacing are the engine's, so this pins the clause bound rather than a number of its own.
        assertTrue("first tie ${d.firstTieFromFaceMm} mm must be inside 0..75",
            d.firstTieFromFaceMm > 0.0 && d.firstTieFromFaceMm <= 75.0 + 1e-9)
        assertTrue("so never exceeds 150 mm", d.tieSpacingCriticalMm <= 150.0 + 1e-9)
        assertTrue("elsewhere never exceeds 200 mm", d.tieSpacingElsewhereMm <= 200.0 + 1e-9)
        assertFalse("an inclined column carries no lap splice", d.lapSplicesPermitted)
    }

    @Test
    fun aVerticalColumnAndACircularOneCarryNoInclinedDetailing() {
        assertTrue("a vertical column's detailing is not this object's", designRect().detailing == null)
        assertTrue("a circular section is left out, as its shear is", design(inclinationDeg = 10.0).detailing == null)
    }

    @Test
    fun changingAnInputMovesEveryRowThatDependsOnItAndNoOther() {
        // Inclination: a steeper member carries more shear from the same vertical load, is longer along its axis, and its
        // critical length can only grow with the axis. Nothing else is asserted here; this is the row-level check that the
        // input reaches the design.
        val ten = designRect(inclinationDeg = 10.0)
        val twenty = designRect(inclinationDeg = 20.0)
        assertTrue("a steeper member carries more shear", twenty.shearOnAxisKn > ten.shearOnAxisKn)
        assertTrue("and it is longer along its axis", twenty.axisLengthMm > ten.axisLengthMm)
        assertTrue(
            "L0 grows with the axis when Ho/6 governs, never shrinks",
            twenty.detailing!!.criticalLengthMm >= ten.detailing!!.criticalLengthMm - 1e-9
        )

        // A horizontal force at the top changes the shear the section is designed for, and must not touch the detailing,
        // which depends on the geometry and the section alone.
        val withH = designRect(inclinationDeg = 10.0, horizontalKn = 200.0)
        val without = designRect(inclinationDeg = 10.0)
        assertEquals(200.0 * cos(Math.toRadians(10.0)), withH.shearDesign!!.shearKn - without.shearDesign!!.shearKn, 1e-6)
        assertEquals(without.detailing!!.criticalLengthMm, withH.detailing!!.criticalLengthMm, 1e-9)
        assertEquals(without.detailing!!.tieSpacingCriticalMm, withH.detailing!!.tieSpacingCriticalMm, 1e-9)
    }
}
