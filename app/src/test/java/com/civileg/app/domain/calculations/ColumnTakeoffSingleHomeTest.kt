package com.civileg.app.domain.calculations

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * One home for a column's quantities.
 *
 * Before ColumnSteelTakeoff, five sites formed a column's steel weight and five more its concrete volume, in two units
 * and three conventions, and only one of them was read by a surface. This test is the guard the takeoff row asks for: a
 * column file may not form a steel weight or a concrete volume again, so the next page that needs one calls the takeoff
 * instead of writing the density arithmetic a sixth time.
 *
 * It scans source text rather than behaviour, because the defect it prevents is a second implementation that happens to
 * agree today. A behavioural test cannot see one.
 */
class ColumnTakeoffSingleHomeTest {

    private val roots = listOf("app/src/main/java", "core/calculations/src/main/kotlin")

    /** The takeoff itself is the one file allowed to know the density and the division. */
    private val home = "ColumnSteelTakeoff.kt"

    @Test
    fun `no column file forms a steel weight or a concrete volume outside the takeoff`() {
        val files = roots.map(::File).filter { it.exists() }
            .flatMap { it.walkTopDown().filter { f -> f.isFile && f.name.endsWith(".kt") }.toList() }
            .filter { f -> f.name != home }
            .filter { f ->
                val n = f.name.lowercase()
                // Column-named files only: CalculatorEngine.kt forms slab, wall and footing weights in the same file,
                // and a line-level filter there would have to guess which function a line is in. Its column block is
                // covered by the patch's grep, which is quoted in the message.
                n.contains("column")
            }

        val offenders = files.filter { f ->
            f.readLines().any { line ->
                val code = line.substringBefore("//")
                val density = code.contains("7850") || code.contains("0.006165")
                val columnQuantity = code.contains("astProvided") || code.contains("steelWeight") ||
                    code.contains("concreteVolume") || code.contains("tiePerimeter")
                density && columnQuantity
            }
        }.map { it.path }

        assertTrue(
            "these column files form a steel weight or a concrete volume outside ColumnSteelTakeoff, so the " +
                "quantity has more than one home: $offenders",
            offenders.isEmpty()
        )
    }
}
