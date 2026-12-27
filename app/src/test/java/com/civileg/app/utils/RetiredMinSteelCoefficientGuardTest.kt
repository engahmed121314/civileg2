// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Guard for the retired ECP minimum-steel numbers: 0.26, 0.0013 and 0.00325.
 *
 * They were the engine's As,min before the 2025 print was read: `max(0.26 sqrt(fcu)/fy, 0.0013) b d`, and
 * 0.00325 was that ratio at fcu 25 and fy 400. The engine now follows Eq 4-9, `max(0.225 sqrt(fcu)/fy,
 * 1.1/fy)` with the clause floors (see [com.civileg.app.domain.calculations.ecp.EcpMinSteel]), so a test
 * that still expects one of those three numbers is either pinning a value the engine no longer produces, or
 * writing the old formula out and comparing it to itself - which cannot fail, and is why the migration went
 * unnoticed.
 *
 * The scan covers every src/test and src/androidTest source set in the repository, app module and core
 * modules alike, with comments removed first. Comments are where those numbers belong: the files that
 * recorded the correction name them in prose, and a guard that failed on the record of the fix would be
 * switched off within a week. A live occurrence - a number in code or in an expected string - is what this
 * fails on.
 *
 * [recorded] is not an exemption list. Each entry is a live occurrence that is real, is waiting on the row
 * that owns the coefficient decision, and is printed on every run together with the clause that replaces it,
 * so whoever picks it up does not have to look the rule up again. The counts are exact in both directions, the
 * same as the limit-direction census: a new occurrence in a recorded file fails here, and a recorded
 * occurrence that has been fixed also fails here until its entry leaves the map, so the map can never
 * describe a tree that is not this one.
 *
 * What this does not catch: the same number written in another form (26.0 / 100.0, 1.3 / 1000), a retired
 * number reached through a named constant, and a test that recomputes the current formula instead of the
 * retired one - that last shape is [FormulaComparedToItselfGuardTest]'s job.
 */
class RetiredMinSteelCoefficientGuardTest {

    private companion object {
        const val SELF = "RetiredMinSteelCoefficientGuardTest.kt"
        const val FORMULA_GUARD = "FormulaComparedToItselfGuardTest.kt"
    }

    /**
     * The retired numbers as whole literals, so 0.26 inside 0.260 or 10.26 does not count, and not as Float
     * literals: the engines carry the coefficient as a Double, while a 0.26f in a test is a fraction of a
     * span or a column width (BeamDiagramCurvesTest asks for the moment at 0.26 of the span). Matching the
     * Float form too would flag layout arithmetic as a steel ratio, and a guard that fires on legitimate code
     * is a guard that gets switched off.
     */
    private val retired: List<Pair<String, Regex>> = listOf(
        "0.26" to Regex("(?<![\\d.])0\\.26(?![\\d.fF])"),
        "0.0013" to Regex("(?<![\\d.])0\\.0013(?![\\d.fF])"),
        "0.00325" to Regex("(?<![\\d.])0\\.00325(?![\\d.fF])")
    )

    /** A live occurrence that is real and is waiting on the coefficient decision, with what replaces it. */
    private class Recorded(val literals: Int, val replaces: String)

    private val recorded: Map<String, Recorded> = mapOf(
        "app/src/test/java/com/civileg/app/domain/calculations/ecp/EcpMinSteelTest.kt" to Recorded(
            2,
            "ECP 203-2025 Eq 4-9: As,min = max(0.225 sqrt(fcu)/fy, 1.1/fy) x b x d, with the floors " +
                "EcpMinSteel.floorRatio applies. The line asserts that formula against itself, so the fix is " +
                "the engine's EcpMinSteel.beamArea on the same section, not the formula rewritten."
        ),
        "app/src/test/java/com/civileg/app/domain/calculations/shearwall/ShearWallNoteArabicCoverageTest.kt" to Recorded(
            1,
            "The 0.26 there is the cross-tie ratio the note quotes for ECP 6-8-3-3-2 (ج), not a pre-2025 As,min: it " +
                "is a percentage of the section written inside the sentence the page prints, and the guard reads a " +
                "number in a string as a coefficient. The sentence is the product's, so it does not move for a guard."
        ),
        "app/src/test/java/com/civileg/app/domain/calculations/ecp/ECPSlabTest.kt" to Recorded(
            1,
            "Slabs and stairs take ECP 203-2025 6-2-1-2-3 item 1, max(0.6/fy, floor) - EcpMinSteel.ratioSlab - " +
                "not the beam Eq 4-9. Which of the two governs EcpSlab.getMinReinforcementRatio is the " +
                "coefficient row's decision; the expectation follows that decision."
        )
    )

    private data class Hit(val path: String, val line: Int, val constant: String, val text: String)

    @Test
    fun `no retired coefficient outside the recorded sites`() {
        val hits = hits()
        val unexpected = hits.filter { it.path !in recorded }
        assertTrue(
            "retired minimum-steel coefficient in the test tree. 0.26, 0.0013 and 0.00325 are the pre-2025 " +
                "As,min; the engine follows Eq 4-9 now. Expect the value the engine produces, or record the " +
                "file in [recorded] with the clause that replaces the number:\n" +
                unexpected.joinToString("\n") { "  ${it.path}:${it.line}: ${it.text}" },
            unexpected.isEmpty()
        )
    }

    @Test
    fun `every recorded site is still there with the count recorded`() {
        val hits = hits()
        recorded.forEach { (path, entry) ->
            val found = hits.filter { it.path == path }
            assertEquals(
                "$path: retired literals in code (a new one, or a fixed one that leaves this record stale)",
                entry.literals,
                found.size
            )
        }
        val report = hits.joinToString("\n") { hit ->
            val replaces = recorded[hit.path]?.replaces ?: "(not recorded)"
            "  ${hit.path}:${hit.line} (${hit.constant}): ${hit.text}\n      replaced by: $replaces"
        }
        println(
            "Retired minimum-steel coefficients still in the test tree, awaiting the coefficient decision " +
                "(${hits.size} literal(s) in ${hits.map { it.path }.distinct().size} file(s)):\n$report"
        )
    }

    private fun hits(): List<Hit> =
        TestSourceScan.testFiles(setOf(SELF, FORMULA_GUARD)).flatMap { file ->
            val path = TestSourceScan.pathOf(file)
            TestSourceScan.codeLines(file).flatMap { (number, text) ->
                retired.filter { (_, regex) -> regex.containsMatchIn(text) }.map { (label, _) ->
                    Hit(path, number, label, text.trim())
                }
            }
        }
}
