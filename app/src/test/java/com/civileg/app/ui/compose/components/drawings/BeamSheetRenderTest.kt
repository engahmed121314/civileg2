// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.ui.compose.components.drawings

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.core.view.drawToBitmap
import com.civileg.app.domain.drawing.BeamSheetPalette
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.ui.theme.CivilEngineerPremiumTheme
import com.civileg.app.utils.ExportManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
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
 * Renders the beam sheet the way the page draws it, and produces the PDF beside it, so the two can be looked at
 * instead of argued about.
 *
 * The 21 Dec row was measured on a sheet rendered from the repo's drawing code on a plain JVM, which is not the
 * screen: the Compose sheet carried its own colours while the export carried the office layers', and nobody had seen
 * the page and the paper together. This test keeps both as files under build/reports/tests/beam-sheet-shots:
 *
 *   beam-sheet-screen.png   the Compose sheet, in the app's own theme
 *   beam-sheet-report.pdf   the report the export produces for the same beam
 *
 * The colour assertion is the one thing it decides rather than photographs: the four steel colours on the screen are
 * read from [BeamSheetPalette], and the sheet must use them, so a future hand-picked colour on the page fails here
 * rather than in a reader's eyes.
 *
 * NEVER RUN: written in a box that cannot build the app (1.9 GB; the Gradle and Kotlin daemons are both killed during
 * :app:compileFreeDebugKotlin). Unit Tests (diagnostic) is the job that must run it first, and the PNG/PDF above are
 * the artifacts it is meant to leave behind.
 */
@RunWith(RobolectricTestRunner::class)
// The sheet is drawn at 760 x 620 dp and the capture has to be that size, not the size of whatever window the test
// happens to get. mdpi makes 1 dp 1 px, so the bitmap comes out 760 x 620 and a layout measured at a phone width
// cannot be mistaken for the sheet's own layout.
@Config(sdk = [34], qualifiers = "w760dp-h620dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BeamSheetRenderTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val outDir = File("build/reports/tests/beam-sheet-shots").apply { mkdirs() }

    private companion object {
        const val SHEET_TAG = "beam-sheet"
    }

    private fun captureSheet(): Bitmap {
        rule.setContent {
            CivilEngineerPremiumTheme(darkTheme = true) {
                Box(Modifier.size(760.dp, 620.dp).testTag(SHEET_TAG)) {
                    ProfessionalBeamDrawing(
                        beamWidth = 250.0,
                        beamDepth = 600.0,
                        span = 5800.0,
                        mainRebarDia = 16.0,
                        mainRebarCount = 4,
                        stirrupDia = 8.0,
                        stirrupSpacing = 150.0,
                        cover = 50.0,
                        developmentLength = 400.0,
                        lapLength = 800.0,
                        hasTopSteel = true,
                        topRebarDia = 12.0,
                        topRebarCount = 2,
                        designCode = DesignCode.ECP,
                        stirrupSpacingNominal = false
                    )
                }
            }
        }
        rule.waitForIdle()
        // The window, not the node: captureToImage waits on forceRedraw and times out under Robolectric, so the
        // capture comes from the content view - whose size the qualifiers above pin to the sheet's own 760 x 620.
        // The assertion in the first test is what holds that: a window of another size fails it.
        val content = rule.activity.findViewById<android.view.ViewGroup>(android.R.id.content)
        val bitmap = content.drawToBitmap()
        FileOutputStream(File(outDir, "beam-sheet-screen.png")).use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        return bitmap
    }

    @Test
    fun `the screen draws the sheet in the export's palette`() {
        val bitmap = captureSheet()
        // The capture must be the sheet's own size. Anything else is a window measured by the test harness, and a
        // layout read at the wrong width is a layout defect that does not exist.
        assertTrue(
            "the capture is ${bitmap.width} x ${bitmap.height}, not the 760 x 620 the sheet is drawn at",
            bitmap.width == 760 && bitmap.height == 620
        )

        // The three steel colours this fixture draws must be on the sheet: the page reads the palette, so a colour
        // that is missing means the page went back to a constant of its own. Bent-up is left out because this beam
        // has no bent-up bars - asserting a colour nothing draws would fail on a correct sheet.
        val wanted = listOf(BeamSheetPalette.bottom, BeamSheetPalette.top, BeamSheetPalette.stirrup)
        val found = HashSet<Int>()
        for (y in 0 until bitmap.height step 2) {
            for (x in 0 until bitmap.width step 2) {
                found += bitmap.getPixel(x, y)
            }
        }
        for (steel in wanted) {
            val argb = steel.argb.toInt()
            // The sheet draws bars with alpha in places, so a straight equality is only expected for the solid ones;
            // compare on the RGB channels so a 40% bar still counts as that steel's colour.
            val hit = found.any { (it and 0x00FFFFFF) == (argb and 0x00FFFFFF) }
            assertTrue(
                "the sheet does not draw the ${steel.label} colour ${Integer.toHexString(argb)} the export uses; " +
                    "colours sampled: " + found.size,
                hit
            )
        }
    }

    @Test
    fun `the report for the same beam is produced and kept beside the sheet`() {
        val bitmap = captureSheet()
        val notes = com.civileg.app.utils.ElementDxfDrawings.beamSheetReportNotes(
            spanMm = 5800.0, widthMm = 250.0, depthMm = 600.0, coverMm = 50.0,
            bottomDiaMm = 16.0, bottomCount = 4, topDiaMm = 12.0, topCount = 2,
            stirrupDiaMm = 8.0, stirrupLegs = 2, supportSpacingMm = 150.0, midSpacingMm = 200.0,
            supportZoneMm = 1000.0, code = "ECP", fyMpa = 400.0, fcuMpa = 30.0, stirrupSpacingNominal = false
        )
        val bundle = ExportManager(rule.activity).exportReportAndDxf(
            titleAr = "تقرير تصميم الكمرة",
            titleEn = "Beam Design Report",
            subtitle = "Code: ECP 203  •  Span=5.8m, 250x600mm",
            designType = "Beam (Hinged-Hinged)",
            isSafe = true,
            drawingBitmap = bitmap,
            designNotes = notes,
            // exportReportAndDxf has no default here on purpose: the caller states where the PDF goes. It is the
            // file the test keeps, so no second copy is made.
            outputPath = File(outDir, "beam-sheet-report.pdf").absolutePath
        )
        assertNotNull("the export returned no PDF and said: ${bundle.failure}", bundle.pdfFile)
        val pdf = bundle.pdfFile!!
        assertTrue("the PDF is empty", pdf.length() > 1000)
        assertEquals(File(outDir, "beam-sheet-report.pdf").absolutePath, pdf.absolutePath)
    }
}
