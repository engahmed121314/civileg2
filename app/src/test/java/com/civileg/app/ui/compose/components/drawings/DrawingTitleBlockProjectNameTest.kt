package com.civileg.app.ui.compose.components.drawings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The on-screen drawing title blocks print the project the user saved, or nothing.
 *
 * They used to print "CivilEG" in the project field, and one panel prefixed the drawing title with it. A name that
 * describes the software is not a lie; a name that occupies the project field is, because the client reading the
 * sheet cannot tell that the project was never entered.
 */
class DrawingTitleBlockProjectNameTest {

    private fun source(relative: String): String {
        val file = listOf(File("src/main/$relative"), File("app/src/main/$relative"))
            .firstOrNull { it.exists() }
        assertTrue("$relative not found from the test working directory", file != null)
        return file!!.readText()
    }

    @Test
    fun `no saved project gives no name at all`() {
        // A JVM test has no application, so this is the state of a fresh install: nothing saved, nothing printed.
        assertEquals("", savedProjectName())
    }

    @Test
    fun `the title blocks hold no fixed project name`() {
        val text = source("java/com/civileg/app/ui/compose/components/drawings/DrawingUtils.kt")

        assertFalse(
            "the title block defaults must not print the application name as the project",
            text.contains("projectName: String = \"CivilEG\"")
        )
        assertFalse(
            "the drawing title must not be prefixed with the application name",
            text.contains("lines += \"CivilEG - ")
        )
        assertTrue(
            "both title blocks read the saved project",
            text.contains("projectName: String = savedProjectName()")
        )
    }

    @Test
    fun `neither steel nor seismic drawing passes a fixed project name`() {
        for (f in listOf("ProfessionalSteelDrawing.kt", "ProfessionalSeismicDrawing.kt")) {
            val text = source("java/com/civileg/app/ui/compose/components/drawings/$f")
            assertFalse("$f must not pass a fixed project name", text.contains("\"CivilEG\","))
        }
    }

    @Test
    fun `the company field does not default to a company nobody entered`() {
        val text = source("java/com/civileg/app/ui/compose/screens/QualityEngineerScreen.kt")

        assertFalse(
            "the company field must open empty on a fresh install, like the project and engineer fields beside it",
            text.contains("getString(\"company_name\", \"Civil EG\")")
        )
    }
}
