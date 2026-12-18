package com.civileg.app.utils

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * A bar diameter is written with Ø, never with a Latin D.
 *
 * "D16" on a printed sheet is not this app's notation, and a reader cannot tell it from a mark. It was built in two view
 * models - the strip and the raft - which is why the defect appeared in the report text and in the drawing text of the
 * same two sheets. This scans the production sources so a third one fails here instead of on a sheet.
 */
class BarDiameterNotationTest {

    /**
     * Any diameter written with a Latin D, not only the two shapes this started with.
     *
     * The first version matched a literal beginning "D${...dia...}" and the publisher found seven sites it could not see:
     * engine notes ("d uses bar D${ASSUMED_BAR_MM}"), the drawing's own callouts ("x D${fmt(barDiaMm)}"), and a column
     * bar note. A diameter is a D followed by a template expression anywhere in a string literal, whatever the expression is
     * called and wherever in the line it sits - so the pattern is that, and a green here means no such string exists anywhere in src/main.
     */
    private val diameterWithLatinD = Regex("D\\$\\{")

    @Test
    fun `no source builds a bar diameter with a Latin D`() {
        val root = File("src/main/java")
        val offenders = ArrayList<String>()
        root.walkTopDown().filter { it.isFile && it.extension == "kt" }.forEach { file ->
            file.readLines().forEachIndexed { i, line ->
                val trimmed = line.trim()
                if (!trimmed.startsWith("//") && !trimmed.startsWith("*") && diameterWithLatinD.containsMatchIn(line)) {
                    offenders.add("${file.path}:${i + 1}: $trimmed")
                }
            }
        }
        assertTrue("a bar diameter is written with Ø, not D: $offenders", offenders.isEmpty())
    }
}
