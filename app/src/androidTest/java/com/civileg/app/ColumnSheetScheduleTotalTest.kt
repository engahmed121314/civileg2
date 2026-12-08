package com.civileg.app

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.civileg.app.db.AppDatabase
import com.civileg.app.db.DesignRepository
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.calculations.utils.ColumnSteelTakeoff
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.utils.DxfExporter
import com.civileg.app.utils.DxfLayoutLint
import com.civileg.app.utils.ElementDxfDrawings.Detailing
import com.civileg.app.utils.SettingsManager
import com.civileg.app.viewmodel.ColumnUiState
import com.civileg.app.viewmodel.ColumnViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs

/**
 * The column page's bar schedule, asserted on the drawing sheet the page itself builds and exports.
 *
 * The column sheet is its own builder: ColumnViewModel passes the width, depth, story height, the code's cover and the
 * bar and tie sizes to ElementDxfDrawings.columnSheet, which builds its bar shapes with no weight on them, and the
 * panel weighs each row from the diameter, cut length and count it prints and sums them. That arithmetic is what this
 * test pins: every row's printed weight is the weight of the geometry printed beside it, and the printed total is the
 * sum of the rows.
 *
 * The sheet's total is the column's steel quantity. The sheet, the results card, the bar bending schedule and the BOQ
 * all read one takeoff, ColumnSteelTakeoff, so the printed total here is the card's steelWeight and the schedule's sum
 * of rows, and the last assertions in this test say so. The sheet draws the takeoff's cut lengths and tie count; it no
 * longer carries an arithmetic of its own.
 *
 * Device test: it needs the Android runtime (Room, StateFlow on the main looper), so CI's unit-test job does not run
 * it. Until it runs on a device, this assertion has never been executed.
 */
@RunWith(AndroidJUnit4::class)
class ColumnSheetScheduleTotalTest {

    private val heads = listOf("MARK", "DIA", "CUT LEN", "SPACING", "COUNT", "KG")

    @Test
    fun columnScheduleTotalEqualsItsRowsAndEachRowItsOwnGeometry() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(ctx, AppDatabase::class.java).allowMainThreadQueries().build()
        val repo = DesignRepository(
            db.designDao(), db.footingDao(), db.columnDao(), db.slabDao(), db.beamDao(),
            db.stairDao(), db.retainingWallDao(), db.tankDao(), db.inventoryDao()
        )
        val vm = ColumnViewModel(repo, CalculatorEngine(SettingsManager(ctx)), SettingsManager(ctx))
        // The code is set here rather than read from the device's saved settings, so the cover the sheet draws to is
        // the one this test states.
        vm.updateDesignCode(DesignCode.ECP)
        vm.updateInputs(
            width = "300", depth = "600", height = "3.0",
            fcu = "30", fy = "400", deadLoad = "600", liveLoad = "250"
        )
        vm.applyEconomicalDesign()
        val state = awaitState(vm)
        val res = state.result ?: error("no column result within 30 s (errors: ${state.errors})")
        // The page's own gate for this sheet: a rectangular column, at least four bars, and a story height.
        val drawing = vm.buildDxfDrawing(ctx)
            ?: error(
                "the page built no column sheet: type=${res.columnType}, bars=${res.reinforcement.numBars}, " +
                    "heightM=${state.snapshot?.heightM}, stale=${state.resultIsStale}"
            )
        val dxf = DxfExporter().renderToString(drawing)
        val texts = DxfLayoutLint.parse(dxf).texts

