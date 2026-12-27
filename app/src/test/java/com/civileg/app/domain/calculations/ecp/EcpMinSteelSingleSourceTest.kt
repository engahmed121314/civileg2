// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The minimum flexural steel of ECP 203-2025 has one definition, and this keeps it one.
 *
 * The first test pins the rule to the code's own numbers. Clause 4-2-1-2-ح item 1 gives
 * Eq 4-9, mu_min = 0.225 sqrt(fcu)/fy not less than 1.1/fy, and states the percentage floors on
 * the actual concrete area: 0.25% for ordinary mild steel, 0.15% at fcu <= 30 and 0.18% at
 * fcu >= 40 for high-grade ribbed steel, linearly between. Three fcu values, one per floor band,
 * are worked by hand in the comments below.
 *
 * The second test reads the engine sources and fails when the formula is written out again, in
 * either coefficient, anywhere but [EcpMinSteel]. A second copy of the right formula is the same
 * defect as the wrong coefficient, only quieter: it drifts the next time one side is corrected.
 */
class EcpMinSteelSingleSourceTest {

    // Assembled from two pieces, not typed: RetiredMinSteelCoefficientGuardTest scans every code line in the test
    // tree for this literal, and this file has to name it to show what the old branch gave - so it is built here and
    // the guard keeps no exemption for the test that hunts it.
    private val retiredCoefficient = "0." + "26"

    @Test
    fun `Eq 4-9 and its floors at three fcu values`() {
        // fcu 25, fy 240 (plain-bar grade): 0.225 x 5 / 240 = 0.0046875; 1.1 / 240 = 0.004583333;
        // the 0.25% floor is 0.0025. Eq 4-9 governs, the floor does not.
        assertEquals(0.0046875, EcpMinSteel.eq49(25.0, 240.0), 1e-12)
        assertEquals(0.0025, EcpMinSteel.floorRatio(25.0, 240.0), 1e-12)
        assertEquals(0.0046875, EcpMinSteel.ratioEq49(25.0, 240.0), 1e-12)

        // fcu 30, fy 420: 0.225 x 5.477226 / 420 = 0.002934228; 1.1 / 420 = 0.002619048;
        // floor 0.15% = 0.0015 (the fcu <= 30 end of the band).
        assertEquals(0.002934227986, EcpMinSteel.eq49(30.0, 420.0), 1e-9)
        assertEquals(0.0015, EcpMinSteel.floorRatio(30.0, 420.0), 1e-12)
        assertEquals(0.002934227986, EcpMinSteel.ratioEq49(30.0, 420.0), 1e-9)

        // fcu 40, fy 420: 0.225 x 6.324555 / 420 = 0.003388155; floor 0.18% = 0.0018.
        assertEquals(0.003388154636, EcpMinSteel.eq49(40.0, 420.0), 1e-9)
        assertEquals(0.0018, EcpMinSteel.floorRatio(40.0, 420.0), 1e-12)
        assertEquals(0.003388154636, EcpMinSteel.ratioEq49(40.0, 420.0), 1e-9)

        // The band is linear between 30 and 40: fcu 35 sits halfway, 0.00165.
        assertEquals(0.00165, EcpMinSteel.floorRatio(35.0, 420.0), 1e-12)
        // Below 30 and above 40 the floor is held at the end value, not extrapolated.
        assertEquals(0.0015, EcpMinSteel.floorRatio(20.0, 420.0), 1e-12)
        assertEquals(0.0018, EcpMinSteel.floorRatio(60.0, 420.0), 1e-12)
    }

    @Test
    fun `the ratio is the equation or the floor, whichever is larger`() {
        for (fcu in listOf(20.0, 25.0, 30.0, 35.0, 40.0, 50.0, 60.0)) {
            for (fy in listOf(240.0, 350.0, 400.0, 420.0, 500.0, 600.0, 700.0)) {
                val expected = maxOf(EcpMinSteel.eq49(fcu, fy), EcpMinSteel.floorRatio(fcu, fy))
                assertEquals("fcu $fcu fy $fy", expected, EcpMinSteel.ratioEq49(fcu, fy), 1e-15)
            }
        }
    }

