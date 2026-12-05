package com.civileg.app

import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.Environment
import android.os.ParcelFileDescriptor
import androidx.annotation.StringRes
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.civileg.app.domain.PileGroupInput
import com.civileg.app.domain.PileType
import com.civileg.app.domain.SoilType
import com.civileg.app.domain.calculations.ecp.ECPPileFoundation
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.util.Locale

/**
 * Pile page proof, thin by agreement: one design number, the PDF read back, one input changed and the
 * number re-asserted. The page's other printed values (ultimate/allowable capacity, shaft, end bearing,
 * settlement) are a follow-up; this is not full coverage.
 *
 * KIND: the first number is a HAND-PINNED CORRECTNESS check, not a consistency check. The spec's pinned
 * case (PileGroupCapacityHandCheckTest.kt:47-51: ECPPileFoundation().checkGroupEfficiency(PileGroupInput())
 * -> efficiencyFactor 1.0, individualCapacity 207.345 kN, groupCapacity 829.380 kN) is reachable from the
 * page: every one of its inputs is a field on the page and the page's defaults are exactly
 * PileGroupInput()'s (600 mm bored pile, 15 m, 4 piles at 3D, clay cu 50, phi 30, gamma 18, SF 3).
 * The page prints the group capacity as "%.1f kN" (PileFoundationScreen.kt group-efficiency card).
 * The changed case in step 2 is engine-consistency only: no hand number pins a 20 m pile.
 */
class PileSampleUiTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val k by lazy { SampleKit(rule, "pile") }
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext

    private fun en(@StringRes id: Int): String {
        val c = Configuration(context.resources.configuration)
        c.setLocale(Locale.ENGLISH)
        return context.createConfigurationContext(c).getString(id)
    }

    private fun engineGroupCapacity(pileLength: Double): Double =
        ECPPileFoundation().checkGroupEfficiency(
            PileGroupInput(
                numberOfPiles = 4, pileDiameter = 600.0, spacing = 3.0,
                soilType = SoilType.CLAY, pileLength = pileLength, pileType = PileType.BORED,
                cu = 50.0, phi = 30.0, gammaSoil = 18.0, safetyFactor = 3.0
            )
        ).groupCapacity

    private fun kN(v: Double) = String.format(Locale.US, "%.1f", v) + " kN"

    private fun design(case: String) {
        val before = k.screenTexts()
        k.tapClickable(k.R_("pile_design_button"))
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

    @Test fun pileOwnerCases() {
        k.open("home_pile")

        k.step("1-hand-checked-4-pile-group") {
            k.setField(en(R.string.pile_diameter), "600")
            k.setField(en(R.string.pile_length), "15")
            k.setField(en(R.string.pile_num_piles), "4")
            k.setField(en(R.string.pile_spacing_dia), "3")
            k.setField(en(R.string.pile_cu), "50")
            design("1")
            // PileGroupCapacityHandCheckTest.kt:49-51
            k.expect("1", "829.4 kN", "1.000")
        }

        k.step("2-input-change-reasserted") {
            val before = k.lastDump
            val beforeCap = kN(engineGroupCapacity(15.0))
            k.setField(en(R.string.pile_length), "20")
            design("2")
            val afterCap = kN(engineGroupCapacity(20.0))
            k.expect("2", afterCap)
            if (afterCap == beforeCap) k.failures += "INPUT CHANGE 2: the engine's own group capacity did not move with the pile length"
            if (k.lastDump == before) k.failures += "INPUT CHANGE 2: the page printed the same result after the pile length changed from 15 to 20 m"
        }

        k.step("3-pdf-read-back") {
            val pdf = k.export("3", k.R_("pile_pdf_report"), "pdf", 90000)
            if (pdf != null) {
                android.os.SystemClock.sleep(1000)
                pdf.copyTo(File(k.out, "3-exported-report.pdf"), overwrite = true)
                File(k.out, "3-exported-report.txt").writeText("source=" + pdf.name + "\n" + readPdfBack(pdf) + "\n")
            }
        }

        k.finish()
    }
}
