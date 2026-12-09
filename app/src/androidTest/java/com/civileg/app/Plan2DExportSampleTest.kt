package com.civileg.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import androidx.test.platform.app.InstrumentationRegistry
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.plan2d.ColumnTypeDef
import com.civileg.app.domain.plan2d.DxfSheetPlan
import com.civileg.app.domain.plan2d.FootingTypeDef
import com.civileg.app.domain.plan2d.GridSpec
import com.civileg.app.domain.plan2d.PlanDxfBuilder
import com.civileg.app.domain.plan2d.PlanQuantities
import com.civileg.app.domain.plan2d.PlanState
import com.civileg.app.utils.DxfExporter
import com.civileg.app.utils.SettingsManager
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The 2D plan sheet as the app exports it, and a picture of that exported file.
 *
 * This is the evidence behind the drawing: a fixed plan goes through the same domain calls the page
 * uses (fillColumns, distributeFootings, PlanQuantities over the real calculator engine), the DXF is
 * written by DxfExporter, and the PNG is rasterised from the bytes of that written file by
 * DxfSheetPlan - not from a second renderer's idea of the sheet. Both land in
 * filesDir/drawing-samples/plan2d, which the emulator job uploads as actual-drawing-samples.
 *
 * Every number in the sheet comes from a design result: when the engine gives a type no size the
 * element is drawn as DESIGN FAILED and this test fails rather than shipping a sheet of crosses.
 */
class Plan2DExportSampleTest {

    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val out by lazy { File(context.filesDir, "drawing-samples/plan2d").apply { mkdirs() } }

    private val column = ColumnTypeDef(
        id = "CT1", name = "COL1 300x600",
        widthMm = 300.0, depthMm = 600.0,
        puKn = 1200.0, fcuMpa = 30.0, fyMpa = 400.0, code = DesignCode.ECP
    )
    private val footing = FootingTypeDef(
        id = "FT1", name = "FTG 2200",
        pKn = 800.0, serviceKn = 600.0, soilKpa = 150.0,
        colBMm = 300.0, colTMm = 600.0, fcuMpa = 25.0, fyMpa = 400.0, code = DesignCode.ECP
    )

    private fun plan(spansX: List<Double>, spansY: List<Double>): Pair<PlanState, PlanQuantities.PlanQuantityTable> {
        val state = PlanState(
            grid = GridSpec(spansX, spansY),
            columnTypes = listOf(column),
            footingTypes = listOf(footing)
        ).fillColumns("CT1").distributeFootings("FT1")
        val table = PlanQuantities(CalculatorEngine(SettingsManager(context))).compute(state)
        return state to table
    }

