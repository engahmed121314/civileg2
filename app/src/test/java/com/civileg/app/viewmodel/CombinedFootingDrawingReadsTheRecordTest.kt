package com.civileg.app.viewmodel

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The combined footing drawing reads the bar numbers from the record, not back out of the label it prints.
 *
 * The ECP combined result carries each row twice - the label a person reads ("8Ø16") and the count, diameter and
 * spacing the engine placed (ECPCombinedFooting.kt:84-105). The page read the label with a regular expression, so the
 * drawing was a second opinion about the same design and the paper could disagree with the design it came from.
 *
 * This is a source guard rather than a behavioural one because the behavioural case needs the engine, and the engine
 * pulls in the whole domain; CombinedFootingDrawnBarsTest carries that one and runs in CI. What this one pins is the
 * thing that would silently come back: a second parser of the same string.
 */
class CombinedFootingDrawingReadsTheRecordTest {

    private fun viewModel(): String {
        val candidates = listOf(
            File("src/main/java/com/civileg/app/viewmodel/CombinedFootingViewModel.kt"),
            File("app/src/main/java/com/civileg/app/viewmodel/CombinedFootingViewModel.kt"),
            File("../app/src/main/java/com/civileg/app/viewmodel/CombinedFootingViewModel.kt")
        )
        val file = candidates.firstOrNull { it.isFile }
            ?: throw AssertionError(
                "the combined footing view model was not found from " + File(".").absolutePath +
                    "; looked in " + candidates.joinToString { it.absolutePath }
            )
        return file.readText()
    }

    @Test
    fun `the bar numbers come from the record`() {
        val text = viewModel()
        assertTrue(
            "the page must take the bars the engine placed: no call to combinedFootingDrawnBars(eR) found",
            text.contains("combinedFootingDrawnBars(eR)")
        )
    }

    @Test
    fun `the label is no longer parsed back into numbers`() {
        val text = viewModel()
        assertTrue(
            "the page is parsing a display label again - Regex over longBottomBars/transBottomBars/longTopBars is a " +
                "second reader of a formatted string, and it is how the paper and the design disagree",
            !Regex("""Regex\("\\\\d\+"\)\.findAll\(eR\.""").containsMatchIn(text)
        )
    }
}
