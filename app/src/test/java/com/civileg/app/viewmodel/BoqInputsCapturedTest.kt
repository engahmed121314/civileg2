// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.viewmodel

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The BOQ quantities a sheet prints are the ones the design it describes was made with.
 *
 * The census found three pages - pile group, tank, retaining wall - printing an excavation depth, a working space, a
 * blinding thickness or a trench width read from a plain field at the moment the export button was pressed. Those
 * numbers do not decide a check, so this is the lesser half of the defect the wind, seismic and combined-footing
 * reports had, but it is the same shape: edit the depth after Solve and the sheet shows a depth the design never saw.
 *
 * The fix is the same capture: calculate() keeps the values with the design, the export reads the copy. This reads the
 * wiring, which is the weak shape; pressing export after editing the depth and reading the PDF back would pin it and
 * needs a device.
 */
class BoqInputsCapturedTest {

    private fun source(name: String): String {
        val rel = "main/java/com/civileg/app/viewmodel/$name.kt"
        val candidates = listOf(File("src/$rel"), File("app/src/$rel"))
        val file = candidates.firstOrNull { it.isFile }
            ?: error("$name.kt not found from ${File(".").absolutePath}; tried $candidates")
        return file.readText()
    }

    private fun assertCaptured(name: String, fields: List<String>) {
        val s = source(name)
        for (field in fields) {
            val live = field.replaceFirstChar { it.lowercase() }
            assertTrue(
                "$name does not capture $field with the design it belongs to",
                s.contains("solved$field = $live")
            )
            assertTrue(
                "$name does not declare a captured copy of $field",
                s.contains("private var solved$field")
            )
            assertTrue(
                "$name does not print the captured $field",
                s.contains("\" to \"\$solved$field")
            )
            assertFalse(
                "$name still prints the live $field in the input block",
                Regex("\" to \"\\\$$live m\"").containsMatchIn(s)
            )
        }
    }

    @Test
    fun `the pile group sheet prints the quantities its design was made with`() {
        assertCaptured("PileFoundationViewModel", listOf("ExcavationDepthM", "WorkingSpaceM", "BlindingThicknessM"))
    }

    @Test
    fun `the tank sheet prints the quantities its design was made with`() {
        assertCaptured("TankViewModel", listOf("ExcavationDepthM", "BlindingThicknessM"))
    }

    @Test
    fun `the retaining wall sheet prints the trench its design was made with`() {
        assertCaptured("RetainingWallViewModel", listOf("ExcavationDepthM", "BackfillWidthM"))
    }
}
