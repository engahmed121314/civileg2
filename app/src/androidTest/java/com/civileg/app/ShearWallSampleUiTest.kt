package com.civileg.app

import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.Environment
import android.os.ParcelFileDescriptor
import androidx.annotation.StringRes
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.civileg.app.domain.ShearWallInput
import com.civileg.app.domain.WallType
import com.civileg.app.domain.calculations.CalculationFactory
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.util.Locale

/**
 * Shear wall page proof, thin by agreement: one design number, the PDF read back, one input changed
 * and the number re-asserted. The second and third printed values of this page are a follow-up; this
 * file is not full coverage of the page.
 *
 * This is a CONSISTENCY test, not a correctness test. The number asserted here is the hand-pinned value
 * from ShearWallLayoutTest.kt:22-27 - ECPShearWall().designWall(ShearWallInput(wallType = SPECIAL,
 * wallLength 4000, wallThickness 300)) gives vertical reinforcement 40 bars of diameter 10 at 200 mm and a
 * required end-zone area of 0.0025 x 300 x 4000 = 3000 mm2. The page's own defaults are exactly that
 * input (ShearWallUiState defaults equal ShearWallInput's defaults), so selecting the SPECIAL wall type
 * reproduces the pinned case through the screen with no invented input.
 *
 * The input change is the wall length, 4000 to 5000 mm, which moves the required area to
 * 0.0025 x 300 x 5000 = 3750 mm2. The test fails if the page prints the same number before and after.
 */
class ShearWallSampleUiTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val k by lazy { SampleKit(rule, "shear_wall") }
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext

    private fun en(@StringRes id: Int): String {
        val c = Configuration(context.resources.configuration)
        c.setLocale(Locale.ENGLISH)
        return context.createConfigurationContext(c).getString(id)
    }

    private fun documents(): File =
        context.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS)!!.apply { mkdirs() }

    /** The engine's own result for the case the page is showing, computed here, never copied from a screen. */
    private fun endZoneArea(wallLength: Double): Double {
        val result = CalculationFactory.getShearWallDesign(DesignCode.ECP)
            .designWall(ShearWallInput(wallType = WallType.SPECIAL, wallLength = wallLength))
        val end = checkNotNull(result.boundaryElementReinforcement) {
            "engine returned no end-zone reinforcement for a SPECIAL wall of " + wallLength + " mm"
        }
        return end.requiredArea
    }

    private fun design(case: String) {
        val before = k.screenTexts()
        k.tapClickable(k.R_("sw_design_button"))
        k.waitTextChanged(before)
        k.toTop(); k.shot("$case-view"); k.dump("$case-result")
    }

    private fun readPdfBack(file: File): String {
        val bytes = file.readBytes()
        assertTrue("export is not a finished PDF (no %%EOF): " + file.name,
            bytes.takeLast(2048).toByteArray().toString(Charsets.ISO_8859_1).contains("%%EOF"))
        PdfRenderer(ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)).use { renderer ->
            assertTrue("PDF has no page: " + file.name, renderer.pageCount >= 1)
            val page = renderer.openPage(0)
            val bmp = Bitmap.createBitmap(page.width, page.height, Bitmap.Config.ARGB_8888)
            page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            page.close()
            var ink = 0
            var y = 0
            while (y < bmp.height) { var x = 0; while (x < bmp.width) { if (bmp.getPixel(x, y) != -1) ink++; x += 8 }; y += 8 }
            assertTrue("PDF page 1 renders blank: " + file.name, ink > 50)
            return "pages=" + renderer.pageCount + " inkSamples=" + ink
        }
    }

    @Test fun shearWallOwnerCases() {
        k.open("home_shear_wall")

        k.step("1-pinned-special-case") {
            // The chip label is the enum name, not the display name (ShearWallScreen.kt wall-type row).
            k.tapClickable(k.L("SPECIAL"))
            design("1")
            // As min (0.2% Ac) is the hand-pinned required end-zone area: 0.0025 x 300 x 4000 = 3000 mm2.
            k.expect("1", String.format("%.0f", endZoneArea(4000.0)) + " mm²")
        }

        k.step("2-input-change-reasserted") {
            val before = k.lastDump
            val beforeArea = String.format("%.0f", endZoneArea(4000.0))
            k.setField(en(R.string.sw_length), "5000")
            design("2")
            val afterArea = String.format("%.0f", endZoneArea(5000.0))
            k.expect("2", afterArea + " mm²")
            if (k.lastDump == before) k.failures += "INPUT CHANGE 2: the page printed the same result after the wall length changed from 4000 to 5000 mm"
        }

        k.step("3-pdf-read-back") {
            val dir = documents()
            val existing = dir.listFiles()?.map { it.name }?.toSet() ?: emptySet()
            k.tapClickable(k.R_("sw_export_pdf"))
            val deadline = System.currentTimeMillis() + 90000
            var file: File? = null
            while (System.currentTimeMillis() < deadline && file == null) {
                file = dir.listFiles().orEmpty()
                    .filter { it.extension == "pdf" && it.name !in existing && it.length() > 1000 }
                    .maxByOrNull { it.lastModified() }
                if (file == null) android.os.SystemClock.sleep(1000)
            }
            val pdf = checkNotNull(file) { "no PDF appeared in Documents within 90s of tapping the export button" }
            android.os.SystemClock.sleep(1000)
            pdf.copyTo(File(k.out, "3-exported-report.pdf"), overwrite = true)
            File(k.out, "3-exported-report.txt").writeText("source=" + pdf.name + "\n" + readPdfBack(pdf) + "\n")
        }

        k.finish()
    }
}
