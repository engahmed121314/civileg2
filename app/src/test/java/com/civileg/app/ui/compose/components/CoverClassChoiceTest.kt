package com.civileg.app.ui.compose.components

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * One class choice, three pages, and no page holding a copy of the names.
 *
 * This is a guard over the sources, not a rendering test: a Compose dropdown cannot be driven without a device. It
 * catches the regression that matters - a page growing its own list of classes again - and says so rather than
 * pretending to test the widget.
 */
class CoverClassChoiceTest {

    private fun source(rel: String): String = File(rel).readText()

    private val screens = listOf(
        "app/src/main/java/com/civileg/app/ui/compose/screens/FootingScreen.kt",
        "app/src/main/java/com/civileg/app/ui/compose/screens/ColumnScreen.kt",
        "app/src/main/java/com/civileg/app/ui/compose/screens/WallOpeningScreen.kt"
    )

    @Test
    fun `every page asks the class through the one control`() {
        screens.forEach { path ->
            val s = source(path)
            assertTrue("$path does not use CoverClassChoice", s.contains("CoverClassChoice("))
        }
    }

    @Test
    fun `no page builds its own class option text`() {
        screens.forEach { path ->
            val s = source(path)
            assertFalse(
                "$path still formats a class label of its own",
                s.contains("number} - ") && s.contains("labelEn")
            )
        }
    }

    @Test
    fun `the control reads the classes from the one enum`() {
        val s = source("app/src/main/java/com/civileg/app/ui/compose/components/CoverClassChoice.kt")
        assertTrue(s.contains("EcpExposureClass.entries"))
    }
}
