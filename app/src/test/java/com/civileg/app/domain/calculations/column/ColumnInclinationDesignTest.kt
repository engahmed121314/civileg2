package com.civileg.app.domain.calculations.column

import com.civileg.app.domain.calculations.ecp.EcpColumnRules
import com.civileg.app.domain.calculations.testCalculatorEngine
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.ColumnBracing
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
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
}
