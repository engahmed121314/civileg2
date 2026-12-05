package com.civileg.app

import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.Environment
import android.os.ParcelFileDescriptor
import androidx.annotation.StringRes
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.civileg.core.engineering.StrapFootingDesignEngine
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.util.Locale
import kotlin.math.sqrt

/**
 * Strap footing page proof, thin by agreement: one design number, the PDF read back, one input changed and
 * the number re-asserted. The page's other printed values (punching, pressures, BBS, BOQ) are a follow-up;
 * this is not full coverage.
 *
 * KIND: the first number is a HAND-PINNED CORRECTNESS check of the page's own DEMAND step. The page prints
 * the two column reactions, and those reactions are what the strap statics produce from the two column
 * loads and the centre distance - exactly what StrapFootingStaticsHandCheckTest.kt:20-29 pins by hand
 * (R1 = 800 x 5.0 / (5.2 - 0.75) = 898.876, R2 = 1101.124 kN). The page prints them truncated to whole kN
 * (StrapFootingScreen.kt reaction row, toInt()), so the printed value is "899, 1101 kN".
 * The changed case in step 2 is engine-consistency only: no hand number pins a 6.0 m centre distance.
 */
class StrapFootingSampleUiTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val k by lazy { SampleKit(rule, "strap") }
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext

    private fun en(@StringRes id: Int): String {
        val c = Configuration(context.resources.configuration)
        c.setLocale(Locale.ENGLISH)
        return context.createConfigurationContext(c).getString(id)
    }

    /** The same statics the hand check used, at whatever centre distance is asked for. */
    private fun reactions(distanceM: Double): Pair<Double, Double> =
        StrapFootingDesignEngine.design(
            StrapFootingDesignEngine.Inputs(
                800.0, 1200.0, distanceM, 400.0, 400.0, 400.0, 400.0, 200.0, 30.0, 400.0,
                punchingQcup = { fcu, _, _, _, _, _ -> 0.33 * sqrt(fcu) }, cover = 75.0
            )
        ).reactions

    private fun pair(r: Pair<Double, Double>) = r.first.toInt().toString() + ", " + r.second.toInt() + " kN"

    private fun design(case: String) {
        val before = k.screenTexts()
        k.tapClickable(k.R_("calculate"))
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

    @Test fun strapFootingOwnerCases() {
        k.open("home_strap_footing")

        k.step("1-hand-checked-statics") {
            k.setField(en(R.string.lbl_p1_edge), "800")
            k.setField(en(R.string.lbl_p2_int), "1200")
            k.setField(en(R.string.lbl_distance_cc), "5.0")
            k.setField(en(R.string.lbl_width_b1), "400")
            k.setField(en(R.string.lbl_depth_a1), "400")
            k.setField(en(R.string.lbl_width_b2), "400")
            k.setField(en(R.string.lbl_depth_a2), "400")
            k.setField(en(R.string.lbl_soil_capacity), "200")
            // fcu and fy are hardcoded English labels on this page ("fcu (MPa)", "fy (MPa)").
            k.setField("fcu (MPa)", "30")
            k.setField("fy (MPa)", "400")
            k.setField(en(R.string.lbl_cover_mm), "75")
            design("1")
            // StrapFootingStaticsHandCheckTest.kt:26-27, printed whole-kN
            k.expect("1", "899, 1101 kN")
        }

        k.step("2-input-change-reasserted") {
            val before = k.lastDump
            val beforePair = pair(reactions(5.0))
            k.setField(en(R.string.lbl_distance_cc), "6.0")
            design("2")
            val afterPair = pair(reactions(6.0))
            k.expect("2", afterPair)
            if (afterPair == beforePair) k.failures += "INPUT CHANGE 2: the engine's own reactions did not move with the centre distance"
            if (k.lastDump == before) k.failures += "INPUT CHANGE 2: the page printed the same result after the centre distance changed from 5.0 to 6.0 m"
        }

        k.step("3-pdf-read-back") {
            val pdf = k.export("3", k.R_("export_pdf"), "pdf", 90000)
            if (pdf != null) {
                android.os.SystemClock.sleep(1000)
                pdf.copyTo(File(k.out, "3-exported-report.pdf"), overwrite = true)
                File(k.out, "3-exported-report.txt").writeText("source=" + pdf.name + "\n" + readPdfBack(pdf) + "\n")
            }
        }

        k.finish()
    }
}
