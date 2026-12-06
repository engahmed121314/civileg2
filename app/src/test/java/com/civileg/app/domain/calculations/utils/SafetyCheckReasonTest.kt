package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.calculations.base.StairSafetyCheck
import com.civileg.app.domain.calculations.base.TankSafetyCheck
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The tank and stair engines describe why a check could not be assessed, and the shared row type the four screens
 * receive used to drop that sentence on the way through. A row then said a check was not made and refused to say
 * why. These pin the sentence across the conversion.
 */
class SafetyCheckReasonTest {

    @Test fun `the tank Code Scope sentence survives the conversion to the shared row`() {
        val sentence = "NOT ASSESSED as a tank: SBC 304-CR-18 1.4.8 excludes tanks and reservoirs. " +
            "The rows below are generic member checks, not a tank design"
        val tank = TankSafetyCheck(
            "Code Scope", 0.0, 0.0, "-", false, sentence, notAssessed = true
        )
        val row = tank.toDesignSafetyCheck()
        assertEquals("Code Scope", row.name)
        assertTrue(row.notAssessed)
        assertTrue(!row.isSafe)
        assertEquals(sentence, row.reason)
    }

    @Test fun `the stair check carries its display name and its sentence`() {
        val sentence = "NOT ASSESSED: the case model for this flight is outside the implemented set"
        val stair = StairSafetyCheck(
            "Case model support", 0.0, 1.0, "", false, sentence, notAssessed = true
        )
        val row = stair.toDesignSafetyCheck()
        assertEquals(stair.displayName, row.name)
        assertTrue(row.notAssessed)
        assertEquals(sentence, row.reason)
    }

    @Test fun `a computed value with an unsourced limit is flagged across the conversion`() {
        // The tank uplift row: the factor is real, the 1.25 limit has no printed source, and the row must show the
        // number with a note rather than the reason in its place.
        val uplift = TankSafetyCheck(
            "Uplift Safety Factor", 1.42, 1.25, "-", false,
            "NOT ASSESSED: the 1.25 acceptance limit is an app value", notAssessed = true, valueComputed = true
        )
        val row = uplift.toDesignSafetyCheck()
        assertTrue(row.notAssessed)
        assertTrue(row.valueComputed)
        assertEquals(1.42, row.value, 1e-9)
        assertEquals(1.25, row.limit, 1e-9)
    }

    @Test fun `a check whose comparison never ran is not flagged as computed`() {
        val scope = TankSafetyCheck("Code Scope", 0.0, 0.0, "-", false, "outside the code's scope", notAssessed = true)
        val row = scope.toDesignSafetyCheck()
        assertTrue(row.notAssessed)
        assertTrue(!row.valueComputed)
    }

    @Test fun `a check with no sentence converts with an empty reason, not a placeholder`() {
        val row = TankSafetyCheck("Flexure Steel", 900.0, 1000.0, "mm²", true).toDesignSafetyCheck()
        assertEquals("", row.reason)
        assertTrue(row.isSafe)
        assertTrue(!row.notAssessed)
    }
}
