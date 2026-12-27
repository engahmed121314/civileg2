// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Guard for the assertion that computes its own expected value: `assertEquals(372.973, max(0.26 *
 * sqrt(30.0) / 420.0, 0.0013) * 250.0 * 440.0, 0.01)`.
 *
 * The expected number and the expression are the same formula, so the test cannot fail, it never calls the
 * engine, and it pins whatever coefficients the expression carries - which is how a retired constant survived
 * a migration that had already replaced it in the engine.
 *
 * The rule is deliberately narrow, because the shape it is drawn from is everywhere: 626 assertions in this
 * tree compare a numeric literal to an expression. Requiring the expression to be built only from numeric
 * literals and pure math - no identifier other than sqrt, max, min, abs, PI or pow - and to contain a square
 * root or a division leaves four. Every one of them is a formula restated: they cannot fail and none of them
 * reaches the engine.
 *
 * [recorded] is not an exemption list. Each entry is printed on every run with the clause its correct value
 * comes from, and the counts are exact in both directions: a new occurrence fails here, and a recorded one
 * that has been replaced by an engine assertion also fails here until its entry leaves the map.
 *
 * What this does not catch, and what the green therefore does not cover: an expression that names a local, as
 * `assertEquals(0.321, expectedKn / 979.8, 0.001)` does - it divides by the very number asserted on the line
 * above and is just as unable to fail, but telling a local from an engine result needs a reading of the test,
 * not a scan. A scanner that guessed would be wrong often enough to be switched off.
 */
class FormulaComparedToItselfGuardTest {

    private companion object {
        const val SELF = "FormulaComparedToItselfGuardTest.kt"
        const val COEFFICIENT_GUARD = "RetiredMinSteelCoefficientGuardTest.kt"
    }

    /** An identifier the expression may use without it being an engine value. */
    private val pureMath = setOf("Math", "math", "sqrt", "max", "min", "abs", "PI", "pow", "kotlin")

    private val call = Regex("\\bassertEquals\\s*\\(")
    private val numericLiteral = Regex("^[-+]?\\d+(?:\\.\\d+)?$")
    private val decimalLiteral = Regex("(?<![\\w.])\\d+\\.\\d+(?![\\w.])")
    private val identifier = Regex("(?<![\\w.])([A-Za-z_]\\w*)")

    /** A recorded self-comparison: how many the file holds, and the clause that replaces the number. */
    private class Recorded(val count: Int, val replaces: String)

    private val recorded: Map<String, Recorded> = mapOf(
        "app/src/test/java/com/civileg/app/domain/calculations/JointShearCheckTest.kt" to Recorded(
            1,
            "ECP 203-2025 Eq 6-57/6-58 and Fig 6-30, the worked example in the test's own comment: Qujmax = " +
                "kj x bj x ... = 979.8 kN. The engine's returned Qujmax for the same joint replaces the formula " +
                "restated here."
        ),
        "app/src/test/java/com/civileg/app/domain/calculations/ecp/ECPRetainingWallStemShearTest.kt" to Recorded(
            1,
            "ECP 203-2025 Eq 4-29: qcu = 0.16 sqrt(fcu/gamma_c) = 0.653197 MPa. The assertion above this line " +
                "already reads shear.limit from the engine, so the expectation belongs to that value."
        ),
        "app/src/test/java/com/civileg/app/domain/calculations/ecp/ECPStaircaseTest.kt" to Recorded(
            1,
            "ECP 203-2025 Eq 4-27: 0.70 sqrt(fcu/gamma_c), capped at 4.4 MPa (Table 4-3), so 4.4272 is the " +
                "uncapped formula and the cap is what the engine returns. The assertion below this line already " +
                "reads row.limit."
        ),
        "app/src/test/java/com/civileg/app/domain/calculations/ecp/EcpMinSteelTest.kt" to Recorded(
            1,
            "ECP 203-2025 Eq 4-9: As,min = max(0.225 sqrt(fcu)/fy, 1.1/fy) x b x d. The engine's " +
                "EcpMinSteel.beamArea on the same section replaces the formula restated here."
        )
    )

    private data class Hit(val path: String, val line: Int, val expected: String, val expression: String)

    @Test
    fun `no formula is compared to itself outside the recorded sites`() {
        val hits = hits()
        val unexpected = hits.filter { it.path !in recorded }
        assertTrue(
            "an assertion that computes its own expected value cannot fail and never reaches the engine. " +
                "Expect the engine's value, or record the file in [recorded] with the clause that replaces " +
                "the number:\n" +
                unexpected.joinToString("\n") { "  ${it.path}:${it.line}: assertEquals(${it.expected}, ${it.expression})" },
            unexpected.isEmpty()
        )
    }

    @Test
    fun `every recorded site is still there with the count recorded`() {
        val hits = hits()
        recorded.forEach { (path, entry) ->
            assertEquals(
                "$path: self-comparing assertions (a new one, or a replaced one that leaves this record stale)",
                entry.count,
                hits.count { it.path == path }
            )
        }
        val report = hits.joinToString("\n") { hit ->
            val replaces = recorded[hit.path]?.replaces ?: "(not recorded)"
            "  ${hit.path}:${hit.line}: assertEquals(${hit.expected}, ${hit.expression})\n      replaced by: $replaces"
        }
        println(
            "Assertions that compute their own expected value (${hits.size} in ${hits.map { it.path }.distinct().size} file(s)):\n$report"
        )
    }

    private fun hits(): List<Hit> = TestSourceScan.testFiles(setOf(SELF, COEFFICIENT_GUARD)).flatMap { file ->
        val path = TestSourceScan.pathOf(file)
        val code = TestSourceScan.codeLines(file, blankStrings = true).joinToString("\n") { it.second }
        val lineStarts = ArrayList<Int>()
        var at = 0
        code.split('\n').forEach { lineStarts += at; at += it.length + 1 }
        call.findAll(code).mapNotNull { match ->
            val args = TestSourceScan.arguments(code, match.range.last)
            if (args.size < 2) return@mapNotNull null
            val expected = args[0].trim()
            val expression = args[1].trim()
            if (!numericLiteral.matches(expected)) return@mapNotNull null
            if (!decimalLiteral.containsMatchIn(expression)) return@mapNotNull null
            if (!expression.contains("sqrt(") && !expression.contains("/")) return@mapNotNull null
            val names = identifier.findAll(expression).map { it.groupValues[1] }.toSet()
            if ((names - pureMath).isNotEmpty()) return@mapNotNull null
            val line = lineStarts.indexOfLast { it <= match.range.first } + 1
            Hit(path, line, expected, expression)
        }
    }
}
