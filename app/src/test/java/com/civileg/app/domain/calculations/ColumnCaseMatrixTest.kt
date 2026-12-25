package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.ColumnBracing
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.cos

/**
 * Every case the columns page can produce, on every code, with the invariants that must hold whatever the code.
 *
 * The page's cases are: square, rectangular, circular, short, slender, inclined, axial only, uniaxial and biaxial. The
 * three codes differ where their codes differ - the slenderness definition, the cover, the steel limits, the biaxial
 * method - and this test does not assert that they agree. It asserts the things that cannot differ: the design completes,
 * a capacity is formed, the geometry the quantities are priced on is the geometry of the member, and a case that carries
 * a moment gets a moment review.
 */
class ColumnCaseMatrixTest {

    private data class Case(
        val name: String,
        val width: Double,
        val depth: Double,
        val heightM: Double,
        val pu: Double,
        val mx: Double = 0.0,
        val my: Double = 0.0,
        val circular: Boolean = false,
        val inclinationDeg: Double = 0.0,
        val expectSlender: Boolean? = null,
        val expectMomentReview: Boolean = true
    )

    private val cases = listOf(
        Case("square short axial only", 400.0, 400.0, 2.0, 1000.0, expectSlender = false),
        Case("rectangular slender", 300.0, 600.0, 4.0, 900.0, expectSlender = true),
        Case("circular", 400.0, 400.0, 3.0, 1000.0, circular = true, expectSlender = null),
        Case("inclined 30 degrees", 400.0, 400.0, 3.0, 600.0, inclinationDeg = 30.0),
        Case("uniaxial moment", 400.0, 400.0, 3.0, 900.0, mx = 100.0),
        Case("biaxial moment", 400.0, 500.0, 3.0, 900.0, mx = 80.0, my = 60.0)
    )

    private fun design(case: Case, code: DesignCode): CalculatorEngine.ColumnResult =
        testCalculatorEngine().designColumn(
            width = case.width, depth = case.depth, pu = case.pu, mx = case.mx, my = case.my,
            fcu = 30.0, fy = 420.0, code = code, isCircular = case.circular,
            clearHeight = case.heightM * 1000.0,
            bracing = ColumnBracing.Braced, alpha1 = 10.0, alpha2 = 10.0,
            inclinationDeg = case.inclinationDeg,
            autoIncludeSelfWeight = false
        )

    @Test
    fun `every case designs on every code and forms the numbers it must form`() {
        for (code in listOf(DesignCode.ECP, DesignCode.ACI, DesignCode.SBC)) {
            for (case in cases) {
                val r = design(case, code)
                val where = "$code / ${case.name}"
                // "Designable" is asserted in the column result's own vocabulary: a design came back carrying steel.
                // The column engine has no refusal path - a section it cannot design comes back unsafe with its
                // numbers formed - so an assertion against a refusal message was asserting something that does not
                // exist. Safety is not asserted here: the matrix deliberately contains overstressed cases.
                assertTrue(
                    "$where: designable - the result carries steel (${r.reinforcementArea} mm2, ${r.reinforcement.numBars} bars)",
                    r.reinforcementArea > 0.0 && r.reinforcement.numBars >= 4
                )
                assertTrue("$where: an axial capacity", r.axialCapacity > 0.0)
                assertTrue("$where: a moment capacity", r.mxCapacity > 0.0 && r.myCapacity > 0.0)
                assertTrue("$where: a volume", r.concreteVolume > 0.0)

                // The member the quantities are priced on: the axis length for an inclined member, the storey height
                // otherwise, and the section's own area.
                val area = if (case.circular) PI * case.width * case.width / 4.0 else case.width * case.depth
                val memberMm = if (case.inclinationDeg > 0.0) {
                    case.heightM * 1000.0 / cos(Math.toRadians(case.inclinationDeg))
                } else case.heightM * 1000.0
                assertEquals("$where: volume is the member's section times its length", area * memberMm / 1e9, r.concreteVolume, 1e-6)

                if (case.expectSlender != null) {
                    assertEquals("$where: the band", case.expectSlender, r.isSlender)
                }
                if (case.expectMomentReview && (case.mx > 0.0 || case.my > 0.0)) {
                    assertTrue(
                        "$where: a moment demand gets a verdict, not a did-not-run row",
                        r.safetyChecks.any { it.name == "Biaxial Moment" && !it.notAssessed }
                    )
                }
            }
        }
    }

    @Test
    fun `a biaxial column on every code is checked, and the check can fail`() {
        // A demand the section cannot carry: the verdict has to move, not stay "did not run".
        for (code in listOf(DesignCode.ECP, DesignCode.ACI, DesignCode.SBC)) {
            val r = testCalculatorEngine().designColumn(
                width = 300.0, depth = 300.0, pu = 900.0, mx = 250.0, my = 250.0,
                fcu = 30.0, fy = 420.0, code = code,
                clearHeight = 2000.0, bracing = ColumnBracing.Braced, alpha1 = 10.0, alpha2 = 10.0,
                autoIncludeSelfWeight = false
            )
            val row = r.safetyChecks.firstOrNull { it.name == "Biaxial Moment" }
            assertTrue("$code: the biaxial row exists", row != null)
            assertTrue("$code: and it ran", row!!.notAssessed.not())
            assertTrue("$code: an overstressed biaxial section is not reported safe", !r.isSafe)
        }
    }
}
