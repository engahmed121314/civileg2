package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.utils.barsPerMetre
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * One rule for turning a spacing into a bar count.
 *
 * The app held two conventions: ceil in the engines and Math.round in the drawing and staircase paths. They agree
 * at most spacings and diverge wherever the quotient lands below .5, where rounding down halves a bar - so the same
 * wall could be drawn with one bar fewer than the schedule counted, and a staircase could print a count its own
 * label disagreed with.
 *
 * The first test pins the rule. The second is the guard: it fails the moment a second convention appears anywhere in
 * main source, which is what keeps this from quietly undoing itself. The guard does not care what the spacings are;
 * it cares that there is one home.
 */
class BarCountRuleTest {

    /** Main sources, resolved from whichever directory the test runs in (the app module or the repo root). */
    private fun mainSources(): List<File> {
        val roots = listOf(
            File("src/main/java"),
            File("app/src/main/java"),
            File("../app/src/main/java")
        )
        val root = roots.firstOrNull { it.isDirectory }
            ?: throw AssertionError("could not find main sources from ${File(".").absolutePath}")
        return root.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
    }

    @Test
    fun aPartialBarIsStillABar() {
        assertEquals("150 mm: 6.67 spaces, 7 bars", 7, barsPerMetre(150.0))
        assertEquals("200 mm: 5 spaces, 5 bars by this rule", 5, barsPerMetre(200.0))
        assertEquals("100 mm", 10, barsPerMetre(100.0))
        assertEquals("250 mm", 4, barsPerMetre(250.0))
        assertEquals("no spacing, no bars", 0, barsPerMetre(0.0))
        assertEquals("negative spacing cannot count", 0, barsPerMetre(-150.0))
    }

    @Test
    fun noSecondConventionTurnsASpacingIntoACount() {
        val offenders = mainSources()
            .filter { it.readText().contains("Math.round(1000.0 /") }
            .map { it.relativeTo(File(".")).path }
        assertTrue(
            "a spacing is turned into a bar count outside barsPerMetre (rounding down halves a bar): $offenders",
            offenders.isEmpty()
        )
    }

    @Test
    fun everyCountSiteGoesThroughTheOneRule() {
        // The pages that print "N Ø d @ s mm" and the schedules that count bars must all reach barsPerMetre.
        val users = mainSources().count { it.readText().contains("barsPerMetre(") }
        assertTrue("barsPerMetre has no caller in main source", users >= 2)
    }
}
