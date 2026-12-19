package com.civileg.app.ui.compose.screens

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The exposure class is chosen from the four the cover tables read, not typed as a number.
 *
 * A typed class number asks the user to remember which class the code gives his member before he can enter a cover -
 * the same defect as printing a table in a list, one step earlier. The dropdown writes the same class number string,
 * so the cover read and the validator are unchanged.
 */
class FootingExposureClassChoiceTest {

    private fun source(rel: String): String {
        val tried = listOf(File("src/main/java/$rel"), File("app/src/main/java/$rel"))
        return tried.firstOrNull { it.exists() }?.readText()
            ?: error("$rel not found; tried ${tried.joinToString { it.absolutePath }}")
    }

    @Test
    fun `the class is a choice, not a typed number`() {
        val page = source("com/civileg/app/ui/compose/screens/FootingScreen.kt")
        assertFalse(
            "FootingScreen still takes the exposure class as a typed number",
            page.contains("ValidatedNumberField(form, \"exposureClass\"")
        )
        assertTrue("FootingScreen does not offer the class as a choice", page.contains("ExposureClassDropdown("))
        assertTrue(
            "the choice does not write the class number the cover tables read",
            page.contains("onValue(cls.number.toString())")
        )
    }
}
