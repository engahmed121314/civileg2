package com.civileg.app.domain.calculations.column

import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The page's staleness flag has to catch an input, the code or the combination moving on after a result is shown.
 * Every field the report cites changes the key on its own, so a setter that forgets to recalculate cannot leave a
 * result that exports as if it belonged to the new case.
 */
class ColumnInputKeyTest {

    private fun key(
        width: String = "300", depth: String = "600", height: String = "3.0", fcu: String = "25", fy: String = "400",
        deadLoad: String = "600", liveLoad: String = "250", mxD: String = "0", mxL: String = "0",
        myD: String = "0", myL: String = "0", isSeismic: Boolean = false, bracing: String = "",
        endCondition: String = "", inclinationDeg: String = "0", leanAgainstH: Boolean = false,
        horizontalKn: String = "0", isCircular: Boolean = false, connectedSlab: String = "SOLID",
        hasCap: Boolean = false, designCode: DesignCode = DesignCode.ECP,
        loadCombination: LoadCombination = LoadCombination.DEAD_LIVE
    ): List<Any?> = ColumnInputKey.of(
        width, depth, height, fcu, fy, deadLoad, liveLoad, mxD, mxL, myD, myL,
        isSeismic, bracing, endCondition, inclinationDeg, leanAgainstH, horizontalKn,
        isCircular, connectedSlab, hasCap, designCode, loadCombination)

    @Test fun theSameInputsGiveTheSameKey() {
        assertEquals(key(), key())
    }

    @Test fun everyInputTheReportCitesChangesTheKey() {
        val base = key()
        val moved = listOf(
            "width" to key(width = "301"),
            "depth" to key(depth = "601"),
            "height" to key(height = "3.5"),
            "fcu" to key(fcu = "30"),
            "fy" to key(fy = "420"),
            "dead load" to key(deadLoad = "650"),
            "live load" to key(liveLoad = "300"),
            "MxD" to key(mxD = "10"),
            "MxL" to key(mxL = "10"),
            "MyD" to key(myD = "10"),
            "MyL" to key(myL = "10"),
            "seismic" to key(isSeismic = true),
            "bracing" to key(bracing = "BRACED"),
            "end condition" to key(endCondition = "FIXED"),
            "inclination" to key(inclinationDeg = "5"),
            "lean direction" to key(leanAgainstH = true),
            "horizontal force" to key(horizontalKn = "40"),
            "circular" to key(isCircular = true),
            "connected slab" to key(connectedSlab = "RIBBED"),
            "capital" to key(hasCap = true),
            "design code" to key(designCode = DesignCode.ACI),
            "load combination" to key(loadCombination = LoadCombination.DEAD_ONLY)
        )
        moved.forEach { (name, k) ->
            assertNotEquals("$name must make the shown result stale", base, k)
        }
    }

    @Test fun theCodeAndTheCombinationAreBothInTheKey() {
        val ecp = key(designCode = DesignCode.ECP, loadCombination = LoadCombination.DEAD_LIVE)
        assertNotEquals(ecp, key(designCode = DesignCode.SBC, loadCombination = LoadCombination.DEAD_LIVE))
        assertNotEquals(ecp, key(designCode = DesignCode.ECP, loadCombination = LoadCombination.DEAD_ONLY))
        // Same numbers, different pair: the factors differ, so the key must too.
        assertNotEquals(
            key(designCode = DesignCode.ACI, loadCombination = LoadCombination.DEAD_LIVE),
            key(designCode = DesignCode.SBC, loadCombination = LoadCombination.DEAD_LIVE)
        )
    }

    @Test fun noShownResultIsNeverStale() {
        assertFalse(ColumnInputKey.stale(false, null, null, "true||16", key()))
        assertFalse(ColumnInputKey.stale(false, key(), "true||16", "false|8|16", key(width = "350")))
    }

    @Test fun aShownResultWithMovedInputsIsStale() {
        assertTrue(ColumnInputKey.stale(true, key(), "true||16", "true||16", key(width = "350")))
        assertTrue(ColumnInputKey.stale(true, key(), "true||16", "true||16", key(designCode = DesignCode.SBC)))
        assertTrue(ColumnInputKey.stale(true, key(), "true||16", "true||16", key(loadCombination = LoadCombination.DEAD_ONLY)))
    }

    @Test fun anAdoptedRebarDraftIsNotStaleAndAnUnadoptedOneIs() {
        assertFalse(ColumnInputKey.stale(true, key(), "true||16", "true||16", key()))
        assertTrue(ColumnInputKey.stale(true, key(), "true||16", "false|8|16", key()))
    }

    @Test fun aResultWithNoSnapshotIsStale() {
        assertTrue(ColumnInputKey.stale(true, null, null, "true||16", key()))
    }
}
