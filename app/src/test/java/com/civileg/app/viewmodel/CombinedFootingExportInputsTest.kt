package com.civileg.app.viewmodel

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The combined footing's PDF prints the inputs its result was computed from.
 *
 * The page keeps its typed fields in the same state object as its result, and the export read that object at the
 * moment the button was pressed: a column load edited after Solve printed beside a footing designed for the old one.
 * The same object also feeds the excavation depth, working space and blinding thickness that go into the sheet, and
 * those were read live too.
 *
 * The fix is a copy of the state taken inside calculate(), which is the set of inputs the result belongs to. This
 * reads the wiring, which is the weak shape: a case that presses export after editing P1 and reads the PDF back would
 * pin the same thing, and it needs a device.
 */
class CombinedFootingExportInputsTest {

    private fun source(): String {
        val rel = "main/java/com/civileg/app/viewmodel/CombinedFootingViewModel.kt"
        val candidates = listOf(File("src/$rel"), File("app/src/$rel"))
        val file = candidates.firstOrNull { it.isFile }
            ?: error("CombinedFootingViewModel.kt not found from ${File(".").absolutePath}; tried $candidates")
        return file.readText()
    }

    @Test
    fun `the export reads the inputs captured at Solve`() {
        val s = source()
        assertTrue(
            "the export does not read a captured input set",
            s.contains("val state = solvedInputs ?: return")
        )
        assertFalse(
            "the export still prints the typed loads from the live state",
            s.contains("fun exportToPdf(context: Context, onComplete: (File?) -> Unit) {\n        val state = _uiState.value")
        )
    }

    @Test
    fun `the design captures its inputs when it is made`() {
        val s = source()
        assertTrue("calculate() does not keep the inputs it used", s.contains("solvedInputs = state"))
        assertTrue("the excavation depth is not captured with the design",
            s.contains("solvedExcavationDepthM = excavationDepthM"))
        assertTrue("the working space is not captured with the design",
            s.contains("solvedWorkingSpaceM = workingSpaceM"))
        assertTrue("the blinding thickness is not captured with the design",
            s.contains("solvedBlindingThicknessM = blindingThicknessM"))
    }

    @Test
    fun `the sheet prints the captured excavation values, not the fields`() {
        val s = source()
        assertFalse("the input block still reads the live excavation depth", s.contains("\"Excavation Depth\" to \"\$excavationDepthM m\""))
        assertFalse("the input block still reads the live working space", s.contains("\"Working Space\" to \"\$workingSpaceM m\""))
        assertFalse("the input block still reads the live blinding thickness", s.contains("\"Blinding Thickness\" to \"\$blindingThicknessM m\""))
        assertTrue(s.contains("\"Excavation Depth\" to \"\$solvedExcavationDepthM m\""))
    }
}
