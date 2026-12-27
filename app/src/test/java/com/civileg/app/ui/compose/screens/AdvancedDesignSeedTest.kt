// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.ui.compose.screens

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Every code picker on the advanced tab opens on the user's Default Design Code.
 *
 * The form state is private to the screen, so there is no value to construct in a test; what can be checked is the
 * seed itself. Each of the three pickers was a literal `DesignCode.ECP` until this was fixed, and the failure mode is
 * one picker at a time: two of three reading the setting looks finished from the outside and is not. This reads the
 * screen source and requires each seed to go through the helper that reads the stored setting.
 *
 * What it does not prove: that the helper returns the right value. That is
 * [com.civileg.app.utils.DefaultDesignCodeReadTest], which stores SBC and ACI and reads them back.
 */
class AdvancedDesignSeedTest {

    /**
     * The repository root, found by walking up from the working directory. The unit-test task runs in the module
     * directory, not at the root, so a path relative to the working directory resolves to nothing and this test fails
     * for a reason that has nothing to do with the seeds. [BeamNoteArabicCoverageTest] walks up the same way.
     */
    private val root: File = generateSequence(File(System.getProperty("user.dir"))) { it.parentFile }
        .firstOrNull { File(it, "app/src/main/java").isDirectory }
        ?: error("no repository root above " + System.getProperty("user.dir"))

    private val screen = File(root, "app/src/main/java/com/civileg/app/ui/compose/screens/AdvancedDesignScreen.kt")

    @Test
    fun everyCodePickerSeedsFromTheStoredDefault() {
        assertTrue("missing " + screen.path, screen.isFile)
        val lines = screen.readLines()
        for (field in listOf("beamCode", "colCode", "slabCode")) {
            val seed = lines.singleOrNull { it.trimStart().startsWith("var " + field + " by mutableStateOf(") }
            assertNotNull("no seed line for " + field + " in " + screen.path, seed)
            assertTrue(
                field + " does not seed from the stored default: " + seed!!.trim(),
                seed.contains("defaultDesignCode()")
            )
        }
    }
}
