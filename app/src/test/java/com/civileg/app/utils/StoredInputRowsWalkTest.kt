// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.utils

import com.civileg.app.db.DesignType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The walk from a saved inputData string to the rows the stored-design page shows. Robolectric because the walk reads
 * JSON with org.json, which a plain JVM test does not have; the three rules applied to each row are checked without a
 * parser in StoredInputRowRulesTest.
 *
 * The result section and the inputs section read the same bytes through the same walk, so the first test here pins
 * that the keyed walk hands the plain one the same labels and values it always did.
 */
@RunWith(RobolectricTestRunner::class)
// Pinned like the other two stored-input classes: Robolectric ships no android-all jar for the app target (36), and
// these tests read stored JSON, not the SDK.
@Config(sdk = [35])
class StoredInputRowsWalkTest {

    private val footingInputs = """
        {"fcu":25.0,"fy":360.0,"load":180.0,"soilPressure":180.0,"allowablePressure":200.0,
         "assessment":"COMPLETE","assessmentReasons":["cover","bar spacing"]}
    """.trimIndent()

    @Test
    fun `the keyed walk keeps every label and value the plain walk shows`() {
        val keyed = flattenStoredResultKeyed(footingInputs)!!
        val plain = flattenStoredResult(footingInputs)!!
        assertEquals(plain, keyed.map { (_, label, value) -> label to value })
        assertTrue("the key a row came from is kept", keyed.any { it.first == "load" })
        assertTrue("an array element keeps its index", keyed.any { it.first == "assessmentReasons [2]" })
    }

    @Test
    fun `the saved inputs are shown with the page's qualifier and without the state word`() {
        val rows = (savedInputs(DesignType.FOOTING, footingInputs) as SavedInputs.Rows).rows.toMap()
        assertEquals("180.0", rows["Load (saved field: soilPressure)"])
        assertEquals("25.0", rows["Fcu"])
        assertEquals("cover", rows["Assessment reasons [1] (saved basis)"])
        assertTrue("the state word is not repeated", rows.keys.none { it.startsWith("Assessment (") || it == "Assessment" })
    }

    @Test
    fun `nothing saved shows nothing, and a block that cannot be read says so`() {
        assertEquals(SavedInputs.None, savedInputs(DesignType.SEISMIC, "{}"))
        assertEquals(SavedInputs.None, savedInputs(DesignType.SEISMIC, ""))
        assertEquals(SavedInputs.Unreadable, savedInputs(DesignType.SEISMIC, "not json at all"))
    }

    @Test
    fun `the rows are the saved bytes`() {
        val rows = (savedInputs(DesignType.SEISMIC, """{"zone":0.15,"importance":1.2,"status":"FAIL"}""") as SavedInputs.Rows)
            .rows.toMap()
        assertEquals("0.15", rows["Zone"])
        assertEquals("1.2", rows["Importance"])
        assertTrue("the seismic status is the page's state line, not an input row", rows.keys.none { it == "Status" })
    }
}
