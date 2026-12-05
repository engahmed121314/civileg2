package com.civileg.app

import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.Environment
import android.os.ParcelFileDescriptor
import androidx.annotation.StringRes
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.utils.SettingsManager
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.util.Locale

/**
 * Retaining wall page proof, thin by agreement: one design number, the PDF read back, one input changed and
 * the number re-asserted. The page's other printed values (base width, FoS rows, volume, steel) are a
 * follow-up; this is not full coverage.
 *
 * KIND: the first number is a HAND-PINNED CORRECTNESS check. The pinned case
 * (RetainingWallReportConsistencyTest.kt:38-66) runs designRetainingWall(height 4.0, soilDensity 18.0,
 * frictionAngle 30.0, surcharge 10.0, fcu 25.0, fy 400.0, preferredDiameter 16, ECP) - which is exactly what
 * the page passes (RetainingWallViewModel.kt:84-92) and exactly the page's own defaults - and pins the
 * "Stem Flexure" row: 6 dia 16 = 1206.37 mm2/m against the As,min limit 1111.5. The page prints that row as
 * "actual %.2f / limit %.2f" (RetainingWallScreen.kt safety-check row), so the printed pair is
 * 1206.37 / 1111.50. The changed case in step 2 is engine-consistency only: no hand number pins a 5.0 m wall.
 */
class RetainingWallSampleUiTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val k by lazy { SampleKit(rule, "retaining") }
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext

    private fun en(@StringRes id: Int): String {
        val c = Configuration(context.resources.configuration)
        c.setLocale(Locale.ENGLISH)
        return context.createConfigurationContext(c).getString(id)
    }

    private fun stemFlexure(height: Double): Pair<Double, Double> {
        val res = CalculatorEngine(SettingsManager(context)).designRetainingWall(
            height = height, soilDensity = 18.0, frictionAngle = 30.0, surcharge = 10.0,
            fcu = 25.0, fy = 400.0, preferredDiameter = 16, code = DesignCode.ECP
        )
        val check = res.safetyChecks.first { it.name == "Stem Flexure" }
        return check.value to check.limit
    }

    private fun f2(v: Double) = String.format(Locale.US, "%.2f", v)

    private fun analyze(case: String) {
        val before = k.screenTexts()
        k.tapClickable(k.R_("rw_analyze"))
        k.waitTextChanged(before, 20000)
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

    @Test fun retainingWallOwnerCases() {
        k.open("home_retaining_wall")

        k.step("1-hand-checked-stem-flexure") {
            k.setField(en(R.string.rw_wall_height), "4.0")
            k.setField(en(R.string.rw_soil_density), "18.0")
            k.setField(en(R.string.rw_friction_angle), "30.0")
            k.setField(en(R.string.rw_surcharge), "10.0")
            k.setField(en(R.string.rw_fcu_mpa), "25")
            k.setField(en(R.string.rw_fy_mpa), "400")
            analyze("1")
            // RetainingWallReportConsistencyTest.kt:59-66
            k.expect("1", "1206.37", "1111.50")
        }

        k.step("2-input-change-reasserted") {
            val before = k.lastDump
            val beforeRow = stemFlexure(4.0)
            k.setField(en(R.string.rw_wall_height), "5.0")
            analyze("2")
            val afterRow = stemFlexure(5.0)
            k.expect("2", f2(afterRow.first), f2(afterRow.second))
            if (f2(afterRow.first) == f2(beforeRow.first) && f2(afterRow.second) == f2(beforeRow.second))
                k.failures += "INPUT CHANGE 2: the engine's own stem flexure row did not move with the wall height"
            if (k.lastDump == before) k.failures += "INPUT CHANGE 2: the page printed the same result after the wall height changed from 4.0 to 5.0 m"
        }

        k.step("3-pdf-read-back") {
            val pdf = k.export("3", k.R_("pdf_report"), "pdf", 90000)
            if (pdf != null) {
                android.os.SystemClock.sleep(1000)
                pdf.copyTo(File(k.out, "3-exported-report.pdf"), overwrite = true)
                File(k.out, "3-exported-report.txt").writeText("source=" + pdf.name + "\n" + readPdfBack(pdf) + "\n")
            }
        }

        k.finish()
    }
}
