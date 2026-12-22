package com.civileg.app.domain.calculations.beam

import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The clause list the bent-up result carries onto the page.
 *
 * The 4-2-2-1 shear family stands: printed 4-23 and the contents page both print it, and printed 4-21 - whose digits are
 * degraded in the scan - is the only page that reads 4-2-1-2. What does change is the anchorage and the cut-off, which
 * read 4-2-5-2 and 4-2-5-3 and are 4-2-5-3 (printed 4-53) and 4-2-5-4 (printed 4-54). A wrong clause number on a result
 * is the one place it cannot be corrected later, because the reader takes it for a citation.
 */
class BeamBentUpReferenceTest {

    private val designed = BeamBentUpBars.design(
        BeamBentUpBars.Input(
            code = DesignCode.ECP, fcu = 30.0, fy = 400.0, b = 250.0, h = 600.0, d = 534.0,
            cover = 50.0, stirrupDia = 8.0, barDia = 25.0, bottomBars = 6,
            wu = 80.0, spanM = 6.0,
            diagram = BeamBentUpBars.MomentDiagram(0.0, 240.0, BeamBentUpBars.BentEnds.BOTH),
            developmentLengthMm = 0.0, vuKn = 240.0, vcKn = 71.65, angleDeg = 45.0
        )
    )

    @Test
    fun theResultCitesTheClausesTheBookPrints() {
        val ref = designed.reference ?: ""
        for (clause in listOf("4-2-2-1-4-1", "4-2-2-1-5", "4-2-2-1-6", "4-2-5-3", "4-2-5-4")) {
            assertTrue("missing $clause in: $ref", ref.contains(clause))
        }
        for (stale in listOf("4-2-1-2-4", "4-2-1-2-5", "4-2-1-2-6", "4-2-5-2")) {
            assertFalse("stale $stale in: $ref", ref.contains(stale))
        }
    }
}
