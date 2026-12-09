package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.ecp.ECPAdvancedBeam
import com.civileg.app.domain.entities.EndCondition
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pinned load and moment coefficient for the ECP continuous beam, at designContinuousBeam.
 *
 * Two equal spans of 6.00 m, both ends pinned (simply supported), D = 10 and L = 5 kN/m.
 *
 * Load, ECP 203 Eq 3-1: 1.4D = 14.00 against 1.4D + 1.6L = 22.00, so 22.00 kN/m governs. Eq 3-2,
 * 1.50 (D + L), needs L <= 0.75 D and is on the #876 lane, not here.
 *   Rules out the ECP average 1.5 x (10 + 5) = 22.50 and a total of 15.00.
 *
 * Moment at the end support, ECP 203 Section 4-2 coefficient table: wL^2 = 22.00 x 6.00^2 = 792.0 kN.m,
 * M = 0.040 x 792.0 = 31.68 kN.m.
 *   Rules out the fixed-end coefficient 0.050 (39.60 kN.m) and any coefficient other than 0.040.
 *
 * One test, two numbers, so a wrong load and a wrong coefficient both fail here rather than one hiding
 * behind the other.
 */
class EcpContinuousBeamPinTest {

    private val engine = ECPAdvancedBeam()

    @Test
    fun ecpContinuousBeam_theLoadIsThePair_andTheEndSupportMomentIsTheHandValue() {
        val results = engine.designContinuousBeam(
            spans = listOf(6.0, 6.0),
            supportConditions = listOf(EndCondition.PINNED, EndCondition.PINNED, EndCondition.PINNED),
            fcu = 30.0,
            fy = 420.0,
            deadLoad = 10.0,
            liveLoad = 5.0,
            width = 300.0,
            depth = 600.0,
            inventory = null,
            loadCombination = LoadCombination.DEAD_LIVE
        )

        assertTrue("the beam must return sections", results.isNotEmpty())

        val allNotes = results.flatMap { it.codeNotes }
        assertTrue(
            "the design load must be 1.4D + 1.6L = 22.00 kN/m; notes were ${allNotes.filter { it.contains("Wu") }}",
            allNotes.any { it.contains("= 22.00 kN/m") }
        )
        assertFalse("22.00 is not the ECP average 22.50", allNotes.any { it.contains("= 22.50 kN/m") })

        val endSupport = allNotes.firstOrNull { it.contains("Moment coefficient") }
        assertTrue(
            "the end-support section must carry coefficient 0.040 and wL^2 = 792.0 kN.m; got $endSupport",
            endSupport != null && endSupport.contains("Moment coefficient = 0.04 ") &&
                endSupport.contains("= 792.0 kN.m")
        )
        assertTrue(
            "M_design at that section must be 0.040 x 792.0 = 31.68 kN.m; notes were ${
                allNotes.filter { it.contains("M_design") }.take(3)
            }",
            allNotes.any { it.contains("M_design = 31.68 kN.m") }
        )
    }
}
