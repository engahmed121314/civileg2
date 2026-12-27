// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The inputs a wind result was computed from, as the sheet and the result card print them.
 *
 * The row is about a result that could not say what produced it. The page's fields sit above the result, so once one
 * of them is edited the screen shows a number beside inputs that no longer describe it; and the export used to read
 * the fields at the moment the button was pressed, so it printed the new inputs beside the old result - or threw on a
 * cleared field and produced no file at all.
 *
 * These cases pin the two surfaces to one function of one input: the report map and the result line, both carrying the
 * speed, the exposure the Kz values came from, Kzt, the enclosure state with the coefficient the engine applied, the
 * geometry and which gust basis ran.
 */
class WindReportInputsTest {

    private val rigidEnclosed = WindLoadInput(
        basicWindSpeed = 45.0,
        terrainCategory = TerrainCategory.SUBURBAN,
        buildingHeight = 20.0,
        buildingWidth = 15.0,
        buildingDepth = 10.0,
        topographyFactor = 1.0,
        numberOfFloors = 5,
        openingsInWindward = false,
        isFlexibleStructure = false,
        naturalFrequency = 0.0,
        dampingRatio = 0.0
    )

    private val flexiblePartial = rigidEnclosed.copy(
        terrainCategory = TerrainCategory.SEA_COAST,
        topographyFactor = 1.3,
        openingsInWindward = true,
        isFlexibleStructure = true,
        naturalFrequency = 0.5,
        dampingRatio = 0.02
    )

    @Test
    fun `the report prints every input the result was computed from`() {
        val rows = windReportInputs(rigidEnclosed)
        assertEquals("45.0 m/s", rows["Basic Wind Speed (V)"])
        assertEquals("20.0 m", rows["Building Height (H)"])
        assertEquals("15.0 m", rows["Building Width (B)"])
        assertEquals("10.0 m", rows["Building Depth (L)"])
        assertEquals("SUBURBAN", rows["Terrain Category"])
        assertEquals("1.0", rows["Topography Factor (Kzt)"])
        assertEquals("Enclosed (GCpi ${SbcWind301.GCPI_ENCLOSED})", rows["Windward Openings"])
    }

    @Test
    fun `the opening line carries the coefficient the engine applied`() {
        // Not a literal 0.18 in the report: the same constant the internal pressure is multiplied by, so a sheet cannot
        // print one coefficient while the pressure used another.
        assertTrue(
            windReportInputs(rigidEnclosed).getValue("Windward Openings").contains("${SbcWind301.GCPI_ENCLOSED}")
        )
        assertTrue(
            windReportInputs(flexiblePartial).getValue("Windward Openings")
                .contains("${SbcWind301.GCPI_PARTIALLY_ENCLOSED}")
        )
        assertFalse(
            "an enclosed building is not reported as partially enclosed",
            windReportInputs(rigidEnclosed).getValue("Windward Openings").startsWith("Partially")
        )
    }

    @Test
    fun `the report does not print an importance factor, which this edition does not have`() {
        val rows = windReportInputs(rigidEnclosed)
        assertFalse(
            "SBC 301-CR-2018 carries no wind importance factor, so no row may name one",
            rows.keys.any { it.contains("Importance", ignoreCase = true) }
        )
    }

    @Test
    fun `the result line names every value that produced the number`() {
        val line = windInputsUsedLine(rigidEnclosed)
        for (fragment in listOf(
            "V = 45.0 m/s",
            "Suburban",
            "exposure B",          // suburban maps to exposure B, the lowest Kz of the three
            "Kzt = 1.00",
            "Enclosed (GCpi ${SbcWind301.GCPI_ENCLOSED})",
            "h = 20.0 m",
            "b = 15.0 m",
            "d = 10.0 m",
            "5 storeys",
            "rigid"
        )) {
            assertTrue("the result line does not name \"$fragment\": $line", line.contains(fragment))
        }
    }

    @Test
    fun `a flexible result line carries the first mode and the damping it used`() {
        val line = windInputsUsedLine(flexiblePartial)
        assertTrue(line, line.contains("Sea Coast"))
        assertTrue(line, line.contains("exposure D"))
        assertTrue(line, line.contains("Kzt = 1.30"))
        assertTrue(line, line.contains("Partially enclosed (GCpi ${SbcWind301.GCPI_PARTIALLY_ENCLOSED})"))
        assertTrue(line, line.contains("n1 = 0.50 Hz"))
        assertTrue(line, line.contains("damping = 0.020"))
        assertFalse("a flexible result is not reported as rigid", line.contains("; rigid"))
    }

    @Test
    fun `the exposure the line names is the exposure the Kz values came from`() {
        // One mapping: the line and the engine both call windExposureFor, so this cannot drift from the calculation.
        for (terrain in TerrainCategory.entries) {
            val input = rigidEnclosed.copy(terrainCategory = terrain)
            val exposure = WindLoadCalculator().exposureFor(terrain)
            assertTrue(
                "${terrain.label} is reported as exposure ${exposure.label}",
                windInputsUsedLine(input).contains("exposure ${exposure.label}")
            )
            assertEquals(
                "Exposure ${exposure.label} (SBC 301 Table 26-2)",
                WindLoadCalculator().calculate(input).exposureLabel
            )
        }
    }
}
