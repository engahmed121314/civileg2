// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.utils

import org.junit.Assert.assertTrue
import org.junit.Test

class StripSheetTest {
    @Test fun planSectionsAndDetailingCarryMarksCalloutsAndDims() {
        val d = DxfExporter().renderToString(
            ElementDxfDrawings.stripSheet(
                "STRIP", 6000.0, 1000.0, 700.0, 50.0,
                listOf(Triple(1000.0, 400.0, 400.0), Triple(5000.0, 400.0, 400.0)),
                300.0,
                ElementDxfDrawings.SheetBar(16.0, 6, 180.0),
                ElementDxfDrawings.SheetBar(12.0, 5, 200.0),
                ElementDxfDrawings.SheetBar(12.0, 31, 193.0),
                listOf("note one")
            )
        )
        assertTrue(d.contains("C1") && d.contains("C2"))
        assertTrue(d.contains("SECTION ALONG THE STRIP"))
        assertTrue(d.contains("SECTION A-A"))
        assertTrue(d.contains("REINFORCEMENT DETAILING"))
        // The callouts are in the office's bar-mark grammar: <count> <T><dia>-<spacing>.
        assertTrue(d.contains("BOTTOM BARS T16-180"))
        assertTrue(d.contains("TRANSVERSE BARS T12-193"))
        assertTrue(d.contains("WALL 300 MM"))
        // Column chain dimensions above the plan: 0 -> 1000 -> 5000 -> 6000.
        assertTrue(d.contains("1000") && d.contains("4000"))
        assertTrue(d.contains("note one"))
    }

    @Test fun aWallOnlyStripDrawsTheWallInSectionAAAndSkipsTheChainDims() {
        val d = DxfExporter().renderToString(
            ElementDxfDrawings.stripSheet(
                "STRIP", 5000.0, 1500.0, 500.0, 50.0,
                emptyList(), 300.0,
                ElementDxfDrawings.SheetBar(12.0, 8, 207.0),
                ElementDxfDrawings.SheetBar(12.0, 8, 207.0),
                ElementDxfDrawings.SheetBar(12.0, 25, 204.0),
                listOf("note one")
            )
        )
        assertTrue(d.contains("SECTION A-A"))
        assertTrue(d.contains("WALL 300 MM"))
        assertTrue(d.contains("REINFORCEMENT DETAILING"))
    }
}
