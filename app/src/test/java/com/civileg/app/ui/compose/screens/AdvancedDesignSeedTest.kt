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

    private val screen = File("app/src/main/java/com/civileg/app/ui/compose/screens/AdvancedDesignScreen.kt")

    @Test
    fun everyCodePickerSeedsFromTheStoredDefault() {
        assertTrue("missing " + screen.path + " - run from the repository root", screen.isFile)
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
