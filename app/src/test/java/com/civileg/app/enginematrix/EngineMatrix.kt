package com.civileg.app.enginematrix

import java.io.File
import kotlin.math.abs

/**
 * Shared recorder for the engine matrix. One MatrixRun per page. Every row keeps page, code, case, check,
 * the kind of evidence (HAND_PIN has the arithmetic written in the test, INVARIANT is a property check,
 * GAP records that no check exists) and the verdict. finish() writes a CSV and throws one AssertionError that
 * lists every failed row with expected and actual, so a single run shows all failures, not the first one.
 */
class MatrixRun(private val page: String) {
    enum class Kind { HAND_PIN, INVARIANT, GAP, DOCUMENTED }
    enum class Verdict { PASS, FAIL, NO_CHECK, DOCUMENTED_DIFFERENCE }
    data class Row(
        val page: String, val code: String, val case: String, val check: String,
        val kind: Kind, val verdict: Verdict, val expected: String, val actual: String,
        val predictedFail: Boolean = false
    )

    val rows = mutableListOf<Row>()

    /** Hand-derived pin: [expected] comes from arithmetic written next to the call, [actual] from the engine. */
    fun pin(code: String, case: String, check: String, expected: Double, actual: Double, tol: Double) {
        val ok = !expected.isNaN() && !actual.isNaN() && abs(expected - actual) <= tol
        rows += Row(page, code, case, check, Kind.HAND_PIN, if (ok) Verdict.PASS else Verdict.FAIL,
            "$expected (+/-$tol)", "$actual")
    }

    fun pinText(code: String, case: String, check: String, expected: String, actual: String) {
        rows += Row(page, code, case, check, Kind.HAND_PIN, if (expected == actual) Verdict.PASS else Verdict.FAIL, expected, actual)
    }

    /** Property that must hold for the cell. [expected] and [actual] describe the property in words and values. */
    fun invariant(code: String, case: String, check: String, ok: Boolean, expected: String, actual: String, predictedFail: Boolean = false) {
        rows += Row(page, code, case, check, Kind.INVARIANT, if (ok) Verdict.PASS else Verdict.FAIL, expected, actual, predictedFail)
    }

    /** The engine must throw [IllegalArgumentException] for this input. */
    fun rejects(code: String, case: String, check: String, block: () -> Unit) {
        val thrown = try { block(); null } catch (t: Throwable) { t }
        val ok = thrown is IllegalArgumentException
        rows += Row(page, code, case, check, Kind.INVARIANT, if (ok) Verdict.PASS else Verdict.FAIL,
            "IllegalArgumentException", thrown?.let { it::class.java.simpleName + ": " + it.message } ?: "no exception")
    }

    /** A row with no check today. Counted in the report as NO_CHECK, never as a pass. */
    fun gap(code: String, case: String, check: String, reason: String) {
        rows += Row(page, code, case, check, Kind.GAP, Verdict.NO_CHECK, "-", reason)
    }

    /** A known, explained difference between the engine and a printed value. Reported, never counted as a pass or a failure. */
    fun documented(code: String, case: String, check: String, printed: String, engine: String, why: String) {
        rows += Row(page, code, case, check, Kind.DOCUMENTED, Verdict.DOCUMENTED_DIFFERENCE, printed, "$engine ($why)")
    }

    fun summary(): String {
        val pins = rows.count { it.kind == Kind.HAND_PIN }
        val inv = rows.count { it.kind == Kind.INVARIANT }
        val gaps = rows.count { it.kind == Kind.GAP }
        val docs = rows.count { it.kind == Kind.DOCUMENTED }
        val fails = rows.count { it.verdict == Verdict.FAIL }
        val predicted = rows.count { it.verdict == Verdict.FAIL && it.predictedFail }
        val predictedButPassed = rows.count { it.verdict == Verdict.PASS && it.predictedFail }
        return "page=$page rows=${rows.size} handPin=$pins invariant=$inv noCheck=$gaps documentedDifference=$docs fail=$fails " +
            "failExpectedFromReading=$predicted failNew=${fails - predicted} predictedButPassed=$predictedButPassed"
    }

    fun finish() {
        runCatching {
            val dir = File(System.getProperty("java.io.tmpdir"), "engine-matrix").apply { mkdirs() }
            File(dir, "$page.csv").writeText(
                "page,code,case,check,kind,verdict,expected,actual\n" +
                    rows.joinToString("\n") { r ->
                        listOf(r.page, r.code, r.case, r.check, r.kind, r.verdict, r.expected, r.actual)
                            .joinToString(",") { "\"" + it.toString().replace("\"", "'") + "\"" }
                    }
            )
        }
        println(summary())
        val failed = rows.filter { it.verdict == Verdict.FAIL }
        if (failed.isNotEmpty()) {
            throw AssertionError(
                summary() + "\n" + failed.joinToString("\n") {
                    "FAIL${if (it.predictedFail) "[PREDICTED-FROM-READING]" else "[NEW]"} page=${it.page} code=${it.code} case=${it.case} check=${it.check} expected=${it.expected} actual=${it.actual}"
                }
            )
        }
    }
}