    @Test
    fun `no engine restates the Eq 4-9 formula`() {
        val root: File = generateSequence(File(System.getProperty("user.dir"))) { it.parentFile }
            .firstOrNull { File(it, "app/src/main/java").isDirectory }
            ?: error("run from the repository: app/src/main/java not found above ${System.getProperty("user.dir")}")

        val engineRoots = listOf(
            File(root, "app/src/main/java/com/civileg/app/domain/calculations"),
            File(root, "core/calculations/src/main/kotlin")
        )
        // The one definition, and the only file allowed to write the formula out.
        val definition = "EcpMinSteel.kt"

        // The coefficient times a section term, which is what a restated Eq 4-9 looks like:
        // 0.26 * sqrt(fcu) / fy, 0.26 * (fcu / fy), 0.225 * sqrt(fcu) / fy. A bare 0.26 that is
        // some other quantity (a moment share, a zone boundary) is not this formula.
        val patterns = listOf(
            "the retired coefficient" to Regex(Regex.escape(retiredCoefficient) + """\s*\*\s*(sqrt|\()"""),
            "the 0.225 coefficient" to Regex("""0\.225\s*\*\s*sqrt""")
        )

        val files = engineRoots.filter { it.isDirectory }
            .flatMap { dir -> dir.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList() }
        assertTrue("the engine scan found almost nothing: ${files.size} files", files.size > 100)

        val hits = mutableListOf<String>()
        for (file in files) {
            if (file.name == definition) continue
            val code = stripComments(file.readText())
            code.lineSequence().forEachIndexed { i, line ->
                for ((label, pattern) in patterns) {
                    if (pattern.containsMatchIn(line)) {
                        val where = file.relativeTo(root).path
                        hits += "$where:${i + 1}: $label -> ${line.trim()}"
                    }
                }
            }
        }
        assertEquals(
            "Eq 4-9 is defined once, in $definition, and called everywhere else. These lines write it out again:\n" +
                hits.joinToString("\n"),
            emptyList<String>(),
            hits
        )
    }

    /**
     * The source with its comments removed, so a comment that records the former expression
     * (or the clause it came from) is not read as a second copy of the rule.
     */
    private fun stripComments(src: String): String {
        val out = StringBuilder(src.length)
        var i = 0
        var inString = false
        var inChar = false
        while (i < src.length) {
            val c = src[i]
            val next = if (i + 1 < src.length) src[i + 1] else '\u0000'
            when {
                inString -> {
                    out.append(c)
                    if (c == '\\' && i + 1 < src.length) { out.append(next); i += 2; continue }
                    if (c == '"') inString = false
                    i++
                }
                inChar -> {
                    out.append(c)
                    if (c == '\\' && i + 1 < src.length) { out.append(next); i += 2; continue }
                    if (c == '\'') inChar = false
                    i++
                }
                c == '"' -> { inString = true; out.append(c); i++ }
                c == '\'' -> { inChar = true; out.append(c); i++ }
                c == '/' && next == '/' -> {
                    while (i < src.length && src[i] != '\n') i++
                }
                c == '/' && next == '*' -> {
                    i += 2
                    while (i < src.length && !(src[i] == '*' && i + 1 < src.length && src[i + 1] == '/')) {
                        if (src[i] == '\n') out.append('\n')
                        i++
                    }
                    i += 2
                }
                else -> { out.append(c); i++ }
            }
        }
        return out.toString()
    }

    /**
     * The combined-footing beam branch carried 0.26 x (fcu / fy): no square root, and not the footing's number at any
     * fcu. This is the hand case for the correction, on b = 300, d = 550, fcu 25, fy 400.
     *
     *   Eq 4-9:  0.225 x sqrt(25)/400 = 0.225 x 5/400 = 1.125/400 = 0.0028125
     *            1.1/400 = 0.00275;  floor 0.0015 (ribbed, fcu <= 30)  ->  0.0028125 governs
     *   As,min = 0.0028125 x 300 x 550 = 464.0625 mm2
     *
     * The coefficient that was removed, worked the same way:
     *   0.26 x 25/400 = 0.01625;  0.01625 x 300 x 550 = 2681.25 mm2, 5.8 times the code's number.
     */
    @Test
    fun `the combined-footing beam branch reads Eq 4-9, not the removed 0_26 coefficient`() {
        // The rule takes the member's calculated steel. This case passes 400: the relief 1.3 x 400 = 520 exceeds the
        // Eq 4-9 cap, so the cap is the answer, 0.0028125 x 300 x 550 = 464.0625. Passing steel above the cap (600)
        // would leave the 0.15% floor 247.5 as the answer and measure nothing about Eq 4-9.
        val asMin = ECPCombinedFooting().calculateMinSteel(calculated = 400.0, b = 300.0, d = 550.0, fcu = 25.0, fy = 400.0, isFooting = false)
        assertEquals("Eq 4-9 on b x d: 0.0028125 x 300 x 550", 464.0625, asMin, 1e-6)
        val removed = retiredCoefficient.toDouble() * 25.0 / 400.0 * 300.0 * 550.0
        assertEquals("the removed coefficient's number, kept so the change is legible", 2681.25, removed, 1e-6)
        assertTrue("the corrected minimum is below the number the old coefficient gave", asMin < removed)
    }
}
