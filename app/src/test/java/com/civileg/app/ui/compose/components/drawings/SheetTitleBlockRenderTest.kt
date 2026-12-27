// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.ui.compose.components.drawings

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.core.view.drawToBitmap
import com.civileg.app.ui.theme.CivilEngineerPremiumTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

/**
 * Renders whole sheets and keeps the images, so the title block can be read as a reader sees it.
 *
 * The tank sheet is the case where a figure exists and is deliberately not printed; the beam sheet is the case where
 * the row is printed. Images land in build/reports/tests/compose-shots.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SheetTitleBlockRenderTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private fun capture(name: String) {
        rule.waitForIdle()
        val dir = File("build/reports/tests/compose-shots").apply { mkdirs() }
        val content = rule.activity.findViewById<android.view.ViewGroup>(android.R.id.content)
        val bitmap = content.drawToBitmap()
        FileOutputStream(File(dir, "$name.png")).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun `tank sheet prints no steel figure`() {
        val summary = DrawingResultSummary(
            isSafe = true, concreteVolume = 10.0, steelWeight = 1200.0,
            steelBasis = "indicative ratio, not designed bars", steelIsQuantity = false,
            designCodeLabel = "ECP 203"
        )
        rule.setContent {
            CivilEngineerPremiumTheme(darkTheme = false) {
                Box(Modifier.size(760.dp, 620.dp)) {
                    ProfessionalTankDrawing(
                        tankType = "Rectangular Ground",
                        length = 4.0, width = 3.0, height = 2.5,
                        wallThickness = 250.0, baseThickness = 300.0, waterLevel = 2.2,
                        verticalRebarDia = 12.0, verticalRebarSpacing = 200.0,
                        horizontalRebarDia = 10.0, horizontalRebarSpacing = 200.0,
                        resultSummary = summary
                    )
                }
            }
        }
        capture("tank-title-block")
        // The block is the subject of the assertion below, and "no STEEL row" is true of an empty block as well: four
        // summary rows (STATUS, CHECKS, UTIL, CONC - an indicative ratio prints no steel row), the title row, CODE
        // and SCALE are the seven lines sheetBlockLines builds for this summary.
        val block = sheetBlockLines(summary, "Tank Detail", "ECP 203")
        assertEquals("the tank block prints its summary rows", 7, block.size)
        assertTrue("no steel row: $block", block.none { it.first.startsWith("STEEL:") })
    }

    @Test
    fun `beam sheet prints the designed steel figure`() {
        val summary = DrawingResultSummary(
            isSafe = true, concreteVolume = 1.2, steelWeight = 180.0,
            steelBasis = "designed bar weight", steelIsQuantity = true,
            designCodeLabel = "ECP 203"
        )
        rule.setContent {
            CivilEngineerPremiumTheme(darkTheme = false) {
                Box(Modifier.size(760.dp, 620.dp)) {
                    ProfessionalBeamDrawing(
                        beamWidth = 300.0, beamDepth = 600.0, span = 6000.0,
                        mainRebarDia = 20.0, mainRebarCount = 3,
                        stirrupDia = 8.0, stirrupSpacing = 150.0,
                        cover = 40.0, developmentLength = 600.0, lapLength = 900.0,
                        resultSummary = summary
                    )
                }
            }
        }
        capture("beam-title-block")
        assertTrue(
            sheetBlockLines(summary, "Beam Detail", "ECP 203").any { it.first == "STEEL: 180.0 kg" }
        )
    }
}
