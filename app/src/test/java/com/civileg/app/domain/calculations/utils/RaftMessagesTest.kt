package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.calculations.utils.RaftFoundationEngine.RaftProblem
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The raft page's refusals must reach an Arabic screen in Arabic.
 *
 * The engine's sentences stay English (calc text, notes, sheet, existing tests). What the page prints comes from
 * [RaftMessages], and these tests are what stops a new refusal, or a new value of [RaftProblem], from arriving as a
 * Latin sentence inside the Arabic interface.
 *
 * COMPILED-NEVER-RUN: written without an Android build in reach. The first execution is CI.
 */
class RaftMessagesTest {

    /** Symbols the app prints in every language. A Latin run outside this set is an English word that leaked. */
    private val allowedLatin = setOf("fcu", "fy", "Pu", "Ps", "Esoil", "K", "mm", "MPa", "kPa")

    private fun latinRuns(text: String): List<String> =
        Regex("[A-Za-z][A-Za-z0-9]*").findAll(text).map { it.value }.toList()

    @Test
    fun `every refusal has Arabic wording and no English words`() {
        RaftProblem.values().forEach { problem ->
            for (column in listOf(null, 0, 2)) {
                val text = RaftMessages.arabic(problem, column)
                assertTrue("$problem ($column) has no Arabic wording", text.isNotBlank())
                assertTrue("$problem ($column) is not Arabic: $text", Regex("[\\u0600-\\u06FF]").containsMatchIn(text))
                val leaked = latinRuns(text).filterNot { it in allowedLatin }
                assertTrue("$problem ($column) carries Latin words the screen would print: $leaked", leaked.isEmpty())
            }
        }
    }

    @Test
    fun `Arabic wording prints no Latin digit`() {
        RaftProblem.values().forEach { problem ->
            val text = RaftMessages.arabic(problem, 2)
            assertFalse("$problem prints a Latin digit: $text", text.any { it in '0'..'9' })
        }
    }

    @Test
    fun `a refusal about a column names that column as the page numbers it`() {
        val columnProblems = listOf(
            RaftProblem.COLUMN_SIZE, RaftProblem.COLUMN_LOADS, RaftProblem.COLUMN_OUTSIDE, RaftProblem.PUNCHING_EDGES
        )
        columnProblems.forEach { problem ->
            assertTrue("$problem does not name the third column", RaftMessages.arabic(problem, 2).contains("العمود ٣"))
            assertTrue("$problem does not name the first column", RaftMessages.arabic(problem, 0).contains("العمود ١"))
            assertTrue("$problem in English does not name the third column", RaftMessages.english(problem, 2).contains("Column 3"))
        }
    }

    @Test
    fun `the engine names the problem and the page turns it into Arabic`() {
        val input = RaftFoundationEngine.Input(
            raftWidthMm = 6000.0, raftLengthMm = 6000.0, thicknessMm = 600.0,
            columns = listOf(
                RaftFoundationEngine.Column(1500.0, 1500.0, 400.0, 400.0, 1500.0, 1000.0),
                RaftFoundationEngine.Column(4500.0, 1500.0, 400.0, 400.0, 1500.0, 1000.0),
                // x - width/2 = 100 - 200 < 0: the third column stands outside the raft.
                RaftFoundationEngine.Column(100.0, 4500.0, 400.0, 400.0, 1500.0, 1000.0)
            ),
            soilAllowableKpa = 150.0, fcu = 25.0, fy = 360.0, code = DesignCode.ECP
        )
        val refusal = try {
            RaftFoundationEngine.design(input)
            null
        } catch (e: RaftFoundationEngine.RaftInputException) {
            e
        }
        assertNotNull("the outside column was accepted; the page would have printed no refusal at all", refusal)
        assertEquals(RaftProblem.COLUMN_OUTSIDE, refusal!!.problem)
        assertEquals(2, refusal.columnIndex)
        // The engine's own sentence is unchanged: it is the calc text the notes and the existing tests read.
        assertEquals("Column 3 is not inside the raft outline.", refusal.message)
        // What the screen prints is the Arabic line, and it names the column the page numbers third.
        val shown = RaftMessages.arabic(refusal.problem, refusal.columnIndex)
        assertTrue(shown, shown.contains("العمود ٣"))
        assertTrue(shown, shown.contains("خارج حدود اللبشة"))
    }
}
