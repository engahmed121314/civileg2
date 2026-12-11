package com.civileg.app.shared.reporting

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * The drawing title block prints the project the user saved, or the label with nothing after it.
 *
 * It used to print "Project: CivilEG" on every sheet, which is worse than an empty field: the client reading the
 * drawing cannot tell that the project name was never filled in.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PdfTitleBlockProjectLineTest {

    @Test
    fun `a project with no saved name prints the label and no placeholder`() {
        val line = PdfDrawingGenerator.titleBlockProjectLine("")

        assertEquals("Project:", line)
        assertFalse("no app name may stand in for the project", line.contains("CivilEG"))
        assertFalse("no app name may stand in for the project", line.contains("Civil EG"))
        assertFalse("nothing may follow the label", line.contains("Project: "))
    }

    @Test
    fun `a blank name is treated as no name`() {
        assertEquals("Project:", PdfDrawingGenerator.titleBlockProjectLine("   "))
        assertEquals("Project:", PdfDrawingGenerator.titleBlockProjectLine("\n\t"))
    }

    @Test
    fun `a saved name reaches the title block`() {
        assertEquals("Project: Nile Tower", PdfDrawingGenerator.titleBlockProjectLine("Nile Tower"))
        assertEquals("Project: Nile Tower", PdfDrawingGenerator.titleBlockProjectLine("  Nile Tower  "))
    }

    @Test
    fun `the generator holds no fixed project name`() {
        val source = listOf(
            File("src/main/java/com/civileg/app/shared/reporting/PdfDrawingGenerator.kt"),
            File("app/src/main/java/com/civileg/app/shared/reporting/PdfDrawingGenerator.kt")
        ).firstOrNull { it.exists() }

        assertTrue("PdfDrawingGenerator.kt not found from the test working directory", source != null)
        val text = source!!.readText()

        assertFalse(
            "the title block must not draw a fixed project name",
            text.contains("\"Project: CivilEG\"")
        )
    }
}
