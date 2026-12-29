package com.civileg.app.utils

import com.civileg.app.viewmodel.steelEndPlateThickness
import org.junit.Assert.assertEquals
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
 *
 * The two cases below that read the screen were the whole test, and they were not enough: they match the screen's own
 * text, so the two other places a plate thickness can come from went on printing 12.0 behind them - the ViewModel's
 * `defaultEndPlateThickness` (SteelViewModel.kt, handed to the PDF drawing) and the generator's own default parameter
 * (PdfDrawingGenerator.generateSteelDrawing). Neither file was named here, so neither would have gone red if it went
 * back to 12.0. The rule the drawing actually needs is not "the screen has no 12.0 in it" but "the number drawn comes
 * from the result, and no default can stand in for it", and that is what the cases after them pin.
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

    @Test
    fun `a designed plate is the plate the sheet draws`() {
        assertEquals("the design states 20 mm and the drawing must get 20 mm", 20.0, steelEndPlateThickness(20.0), 0.0)
    }

    @Test
    fun `a member with no connection design draws no plate, not a default one`() {
        assertEquals(
            "no connection design means no designed plate: 0.0 draws nothing, a constant draws a plate nobody designed",
            0.0,
            steelEndPlateThickness(null),
            0.0
        )
    }

    @Test
    fun `the pdf call site takes the plate from the result`() {
        val vm = source("viewmodel/SteelViewModel.kt")
        assertTrue(
            "the PDF drawing no longer reads the connection design's plate thickness",
            Regex("""endPlateThickness\s*=\s*steelEndPlateThickness\(\s*res\.connectionDesign\?\.endPlateThickness\s*\)""")
                .containsMatchIn(vm)
        )
        assertFalse(
            "the ViewModel's default is standing in for the design again",
            Regex("""endPlateThickness\s*=\s*defaultEndPlateThickness""").containsMatchIn(vm)
        )
    }

    @Test
    fun `the drawing generator cannot be called without stating the plate`() {
        val generator = source("shared/reporting/PdfDrawingGenerator.kt")
        assertFalse(
            "generateSteelDrawing defaults the end plate again: a caller that omits it draws a plate nobody designed",
            Regex("""endPlateThickness\s*:\s*Double\s*=""").containsMatchIn(generator)
        )
    }
}
