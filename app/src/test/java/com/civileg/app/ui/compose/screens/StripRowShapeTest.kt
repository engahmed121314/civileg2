package com.civileg.app.ui.compose.screens

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The strip page's label/value row changes shape when the value cannot share the line with the label.
 *
 * The defect: `StripRow` gave the label `weight(1f)` and left the value unweighted, and Compose measures the
 * unweighted child first. A value wider than the row therefore took the whole width and the label was left zero,
 * so the label wrapped at every glyph - a vertical column of single characters down the right edge. On the rigidity
 * row of a 360 dp phone that is what the user saw: the digits "6-7-3-2" at the far left and "فحص الجساءة" running
 * one letter per line.
 *
 * The widths below were measured, not guessed: the app's own bundled font (IBM Plex Sans Arabic regular) at the
 * row's 14sp, rendered at 72 dpi so the numbers are px at density 1, and read as ink extents (a couple of px under
 * Compose's advance width, which does not change any answer here). The rigidity label measures 147 px and its
 * "enter Esoil and K" prompt 373 px; the row inside the card is the device width minus 64 dp of page padding, which
 * is 296 px on a 360 dp phone, 328 on 392 and 348 on 412.
 *
 * What this does not prove: that Compose lays the stacked row out the way the rule predicts. That is the
 * constrained-width render in the patch body, and the build's own compile job.
 */
class StripRowShapeTest {

    private val root: File = generateSequence(File(System.getProperty("user.dir"))) { it.parentFile }
        .firstOrNull { File(it, "app/src/main/java").isDirectory }
        ?: error("no repository root above " + System.getProperty("user.dir"))

    private val screen = File(root, "app/src/main/java/com/civileg/app/ui/compose/screens/StripFoundationScreen.kt")

    /** Measured at 14sp in the bundled font: the rigidity row that produced the reported column. */
    private val rigidityLabelPx = 147
    private val rigidityValuePx = 373

    @Test
    fun `the rigidity row stacks at every phone width that reported it`() {
        // 360 dp, 392 dp and 412 dp devices: the value alone is wider than the row, so it must stack.
        for (rowWidthPx in listOf(296, 328, 348)) {
            assertTrue(
                "rigidity row must stack at row width $rowWidthPx px",
                stripRowStacks(rigidityLabelPx, rigidityValuePx, rowWidthPx)
            )
        }
    }

    @Test
    fun `a value that fits beside its label keeps one line`() {
        // The end-pressure row: label 136 px, the two-end value "333.3 / 333.3 kPa" 113 px. 249 of 296 px, so it
        // keeps one line at the narrowest phone - it does not break, and the report says so.
        assertFalse(stripRowStacks(136, 113, 296))
        // Four ends under the same label: "333.3 / 333.3 / 250.0 / 250.0 kPa" is about 230 px, so that state stacks
        // rather than starving the label. The rule covers both without being told which row it is on.
        assertTrue(stripRowStacks(136, 230, 296))
    }

    @Test
    fun `the rule is exact at the boundary`() {
        // Exactly filling the row still fits; one pixel over stacks.
        assertFalse(stripRowStacks(100, 196, 296))
        assertTrue(stripRowStacks(100, 197, 296))
    }

    @Test
    fun `the row uses the rule and keeps both strings whole`() {
        val source = screen.readText()
        assertTrue(
            "StripRow must ask stripRowStacks with the measured widths and the row's own constraint",
            source.contains("stripRowStacks(labelWidth, valueWidth, constraints.maxWidth)")
        )
        // Nothing may be shrunk, shortened or ellipsized to make the row fit: that was the temptation, not the fix.
        val row = source.substringAfter("private fun StripRow(").substringBefore("@Composable")
        assertFalse("the row must not ellipsize the value", row.contains("TextOverflow"))
        assertFalse("the row must not cap the value at one line", row.contains("maxLines"))
        // The stacking branch must be there, with both strings at full width and nothing taken off them.
        assertTrue(
            "the row must have a column branch that keeps label and value whole",
            row.contains("Column(modifier = Modifier.fillMaxWidth())")
        )
    }

    @Test
    fun `the drawing is the shared frame with no view chips`() {
        val source = screen.readText()
        assertTrue("the page must use the shared drawing frame", source.contains("InteractiveDrawingScreen("))
        assertTrue("the frame must hide the view chips", source.contains("showViewModes = false"))
        assertTrue("the exports must stay on the frame's toolbar", source.contains("onExportDxf = {"))
    }
}
