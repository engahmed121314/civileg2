package com.civileg.app.utils

import com.civileg.app.domain.entities.CodeProvisions
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.utils.exporters.ProfessionalEnglishPdfReporter
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

/**
 * A slab report that falls back to the default methodology steps printed "Wu = 1.4*DL + 1.6*LL" whatever
 * code was designed, so the SBC review stated a combination 0.2D below the one it was computed with.
 *
 * The equation is built from CodeProvisions now, so these assertions compare the printed line against the
 * provision the slab engines read. ECP 1.4D + 1.6L, SBC 1.4D + 1.7L (1.2D + 1.6L only under the special
 * inspection exception), ACI 1.2D + 1.6L as current behaviour.
 */
class SlabReportLoadStepTest {

    private fun loadStep(code: DesignCode?) =
        ProfessionalEnglishPdfReporter.getDefaultCalculationSteps(
            ProfessionalEnglishPdfReporter.ReportType.SLAB, "Code: test", code
        ).first()

    @Test
    fun `the slab load step states the combination the provision gives for the code`() {
        assertEquals("ECP", "Wu = 1.4*DL + 1.6*LL (kN/m^2)", loadStep(DesignCode.ECP).equation)
        assertEquals("SBC", "Wu = 1.4*DL + 1.7*LL (kN/m^2)", loadStep(DesignCode.SBC).equation)
        assertEquals("ACI", "Wu = 1.2*DL + 1.6*LL (kN/m^2)", loadStep(DesignCode.ACI).equation)
    }

    @Test
    fun `the equation is read from the provision rather than restated`() {
        for (code in DesignCode.entries) {
            val p = CodeProvisions.forCode(code)
            assertEquals(
                "$code must print the factors CodeProvisions gives",
                "Wu = %.1f*DL + %.1f*LL (kN/m^2)".format(Locale.US, p.loadFactorDead, p.loadFactorLive),
                loadStep(code).equation
            )
            assertEquals("$code reference", p.refLoadCombination, loadStep(code).reference)
        }
    }

    @Test
    fun `a report with no code keeps the generic text`() {
        // No code means no provision to quote. The old text stays rather than guessing a combination.
        assertEquals("Wu = 1.4*DL + 1.6*LL (kN/m^2)", loadStep(null).equation)
        assertEquals("Code: test Load Factors", loadStep(null).reference)
    }
}
