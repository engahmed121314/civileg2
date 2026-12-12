package com.civileg.app.viewmodel

import com.civileg.app.utils.TestSourceScan
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Guard for the ViewModels: real work does not run on a main-thread `viewModelScope.launch`.
 *
 * The census that found the 27 engine launches was a keyword scan, and it still missed the BOQ take-off
 * (behind two local helpers), three export sheets and two bar-bending schedules. This guard does not care
 * where a call came from: it walks every `viewModelScope.launch` in the package, drops the bodies of
 * `withContext` blocks that are not on `Dispatchers.Main`, and fails when a work call is left in what
 * remains. A new launch that computes, renders or exports on the UI thread fails here without anyone
 * remembering to extend a list, and a `withContext` deleted from an existing site fails here too.
 *
 * What it cannot see: a suspend helper that itself runs work without switching dispatchers (invisible from
 * the launch), a work call spelled with a name no pattern below matches, and a `withContext` whose block
 * computes but is handed the wrong dispatcher. Those stay with a reader.
 */
class MainThreadWorkGuardTest {

    /** Calls that compute, render or export. A factory lookup or a model constructor is not one of them. */
    private val work = listOf(
        Regex("""\bcalculateElementBoq\."""),
        Regex("""\bestimationEngine\."""),
        Regex("""\bcalculatorEngine\."""),
        Regex("""\bdesignEngine\."""),
        Regex("""\bdesigner\.design"""),
        Regex("""\bDxfBitmapRenderer\.render"""),
        Regex("""\bPdfDrawingGenerator\."""),
        Regex("""\bBbsGenerator\."""),
        Regex("""\bFlatSlabDetailing\.scheduleSteelKg"""),
        Regex("""\bBoqEstimator\."""),
        Regex("""\bExportManager\("""),
        Regex("""\.exportReportAndDxf\("""),
        Regex("""\b(RaftTakeoff|StripTakeoff|StrapTakeoff)\.""")
    )

    private fun viewModelDir() = File(TestSourceScan.repositoryRoot(), "app/src/main/java/com/civileg/app/viewmodel")

    @Test
    fun noWorkRunsOnAMainThreadLaunch() {
        val dir = viewModelDir()
        assertTrue("viewmodel package missing at ${dir.path}", dir.isDirectory)

        val findings = ArrayList<String>()
        var launches = 0
        dir.listFiles { file: File -> file.extension == "kt" }!!
            .sortedBy { it.name }
            .forEach { file ->
                val masked = mask(file.readText())
                bareLaunchBodies(masked).forEach { (start, end) ->
                    launches++
                    val bodyFirstLine = masked.substring(0, start).count { it == '\n' } + 1
                    remainingAfterDispatchedWork(masked.substring(start, end))
                        .lines()
                        .forEachIndexed { i, line ->
                            if (work.any { it.containsMatchIn(line) }) {
                                findings += "${TestSourceScan.pathOf(file)}:${bodyFirstLine + i}: ${line.trim()}"
                            }
                        }
                }
            }

        assertTrue("the scan read only $launches launches; the guard is broken, not the code", launches >= 25)
        assertTrue(
            "work on a main-thread viewModelScope.launch:\n" + findings.joinToString("\n"),
            findings.isEmpty()
        )
    }

    @Test
    fun theSitesThisGuardWasWrittenForAreStillScanned() {
        val dir = viewModelDir()
        listOf(
            "BOQViewModel.kt",
            "RaftFoundationViewModel.kt",
            "StripFoundationViewModel.kt",
            "StrapFootingViewModel.kt",
            "RetainingWallViewModel.kt",
            "FlatSlabViewModel.kt"
        ).forEach { name ->
            assertTrue("$name moved or was renamed; this guard no longer covers it", File(dir, name).isFile)
        }
    }

    // ── scanning ─────────────────────────────────────────────────────────────────────────────────────────

