package com.civileg.app.domain.plan2d

import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.*
import org.junit.Test

/**
 * What a mark with no size says on the sheet.
 *
 * Two states used to share one sentence. A design that ran and did not pass is a verdict; a design that could not
 * be made because the engine was not given the inputs it needs is a statement about missing inputs, and it names
 * them. Telling an engineer his section failed when the page is waiting for two numbers is an accusation.
 */
class PlanNotAssessedWordingTest {

    private val col = ColumnTypeDef("CT1", "CT1", 300.0, 600.0, 1200.0, 30.0, 400.0, DesignCode.ECP)
    private val state = PlanState(grid = GridSpec(listOf(5000.0), listOf(4000.0)), columnTypes = listOf(col))
        .place(PlanElementKind.COLUMN, "CT1", 0, 0)

    @Test fun `no size and no refusal keeps the failure wording`() {
        val d = PlanDrawing.of(state, emptyMap(), emptyMap())
        assertEquals("C1 DESIGN FAILED", d.elements.single().label)
    }

    @Test fun `no size with the engine's refusal says the design was not assessed, in the engine's own words`() {
        val d = PlanDrawing.of(
            state, emptyMap(), emptyMap(),
            refusals = mapOf("C1" to "BRACING,END_CONDITION")
        )
        assertEquals("C1 NOT ASSESSED (BRACING,END_CONDITION)", d.elements.single().label)
    }

    @Test fun `a blank refusal is not a refusal`() {
        val d = PlanDrawing.of(state, emptyMap(), emptyMap(), refusals = mapOf("C1" to "  "))
        assertEquals("C1 DESIGN FAILED", d.elements.single().label)
    }

    @Test fun `the legend says the same thing as the element`() {
        val d = PlanDrawing.of(
            state, emptyMap(), emptyMap(),
            refusals = mapOf("C1" to "BRACING,END_CONDITION")
        )
        assertEquals("C1 NOT ASSESSED (BRACING,END_CONDITION)", d.legend.single().sizeText)
    }

    @Test fun `a designed element is untouched by any of this`() {
        val d = PlanDrawing.of(state, mapOf("CT1" to (300.0 to 600.0)), emptyMap(), refusals = emptyMap())
        assertTrue(d.elements.single().label.startsWith("C1 CT1 300x600"))
        assertEquals("300x600", d.legend.single().sizeText)
    }

    @Test fun `a section that was designed but never assessed carries its size and the refusal`() {
        // The engine returns a section and refuses the assessment: the size is real, and printing it alone would
        // read as a designed member. This is the state his sheet was in.
        val d = PlanDrawing.of(
            state, mapOf("CT1" to (300.0 to 600.0)), emptyMap(),
            refusals = mapOf("C1" to "BRACING,END_CONDITION")
        )
        assertEquals("C1 CT1 300x600 NOT ASSESSED (BRACING,END_CONDITION)", d.elements.single().label)
        assertEquals("300x600 NOT ASSESSED (BRACING,END_CONDITION)", d.legend.single().sizeText)
    }
}
