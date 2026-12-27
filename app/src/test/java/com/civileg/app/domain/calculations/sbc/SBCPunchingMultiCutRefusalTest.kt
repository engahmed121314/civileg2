// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A column whose own critical perimeter is cut by more than one footing edge has no verified critical section:
 * SBC 304 22.6.5.3 tabulates the interior (alpha_s = 40) and edge (alpha_s = 30) cases only. The engine declines that
 * check, and a declined check must not read as a pass anywhere, including at a consumer that reads isSafe and never
 * looks at assessed. So the branch reports isSafe = false and carries assessed = false with its reason.
 *
 * The combined footing path keeps the row as neither pass nor fail: it reads assessed first, lists the check as not
 * assessed with the engine's reason, and the verdict stays not-safe.
 */
class SBCPunchingMultiCutRefusalTest {

    private val engine = CalculatorEngine(io.mockk.mockk(relaxed = true))

    /**
     * 400x400 column, d = 515, a 150 mm end overhang and 200 mm side margins: the end edge and both side edges cut the
     * same column's own perimeter, so the check is declined.
     */
    @Test
    fun theMultiCutPerimeterIsDeclinedAndDoesNotReadAsAPass() {
        val r = SBCFooting().checkPunchingAtFootingEnd(
            fcu = 30.0, cLong = 400.0, cTrans = 400.0, d = 515.0,
            pu = 1000.0, qu = 276.85, eOut = 150.0, widthMm = 800.0
        )
        assertFalse("a declined punching check reads as safe", r.isSafe)
        assertFalse("the declined check is reported as performed", r.assessed)
        assertTrue(
            "the reason does not name the clause that leaves this geometry unverified",
            r.notAssessedReason.orEmpty().contains("22.6.5.3")
        )
        assertEquals("a declined check carries no measured ratio", 0.0, r.appliedShear, 0.0)
    }

    /** The same geometry reached through the page's own entry point: the dispatch is covered and the row stays neither pass nor fail. */
    @Test
    fun thePagePathReachesTheDeclinedCheckAndKeepsItNeitherPassNorFail() {
        val r = engine.calculateFooting(
            type = CalculatorEngine.FootingType.COMBINED,
            p = 600.0, fcu = 25.0, fy = 360.0, soil = 250.0, colB = 500.0, colT = 500.0,
            code = DesignCode.SBC, p2 = 600.0, distance = 3000.0, combinedThickness = 600.0,
            // The combined path refuses a design with no service load; 600/1.55 is what its own divide recovered.
            serviceLoad1Kn = 600.0 / 1.55, serviceLoad2Kn = 600.0 / 1.55
        )
        val punching = r.safetyChecks.first { it.name == "Punching Shear" }
        assertTrue("the row is not marked as not performed", punching.notAssessed)
        assertFalse("a check that was not performed reads as safe", punching.isSafe)
        assertTrue("the page row lost the engine's reason", punching.reason.orEmpty().contains("22.6.5.3"))
        assertFalse("the overall verdict reads as safe", r.isSafe)
        assertTrue("the named state is empty", r.assessmentIncomplete.orEmpty().isNotEmpty())
    }
}
