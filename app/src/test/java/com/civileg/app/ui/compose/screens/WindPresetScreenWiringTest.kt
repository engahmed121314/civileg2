// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.ui.compose.screens

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The preset chip reaches the page's own fields.
 *
 * The chip wrote the ViewModel and then the screen pushed its remembered strings back over it, so the only value a
 * preset ever changed was the terrain category - an exposure nobody chose, on a page built to refuse exactly that. The
 * behaviour is in Compose, which no JVM test can press, so this reads the wiring instead: the handler takes what
 * `applyPreset` returns and assigns it, and it does not call `syncToVm` after it.
 *
 * A source test is the weak shape - it cannot see the field change on screen. What would replace it is a behavioural
 * case that presses the chip and asserts the height field shows 60.0; until that exists, this is what stops the
 * read-back being dropped again.
 */
class WindPresetScreenWiringTest {

    private fun screenSource(): String {
        val rel = "main/java/com/civileg/app/ui/compose/screens/WindLoadScreen.kt"
        val candidates = listOf(File("src/$rel"), File("app/src/$rel"))
        val file = candidates.firstOrNull { it.isFile }
            ?: error("WindLoadScreen.kt not found from ${File(".").absolutePath}; tried $candidates")
        return file.readText()
    }

    private fun presetHandler(): String {
        val source = screenSource()
        val start = source.indexOf("PresetRow(onPreset")
        assertTrue("the screen has no preset handler", start >= 0)
        val end = source.indexOf("})", start)
        assertTrue("the preset handler is not closed", end > start)
        return source.substring(start, end)
    }

    @Test
    fun `the handler assigns what the preset returns to the screen's fields`() {
        val handler = presetHandler()
        assertTrue(
            "the handler does not take the fields the preset filled: $handler",
            handler.contains("val fields = viewModel.applyPreset(preset)")
        )
        for (field in listOf(
            "buildingHeight = fields.buildingHeight",
            "buildingWidth = fields.buildingWidth",
            "buildingDepth = fields.buildingDepth",
            "roofSlope = fields.roofSlope",
            "numberOfFloors = fields.numberOfFloors",
            "isFlexible = fields.isFlexibleStructure"
        )) {
            assertTrue("the handler does not set $field, so the page keeps showing the old value", handler.contains(field))
        }
    }

    @Test
    fun `the handler does not push the stale fields back over the preset`() {
        val handler = presetHandler()
        assertFalse(
            "syncToVm() after applyPreset overwrites every value the preset just wrote: $handler",
            handler.contains("syncToVm")
        )
    }

    @Test
    fun `the preset is the calculator's type, not a second copy in the viewmodel`() {
        val source = screenSource()
        assertFalse(
            "the screen still imports a preset type from the viewmodel package",
            source.contains("import com.civileg.app.viewmodel.WindPreset")
        )
    }
}
