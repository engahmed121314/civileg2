package com.civileg.app

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.civileg.app.db.AppDatabase
import com.civileg.app.db.DesignRepository
import com.civileg.app.domain.calculations.utils.BeamSteelTakeoff
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.utils.DxfExporter
import com.civileg.app.utils.DxfLayoutLint
import com.civileg.app.utils.SettingsManager
import com.civileg.app.viewmodel.BeamViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs

/**
 * The beam page's bar schedule, asserted on the drawing sheet the page itself builds and exports.
 *
 * Nothing in this suite read an exported sheet before: the model tests check the takeoff, and the page tests check
 * the numbers on the screen, but a page could print a total on its own sheet that is not the sum of the rows under
 * it and no test would notice. This one designs a beam, takes the DXF the page exports, reads the schedule's KG
 * column and its TOTAL row out of the file, and asserts that the printed total is the sum of the printed rows and
 * the takeoff total the page built the sheet from.
 *
 * Device test: it needs the Android runtime (Room, LiveData on the main looper), so CI's unit-test job does not run
 * it. Until it runs on a device, this assertion has never been executed.
 */
@RunWith(AndroidJUnit4::class)
class BeamSheetScheduleTotalTest {

    @Test
    fun beamScheduleTotalEqualsItsRowsAndTheTakeoff() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(ctx, AppDatabase::class.java).allowMainThreadQueries().build()
        val repo = DesignRepository(
            db.designDao(), db.footingDao(), db.columnDao(), db.slabDao(), db.beamDao(),
            db.stairDao(), db.retainingWallDao(), db.tankDao(), db.inventoryDao()
        )
        val vm = BeamViewModel(repo, CalculatorEngine(SettingsManager(ctx)))
        val width = 250.0
        val height = 500.0
        val span = 4.0
        val dead = 8.0
        val live = 4.0
        val fcu = 30.0
        val fy = 400.0
        // A light 250 x 500 beam on a 4 m hinged span: the minimum steel governs the section, so the design puts two
        // bottom bars in it, and BeamBentUpBars designs no bent-up bar for fewer than three bottom bars (its own
        // rule). That matters here: a bent-up row is weighed from the drawn developed length, not from the takeoff
        // line, so on this sheet the rows are exactly the takeoff's lines and the total must be the takeoff total.
        vm.calculateBeamPro(
            width, height, span, dead, live, fcu, fy, 20,
            DesignCode.ECP, CalculatorEngine.SupportType.HINGED_HINGED
        )
        val res = awaitResult(vm) ?: error("no beam result within 30 s (error=${vm.error.value})")
        assertTrue(
            "the sample designed ${res.reinforcementBottom.numBars} bottom bars. This case needs fewer than three so " +
                "the sheet draws no bent-up row, because a bent-up row is weighed from the drawn developed length " +
                "and would not be the takeoff line. Pick a lighter sample rather than loosen the assertion.",
            res.reinforcementBottom.numBars < 3
        )
        // forScreen = true only skips the export gate that returns null for an unsafe design; the sheet is built by
        // the same call the export path uses, from the same result.
        val drawing = vm.buildDxfDrawing(forScreen = true)
            ?: error("the page built no drawing for a result with ${res.reinforcementBottom.numBars} bottom bars")
        val dxf = DxfExporter().renderToString(drawing)
        val texts = DxfLayoutLint.parse(dxf).texts

        val kgHeads = texts.filter { it.text == "KG" }
        assertEquals("expected one KG column header on the sheet, found ${kgHeads.size}", 1, kgHeads.size)
        val kgHead = kgHeads.first()
        val totals = texts.filter { it.text.startsWith("TOTAL") }
        assertEquals("expected one TOTAL row on the sheet, found ${totals.map { it.text }}", 1, totals.size)
        val totalRow = totals.first()
        val kgColumnX = kgHead.x
        val rowCells = texts
            .filter { abs(it.x - kgColumnX) < 1e-6 && it.y < kgHead.y - 1e-6 && it.y > totalRow.y + 1e-6 }
            .sortedByDescending { it.y }
        assertTrue("the schedule printed no bar row under its KG header", rowCells.isNotEmpty())
        val rows = rowCells.map { cell ->
            cell.text.toDoubleOrNull() ?: error("a KG cell is not a number: '${cell.text}'")
        }
        val totalCells = texts.filter { abs(it.x - kgColumnX) < 1e-6 && abs(it.y - totalRow.y) < 1e-6 }
        assertEquals("the TOTAL row must carry exactly one number, found ${totalCells.map { it.text }}", 1, totalCells.size)
        val printedTotal = totalCells.first().text.toDoubleOrNull()
            ?: error("the TOTAL cell is not a number: '${totalCells.first().text}'")

        // The printed total is the sum of the printed rows. Each cell and the total are printed to 0.1, so n cells
        // plus the total can differ by 0.05 x (n + 1) from rounding alone and by nothing else.
        val rowSum = rows.sum()
        assertEquals(
            "the printed total $printedTotal is not the sum of the printed rows $rows (sum $rowSum)",
            rowSum, printedTotal, 0.05 * (rows.size + 1) + 1e-9
        )

        // The number the builder produced: the takeoff the page passes to the sheet, rebuilt from the same result
        // with the same arguments BeamViewModel.buildDxfDrawing passes.
        val supportSpacing = if (res.stirrups.spacingAtSupport > 0.0) res.stirrups.spacingAtSupport else res.stirrups.spacing
        val takeoff = BeamSteelTakeoff.of(
            spanMm = res.span * 1000.0,
            widthMm = res.width,
            depthMm = res.depth,
            coverMm = BeamSteelTakeoff.SHEET_COVER_MM,
            bottomDiaMm = res.reinforcementBottom.diameter.toDouble(),
            bottomCount = res.reinforcementBottom.numBars,
            topDiaMm = res.reinforcementTop.diameter.toDouble(),
            topCount = res.reinforcementTop.numBars,
            stirrupDiaMm = res.stirrups.diameter.toDouble(),
            stirrupLegs = res.stirrups.numLegs,
            supportSpacingMm = supportSpacing,
            midSpacingMm = res.stirrups.spacing,
            supportZoneMm = res.stirrups.condensationZoneLength,
            code = res.code.name,
            fyMpa = fy,
            fcuMpa = fcu
        )
        assertEquals(
            "the sheet's printed total $printedTotal is not the takeoff total ${takeoff.totalKg}",
            takeoff.totalKg, printedTotal, 0.05 + 1e-9
        )
        assertEquals(
            "the engine's steel weight ${res.steelWeight} is not the takeoff total ${takeoff.totalKg}",
            takeoff.totalKg, res.steelWeight, 1e-9
        )
    }

    /** The design runs on the main looper, so the result arrives after the call returns. */
    private fun awaitResult(vm: BeamViewModel, timeoutMs: Long = 30000): CalculatorEngine.BeamResult? {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            vm.result.value?.let { return it }
            Thread.sleep(100)
        }
        return vm.result.value
    }
}
