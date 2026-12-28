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
import com.civileg.app.ui.theme.CivilEngineerPremiumTheme
import com.civileg.app.utils.DxfExporter
import com.civileg.app.utils.ElementDxfDrawings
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
 * The beam sheet the page actually shows, as a picture: the DXF object, drawn by [DxfSheetView] at 760 x 620.
 *
 * The 22 Dec picture that was judged for layout was `ProfessionalBeamDrawing` - the Compose sheet the page used to
 * fall back to - and the strips it was judged on ("ELEVATION / SECTION", "DETAIL TABLE", the review banner) exist
 * only there. The page and the PDF now draw this object, so this is the thing to look at: a layout defect here is a
 * defect on the sheet that prints.
 *
 * The sheet is built with the same call the view model makes, so the picture cannot drift from the export.
 *
 * NEVER RUN: this box cannot build the app (1.9 GB; the Gradle and Kotlin daemons are killed during
 * :app:compileFreeDebugKotlin). Parse gate only. Unit Tests (diagnostic) must run it, and the PNG it leaves in
 * build/reports/tests/beam-sheet-shots is the picture to measure.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w760dp-h620dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BeamDxfSheetRenderTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val outDir = File("build/reports/tests/beam-sheet-shots").apply { mkdirs() }

    private companion object {
        const val SHEET_TAG = "beam-dxf-sheet"
    }

    private fun sheet() = ElementDxfDrawings.beamSheet(
        title = "BEAM HINGED-HINGED",
        widthMm = 250.0,
        depthMm = 600.0,
        spanMm = 5800.0,
        coverMm = 50.0,
        bottomDiaMm = 16.0,
        bottomCount = 4,
        topDiaMm = 12.0,
        topCount = 2,
        stirrupDiaMm = 8.0,
        supportSpacingMm = 150.0,
        midSpacingMm = 200.0,
        supportZoneMm = 1000.0,
        fyMpa = 400.0,
        fcuMpa = 30.0,
        code = "ECP",
        stirrupLegs = 2,
        reviewNotes = listOf("REINFORCEMENT REVIEW - NOT FOR CONSTRUCTION")
    )

    @Test
    fun `the sheet the page draws, kept as a picture`() {
        val drawing = sheet()
        rule.setContent {
            CivilEngineerPremiumTheme(darkTheme = true) {
                Box(Modifier.size(760.dp, 620.dp).testTag(SHEET_TAG)) {
                    DxfSheetView(drawing, Modifier.size(760.dp, 620.dp))
                }
            }
        }
        rule.waitForIdle()
        // captureToImage waits on forceRedraw and times out under Robolectric (ComposeTimeoutException at 2000 ms), so
        // the pixels come from the content view instead. The qualifiers above pin that view to the sheet's own
        // 760 x 620, and the assertion below is what holds it: a window of another size fails the test.
        val content = rule.activity.findViewById<android.view.ViewGroup>(android.R.id.content)
        val bitmap = content.drawToBitmap()
        FileOutputStream(File(outDir, "beam-dxf-sheet.png")).use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        assertTrue(
            "the capture is ${bitmap.width} x ${bitmap.height}, not the 760 x 620 the sheet is drawn at",
            bitmap.width == 760 && bitmap.height == 620
        )
        // The text of the same drawing, beside the picture. A picture shows what the view kept; the DXF shows what the
        // sheet drew, so "is the border there and the view cropped it, or did the sheet never draw it" is a grep on
        // this file rather than an inference from a smudge.
        val exporter: DxfExporter = DxfExporter()
        val dxfText: String = exporter.renderToString(drawing)
        // A zero-byte DXF would read as "the sheet drew no frame" when the truth is the file was never written, so the
        // artifact is checked before it is kept: an empty file is a failed capture, not a sheet without furniture.
        assertTrue("the DXF came back empty (${dxfText.length} chars): the artifact would read as a sheet with no frame", dxfText.length > 1000)
        FileOutputStream(File(outDir, "beam-dxf-sheet.dxf")).use { out ->
            out.write(dxfText.toByteArray())
        }
        // A sheet that failed to parse draws nothing: the view swallows the parse error and shows an empty card. A
        // picture of an empty card is not evidence about layout, so the test says so instead of keeping one.
        val distinct = HashSet<Int>()
        for (y in 0 until bitmap.height step 4) for (x in 0 until bitmap.width step 4) distinct += bitmap.getPixel(x, y)
        assertTrue("the sheet rendered nothing but one colour: the DXF did not parse", distinct.size > 8)
    }

    /**
     * The same sheet at twice the size, because the 760 x 620 picture cannot settle what a callout says.
     *
     * Over a 5800 mm sheet that is about 7:1, and 2 mm text lands under a pixel: on 22 Dec a label was read off that
     * picture as one string and was in fact another, twice, in both directions. This capture is for reading the words,
     * not for judging the layout - the 760 picture stays the layout evidence, so the two cannot drift.
     */
    @Test
    @Config(sdk = [34], qualifiers = "w1520dp-h1240dp-mdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `the same sheet at twice the size, for reading the callouts`() {
        val drawing = sheet()
        rule.setContent {
            CivilEngineerPremiumTheme(darkTheme = true) {
                Box(Modifier.size(1520.dp, 1240.dp).testTag(SHEET_TAG)) {
                    DxfSheetView(drawing, Modifier.size(1520.dp, 1240.dp))
                }
            }
        }
        rule.waitForIdle()
        val content = rule.activity.findViewById<android.view.ViewGroup>(android.R.id.content)
        val bitmap = content.drawToBitmap()
        FileOutputStream(File(outDir, "beam-dxf-sheet-2x.png")).use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        assertTrue(
            "the 2x capture is ${bitmap.width} x ${bitmap.height}, not the 1520 x 1240 it was asked for",
            bitmap.width == 1520 && bitmap.height == 1240
        )
    }
}
