// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.ecp.ECPAdvancedBeam
import com.civileg.app.domain.entities.BeamSectionType
import com.civileg.app.domain.entities.BeamType
import com.civileg.app.domain.entities.LoadCombination
import com.civileg.app.domain.entities.ReinforcementResult
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A bar row the design did not make must never print a count.
 *
 * BeamRowFit returns the fewest-bar choice when nothing fits, carrying its own failing text. The beam engines used to
 * spend that verdict on isSafe and a warning and print the count anyway, so a section too small for its moment showed
 * "6Ø25" beside a note saying the bars do not fit, and a schedule cut them. Now the row is refused: placeable is false,
 * placementProblem carries the reason, and barString prints the reason instead of the count.
 */
class BeamLayoutRefusalTest {

    private fun design(width: Double, depth: Double, dead: Double, live: Double) =
        ECPAdvancedBeam().designBeam(
            beamType = BeamType.SimplySupported(6.0),
            sectionType = BeamSectionType.RECTANGULAR,
            fcu = 30.0,
            fy = 420.0,
            deadLoad = dead,
            liveLoad = live,
            width = width,
            depth = depth,
            inventory = null,
            loadCombination = LoadCombination.DEAD_LIVE
        )

    @Test
    fun aSectionTooSmallForItsMomentRefusesTheRowInsteadOfPrintingACount() {
        // 120 mm wide against a 6 m span carrying 40 + 30 kN/m: the steel the moment needs cannot be placed in three
        // rows across that width, which is the case BeamRowFit reports as "section too small".
        val row = design(width = 120.0, depth = 300.0, dead = 40.0, live = 30.0).flexureResult
        assertFalse("a layout that does not fit is not a placed row", row.placeable)
        val reason = row.placementProblem
        assertNotNull("a refused row names why", reason)
        assertTrue("the row prints the reason", row.barString == reason)
        assertFalse("no bar count reaches the reader", row.barString.contains("Ø"))
        assertFalse(row.barString == ReinforcementResult.NOT_DESIGNED && reason.isNullOrBlank())
    }

    @Test
    fun aSectionThatFitsStillPrintsItsBars() {
        val row = design(width = 300.0, depth = 600.0, dead = 25.0, live = 15.0).flexureResult
        assertTrue("the control row is placed", row.placeable)
        assertTrue("and prints a count", row.barString.contains("Ø"))
    }
}
