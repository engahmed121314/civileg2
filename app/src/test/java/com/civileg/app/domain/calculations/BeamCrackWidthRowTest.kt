package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.ui.compose.components.CheckRowState
import com.civileg.app.ui.compose.components.checkRowState
import io.mockk.mockk
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The beam lists a crack-width check, and it says the check did not run instead of leaving it out.
 *
 * The live rectangular beam path computes no crack width: the print's expression needs the exposure section, which
 * fixes the allowable width, and the steel stress at the cracking moment, which needs the concrete tensile strength.
 * Neither is an input this page holds, and neither is assumed. Before this the check was simply absent, so the card
 * listed four passing checks and said nothing about a serviceability check that never ran.
 */
class BeamCrackWidthRowTest {

    private val engine = CalculatorEngine(mockk(relaxed = true))

    private fun designed() = engine.designBeam(
        width = 600.0, height = 600.0, span = 6.0, fcu = 25.0, fy = 360.0,
        deadLoad = 20.0, liveLoad = 10.0, preferredDiameter = 16, code = DesignCode.ECP
    )

    @Test
    fun theBeamListsCrackWidthAsACheckThatDidNotRun() {
        val row = designed().safetyChecks.firstOrNull { it.name == "Crack Width" }
        assertNotNull("the beam lists no crack-width check at all", row)
        assertTrue("crack width was reported as a result", row!!.notAssessed)
        assertFalse("a check that did not run was reported as passing", row.isSafe)
        val reason = row.reason.orEmpty()
        assertTrue("the row gives no reason: $reason", reason.isNotEmpty())
        assertTrue("the reason does not name the missing exposure section: $reason", reason.contains("exposure section"))
        assertTrue("the reason does not name the missing cracking stress: $reason",
            reason.contains("cracking moment"))
    }

    @Test
    fun aCheckThatDidNotRunIsNotARowThatPassed() {
        val row = designed().safetyChecks.first { it.name == "Crack Width" }
        assertTrue("the card would draw a pass for a check that did not run",
            checkRowState(row.isSafe, row.notAssessed) == CheckRowState.DID_NOT_RUN)
    }
}
