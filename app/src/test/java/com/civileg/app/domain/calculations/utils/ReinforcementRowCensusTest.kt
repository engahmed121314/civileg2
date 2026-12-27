// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.utils

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

/**
 * No page builds a reinforcement row with the schedule's D, and no page appends a unit to a bar string that already
 * carries one.
 *
 * The strip and raft viewmodels built a diameter row with the schedule's D and the spacing written as a rate, and
 * appended a per-metre to ReinforcementResult.barString in their else branch; the strip screen appended it a third
 * time. So one row read as a rate on the sheet, carried the per-metre twice on the screen, and a row with no steel
 * read "not designed" with a rate stuck to it.
 *
 * Two text patterns, read from the source tree: a string literal that opens with D and an interpolation, and a
 * quoted space-slash-m appended to a bar string. Both are counts of text, not proof: a row assembled in two steps, or built from a
 * constant elsewhere, is not seen here. What it does hold is that the three sites that produced the wrong strings stay
 * gone, and that no new one arrives by copy.
 */
class ReinforcementRowCensusTest {

    private val scopes = listOf("viewmodel", "ui/compose/screens")

    @Test
    fun noPageBuildsADiameterRowWithTheScheduleLetterD() {
        val hits = scan(Regex("\"D\\\$\\{"))
        assertEquals("a row printing D instead of Ø: " + hits, emptyList<String>(), hits)
    }

    @Test
    fun noPageAppendsAPerMetreToABarString() {
        val hits = scan(Regex("\" /m\""))
        assertEquals("a bar row with a unit appended to it: " + hits, emptyList<String>(), hits)
    }

    /**
     * Every printed string that names a bar diameter, across the pages, the engines and the sheets: a note or a mark
     * legend writes the diameter in millimetres, because a diameter sign in a text that is not a callout is a finding
     * on the sheet's glyph check, and the schedule's letter D is not the app's notation either.
     *
     * The four scopes are the ones this class has cleared. A site outside them is not covered by this test.
     */
    @Test
    fun noPrintedStringNamesABarWithTheScheduleLetterD() {
        val hits = scan(
            Regex("D\\$\\{"),
            listOf("viewmodel", "utils", "ui/compose/screens", "domain/calculations/utils")
        )
        assertEquals("a printed string naming a bar with the schedule's D: " + hits, emptyList<String>(), hits)
    }

    private fun scan(pattern: Regex, scopes: List<String> = this.scopes): List<String> {
        val root = sourceRoot()
        return scopes.flatMap { scope ->
            File(root, scope).walkTopDown()
                .filter { it.isFile && it.extension == "kt" }
                .flatMap { file ->
                    val text = file.readText()
                    pattern.findAll(text).map { match ->
                        val line = text.substring(0, match.range.first).count { it == '\n' } + 1
                        file.relativeTo(root).invariantSeparatorsPath + ":" + line
                    }.toList()
                }.toList()
        }.sorted()
    }

    private fun sourceRoot(): File {
        val candidates = listOf(
            File("src/main/java/com/civileg/app"),
            File("app/src/main/java/com/civileg/app"),
            File("../app/src/main/java/com/civileg/app")
        )
        return candidates.firstOrNull { it.isDirectory }
            ?: throw AssertionError(
                "source tree not found from " + File(".").absolutePath +
                    "; looked in " + candidates.joinToString { it.absolutePath }
            )
    }
}
