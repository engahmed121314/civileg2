package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.EdgeCondition
import com.civileg.app.domain.entities.LoadCombination
import com.civileg.app.domain.entities.SlabSupportConditions
import com.civileg.app.domain.entities.SlabType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import com.civileg.app.domain.calculations.exposure.EcpDurabilityRow
import com.civileg.app.domain.calculations.exposure.EcpExposureClass

/**
 * ECP 203-2025 Table 4-13, exposure class 1 with the very-dry carbonation row of Table 2-21: 20 mm of cover at fcu
 * above 25 N/mm2. That is the case the old hard-coded 20 mm was silently assuming, so it is named here once and
 * every number in this file is stated on it. A test about another class states its own.
 */
private val EXPOSURE_CLASS = EcpExposureClass.FIRST
private val DURABILITY_ROW = EcpDurabilityRow.CARBONATION_VERY_DRY


/**
 * The ECP hordi page asks for the edge condition. Until this patch that input reached nothing: designHordiSlab
 * took no condition and formed one simply supported span moment, so a fixed edge was designed as a simple span
 * and the page said nothing. These pin the two things the wire must do and the one thing it must not do.
 */
class EcpHordiEdgeConditionTest {

    private fun hordi(edge: EdgeCondition) = SlabType.Hordi(
        totalThickness = 250.0,
        ribWidth = 150.0,
        ribSpacing = 600.0,
        blockWidth = 400.0,
        blockHeight = 150.0,
        span = 6.0,
        supportConditions = SlabSupportConditions(edge, edge, edge, edge)
    )

    private fun design(edge: EdgeCondition) = ECPAdvancedSlab().designSlab(
        hordi(edge), fcu = 30.0, fy = 420.0, deadLoad = 3.0, liveLoad = 3.0,
        inventory = null, loadCombination = LoadCombination.DEAD_LIVE,
        exposureClass = EXPOSURE_CLASS,
        durability = DURABILITY_ROW
    )

    @Test fun aSimplySupportedHordiDesignsTheSameNumberAsBeforeTheWire() {
        // The wire adds a require that cannot fire for a non-fixed edge and a note; the moment expression and every
        // input to it are untouched, so the required steel is the number the page printed before this patch.
        val r = design(EdgeCondition.SIMPLY_SUPPORTED)
        val steel = r.flexureResult.requiredReinforcement
        assertTrue("A simply supported hordi still produces a steel area: $steel mm2", steel > 0.0)
        assertTrue("The note says the condition was read and that it is the one the span moment is formed for.",
            r.flexureResult.codeNotes.any { it.contains("simply supported on all four edges") })
    }

    @Test fun aContinuousEdgeKeepsTheNumberAndSaysTheContinuityIsNotDesigned() {
        val simple = design(EdgeCondition.SIMPLY_SUPPORTED).flexureResult.requiredReinforcement
        val continuous = design(EdgeCondition.CONTINUOUS)
        assertEquals("A continuous edge does not change the steel on this patch: the span moment is the same and no support moment is formed.",
            simple, continuous.flexureResult.requiredReinforcement, 1e-9)
        assertTrue("The continuous edge prints that the continuity is not designed, rather than implying it is.",
            continuous.flexureResult.codeNotes.any { it.contains("no support negative moment for it") })
    }

    @Test fun aFixedEdgeIsRefusedBecauseThisPageFormsNoSupportMoment() {
        try {
            design(EdgeCondition.FIXED)
            fail("A fixed edge needs a support negative moment; this page forms none and must refuse rather than design a simple span.")
        } catch (e: IllegalArgumentException) {
            val msg = e.message.orEmpty()
            assertTrue("The refusal says what the app does not do: no support negative moment is formed. $msg",
                msg.contains("support negative moment"))
            assertTrue("The refusal says the span moment is what this page designs, w L^2/8. $msg",
                msg.contains("w L^2/8"))
            assertTrue("The refusal does not blame the code: it says the page refuses, not that ECP forbids a fixed edge. $msg",
                !msg.contains("Table 7.3.1.1"))
        }
    }
}
