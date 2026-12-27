// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.detailing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The two lines that decide a drawn hook: the grade boundary of the bend, and what the sheet calls the leg.
 *
 * The bend boundary is the grade the printed row names - 240 - not a round 250. A bar at 250 MPa, which is what the
 * app's A36 carries, is not a 240 bar, and the 4 phi row is the tighter bend, so reading it for a 250 grade took the
 * tighter diameter on a grade the row was not written for. Small, and on the unsafe side.
 *
 * The leg is a standard hook extension, not an invention and not a "convention": 12 db is the standard-hook extension
 * of the ACI 318 and SBC 304 lineage. ECP 203 prints no leg length for a flexural bar, so on an ECP sheet no clause is
 * cited for it - and a sheet that called the same number a convention while another sheet cited a table for it was
 * telling two readers two things about one dimension.
 */
class HookGeometryBendBoundaryTest {

    private fun source(path: String): String {
        val candidates = listOf(
            File("src/main/java/com/civileg/app/$path"),
            File("app/src/main/java/com/civileg/app/$path")
        )
        return (candidates.firstOrNull { it.isFile }
            ?: throw AssertionError("not found from " + File(".").absolutePath + ": $path")).readText()
    }

    @Test
    fun `240 takes the 4 phi row and 241 does not`() {
        assertEquals(
            "a 240 bar is the grade the printed row names",
            4.0 * 20.0, HookGeometry.bendDiaMm(20.0, 240.0), 1e-9
        )
        assertEquals(
            "241 is not a 240 bar: it takes the ribbed row, 6 phi",
            6.0 * 20.0, HookGeometry.bendDiaMm(20.0, 241.0), 1e-9
        )
        assertEquals(
            "250 - the grade the app's A36 carries - is not a 240 bar",
            6.0 * 20.0, HookGeometry.bendDiaMm(20.0, 250.0), 1e-9
        )
    }

    @Test
    fun `the other bend rows are untouched`() {
        assertEquals("no grade given: the ribbed row", 6.0 * 20.0, HookGeometry.bendDiaMm(20.0), 1e-9)
        assertEquals("25 mm bends at 8 phi, the greater of the two printed minimums", 8.0 * 25.0, HookGeometry.bendDiaMm(25.0, 400.0), 1e-9)
        assertEquals("above 36 mm the app keeps 10 phi", 10.0 * 40.0, HookGeometry.bendDiaMm(40.0, 400.0), 1e-9)
    }

    @Test
    fun `the sheet note calls the leg a standard hook extension, not a convention`() {
        assertTrue(
            "the note must say what the leg is: ${HookGeometry.LEG_NOTE}",
            HookGeometry.LEG_NOTE.contains("standard hook extension")
        )
        assertTrue(
            "the note still calls the leg a convention: ${HookGeometry.LEG_NOTE}",
            !HookGeometry.LEG_NOTE.contains("convention")
        )
    }

    @Test
    fun `the footing sheet does not cite a table it has not read for the dowel leg`() {
        val sheet = source("utils/ElementDxfDrawings.kt")
        assertTrue(
            "the dowel leg line no longer says what it is",
            sheet.contains("(12 db, standard hook extension)")
        )
        assertTrue(
            "the dowel leg is cited to SBC 304 Table 25.3.1 again: that table has not been read for this dimension, " +
                "and the same number cannot be a citation on one sheet and a convention on another",
            !sheet.contains("(12 db, SBC 304 Table 25.3.1)")
        )
    }
}
