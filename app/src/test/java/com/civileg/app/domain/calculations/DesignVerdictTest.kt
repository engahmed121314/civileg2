package com.civileg.app.domain.calculations

import com.civileg.app.domain.entities.FrameColumnDesign
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * One vocabulary for every verdict the frames sheet prints. A pass is never SAFE, and it always says what it rests on -
 * the result's own basis, or the fact that the result carries none.
 */
class DesignVerdictTest {

    @Test
    fun `a pass prints the basis the result carries`() {
        assertEquals(
            "CHECKS PASS (PRELIMINARY) - ECP 203; flexure and shear only, deflection and crack width not checked",
            DesignVerdict.text(true, "ECP 203; flexure and shear only, deflection and crack width not checked")
        )
    }

    @Test
    fun `a pass with no basis says so rather than inventing one`() {
        assertEquals("CHECKS PASS (PRELIMINARY) - the design states no basis", DesignVerdict.text(true, null))
        assertEquals("CHECKS PASS (PRELIMINARY) - the design states no basis", DesignVerdict.text(true, ""))
        assertEquals("CHECKS PASS (PRELIMINARY) - the design states no basis", DesignVerdict.text(true, "   "))
    }

    @Test
    fun `a failure is UNSAFE with or without a basis`() {
        assertEquals("UNSAFE", DesignVerdict.text(false, "anything"))
        assertEquals("UNSAFE", DesignVerdict.text(false, null))
    }

    /** The defect this row was opened for: no verdict the sheet prints may read SAFE. */
    @Test
    fun `no verdict ever reads SAFE`() {
        listOf(
            DesignVerdict.text(true, "x"), DesignVerdict.text(true, null), DesignVerdict.text(false, "x"), DesignVerdict.text(false, null)
        ).forEach { verdict ->
            assertFalse("a verdict read SAFE: $verdict", verdict.contains("SAFE") && !verdict.contains("UNSAFE"))
            assertTrue(verdict.startsWith("CHECKS PASS") || verdict == "UNSAFE")
        }
    }

    /**
     * The steel route's three states, pinned word for word: they read exactly as the sheet printed them before this
     * object owned the wording, and a pass is never SAFE.
     */
    @Test
    fun `the steel verdict keeps its three states`() {
        assertEquals("NOT ASSESSED", DesignVerdict.steel(assessed = false, isSafe = false))
        assertEquals("NOT ASSESSED", DesignVerdict.steel(assessed = false, isSafe = true))
        assertEquals(
            "CHECKS PASS (PRELIMINARY - steel code edition unverified)",
            DesignVerdict.steel(assessed = true, isSafe = true)
        )
        assertEquals("UNSAFE", DesignVerdict.steel(assessed = true, isSafe = false))
    }

    /** Three states, three different words: no steel result may collapse two of them into one reading. */
    @Test
    fun `the three steel states are three distinct readings`() {
        val readings = listOf(
            DesignVerdict.steel(assessed = false, isSafe = false),
            DesignVerdict.steel(assessed = true, isSafe = true),
            DesignVerdict.steel(assessed = true, isSafe = false)
        )
        assertEquals("the steel verdict collapsed two states into one reading", 3, readings.toSet().size)
    }

    @Test
    fun `the column verdict distinguishes unassessed axis from confirmed in plane failure`() {
        val incomplete = FrameColumnDesign(memberId = 1, assessed = true, pmUtilization = 0.6)
        assertEquals("NOT ASSESSED", DesignVerdict.column(incomplete, null))
        assertEquals("NOT ASSESSED", DesignVerdict.column(incomplete.copy(isSafe = true), null))
        assertEquals("UNSAFE IN PLANE", DesignVerdict.column(incomplete.copy(confirmedInPlaneFailure = true), null))
        val complete = incomplete.copy(outOfPlaneEvaluated = true)
        assertEquals("UNSAFE", DesignVerdict.column(complete, null))
        assertEquals("CHECKS PASS (PRELIMINARY) - stated basis", DesignVerdict.column(complete.copy(isSafe = true), "stated basis"))
    }

    /** The exporter itself: every verdict row on the frames sheet reads this object, and the reason still prints. */
    @Test
    fun `every verdict row on the frames sheet reads the verdict`() {
        val text = exporter()
        assertTrue(
            "the column-route P-M row must read the verdict, not compose SAFE",
            text.contains("| \${DesignVerdict.column(col, cr.basis)}")
        )
        assertTrue(text.contains("Out of plane (minor axis): not assessed."))
        assertFalse(text.contains("no verdict is issued for this column"))
        assertTrue(
            "the beam row must read the verdict, not compose SAFE",
            text.contains("| \${DesignVerdict.text(cr.isSafe, cr.basis)}")
        )
        assertTrue(
            "the steel row must read the steel verdict, and hand it the record's review state rather than a constant",
            text.contains("| \${DesignVerdict.steel(sr.assessed, sr.isSafe, verdictTrusted)}")
        )
        assertFalse(
            "a row on the frames sheet still composes its own verdict",
            text.contains("\"SAFE\" else \"UNSAFE\"")
        )
        assertTrue(
            "a result the route could not assess still prints the reason it states",
            text.contains("Not assessed: \${sr.reason}")
        )
    }

    /**
     * What the flag does to the words, beside the wiring test above.
     *
     * The wiring test reads the exporter's source and proves the row hands the verdict function the record's own flag;
     * this proves what that flag is for. A row that passed a literal true would satisfy the first and fail here, and a
     * row that dimmed a failure would fail the last two assertions.
     */
    @Test
    fun `an unreviewed pass states the review, and a reviewed one does not`() {
        val unreviewed = DesignVerdict.steel(assessed = true, isSafe = true, verified = false)
        assertEquals(
            "an unreviewed pass names the review as what is missing, in the verdict line",
            "CHECKS PASS (PRELIMINARY - the settings this design was made under were not reviewed when the record " +
                "was reopened)",
            unreviewed
        )
        assertNotEquals(
            "a reviewed pass does not carry the review clause",
            DesignVerdict.steel(assessed = true, isSafe = true, verified = true),
            unreviewed
        )
        // The flag may only ever take a pass away, which is the rule the on-screen badges follow too.
        assertEquals(
            "a failing member reads UNSAFE whatever the flag says",
            "UNSAFE", DesignVerdict.steel(assessed = true, isSafe = false, verified = false)
        )
        assertEquals(
            "a member the route could not check reads NOT ASSESSED whatever the flag says",
            "NOT ASSESSED", DesignVerdict.steel(assessed = false, isSafe = false, verified = false)
        )
    }

    private fun exporter(): String {
        val candidates = listOf(
            File("src/main/java/com/civileg/app/utils/FrameAnalysisPdfExporter.kt"),
            File("app/src/main/java/com/civileg/app/utils/FrameAnalysisPdfExporter.kt"),
            File("../app/src/main/java/com/civileg/app/utils/FrameAnalysisPdfExporter.kt")
        )
        val file = candidates.firstOrNull { it.isFile }
            ?: throw AssertionError(
                "the frames exporter was not found from " + File(".").absolutePath +
                    "; looked in " + candidates.joinToString { it.absolutePath }
            )
        return file.readText()
    }
}
