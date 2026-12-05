package com.civileg.app

import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.Environment
import android.os.ParcelFileDescriptor
import androidx.annotation.StringRes
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.civileg.app.domain.calculations.CalculationFactory
import com.civileg.app.domain.calculations.base.WaffleSlabDesign
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.util.Locale

/**
 * Waffle slab page proof: the page's own printed numbers against the engine's numbers for the same case.
 *
 * This is a CONSISTENCY test, not a correctness test. Correctness is the hand-pinned unit tests' job
 * (ECPWaffleSlabDesignTest, WaffleSlabTest) and those already exist. What was missing is any evidence that
 * the page prints what the engine computed for the case a user can actually type.
 *
 * Case: the hand-checked ECP inputs from WaffleSlabTest - fcu 30, fy 400, lx 6.0 m, ly 7.5 m, h = 300 + 50 mm,
 * rib 150 wide at 600, DL 5, LL 3, cover 20. The expected strings are computed here by the same engine the page
 * calls, so no expected number is invented or copied from a screenshot.
 *
 * Two page defects this test records rather than works around (reported, not asserted away):
 * 1. The page cannot reach the hand-pinned punching case at all: WaffleSlabScreen passes solidHeadSize = 0,
 *    columnWidth = 0, columnDepth = 0 to the engine, and has no input for them. The 374.4 / 1848.2 kN punching
 *    hand check therefore has no page path.
 * 2. The page renders no drawing sheet, and its PDF is exported with a null drawing bitmap, so no drawing
 *    assertion can exist for this page until one is added.
 */
class WaffleSlabSampleUiTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val k by lazy { SampleKit(rule, "waffle") }
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext

    /** English value of a label, so the field can be found in either app locale. */
    private fun en(@StringRes id: Int): String {
        val c = Configuration(context.resources.configuration)
        c.setLocale(Locale.ENGLISH)
        return context.createConfigurationContext(c).getString(id)
    }

    private fun documents(): File =
        context.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS)!!.apply { mkdirs() }

    /** The engine input the page builds for the case: every value the page passes, including its hardcoded zeros. */
    private fun pageInput(lx: Double, ly: Double) = WaffleSlabDesign.WaffleSlabInput(
        lx = lx, ly = ly,
        ribSpacing = 600.0, ribWidth = 150.0, ribHeight = 300.0, toppingThickness = 50.0,
        solidHeadSize = 0.0, columnWidth = 0.0, columnDepth = 0.0,
        fcu = 30.0, fy = 400.0,
        liveLoad = 3.0, deadLoad = 5.0,
        clearCover = 20.0, designCode = DesignCode.ECP,
        supportCase = WaffleSlabDesign.SupportCase.ON_BEAMS,
        supportWidthMm = 0.0
    )

    /** What the page must print for that input, formatted the way the page formats it. */
    private fun expectedStrings(lx: Double, ly: Double): List<String> {
        val res = CalculationFactory.getWaffleSlabDesign(DesignCode.ECP).design(pageInput(lx, ly))
        val rib = checkNotNull(res.ribDesign) { "engine returned no rib design for the case" }
        return listOf(
            WaffleSlabDesign.ribBarText(rib),
            String.format("%.0f / %.0f mm²", rib.flexureReinforcement.providedArea, rib.flexureReinforcement.requiredArea),
            String.format("d = %.1f mm", rib.ribEffectiveDepthMm),
            String.format("%.1f%%", rib.utilizationRatio * 100)
        ) + if (res.concreteVolume > 0.0) listOf(String.format("%.3f m³", res.concreteVolume)) else emptyList()
    }

    private fun design(case: String) {
        val before = k.screenTexts()
        k.tapClickable(k.R_("waffle_slab_design_button"))
        k.waitTextChanged(before)
        k.toTop(); k.shot("$case-view"); k.dump("$case-result")
    }

    /** Opens the exported PDF and proves it is a readable, non-blank document. Returns a one-line summary. */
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

    @Test fun waffleOwnerCases() {
        k.open("home_waffle_slab")

        k.step("1-ecp-hand-case") {
            k.tapClickable(k.L("ECP 203"))
            k.tapClickable(k.L(en(R.string.wfs_beams)))
            k.setField(en(R.string.wfs_lx), "6000")
            k.setField(en(R.string.wfs_ly), "7500")
            k.setField(en(R.string.wfs_spacing), "600")
            k.setField(en(R.string.wfs_width), "150")
            k.setField(en(R.string.wfs_height), "300")
            k.setField(en(R.string.wfs_topping), "50")
            k.setField("fcu cube (MPa)", "30")
            k.setField("fy (MPa)", "400")
            k.setField(en(R.string.wfs_live), "3")
            k.setField(en(R.string.wfs_dead), "5")
            k.setField(en(R.string.wfs_cover), "20")
            design("1")
            k.expect("1", *expectedStrings(6000.0, 7500.0).toTypedArray())
        }

        k.step("2-input-change-reasserted") {
            val before = k.lastDump
            k.setField(en(R.string.wfs_lx), "7500")
            design("2")
            k.expect("2", *expectedStrings(7500.0, 7500.0).toTypedArray())
            if (k.lastDump == before) k.failures += "INPUT CHANGE 2: the page printed the same result after lx changed from 6000 to 7500"
        }

        k.step("3-pdf-read-back") {
            val dir = documents()
            val existing = dir.listFiles()?.map { it.name }?.toSet() ?: emptySet()
            k.tapClickable(k.L("Export PDF"))
            val deadline = System.currentTimeMillis() + 90000
            var file: File? = null
            while (System.currentTimeMillis() < deadline && file == null) {
                file = dir.listFiles().orEmpty()
                    .filter { it.extension == "pdf" && it.name !in existing && it.name.startsWith("WaffleSlab_Report_") && it.length() > 1000 }
                    .maxByOrNull { it.lastModified() }
                if (file == null) android.os.SystemClock.sleep(1000)
            }
            val pdf = checkNotNull(file) { "no WaffleSlab_Report_*.pdf appeared in Documents within 90s" }
            android.os.SystemClock.sleep(1000)
            pdf.copyTo(File(k.out, "3-exported-report.pdf"), overwrite = true)
            File(k.out, "3-exported-report.txt").writeText("source=" + pdf.name + "\n" + readPdfBack(pdf) + "\n")
        }

        k.finish()
    }
}