    /** Comments and string contents blanked, length preserved so offsets still address the original text. */
    private fun mask(text: String): String {
        val out = StringBuilder(text.length)
        var i = 0
        while (i < text.length) {
            val c = text[i]
            when {
                c == '/' && i + 1 < text.length && text[i + 1] == '/' -> {
                    while (i < text.length && text[i] != '\n') { out.append(' '); i++ }
                }
                c == '/' && i + 1 < text.length && text[i + 1] == '*' -> {
                    while (i < text.length && !(text[i] == '*' && i + 1 < text.length && text[i + 1] == '/')) {
                        out.append(if (text[i] == '\n') '\n' else ' '); i++
                    }
                    repeat(2) { if (i < text.length) { out.append(' '); i++ } }
                }
                text.startsWith("\"\"\"", i) -> {
                    repeat(3) { out.append(' '); i++ }
                    while (i < text.length && !text.startsWith("\"\"\"", i)) {
                        out.append(if (text[i] == '\n') '\n' else ' '); i++
                    }
                    if (i < text.length) { repeat(3) { out.append(' '); i++ } }
                }
                c == '"' -> {
                    out.append(' '); i++
                    while (i < text.length && text[i] != '"' && text[i] != '\n') {
                        if (text[i] == '\\' && i + 1 < text.length) { out.append(' '); i++ }
                        out.append(' '); i++
                    }
                    if (i < text.length && text[i] == '"') { out.append(' '); i++ }
                }
                else -> { out.append(c); i++ }
            }
        }
        return out.toString()
    }

    /** Offsets of the body of every `viewModelScope.launch { … }` that passes no dispatcher. */
    private fun bareLaunchBodies(masked: String): List<Pair<Int, Int>> {
        val out = ArrayList<Pair<Int, Int>>()
        var from = 0
        while (true) {
            val at = masked.indexOf("viewModelScope.launch", from)
            if (at < 0) return out
            from = at + "viewModelScope.launch".length
            var i = from
            while (i < masked.length && masked[i].isWhitespace()) i++
            if (i < masked.length && masked[i] == '(') {
                // An explicit dispatcher: not this guard's business.
                i = matching(masked, i, '(', ')')
                if (i < 0) return out
                from = i + 1
                continue
            }
            if (i < masked.length && masked[i] == '{') {
                val close = matching(masked, i, '{', '}')
                if (close < 0) return out
                out += (i + 1) to close
                from = close + 1
            }
        }
    }

    /** The body with every `withContext(…) { … }` block blanked, except a block on Dispatchers.Main. */
    private fun remainingAfterDispatchedWork(body: String): String {
        val out = StringBuilder(body)
        var from = 0
        while (true) {
            val at = body.indexOf("withContext", from)
            if (at < 0) return out.toString()
            var open = at + "withContext".length
            while (open < body.length && body[open].isWhitespace()) open++
            if (open >= body.length || body[open] != '(') { from = at + 1; continue }
            val closeParen = matching(body, open, '(', ')')
            if (closeParen < 0) return out.toString()
            val onMain = body.substring(open + 1, closeParen).contains("Dispatchers.Main")
            var brace = closeParen + 1
            while (brace < body.length && body[brace].isWhitespace()) brace++
            if (brace < body.length && body[brace] == '{') {
                val closeBrace = matching(body, brace, '{', '}')
                if (closeBrace < 0) return out.toString()
                if (!onMain) {
                    for (k in at until closeBrace) if (out[k] != '\n') out.setCharAt(k, ' ')
                }
                from = closeBrace + 1
            } else {
                from = closeParen + 1
            }
        }
    }

    /** Index of the closer matching the opener at [open], or -1. */
    private fun matching(text: String, open: Int, opener: Char, closer: Char): Int {
        var depth = 0
        var i = open
        while (i < text.length) {
            when (text[i]) {
                opener -> depth++
                closer -> { depth--; if (depth == 0) return i }
            }
            i++
        }
        return -1
    }
}
