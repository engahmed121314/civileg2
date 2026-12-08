package com.civileg.app

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.civileg.app.db.AppDatabase
import com.civileg.app.db.DesignRepository
import com.civileg.app.domain.calculations.base.StairSupportCondition
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.utils.DxfExporter
import com.civileg.app.utils.DxfLayoutLint
import com.civileg.app.utils.ElementDxfDrawings.Detailing
import com.civileg.app.utils.SettingsManager
import com.civileg.app.utils.StairResultGate
import com.civileg.app.viewmodel.StairViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs

/**
 * The stair page's bar schedule, asserted on the drawing sheet the page itself builds and exports.
 *
 * The stair sheet has no takeoff behind it: ElementDxfDrawings.stairSection builds the bar shapes from the result's
 * bar sizes and spacings, and the panel weighs each row itself from the diameter, cut length and count it prints.
 * The model's own steel number is a partial net quantity (net flight main and distribution bars only) and is
 * deliberately not the schedule total, so this sheet is checked against its own arithmetic: every row's weight is
 * the weight of the geometry printed beside it, and the printed total is the sum of the rows.
 *
 * Device test: it needs the Android runtime (Room, LiveData on the main looper), so CI's unit-test job does not run
 * it. Until it runs on a device, this assertion has never been executed.
 */
@RunWith(AndroidJUnit4::class)
class StairSheetScheduleTotalTest {

    private val heads = listOf("MARK", "DIA", "CUT LEN", "SPACING", "COUNT", "KG")

    @Test
    fun stairScheduleTotalEqualsItsRowsAndEachRowItsOwnGeometry() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(ctx, AppDatabase::class.java).allowMainThreadQueries().build()
        val repo = DesignRepository(
            db.designDao(), db.footingDao(), db.columnDao(), db.slabDao(), db.beamDao(),
            db.stairDao(), db.retainingWallDao(), db.tankDao(), db.inventoryDao()
        )
        val vm = StairViewModel(repo, CalculatorEngine(SettingsManager(ctx)))
        // A single straight flight on a simply supported case: the lane models that case, so the page issues a sheet
        // for it. A case the engine does not model draws no sheet at all, and that refusal is asserted below rather
        // than assumed.
        vm.calculateStairPro(
            type = CalculatorEngine.StairType.SINGLE_FLIGHT,
            span = 3.6,
            riser = 175.0,
            tread = 300.0,
            deadLoad = 3.0,
            liveLoad = 3.0,
            fcu = 30.0,
            fy = 400.0,
            preferredDiameter = 12,
            code = DesignCode.SBC,
            stairWidthMm = 1200.0,
            supportCondition = StairSupportCondition.SIMPLY_SUPPORTED
        )
        val res = awaitResult(vm) ?: error("no stair result within 30 s")
        assertTrue(
            "the page must issue a sheet for this case before its schedule can be read: calculationFailed=" +
                "${res.calculationFailed}, analysisStatus=${res.analysisStatus}",
            StairResultGate.isDesignUsable(res)
        )
        val drawing = vm.buildDxfDrawing()
            ?: error("the page built no stair sheet for a usable ${res.type.displayNameEn} result")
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
        assertEquals(
            "the printed total $printedTotal is not the sum of the printed rows ($rowSum)",
            rowSum, printedTotal, 0.05 * (counted + 1) + 1e-9
        )
    }

    /** The design runs on the main looper, so the result arrives after the call returns. */
    private fun awaitResult(vm: StairViewModel, timeoutMs: Long = 30000): CalculatorEngine.StairResult? {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            vm.result.value?.let { return it }
            Thread.sleep(100)
        }
        return vm.result.value
    }
}
