package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.ecp.ECPBeam
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.BarLocation
import com.civileg.app.domain.entities.CoatingType
import com.civileg.app.domain.entities.DesignCode
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The beam sheet had no development length on it: the bars are drawn cover to cover and the number the engine already
 * computes reached the sheet in no form, so a detailer had no termination point to follow. The result now carries it, and
 * the sheet prints it.
 *
 * What is pinned here is that the number on the result is the code's own Ld for that bar and not a second rule: it is
 * compared against the engine's calculateDevelopmentLength called directly, for the same diameter, location and coating.
 */
class BeamDevelopmentLengthOnResultTest {
    private val engine = CalculatorEngine(mockk(relaxed = true))

    @Test
    fun theResultCarriesTheCodesOwnDevelopmentLengthForTheBottomBar() {
        val r = engine.designBeam(
            width = 300.0, height = 700.0, span = 4.5, fcu = 30.0, fy = 420.0,
            deadLoad = 50.0, liveLoad = 40.0, preferredDiameter = 16,
            code = DesignCode.ECP, supportType = CalculatorEngine.SupportType.HINGED_HINGED
        )
        val expected = ECPBeam().calculateDevelopmentLength(
            r.reinforcementBottom.diameter.toDouble(), 420.0, 30.0, BarLocation.BOTTOM, CoatingType.UNCOATED
        )
        assertTrue("a designed row must carry an Ld", r.developmentLengthMm > 0.0)
        assertEquals(expected, r.developmentLengthMm, 1e-9)
    }

    @Test
    fun aRefusedRowCarriesNoDevelopmentLength() {
        // 300 x 300 over 9 m at this load is past the singly reinforced limit, so the row is refused with no bar
        // diameter; an Ld computed for a bar that was never placed would be a number for a section that does not exist.
        val r = engine.designBeam(
            width = 300.0, height = 300.0, span = 9.0, fcu = 30.0, fy = 420.0,
            deadLoad = 50.0, liveLoad = 40.0, preferredDiameter = 16,
            code = DesignCode.ECP, supportType = CalculatorEngine.SupportType.HINGED_HINGED
        )
        assertEquals(0.0, r.reinforcementBottom.diameter.toDouble(), 1e-9)
        assertEquals(0.0, r.developmentLengthMm, 1e-9)
    }
}
