package com.civileg.app.utils.exporters

import com.civileg.app.domain.calculations.base.posttensioned.ECP_PT_PARAMS
import com.civileg.app.domain.calculations.base.posttensioned.PTDesignEngine
import com.civileg.app.domain.calculations.base.posttensioned.PTLosses
import com.civileg.app.domain.calculations.base.posttensioned.PostTensionedInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

/**
 * The prestress losses reach the exported report component by component, from the same list the screen prints.
 *
 * Why this test exists: the post-tensioned screen printed six loss components and their total, and the PDF report
 * printed the total alone. A reader of the report could not tell whether the loss sat in friction, in relaxation or
 * in the time-dependent terms, which is the whole point of the breakdown. [PTLossTable] is now the one list both
 * surfaces read; [PTLossReportParityTest] is the test that pins the two consumers to it and fails on the code before
 * this change.
 *
 * Nothing here computes a loss value: the numbers are the engine's own, and the sum test below is what proves the
 * table carries every term the engine adds into the total rather than a subset that looks right.
 */
class PTLossTableTest {

    private fun losses() = PTLosses(
        elasticShortening = 11.11,
        creep = 22.22,
        shrinkage = 33.33,
        steelRelaxation = 44.44,
        friction = 55.55,
        anchorageSlip = 66.66,
        total = 233.31,
        totalPercent = 9.99,
        effectiveStress = 1200.0,
        effectiveForce = 900.0
    )

    @Test
    fun theSixComponentsAreTheEngineValuesInTheOrderThePagePrintsThem() {
        val rows = PTLossTable.components(losses())
        assertEquals(
            listOf("Elastic shortening", "Creep", "Shrinkage", "Relaxation", "Friction", "Anchorage slip"),
            rows.map { it.label }
        )
        // Each label carries its own field: a swap here would print creep's number under shrinkage.
        assertEquals(
            listOf(11.11, 22.22, 33.33, 44.44, 55.55, 66.66),
            rows.map { it.valueMPa }
        )
    }

    @Test
    fun everyComponentReachesTheReportInTheReportsNumberStyle() {
        val rows = PTLossTable.reportRows(losses()) { String.format(Locale.US, "%.2f", it) }
        assertEquals(
            linkedMapOf(
                "Losses - Elastic shortening" to "11.11 MPa",
                "Losses - Creep" to "22.22 MPa",
                "Losses - Shrinkage" to "33.33 MPa",
                "Losses - Relaxation" to "44.44 MPa",
                "Losses - Friction" to "55.55 MPa",
                "Losses - Anchorage slip" to "66.66 MPa"
            ),
            rows
        )
    }

    @Test
    fun onARealMemberTheComponentsAreTheEngineTermsThatAddUpToItsTotal() {
        val input = PostTensionedInput(
            span = 8.0,
            width = 300.0,
            depth = 700.0,
            fcu = 35.0,
            fy = 400.0,
            fpk = 1860.0,
            fp01k = 1600.0,
            numTendons = 4,
            deadLoad = 3.0,
            liveLoad = 5.0
        )
        val computed = PTDesignEngine(ECP_PT_PARAMS).calculateLosses(input)
        assertTrue("the engine must have computed a total for this member", computed.total > 0.0)

        val rows = PTLossTable.components(computed)
        assertEquals(
            listOf(
                computed.elasticShortening,
                computed.creep,
                computed.shrinkage,
                computed.steelRelaxation,
                computed.friction,
                computed.anchorageSlip
            ),
            rows.map { it.valueMPa }
        )
        // PTDesignEngine.calculateLosses builds the total as immediate (friction + anchorage) + elastic + creep +
        // shrinkage + relaxation. If the table ever drops a term, the report prints a breakdown that does not add up
        // to the total printed beside it, and this is where that shows.
        assertEquals(computed.total, rows.sumOf { it.valueMPa }, 1e-9)
    }
}
