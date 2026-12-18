package com.civileg.app.domain.calculations

import com.civileg.app.domain.FlatSlabInput
import com.civileg.app.domain.calculations.ecp.ECPAdvancedSlab
import com.civileg.app.domain.entities.EdgeCondition
import com.civileg.app.domain.entities.SlabSupportConditions
import com.civileg.app.domain.entities.SlabType
import com.civileg.app.domain.calculations.ecp.ECPFlatSlab
import com.civileg.app.domain.calculations.ecp.ECPSlab
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ECP 203 §6-2-1-1-1 forms the effective span from the CLEAR span. The slab pages take a span as entered - axis to
 * axis on the solid and advanced slabs, the panel dimension on the flat slab - and none of them said so on the
 * result. Analysing on the longer span is conservative, so nothing is wrong with the design; what was missing is
 * the sentence that tells a reader which span the moment is on.
 */
class SlabAnalysisSpanNoteTest {

    @Test
    fun theSolidSlabResultSaysItAnalysesOnTheCentreToCentreSpan() {
        val r = ECPSlab().designOneWaySlab(30.0, 400.0, 150.0, 3000.0, 1.0, 5.0, LoadCombination.DEAD_LIVE)
        val note = r.codeNotes.firstOrNull { it.startsWith("Analysis span:") }
        assertTrue("the result must carry an analysis-span note: ${r.codeNotes}", note != null)
        assertTrue("and name the span it used: $note", note!!.contains("centre-to-centre"))
        assertTrue("and say the effective span is shorter: $note", note.contains("shorter"))
        assertTrue("and that the direction is conservative: $note", note.contains("conservative"))
    }

    @Test
    fun theAdvancedSlabResultSaysItAnalysesOnTheAxisToAxisSpan() {
        // The type and the constructor are the ones the screen builds: SlabType.Solid(thickness, shortSpan,
        // longSpan, supportConditions) from com.civileg.app.domain.entities, spans in metres, supports a
        // SlabSupportConditions of four EdgeCondition values.
        val type = SlabType.Solid(
            thickness = 150.0,
            shortSpan = 5.0,
            longSpan = 6.0,
            supportConditions = SlabSupportConditions(
                EdgeCondition.SIMPLY_SUPPORTED, EdgeCondition.SIMPLY_SUPPORTED,
                EdgeCondition.SIMPLY_SUPPORTED, EdgeCondition.SIMPLY_SUPPORTED
            )
        )
        val res = ECPAdvancedSlab().designSlab(type, 30.0, 400.0, 5.0, 2.0, null, LoadCombination.DEAD_LIVE)
        val note = res.codeNotes.firstOrNull { it.startsWith("Analysis span:") }
        assertTrue("the result must carry an analysis-span note: ${res.codeNotes}", note != null)
        assertTrue("and name the span it used: $note", note!!.contains("axis to axis"))
        assertTrue("and say the effective span is shorter: $note", note.contains("shorter"))
    }

    @Test
    fun theFlatSlabResultSaysItAnalysesOnThePanelDimension() {
        val res = ECPFlatSlab().design(FlatSlabInput(columnWidth = 400.0, columnDepth = 400.0))
        val note = res.codeNotes.firstOrNull { it.startsWith("Analysis span:") }
        assertTrue("the result must carry an analysis-span note: ${res.codeNotes}", note != null)
        assertTrue("and name the panel dimension: $note", note!!.contains("panel dimension"))
        assertTrue("and say no effective span was formed: $note", note.contains("no effective span"))
    }
}
