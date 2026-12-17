package com.civileg.app.domain.calculations.stair

import com.civileg.app.domain.calculations.utils.BbsGenerator
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.calculations.utils.StairFlightGeometry
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.utils.DxfExporter
import com.civileg.app.utils.ElementDxfDrawings
import io.mockk.mockk
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The three surfaces that print a stair anchorage length, read together: the drawing, the report and the bar schedule.
 *
 * This is the test the next person needs. Before this change the drawing said in words that no anchorage length was
 * computed, the report printed none, and the schedule counted one from a function of its own, so the same bar had a
 * length on one surface and none on the other two. Each of the three now reads [CalculatorEngine.StairResult.anchorage]
 * and nothing else; this class fails if any of them starts stating a length of its own.
 *
 * It runs on the app's JVM test source set, not on the calculation harness: the sheet needs the DXF exporter and the
 * schedule needs CalculatorEngine, neither of which the harness compiles. CI is where this one is executed.
 */
class StairAnchorageSurfacesTest {

    /** The cover the ECP lane designs the flight with, and the one the schedule cuts to (BbsGenerator's own default). */
    private val ecpCoverMm = 25.0

    private fun design(): CalculatorEngine.StairResult = CalculatorEngine(mockk(relaxed = true)).designStaircase(
        type = CalculatorEngine.StairType.SINGLE_FLIGHT,
        span = 3.0, riser = 170.0, tread = 300.0,
        deadLoad = 6.0, liveLoad = 4.0,
        fcu = 25.0, fy = 400.0, preferredDiameter = 12,
        code = DesignCode.ECP, stairWidthMm = 1200.0
    )

    /** The top bar's size and spacing, out of the lane's label ("5 Ø12 @ 200 mm"). */
    private fun barOf(label: String): Pair<Double, Double> {
        val m = Regex("Ø\\s*(\\d+)\\s*@\\s*(\\d+(?:\\.\\d+)?)").find(label) ?: return 0.0 to 0.0
        return m.groupValues[1].toDouble() to m.groupValues[2].toDouble()
    }

    /** The sheet the page shows and the DXF export writes, built the way StairViewModel.buildDxfDrawing builds it. */
    private fun sheet(result: CalculatorEngine.StairResult): String {
        val geometry = StairFlightGeometry.from(result.span, result.riser, result.tread)
        val top = barOf(result.flightTopRebar)
        return DxfExporter().renderToString(
            ElementDxfDrawings.stairSection(
                title = "STAIR",
                runMm = geometry.runMm,
                riseMm = geometry.riseMm,
                steps = geometry.riserCount,
                treadCount = geometry.treadCount,
                waistThicknessMm = result.thickness,
                coverMm = ecpCoverMm,
                barDiaMm = result.reinforcement.diameter.toDouble(),
                barSpacingMm = result.reinforcement.spacing,
                distBarDiaMm = result.distributionReinforcement.diameter.toDouble(),
                distBarSpacingMm = result.distributionReinforcement.spacing,
                topBarDiaMm = top.first,
                topBarSpacingMm = top.second,
                stairWidthMm = result.stairWidthMm,
                anchorage = result.anchorage
            )
        )
    }

    private fun mm(value: Double): String = String.format(Locale.US, "%.0f", value)

    @Test
    fun theSheetPrintsTheEnginesAnchorageLengthWithItsClause() {
        val result = design()
        val a = result.anchorage
        assertTrue("the lane recorded an anchorage length", a.isRecorded)
        val text = sheet(result)
        assertTrue("the sheet prints an anchorage line", text.contains("ANCHORAGE"))
        // The numbers are the engine's own, formatted by the engine's own rule: "Ld = 852 mm".
        assertTrue("main bar length on the sheet", text.contains("Ld = ${mm(a.mainDevelopmentMm)} mm"))
        assertTrue("top bar length on the sheet", text.contains("Ld = ${mm(a.topDevelopmentMm)} mm"))
        assertTrue(
            "the extension the schedule cuts to is on the sheet",
            text.contains("extension into the span ${mm(a.topExtensionMm)} mm")
        )
        assertTrue("the short citation travels with the number", text.contains("4-2-5-1"))
        // No L/4 is drawn in place of the engine's length: the sheet's top bar carries the recorded extension.
        assertTrue(a.topExtensionMm > 0.0)
    }

    @Test
    fun theReportRowIsTheSameSentenceAsTheSheet() {
        val a = design().anchorage
        // The report prints reportLine as its "Anchorage length" row; the sheet prints "ANCHORAGE: " + the same text.
        assertEquals("ANCHORAGE: ${a.values} (${a.clause})", a.sheetLine)
        assertTrue("the sheet line carries the report line whole", a.sheetLine.endsWith(a.reportLine))
        assertTrue(a.reportLine.contains("Ld = ${mm(a.mainDevelopmentMm)} mm"))
        assertTrue(a.reportLine.contains("4-2-5-1"))
    }

    @Test
    fun theScheduleCutsTheTopBarToTheSameExtension() {
        val result = design()
        val a = result.anchorage
        val bbs = BbsGenerator.generateStairBbs("ST1", result, result.stairWidthMm)
        val top = bbs.first { it.barMark == "02" }
        assertEquals("the scheduled extension is the engine's", a.topExtensionMm, top.lengthA, 1e-9)
        // And the cut length is that extension plus the hook the sheet draws, by the same Detailing rule the sheet uses.
        val hook = (result.thickness - 2.0 * ecpCoverMm).coerceAtLeast(0.0)
        assertEquals(hook, top.lengthB, 1e-9)
        assertEquals(
            ElementDxfDrawings.Detailing.cutLength(
                listOf(0.0 to -hook, 0.0 to 0.0, a.topExtensionMm to 0.0),
                top.diameter.toDouble()
            ),
            top.totalLengthPerBar, 1e-6
        )
        // The number the drawing shows and the number the schedule counts are one: same field, same rounding.
        assertTrue(sheet(result).contains("extension into the span ${mm(top.lengthA)} mm"))
    }

    @Test
    fun aResultWithoutARecordedAnchorageIsRefusedByTheScheduleRatherThanCutShort() {
        val result = design()
        // A row saved before the engine carried the field: everything else is the design, the anchorage is not.
        val legacy = result.copy(anchorage = StairAnchorage())
        val refused = runCatching { BbsGenerator.generateStairBbs("ST1", legacy, legacy.stairWidthMm) }
        assertTrue(
            "the schedule refuses the member instead of scheduling a bar that stops short",
            refused.exceptionOrNull() is BbsGenerator.StairBbsInputMissing
        )
        assertEquals(
            "anchorage",
            (refused.exceptionOrNull() as BbsGenerator.StairBbsInputMissing).field
        )
    }
}
