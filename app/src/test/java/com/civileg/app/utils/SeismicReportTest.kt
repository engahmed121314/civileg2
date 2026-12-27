// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The seismic report's input block, printed from the inputs the result was computed from.
 *
 * Two defects are pinned here. The block used to be built from the page's fields at the moment the export button was
 * pressed, so a weight edited after Solve printed beside a base shear computed with the old one; and it printed
 * neither of the two values that decide the base shear and cannot be read back off the result - the ECP spectrum
 * column and the SBC Table 12-1 row that supplies R. A sheet that omits those cannot be reproduced from the page that
 * made it.
 */
class SeismicReportTest {

    private val ecp = SeismicInputsUsed(
        designCode = "ECP 201",
        totalWeightKn = 9000.0,
        numFloors = 6,
        avgFloorHeightM = 3.2,
        buildingHeightM = 19.2,
        hazardBasis = "Zone 3  (ag = 0.15g)",
        siteBasis = "Medium Soil (class C)",
        importanceFactor = 1.0,
        responseModification = 4.25,
        basis = "ECP 201 design spectrum Type 1 (All zones of the Republic); Ct = 0.075; " +
            "limited-ductility detailing not confirmed, R reduced to 85%"
    )

    private val sbc = SeismicInputsUsed(
        designCode = "SBC 301-CR-2018",
        totalWeightKn = 12000.0,
        numFloors = 8,
        avgFloorHeightM = 3.0,
        buildingHeightM = 24.0,
        hazardBasis = "Ss = 0.900 g, S1 = 0.350 g, TL = 8.00 s",
        siteBasis = "Site Class D, SDC D",
        importanceFactor = 1.25,
        responseModification = 6.5,
        basis = "SBC 301 Table 12-1 row C4 Moment frame: special reinforced concrete moment frames, R = 6.5"
    )

    @Test
    fun `the report prints every input the result was computed from`() {
        val rows = seismicReportInputs(ecp)
        assertEquals("ECP 201", rows["Design Code"])
        assertEquals("9000.0 kN", rows["Total Seismic Weight (W)"])
        assertEquals("6", rows["Number of Floors"])
        assertEquals("3.20 m", rows["Average Floor Height"])
        assertEquals("19.20 m", rows["Building Height"])
        assertEquals("Zone 3  (ag = 0.15g)", rows["Hazard"])
        assertEquals("Medium Soil (class C)", rows["Site / Soil"])
        assertEquals("1.00", rows["Importance Factor I"])
        assertEquals("4.25", rows["Response Modification R"])
    }

    @Test
    fun `the report prints the R the base shear was computed at, not the typed one`() {
        // The ECP page computes at 85% of the typed R while the detailing is unconfirmed. The block carries the value
        // the engine used, and the basis line says why it is not the typed number.
        assertEquals("4.25", seismicReportInputs(ecp)["Response Modification R"])
        assertTrue(seismicReportInputs(ecp).getValue("Basis").contains("85%"))
    }

    @Test
    fun `the ECP sheet states which spectrum column produced the base shear`() {
        // Type 1 is the page's default. Keeping a default is only honest if the sheet says which column it used.
        val basis = seismicReportInputs(ecp).getValue("Basis")
        assertTrue(basis, basis.contains("design spectrum Type 1"))
        assertTrue(basis, basis.contains("All zones of the Republic"))
    }

    @Test
    fun `the SBC sheet states the Table 12-1 row that supplied R`() {
        val basis = seismicReportInputs(sbc).getValue("Basis")
        assertTrue(basis, basis.contains("Table 12-1 row C4"))
        assertTrue(basis, basis.contains("R = 6.5"))
        assertEquals("6.50", seismicReportInputs(sbc)["Response Modification R"])
        assertEquals("1.25", seismicReportInputs(sbc)["Importance Factor I"])
    }

    @Test
    fun `the line names the values that produced the result`() {
        val line = seismicInputsUsedLine(sbc)
        for (fragment in listOf(
            "SBC 301-CR-2018",
            "W = 12000.0 kN",
            "8 storeys at 3.00 m",
            "H = 24.00 m",
            "Ss = 0.900 g, S1 = 0.350 g, TL = 8.00 s",
            "Site Class D, SDC D",
            "I = 1.25",
            "R = 6.50",
            "Table 12-1 row C4"
        )) {
            assertTrue("the line does not name \"$fragment\": $line", line.contains(fragment))
        }
    }

    @Test
    fun `every number is ASCII with a dot, whatever the device locale is`() {
        // An exported sheet is English (R5). A device set to Arabic digits must not change a character in it.
        val rows = seismicReportInputs(sbc)
        for ((key, value) in rows) {
            for (ch in value) {
                assertTrue(
                    "$key carries a non-ASCII character '$ch': $value",
                    ch.code in 32..126
                )
            }
        }
        assertTrue(seismicInputsUsedLine(ecp).all { it.code in 32..126 })
    }
}
