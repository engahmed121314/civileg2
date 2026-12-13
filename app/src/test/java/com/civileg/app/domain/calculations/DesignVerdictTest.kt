package com.civileg.app.domain.calculations

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
            "CHECKS PASS (PRELIMINARY) - ECP 203 (edition not verified); flexure and shear only, deflection and crack width not checked",
            DesignVerdict.text(true, "ECP 203 (edition not verified); flexure and shear only, deflection and crack width not checked")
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

    /** The exporter itself: every verdict row on the frames sheet reads this object, and the reason still prints. */
    @Test
    fun `every verdict row on the frames sheet reads the verdict`() {
        val text = exporter()
        assertTrue(
            "the column-route P-M row must read the verdict, not compose SAFE",
            text.contains("| \${DesignVerdict.text(col.isSafe, cr.basis)}")
        )
        assertTrue(
            "the beam row must read the verdict, not compose SAFE",
            text.contains("| \${DesignVerdict.text(cr.isSafe, cr.basis)}")
        )
        assertTrue(
            "the steel row must read the steel verdict",
            text.contains("| \${DesignVerdict.steel(sr.assessed, sr.isSafe)}")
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
