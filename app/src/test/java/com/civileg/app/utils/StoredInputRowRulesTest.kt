// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.utils

import com.civileg.app.db.DesignType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The three rules the saved-inputs section applies to a stored key, decided without a JSON parser: a state word the
 * page already states is not repeated, a key whose meaning changes with the page is qualified with the field it came
 * from, and a provenance value reads as a saved basis rather than as a finding.
 *
 * The walk itself is checked in StoredInputRowsWalkTest, which needs a JSON implementation.
 */
// The rule decisions are plain Kotlin, but the walk they feed reaches org.json, which is a stub in a
// plain JVM test. Robolectric supplies the implementation, pinned to the newest API it ships a jar for.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class StoredInputRowRulesTest {

    private fun row(type: DesignType, key: String, label: String = "Load", value: String = "12.5") =
        inputRowFor(type, key, label, value)

    @Test
    fun `the same key is qualified by the page it was saved on`() {
        assertEquals("Load (saved field: soilPressure)" to "12.5", row(DesignType.FOOTING, "load"))
        assertEquals("Load (saved field: pu)" to "12.5", row(DesignType.COLUMN, "load"))
        assertEquals("Load (saved field: appliedMoment)" to "12.5", row(DesignType.BEAM, "load"))
        assertEquals("Load (saved field: totalLoad)" to "12.5", row(DesignType.SLAB, "load"))
        // A key with one meaning keeps its saved name and gains nothing.
        assertEquals("Fcu" to "25.0", inputRowFor(DesignType.BEAM, "fcu", "Fcu", "25.0"))
    }

    @Test
    fun `the height row says which height it is`() {
        assertTrue(row(DesignType.WATER_TANK, "height", "Height")!!.first.contains("tank wall height"))
        assertTrue(row(DesignType.RETAINING_WALL, "height", "Height")!!.first.contains("retaining height"))
        assertTrue(row(DesignType.SEISMIC, "height", "Height")!!.first.contains("building height"))
    }

    @Test
    fun `the state words the page already states are not repeated as values`() {
        for (key in listOf("assessment", "verdict", "status", "safetyStatus")) {
            assertNull("$key must not be shown again", row(DesignType.SLAB, key, "Assessment", "COMPLETE"))
        }
        // A state word that the page does not state stays, named as a state.
        assertEquals("Analysis Status" to "NOT_ANALYSED", row(DesignType.STAIRCASE, "analysisStatus", "Analysis Status", "NOT_ANALYSED"))
    }

    @Test
    fun `provenance reads as a saved basis`() {
        assertEquals(
            "Steel Basis (saved basis)" to "indicative_ratio_not_designed_bars",
            row(DesignType.WATER_TANK, "steelBasis", "Steel Basis", "indicative_ratio_not_designed_bars")
        )
        assertEquals(
            "Quantity Scope (saved basis)" to "NET_FLIGHT_ONLY_NOT_FINAL",
            row(DesignType.STAIRCASE, "quantityScope", "Quantity Scope", "NET_FLIGHT_ONLY_NOT_FINAL")
        )
    }

    @Test
    fun `a nested key is read by its leaf`() {
        assertEquals("Load (saved field: appliedMoment)" to "12.5", row(DesignType.BEAM, "inputs / load"))
        assertNull(row(DesignType.SLAB, "inputs / assessment", "Assessment", "COMPLETE"))
        assertEquals(
            "Assessment Reasons [2] (saved basis)" to "cover",
            row(DesignType.FOOTING, "assessmentReasons [2]", "Assessment Reasons [2]", "cover")
        )
    }

    @Test
    fun `a frame design shows no inputs here because its page restores them`() {
        assertTrue(storedInputRows(DesignType.FRAME_ANALYSIS, """{"frameSettings":{"span":6.0}}""").isEmpty())
        assertEquals(SavedInputs.None, savedInputs(DesignType.FRAME_ANALYSIS, """{"frameSettings":{"span":6.0}}"""))
    }

    @Test
    fun `nothing saved and something unreadable are not the same answer`() {
        assertEquals("no block at all", SavedInputs.None, savedInputs(DesignType.SEISMIC, ""))
        assertEquals("a blank block", SavedInputs.None, savedInputs(DesignType.SEISMIC, "   "))
        // A block that is there and cannot be parsed is not "nothing saved": something was stored and is lost.
        assertEquals(SavedInputs.Unreadable, savedInputs(DesignType.SEISMIC, "not json at all"))
    }
}