        val kgHeads = texts.filter { it.text == "KG" }
        assertEquals("expected one KG column header on the sheet, found ${kgHeads.size}", 1, kgHeads.size)
        val kgHead = kgHeads.first()
        // The six column headers are written on one line, so the header line fixes every column's x.
        val headerLine = texts.filter { abs(it.y - kgHead.y) < 1e-6 }
        val columnX = heads.associateWith { h ->
            headerLine.firstOrNull { it.text == h }?.x
                ?: error("the schedule header line has no '$h' column: ${headerLine.map { it.text }}")
        }
        val totals = texts.filter { it.text.startsWith("TOTAL") }
        assertEquals("expected one TOTAL row on the sheet, found ${totals.map { it.text }}", 1, totals.size)
        val totalRow = totals.first()
        val totalCells = texts.filter { abs(it.x - columnX.getValue("KG")) < 1e-6 && abs(it.y - totalRow.y) < 1e-6 }
        assertEquals("the TOTAL row must carry exactly one number, found ${totalCells.map { it.text }}", 1, totalCells.size)
        val printedTotal = totalCells.first().text.toDoubleOrNull()
            ?: error("the TOTAL cell is not a number: '${totalCells.first().text}'")

        // One line of the table per bar shape: the cells of a row all share its y, and every column's x is known.
        val rowYs = texts
            .filter { t ->
                t.y < kgHead.y - 1e-6 && t.y > totalRow.y + 1e-6 &&
                    columnX.values.any { cx -> abs(t.x - cx) < 1e-6 }
            }
            .map { it.y }
            .distinct()
            .sortedDescending()
        assertTrue("the schedule printed no bar row under its header line", rowYs.isNotEmpty())

        var rowSum = 0.0
        var counted = 0
        for (y in rowYs) {
            fun cell(head: String): String = texts.first {
                abs(it.y - y) < 1e-6 && abs(it.x - columnX.getValue(head)) < 1e-6
            }.text
            val mark = cell("MARK")
            val kgText = cell("KG")
            // A shape with no count prints a dash in its weight column and adds nothing to the total.
            if (kgText == "-") continue
            val kg = kgText.toDoubleOrNull() ?: error("row $mark: KG cell '$kgText' is not a number")
            val diaText = cell("DIA")
            // The exporter writes a diameter sign as the AutoCAD %%c code.
            val dia = diaText.removePrefix("%%c").toDoubleOrNull()
                ?: error("row $mark: DIA cell '$diaText' is not a diameter")
            val cutText = cell("CUT LEN")
            val cut = cutText.toDoubleOrNull() ?: error("row $mark: CUT LEN cell '$cutText' is not a number")
            val countText = cell("COUNT")
            val count = countText.toIntOrNull() ?: error("row $mark: COUNT cell '$countText' is not a count")
            // The weight column is the panel's own arithmetic over the geometry printed beside it.
            val fromGeometry = Detailing.kgPerM(dia) * cut / 1000.0 * count
            assertEquals(
                "row $mark: the printed weight $kgText kg is not the weight of the printed geometry " +
                    "(${diaText} x $cutText mm x $count)",
                fromGeometry, kg, 0.05 + 1e-9
            )
            rowSum += kg
            counted++
        }
        assertTrue("no row of the schedule carried a weight", counted > 0)
        // The same takeoff the page built for the sheet, rebuilt here from the result: the sheet's printed total, the
        // card's steel weight and this takeoff's total are one number for the same bars.
        val snap = state.snapshot ?: error("no snapshot on the state the page built its sheet from")
        val takeoff = ColumnSteelTakeoff.ofResult(
            result = res, clearHeightMm = snap.heightM * 1000.0, fcuMpa = snap.fcu, fyMpa = snap.fy
        )
        assertEquals("the card's steel weight is the takeoff", takeoff.totalKg, res.steelWeight, 1e-6)
        assertEquals(
            "the printed total $printedTotal is not the sum of the printed rows ($rowSum)",
            rowSum, printedTotal, 0.05 * (counted + 1) + 1e-9
        )
        assertEquals(
            "the sheet's printed total is not the column's takeoff total ${takeoff.totalKg} kg",
            takeoff.totalKg, printedTotal, 0.05 * (counted + 1) + 1e-9
        )
    }

    /** The design runs on the main looper, so the result arrives after the call returns. */
    private fun awaitState(vm: ColumnViewModel, timeoutMs: Long = 30000): ColumnUiState {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            val s = vm.uiState.value
            if (s.result != null && !s.resultIsStale) return s
            Thread.sleep(100)
        }
        return vm.uiState.value
    }
}
