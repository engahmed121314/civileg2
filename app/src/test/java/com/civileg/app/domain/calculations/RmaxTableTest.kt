// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.ecp.ECP2025Flexure
import com.civileg.app.domain.calculations.ecp.ECP2025FlexureLimits
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * One home for the Table 4-1 flexure ceiling.
 *
 * The Rmax of ECP 203-2025 Table 4-1 was written out four times: a table in ECP2025Flexure, the printed table in
 * ECP2025FlexureLimits, a when-ladder in ECPWallOpening and another table in ECPStaircase. All four agreed when this
 * was checked, which is exactly why it was worth fixing: four copies that agree today diverge the first time one is
 * touched, and the divergence would show up as one page capping a section differently from the next.
 *
 * The first two tests pin the numbers and prove the delegating copies still agree. The third is the guard: it fails if
 * any file other than ECP2025FlexureLimits holds five or more of the seven printed values, which is what a second
 * table looks like in source. It does not care what the numbers are, only that they live in one place.
 */
class RmaxTableTest {

    private val grades = listOf(240.0, 350.0, 400.0, 420.0, 500.0, 600.0, 700.0)
    private val printed = listOf(0.214, 0.196, 0.189, 0.186, 0.176, 0.165, 0.155)

    private fun mainSources(): List<File> {
        val roots = listOf(File("src/main/java"), File("app/src/main/java"), File("../app/src/main/java"))
        val root = roots.firstOrNull { it.isDirectory }
            ?: throw AssertionError("could not find main sources from ${File(".").absolutePath}")
        return root.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
    }

    @Test
    fun thePrintedRowsAreWhatTheTableSays() {
        grades.forEachIndexed { i, fy ->
            assertEquals("Rmax at fy $fy", printed[i], ECP2025FlexureLimits.rMax(fy), 1e-9)
        }
        assertEquals("a grade between rows takes the next higher row", 0.186, ECP2025FlexureLimits.rMax(410.0), 1e-9)
        assertEquals("above the last row takes 700", 0.155, ECP2025FlexureLimits.rMax(800.0), 1e-9)
        assertEquals("row grade for 410 is 420", 420.0, ECP2025FlexureLimits.rowGrade(410.0), 1e-9)
    }

    @Test
    fun everyOtherCallerReadsTheSameNumbers() {
        grades.forEach { fy ->
            assertEquals("ECP2025Flexure.rMax at fy $fy", ECP2025FlexureLimits.rMax(fy), ECP2025Flexure.rMax(fy), 1e-9)
            assertEquals(
                "ECP2025Flexure.kLimit at fy $fy",
                ECP2025FlexureLimits.kMax(fy), ECP2025Flexure.kLimit(fy), 1e-9
            )
        }
    }

    @Test
    fun onlyOneFileHoldsTheTable() {
        val offenders = mainSources().mapNotNull { file ->
            val text = file.readText()
            val hits = printed.count { text.contains(it.toString()) }
            if (hits >= 5 && file.name != "ECP2025FlexureLimits.kt") {
                "${file.name} ($hits of 7)"
            } else null
        }
        assertTrue(
            "a second copy of Table 4-1 has appeared: $offenders - the printed row lives in ECP2025FlexureLimits only",
            offenders.isEmpty()
        )
    }
}
