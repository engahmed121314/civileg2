// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.data.local

import android.content.Context
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.civileg.app.ui.compose.screens.ProjectSettingsDialog
import com.civileg.app.utils.DxfExporter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * One engineer name in one store.
 *
 * The quality engineer screen used to write the "project_settings" SharedPreferences file while the report
 * read PreferencesManager's DataStore, so a name typed on that screen never reached the PDF, and the DXF title
 * block read the SharedPreferences copy, so the two exports could disagree. These tests hold the two halves of
 * the fix: what the dialog saves is what it was given, and every surface that prints the name reads the same
 * store.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ProjectSettingsOneStoreTest {

    @get:Rule
    val rule = createComposeRule()

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    /** The dialog saves exactly what the user typed, and it opens on what the store already holds. */
    @Test
    fun theDialogSavesTheNameThatWasTypedIntoIt() {
        var saved: ProjectSettings? = null
        rule.setContent {
            MaterialTheme {
                ProjectSettingsDialog(
                    initial = ProjectSettings(projectName = "Tower B", engineerName = "", companyName = "Civil EG"),
                    onDismiss = {},
                    onSave = { saved = it }
                )
            }
        }

        rule.onNodeWithTag("qc-settings-engineer").performTextInput("Eng. Ahmed Magdy")
        rule.onNodeWithTag("qc-settings-save").performClick()
        rule.waitForIdle()

        assertEquals("Eng. Ahmed Magdy", saved?.engineerName)
        assertEquals("Tower B", saved?.projectName)
    }

    /**
     * A name written the way the screen writes it is the name the report prints and the name the DXF title
     * block carries. The report reads `preferencesManager.engineerName.first()`
     * (QualityEngineerViewModel:1224 and :1358), so that flow is asserted directly rather than through a PDF
     * byte comparison.
     */
    @Test
    fun oneNameReachesTheReportAndTheDxfTitleBlock() {
        val prefs = PreferencesManager(context)
        val name = "Eng. Ahmed Magdy"
        runBlocking {
            prefs.setProjectName("Tower B")
            prefs.setEngineerName(name)
            prefs.setCompanyName("Civil EG")
            assertEquals(name, prefs.engineerName.first())
            assertEquals("Tower B", prefs.projectName.first())
        }

        assertEquals(name, prefs.projectSettingsNow().engineerName)
        assertEquals("Tower B", prefs.projectSettingsNow().projectName)

        val exporter = DxfExporter.forExport(context)
        assertEquals(name, exporter.sheetEngineer)
        assertEquals("Tower B", exporter.sheetProject)
    }

    /** The settings flow the screen opens on is the same store, so a saved name comes back on the next open. */
    @Test
    fun theDialogOpensOnWhatWasSavedLastTime() {
        val prefs = PreferencesManager(context)
        val name = "Eng. Saved Earlier"
        runBlocking {
            prefs.setEngineerName(name)
            assertEquals(name, prefs.projectSettings.first().engineerName)
        }
        assertTrue(prefs.projectSettingsNow().engineerName == name)
    }
}
