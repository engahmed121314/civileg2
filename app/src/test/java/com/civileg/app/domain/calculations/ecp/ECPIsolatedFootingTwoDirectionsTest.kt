package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.base.BoundaryConstraints
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * An isolated footing is designed in both plan directions. The result used to carry only the governing direction, so
 * the second selection was computed, checked in isSafe and then dropped: the sheet, the schedule and the weight all
 * repeated the governing bars in the other direction.
 *
 * These tests pin that both directions reach the result, that [com.civileg.app.domain.calculations.base.FootingDesignResult.reinforcement]
 * keeps its old meaning (whichever direction governed), and that the invented 20 percent distribution mat is gone.
 */
class ECPIsolatedFootingTwoDirectionsTest {
    private val footing = ECPFooting()

    private fun design() = footing.designIsolatedFooting(
        25.0, 360.0, 300.0, 300.0, 1200.0, 0.0, 0.0, 200.0, 500.0,
        LoadCombination.DEAD_LIVE, BoundaryConstraints()
    )

    @Test
    fun bothPlanDirectionsReachTheResult() {
        val r = design()
        val shortDir = requireNotNull(r.reinforcementShortDirection) {
            "the short plan direction must be carried, not only the governing one"
        }
        val longDir = requireNotNull(r.reinforcementLongDirection) {
            "the long plan direction must be carried, not only the governing one"
        }
        assertTrue("short-direction spacing ${shortDir.spacing} must be a designed value", shortDir.spacing > 0.0)
        assertTrue("long-direction spacing ${longDir.spacing} must be a designed value", longDir.spacing > 0.0)
        assertTrue("short-direction steel ${shortDir.astProvided} must be positive", shortDir.astProvided > 0.0)
        assertTrue("long-direction steel ${longDir.astProvided} must be positive", longDir.astProvided > 0.0)
    }

    @Test
    fun theGoverningDirectionIsTheOneTheMainFieldCarries() {
        val r = design()
        val shortDir = requireNotNull(r.reinforcementShortDirection)
        val longDir = requireNotNull(r.reinforcementLongDirection)
        val governing = if (shortDir.astRequired >= longDir.astRequired) shortDir else longDir
        assertEquals(governing.astProvided, r.reinforcement.astProvided, 1e-9)
        assertEquals(governing.spacing, r.reinforcement.spacing, 1e-9)
        assertEquals(governing.barDiameter, r.reinforcement.barDiameter, 1e-9)
    }

    @Test
    fun noDistributionSteelMatIsInvented() {
        val r = design()
        assertTrue(
            "a 20 percent distribution mat has no clause behind it and must not be printed: ${r.codeNotes}",
            r.codeNotes.none { it.startsWith("Distribution") }
        )
        assertTrue(
            "the notes must name both directions: ${r.codeNotes}",
            r.codeNotes.any { it.startsWith("Steel along L") } && r.codeNotes.any { it.startsWith("Steel along B") }
        )
    }
}
