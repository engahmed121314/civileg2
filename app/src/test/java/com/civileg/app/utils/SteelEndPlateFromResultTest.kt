package com.civileg.app.utils

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The end plate drawn is the one the connection design states.
 *
 * `ConnectionDesignResult.endPlateThickness` carries the docblock "thickness of the connected plate used in the capacity
 * checks; drawn as the end plate by ProfessionalSteelDrawing/PdfDrawingGenerator" - a value put on the result for exactly
 * this purpose. The steel page overrode it with 12.0 at both call sites, so a designed 20 mm plate was drawn at 12, and a
 * connection with no design at all still got a 12 mm plate.
 *
 * The call sites are inside Composables and the output is a canvas, so the assertion is on the source.
 */
class SteelEndPlateFromResultTest {

    private fun source(path: String): String {
        val candidates = listOf(File("src/main/java/com/civileg/app/$path"), File("app/src/main/java/com/civileg/app/$path"))
        return (candidates.firstOrNull { it.isFile }
            ?: throw AssertionError("not found from " + File(".").absolutePath + ": $path")).readText()
    }

    @Test
    fun `neither call site passes a literal end plate thickness`() {
        val screen = source("ui/compose/screens/SteelDesignScreen.kt")
        assertFalse("endPlateThickness = 12.0 is back", screen.contains("endPlateThickness = 12.0"))
        assertFalse("endPlateThk = 12.0 is back", screen.contains("endPlateThk = 12.0"))
    }

    @Test
    fun `both call sites read the result`() {
        val screen = source("ui/compose/screens/SteelDesignScreen.kt")
        val reads = Regex("res\\.connectionDesign\\?\\.endPlateThickness").findAll(screen).count()
        assertTrue("the end plate no longer comes from the connection design (found $reads)", reads >= 2)
    }
}
