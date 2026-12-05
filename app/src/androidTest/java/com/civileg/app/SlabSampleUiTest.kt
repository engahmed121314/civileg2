package com.civileg.app

import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.Environment
import android.os.ParcelFileDescriptor
import androidx.annotation.StringRes
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.civileg.app.domain.calculations.base.SlabSupportCondition
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.utils.SettingsManager
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.util.Locale

/**
 * Slab page proof, thin by agreement: the two design values the results card prints, the PDF read back,
 * one input changed and both values re-asserted. This is not full coverage of the page.
 *
 * EVIDENCE, for the artifact ratchet: the frames (top of page after each design, so the results card and
 * its numbers are in the shot), the text dumps (`<case>-result.txt`), and the exported PDF.
 *
 * THE SHEET, AND WHY THE DXF IS THE POINT: the slab page shows its sheet through DxfSheetView, which paints
 * the parsed DXF onto a Compose Canvas (nativeCanvas.drawText). The sheet's printed values are pixels and
 * never enter the semantics tree, so no dump can compare them with the card - the same is true of all
 * eleven spec pages that show a sheet. The page's own DXF button writes that same DxfDrawable as text
 * (DxfQuickExport -> Documents/DXF/<Base>_<millis>.dxf), and text is the only readable form of the sheet.
 * So the last step exports it, copies it into the sample folder, and walks its TEXT/MTEXT strings into
 * 4-dxf-text.txt.
 *
 * NO NUMBER IS ASSERTED FROM THE DXF YET, on purpose: the assertion string has to be read off a real DXF
 * from the first run. Until then this step asserts only that the file is a finished DXF and that the sheet
 * carries text at all; the next patch pins the printed number to what 4-dxf-text.txt actually shows.
 *
 * KIND: this is an ENGINE-CONSISTENCY test, not a correctness proof. The spec's pinned case
 * (ECPSlab2025Test.kt:22-24, designOneWaySlab with an explicit moment 1.0 and shear 5.0 -> 225.0 mm2/m)
 * cannot be reached through the page: the page never takes a moment, it computes one from spans, loads
 * and thickness. So the number asserted here is the engine's own design moment for the exact inputs the
 * test types, which is the page's demand step - the part the hand pins do not touch.
 *
 * The two values asserted are the card's own texts: Mx, the design moment printed as "%.1f kN.m"
 * (SlabScreen.kt ResultItem row), and the main-steel bar string, printed verbatim at SlabScreen.kt:1227.
 * The input change is the thickness, 150 to 200 mm, which moves the self weight and therefore Mx.
 */
class SlabSampleUiTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val k by lazy { SampleKit(rule, "slab") }
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext

    private fun en(@StringRes id: Int): String {
        val c = Configuration(context.resources.configuration)
        c.setLocale(Locale.ENGLISH)
        return context.createConfigurationContext(c).getString(id)
    }

    private fun documents(): File =
        context.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS)!!.apply { mkdirs() }

    /** The engine's own result for the case typed on the page. */
    private fun engine(thickness: Double) =
        CalculatorEngine(SettingsManager(context)).designSlab(
            lx = 4.0, ly = 5.0, deadLoad = 2.5, liveLoad = 3.0,
            fcu = 25.0, fy = 360.0, ts = thickness, preferredDiameter = 12,
            code = SettingsManager(context).defaultDesignCode, type = CalculatorEngine.SlabType.SOLID,
            exposureClass = 1, deflectionConditionsConfirmed = false,
            supportCondition = SlabSupportCondition.UNSPECIFIED
        )

    /** The card's moment text: SlabScreen.kt ResultItem prints "%.1f kN.m". */
    private fun mxText(thickness: Double) = String.format(Locale.US, "%.1f", engine(thickness).momentX) + " kN.m"

    /** The card's main-steel text: SlabScreen.kt:1227 prints reinforcementMain.barString verbatim. */
    private fun mainSteelText(thickness: Double) = engine(thickness).reinforcementMain.barString

    /** The TEXT and MTEXT strings of a DXF, in file order: what the sheet actually prints. */
    private fun dxfStrings(dxf: String): List<String> {
        val lines = dxf.split('\n').map { it.trimEnd('\r') }
        val out = LinkedHashSet<String>()
        var i = 0
        while (i + 1 < lines.size) {
            val code = lines[i].trim()
            val value = lines[i + 1]
            if ((code == "1" || code == "3") && value.isNotBlank()) out.add(value.trim())
            i += 2
        }
        return out.toList()
    }

    /** Where the page's DXF button writes: Documents/DXF, not Documents. */
    private fun dxfDir(): File =
        File(context.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS)!!, "DXF").apply { mkdirs() }

    private fun design(case: String) {
        val before = k.screenTexts()
        k.tapClickable(k.R_("slab_design_now"))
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

    @Test fun slabOwnerCases() {
        k.open("home_slab")

        k.step("1-ecp-solid-case") {
            k.setField(en(R.string.span_x_label), "4.0")
            k.setField(en(R.string.span_y_label), "5.0")
            k.setField(en(R.string.slab_dl_label), "2.5")
            k.setField(en(R.string.slab_ll_label), "3.0")
            k.setField(en(R.string.fcu_label), "25")
            k.setField(en(R.string.fy_label), "360")
            k.setField(en(R.string.slab_thickness_mm), "150")
            k.setField(en(R.string.slab_bar_diameter_mm), "12")
            design("1")
            k.expect("1", mxText(150.0), mainSteelText(150.0))
        }

        k.step("2-input-change-reasserted") {
            val before = k.lastDump
            val beforeMx = mxText(150.0)
            k.setField(en(R.string.slab_thickness_mm), "200")
            design("2")
            val afterMx = mxText(200.0)
            k.expect("2", afterMx, mainSteelText(200.0))
            if (afterMx == beforeMx) k.failures += "INPUT CHANGE 2: the engine's own design moment did not move with the thickness"
            if (k.lastDump == before) k.failures += "INPUT CHANGE 2: the page printed the same result after the thickness changed from 150 to 200 mm"
        }

        k.step("3-pdf-read-back") {
            val pdf = k.export("3", k.R_("pdf_report"), "pdf", 90000)
            if (pdf != null) {
                android.os.SystemClock.sleep(1000)
                pdf.copyTo(File(k.out, "3-exported-report.pdf"), overwrite = true)
                File(k.out, "3-exported-report.txt").writeText("source=" + pdf.name + "\n" + readPdfBack(pdf) + "\n")
            }
        }

        k.step("4-dxf-sheet-text") {
            val dir = dxfDir()
            val before = dir.listFiles()?.map { it.name }?.toSet() ?: emptySet()
            k.tapClickable(k.R_("drawing_dxf_label"))
            var written: File? = null
            val deadline = System.currentTimeMillis() + 60000
            while (System.currentTimeMillis() < deadline) {
                written = dir.listFiles()?.firstOrNull {
                    it.name.endsWith(".dxf") && it.name !in before && it.length() > 0L
                }
                if (written != null) break
                android.os.SystemClock.sleep(500)
            }
            // The quick export offers the share sheet once the file is written; close it before anything else.
            android.os.SystemClock.sleep(1000)
            runCatching {
                instrumentation.uiAutomation.performGlobalAction(
                    android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK
                )
            }
            k.settleForeground()
            val file = written
            if (file == null) {
                k.failures += "DXF 4: nothing appeared in Documents/DXF within 60s of tapping the DXF button"
            } else {
                val copy = File(k.out, "4-sheet.dxf")
                file.copyTo(copy, overwrite = true)
                val text = copy.readText()
                assertTrue("DXF 4: the written file is not a finished DXF (" + file.name + ")",
                    text.contains("ENTITIES") && text.trimEnd().endsWith("EOF"))
                val strings = dxfStrings(text)
                File(k.out, "4-dxf-text.txt").writeText(strings.joinToString("\n") + "\n")
                assertTrue("DXF 4: the sheet carries almost no text (" + strings.size + " strings)",
                    strings.size >= 5)
            }
        }

        k.finish()
    }
}
