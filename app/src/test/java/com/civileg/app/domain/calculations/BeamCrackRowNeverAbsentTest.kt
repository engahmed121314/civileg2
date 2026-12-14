package com.civileg.app.domain.calculations

import com.civileg.app.domain.entities.CrackWidthNotComputedReason
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A check that applies and produced no number is a row that says so, and it can never be a pass.
 *
 * The beam page used to add the crack row only when a width came back above zero, so a run that produced nothing
 * printed no crack line at all and the design read SAFE, and the result's own crack flag compared 0.0 against a
 * positive allowable and came out true. The condition applies to every beam in flexure, so the row is always
 * there: with its numbers when a width was computed, and with a named reason when it was not. A condition that
 * does not apply - no torsional moment - stays absent instead, which is the other half of the same rule.
 */
class BeamCrackRowNeverAbsentTest {

    private fun step() = BeamDesignEnginePart2.checkCrackWidth(
        b = 300.0, d = 550.0, span = 5.0, mu = 100.0, fcu = 30.0, fy = 420.0,
        code = DesignCode.ECP, asProvided = 0.0, nADepth = 100.0, es = 200000.0, ec = 22000.0
    )

    @Test
    fun theEngineNamesWhyThereIsNoWidthWhenThereIsNoSteel() {
        val r = step()
        assertEquals(0.0, r.calculated, 0.0)
        assertEquals(CrackWidthNotComputedReason.NO_PROVIDED_STEEL, r.notComputedReason)
    }

    @Test
    fun aRunThatProducedNoWidthIsANamedNotRunRow() {
        val r = step()
        val row = BeamDesignEngine.crackSafetyRow(r, DesignCode.ECP)
        assertEquals("Crack Width", row.name)
        assertTrue("the row says it did not run", row.notAssessed)
        assertFalse("a check that did not run is not a pass", row.isSafe)
        assertEquals(CrackWidthNotComputedReason.NO_PROVIDED_STEEL.labelEn, row.reasonEn)
        assertEquals(CrackWidthNotComputedReason.NO_PROVIDED_STEEL.labelAr, row.reasonAr)
        assertTrue("the row still names the clause it would have applied: ${row.codeRef}", row.codeRef.contains("4-3-2"))
    }

    @Test
    fun aComputedWidthIsAComputedRowWithItsVerdict() {
        val computed = BeamDesignEnginePart2.CrackWidthResult(0.25, 0.30, 0.0, 0.0, step().step)
        val row = BeamDesignEngine.crackSafetyRow(computed, DesignCode.ECP)
        assertFalse(row.notAssessed)
        assertNull(row.reasonEn)
        assertEquals(0.25, row.calculated, 0.0)
        assertTrue("0.25 against 0.30", row.isSafe)

        val failing = BeamDesignEngine.crackSafetyRow(computed.copy(calculated = 0.35), DesignCode.ECP)
        assertFalse(failing.notAssessed)
        assertFalse("0.35 against 0.30", failing.isSafe)
    }

    @Test
    fun aRealBeamCarriesItsCrackRowAndTheFlagFollowsTheNumber() {
        val r = BeamDesignEngine.designBeam(
            b = 300.0, h = 400.0, span = 5.0, deadLoad = 15.0, liveLoad = 10.0,
            fcu = 30.0, fy = 420.0, preferredDia = 16, code = DesignCode.ECP, supportType = "SIMPLY_SUPPORTED"
        )
        val row = r.safetyChecks.firstOrNull { it.name == "Crack Width" }
        assertNotNull("the crack row is present whether or not a width was produced", row)
        assertEquals(
            "the flag is true only when a width was produced and is inside the limit",
            r.crackWidthCalculated > 0 && r.crackWidthCalculated <= r.crackWidthAllowable,
            r.crackIsSafe
        )
        assertEquals("and the row agrees with the flag", row!!.isSafe, r.crackIsSafe)
    }
}
