// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.ui.compose.screens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The DXF export button used to ask whether a drawing exists by building one:
 * `enabled = viewModel.buildDxfDrawing() != null` composed a whole sheet on every recomposition to answer a yes/no
 * question. Worse, the inputs it reads are a plain field, so a finished design did not recompose the button and it
 * stayed disabled - a page that looks broken after a successful run.
 *
 * These assertions read the screen source. They are not a Compose test; they pin the shape that made the defect
 * possible, so the builder call cannot come back into an `enabled =` argument and the state cannot stop being
 * observed.
 */
class WallExportButtonStateTest {

    private val root: File = generateSequence(File(System.getProperty("user.dir"))) { it.parentFile }
        .firstOrNull { File(it, "app/src/main/java").isDirectory }
        ?: error("cannot find the repository root from ${System.getProperty("user.dir")}")

    private fun screens(): List<File> =
        File(root, "app/src/main/java/com/civileg/app/ui/compose/screens")
            .listFiles { f -> f.isFile && f.name.endsWith("Screen.kt") }?.sortedBy { it.name } ?: emptyList()

    @Test
    fun noScreenBuildsADrawingToDecideWhetherTheButtonIsEnabled() {
        val offenders = screens().filter { f ->
            Regex("""enabled\s*=\s*[^\n]*buildDxfDrawing\s*\(""").containsMatchIn(f.readText())
        }.map { it.name }
        assertEquals("a builder call inside enabled = recomposes a whole sheet to answer a yes/no: $offenders",
            emptyList<String>(), offenders)
    }

    @Test
    fun theWallOpeningButtonReadsTheObservedState() {
        val src = File(root, "app/src/main/java/com/civileg/app/ui/compose/screens/WallOpeningScreen.kt").readText()
        assertTrue("the button must read the observed state, not the builder",
            src.contains("enabled = hasDrawing"))
        assertTrue("the state must be observed, or the button never recomposes when a design finishes",
            src.contains("viewModel.hasDrawing.observeAsState"))
    }

    @Test
    fun theViewModelExposesWhetherADrawingExists() {
        val src = File(root, "app/src/main/java/com/civileg/app/viewmodel/WallOpeningViewModel.kt").readText()
        assertTrue("the viewmodel must expose the flag the screen reads",
            src.contains("val hasDrawing: LiveData<Boolean>"))
        assertTrue("the flag must be set when the inputs a sheet draws from are stored",
            src.contains("lastInputs = inputs") && src.contains("_hasDrawing.postValue(true)"))
    }
}
