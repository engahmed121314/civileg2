package com.civileg.app.domain.calculations.exposure

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * No page offers the printed durability tables as the choice.
 *
 * The footing page listed the twelve rows of Tables 2-21 to 2-23 as chips - condition sentences, cover values and the
 * Arabic twin - so entering a cover meant reading the code. The wall opening page flattened the same twelve rows into
 * one list of thirteen options. The cure is one shared control of eight short names on all three pages, and this
 * guard pins it before the cure exists.
 */
class CoverPageChoiceSourceTest {

    private fun source(rel: String): String {
        val tried = listOf(File("src/main/java/$rel"), File("app/src/main/java/$rel"))
        return tried.firstOrNull { it.exists() }?.readText()
            ?: error("$rel not found; tried ${tried.joinToString { it.absolutePath }}")
    }

    private val pages = listOf(
        "com/civileg/app/ui/compose/screens/FootingScreen.kt",
        "com/civileg/app/ui/compose/screens/ColumnScreen.kt",
        "com/civileg/app/ui/compose/screens/WallOpeningScreen.kt"
    )

    @Test
    fun `the durability rows are not rendered as a choice on any page`() {
        for (page in pages) {
            val src = source(page)
            assertFalse("$page still renders the durability rows as a list", src.contains("durabilityRows."))
            assertFalse("$page still maps the durability rows into an option list", src.contains("EcpDurabilityRow.entries.map"))
        }
    }

    @Test
    fun `every page asks the environment through the one shared control`() {
        for (page in pages) {
            assertTrue("$page does not use the shared environment control", source(page).contains("CoverEnvironmentChoice("))
        }
    }
}
