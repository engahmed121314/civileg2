package com.civileg.app.utils

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The steel drawing and the steel report take their connection parameters from one place:
 * [SteelConnectionDrawing.from]. Neither one carries a value of its own.
 *
 * Until this was fixed, three surfaces held three copies: the on-screen drawing a literal `12.0` plate and a
 * literal `false` stiffener, the saved bitmap a second pair of the same literals, and the PDF two `default*`
 * fields on the ViewModel that nothing in the app ever wrote. They agreed only because the unset defaults
 * happened to equal the literals. The design itself runs the connection on max(web, flange, 8 mm), which is
 * 15 mm on a 200 mm HEB and 13.5 mm on an IPE 400, so on those sections the drawing and the report showed a
 * plate the design did not use.
 *
 * This reads the two call sites and fails if either one grows a value again. What it does not prove: that the
 * drawing renders the number it is handed, which is the drawing code's own business and unchanged here.
 */
class SteelDrawingOneSourceTest {

    private val root: File = generateSequence(File(System.getProperty("user.dir"))) { it.parentFile }
        .firstOrNull { File(it, "app/src/main/java").isDirectory }
        ?: error("no repository root above " + System.getProperty("user.dir"))

    private val screen = File(root, "app/src/main/java/com/civileg/app/ui/compose/screens/SteelDesignScreen.kt")
    private val viewModel = File(root, "app/src/main/java/com/civileg/app/viewmodel/SteelViewModel.kt")
    private val params = File(root, "app/src/main/java/com/civileg/app/utils/SteelConnectionDrawing.kt")

    @Test
    fun theScreenDrawsTheParametersItWasGiven() {
        assertTrue("missing " + screen.path, screen.isFile)
        val offenders = screen.readLines().withIndex().map { (i, l) -> i + 1 to l.trim() }
            .filter { (_, l) ->
                Regex("""^endPlateThickness\s*=\s*[0-9]""").containsMatchIn(l) ||
                Regex("""^hasStiffener\s*=\s*(true|false)\s*,?$""").containsMatchIn(l)
            }
        assertTrue(
            "SteelDesignScreen holds its own connection value again at " +
                offenders.joinToString { "line " + it.first + ": " + it.second },
            offenders.isEmpty()
        )
    }

    @Test
    fun theReportReadsTheSameObject() {
        assertTrue("missing " + viewModel.path, viewModel.isFile)
        val text = viewModel.readText()
        assertTrue("the PDF no longer reads the plate from the shared parameters", text.contains("endPlateThickness = connParams.endPlateThickness,"))
        assertTrue("the PDF no longer reads the stiffener from the shared parameters", text.contains("hasStiffener = connParams.hasStiffener,"))
        val dead = Regex("""var default(BoltDia|BoltCount|BoltGauge|BoltPitch|EndPlateThickness|WeldSize|HasStiffener)""").findAll(text).toList()
        assertFalse("dead connection defaults are back on the ViewModel: " + dead.joinToString { it.value }, dead.isNotEmpty())
    }

    @Test
    fun thePlateComesFromTheDesign() {
        assertTrue("missing " + params.path, params.isFile)
        val text = params.readText()
        assertTrue(
            "the plate no longer comes from the connection design result",
            text.contains("connectionDesign?.endPlateThickness")
        )
    }
}
