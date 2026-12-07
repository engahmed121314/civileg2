package com.civileg.app.viewmodel

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import io.mockk.mockk
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The beam page shows its steps and the PDF prints the same list. Both read one source (beamPdfSteps), so the report
 * cannot show working the page does not, and the page cannot hide working the report shows.
 */
class BeamPdfStepsTest {
    private val engine = CalculatorEngine(mockk(relaxed = true))

    private fun design(code: DesignCode) = engine.designBeam(
        width = 600.0, height = 600.0, span = 6.0, fcu = 25.0, fy = 360.0,
        deadLoad = 20.0, liveLoad = 10.0, preferredDiameter = 16, code = code
    )

    @Test fun `the PDF methodology carries exactly the steps the screen card shows`() {
        for (code in DesignCode.values()) {
            val res = design(code)
            assertSame("$code", res.calculationSteps, beamPdfSteps(res))
            assertTrue("$code", beamPdfSteps(res).isNotEmpty())
        }
    }
}