    @Test
    fun planSheetExportsAndRenders() {
        // A 3 by 2 and a 7 by 7: the small one reads at a glance, the large one is the case the page had
        // to be measured against.
        val cases = listOf(
            Triple("plan-3x2", listOf(5000.0, 5000.0), listOf(4000.0)),
            Triple("plan-7x7", List(6) { 5000.0 }, List(6) { 5000.0 })
        )
        val failures = ArrayList<String>()
        for ((name, spansX, spansY) in cases) {
            val (state, table) = plan(spansX, spansY)
            if (!table.complete) {
                failures += "$name: the engine gave no size for ${table.failures.joinToString { it.typeName }}"
                continue
            }
            val nodes = (spansX.size + 1) * (spansY.size + 1)

            val dxfFile = File(out, "$name.dxf")
            val written = DxfExporter().exportDxf(
                PlanDxfBuilder(
                    state, table.columnSizes, table.footingSizes,
                    unconfirmedMarks = table.elements.filter { !it.designConfirmed }.map { it.mark }.toSet(),
                    quantities = table
                ),
                dxfFile.absolutePath,
                table.bbs
            )
            if (written == null || !dxfFile.exists() || dxfFile.length() < 500) {
                failures += "$name: the DXF was not written"
                continue
            }

            // Read the file that was just written, and check the drawing in it.
            val sheet = DxfSheetPlan.of(dxfFile.readText())
            fun check(label: String, ok: Boolean) { if (!ok) failures += "$name: $label" }

            check("a column at every intersection (${sheet.onLayer("COLUMNS").size} of $nodes)",
                sheet.onLayer("COLUMNS").size == nodes)
            check("a footing under every column (${sheet.onLayer("FOOTINGS").size} of $nodes)",
                sheet.onLayer("FOOTINGS").size == nodes)
            check("column outlines are closed rectangles",
                sheet.onLayer("COLUMNS").all { it.closed && it.points.size == 4 })
            // One grid line per axis line: (spansX + 1) on X and (spansY + 1) on Y.
            check("a grid line for every axis line (${sheet.linesOnLayer("GRID").size} of ${spansX.size + spansY.size + 2})",
                sheet.linesOnLayer("GRID").size >= spansX.size + spansY.size + 2)
            check("a dimension between each pair of grid lines",
                sheet.countOf(spansX.first().toInt().toString()) >= spansX.size)
            // Axis labels on both ends: the first letter and the first number must each appear twice.
            val letters = sheet.texts.filter { it.text.length <= 2 && it.text.first().isLetter() }.map { it.text }
            val numbers = sheet.texts.filter { it.text.all { c -> c.isDigit() } }.map { it.text }
            check("letters at both ends (${letters.groupingBy { it }.eachCount()})",
                letters.contains("A") && letters.count { it == "A" } == 2)
            check("numbers at both ends (${numbers.groupingBy { it }.eachCount()})",
                numbers.contains("1") && numbers.count { it == "1" } == 2)
            check("the quantities schedule is on the sheet",
                sheet.texts.any { it.text.startsWith("QUANTITIES SCHEDULE") })
            // A mark appears exactly once as a cell of its own: in the schedule, not in the element labels
            // ("F1 1800x1800") or the legend rows, which carry it inside a longer string.
            val marks = table.elements.map { it.mark }
            val scheduled = marks.count { m -> sheet.countOf(m) == 1 }
            check("the schedule lists one row per element ($scheduled of ${marks.size})", scheduled == marks.size)
            check("the schedule totals the layout",
                sheet.texts.any { it.text == "TOTAL" })

            // A picture of the file that was just read.
            val bitmap = raster(sheet)
            File(out, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            val drawn = countDarkPixels(bitmap)
            check("the rendered picture is not blank ($drawn dark pixels)", drawn > bitmap.width.toLong() * bitmap.height / 200)
            bitmap.recycle()
        }
        File(out, "report.txt").writeText(
            if (failures.isEmpty()) "plan sheet exported and rendered: 3x2 and 7x7"
            else failures.joinToString("\n")
        )
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }

    /** Draws the read-back sheet into a bitmap: the file's own geometry, nothing invented. */
    private fun raster(sheet: DxfSheetPlan.Sheet): Bitmap {
        val ppm = 0.06
        val w = (sheet.width * ppm).toInt().coerceIn(800, 3000)
        val h = (sheet.height * ppm).toInt().coerceIn(800, 3000)
        val scale = minOf(w / sheet.width, h / sheet.height)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.WHITE)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; strokeWidth = 1f }
        fun px(x: Double) = ((x - sheet.minX) * scale).toFloat()
        fun py(y: Double) = (h - (y - sheet.minY) * scale).toFloat()
        for (l in sheet.lines) canvas.drawLine(px(l.x1), py(l.y1), px(l.x2), py(l.y2), paint)
        for (p in sheet.polylines) {
            val pts = p.points
            for (i in pts.indices) {
                val a = pts[i]
                val b = pts[(i + 1) % pts.size]
                if (!p.closed && i == pts.size - 1) break
                canvas.drawLine(px(a.first), py(a.second), px(b.first), py(b.second), paint)
            }
        }
        val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            typeface = Typeface.MONOSPACE
            textAlign = Paint.Align.LEFT
        }
        for (t in sheet.texts) {
            text.textSize = (t.height * scale).toFloat().coerceAtLeast(5f)
            canvas.drawText(t.text, px(t.x), py(t.y) + text.textSize * 0.8f, text)
        }
        return bmp
    }

    private fun countDarkPixels(bmp: Bitmap): Long {
        var dark = 0L
        val step = 3
        var y = 0
        while (y < bmp.height) {
            var x = 0
            while (x < bmp.width) {
                val c = bmp.getPixel(x, y)
                if (Color.red(c) < 200 || Color.blue(c) < 200) dark++
                x += step
            }
            y += step
        }
        return dark
    }
}
