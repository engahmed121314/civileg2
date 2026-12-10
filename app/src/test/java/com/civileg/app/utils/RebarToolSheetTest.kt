package com.civileg.app.utils

import com.civileg.app.utils.RebarCalculator.CrackWidthResult
import com.civileg.app.utils.RebarCalculator.DesignCode
import com.civileg.app.utils.RebarCalculator.DevelopmentLengthResult
import com.civileg.app.utils.RebarCalculator.ElementType
import com.civileg.app.utils.RebarCalculator.LapSpliceResult
import com.civileg.app.utils.RebarCalculator.LapType
import com.civileg.app.utils.RebarCalculator.RebarScheduleItem
import com.civileg.app.utils.RebarCalculator.RebarScheduleResult
import com.civileg.app.utils.RebarCalculator.WeightResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The rebar tool's five sheets, one per tab, checked against the numbers they are drawn from.
 *
 * The expectations are hand figures, worked here and not read back out of the code under test:
 *  - mass per metre d2/162.2: 16 x 16 / 162.2 = 1.5783 kg/m, so 40 bars of 12.00 m (480.00 m) weigh 757.58 kg.
 *  - ACI 318 Table 25.4.2.2, other-cases row, bar of 19 mm and under: ld = 360 / (1.4 sqrt(20)) x 16 = 920 mm for
 *    a bottom bar with no modifier, so the modified length is the basic one and the drawn block is 920 + 3 x 40.
 *  - a lap of 640 mm over a basic length of 640 mm with a modifier of 1.00.
 *  - the schedule's two marks: 40 x 5.00 m at 1.5783 kg/m = 315.66 kg, 80 x 4.00 m at 0.6165 kg/m = 197.29 kg,
 *    so 120 bars and 512.95 kg.
 *  - a crack width of 0.28 mm against a limit of 0.30 mm.
 *
 * The property this file holds as well as the numbers: each tab's sheet carries that tab's numbers and none of the
 * other four. It is asserted on the drawing the export would use - RebarToolSheets.sheetFor, the same call the
 * ViewModel's buildDxfDrawing makes - because the export itself needs an Android Context, which a unit test here
 * does not have. The screen-beside-PDF capture stays the integrator's emulator job.
 *
 * COMPILED-NEVER-RUN: written without an Android build in reach. The first execution is CI.
 */
class RebarToolSheetTest {

    private val weight = WeightResult(
        // WeightResult.diameter is a Double: 16 here is an Int and the test source would not compile. 16.0 is the same
        // bar, and the sheet formats it through fmt(), which prints a whole number without a decimal, so every string
        // this test asserts is unchanged.
        weightPerMeter = 1.5783, totalWeight = 757.58, totalLength = 480.00, quantity = 40, diameter = 16.0
    )
    private val weightArgs = RebarToolSheets.WeightArgs(diameterMm = 16.0, lengthM = 12.0, quantity = 40)

    private val dev = DevelopmentLengthResult(
        basicLd = 920.0, modifiedLd = 920.0, code = DesignCode.ACI_318,
        topBarModifier = 1.0, confinementModifier = 1.0, excessRebarModifier = 1.0,
        notes = listOf("ACI 318 Table 25.4.2.2, other cases: ld = fy / (1.4 sqrt(fc')) db")
    )
    private val devArgs = RebarToolSheets.DevArgs(
        diameterMm = 16.0, fyMpa = 360.0, fcuMpa = 25.0, isTopBar = false, excessRatio = 1.0
    )

    private val lap = LapSpliceResult(
        lapLength = 640.0, lapType = LapType.TENSION, basicLd = 640.0, modifier = 1.0, code = DesignCode.ACI_318
    )
    private val lapArgs = RebarToolSheets.LapArgs(
        diameterMm = 16.0, fyMpa = 360.0, fcuMpa = 25.0, lapType = LapType.TENSION, spliceClass = "Class B"
    )

    private val schedule = RebarScheduleResult(
        elementType = ElementType.BEAM,
        items = listOf(
            RebarScheduleItem("1", 16, 40, 5.00, 200.00, 1.5783, 315.66, "straight", "bottom main"),
            RebarScheduleItem("2", 10, 80, 4.00, 320.00, 0.6165, 197.29, "stirrup", "stirrups")
        ),
        totalWeight = 512.95,
        totalBars = 120
    )

    private val crack = CrackWidthResult(
        crackWidth = 0.28, meanStrain = 0.00071, effectiveModularRatio = 7.5, steelStress = 200.0,
        barSpacing = 150.0, coverToBarCenter = 50.0, isAcceptable = true, limitingCrackWidth = 0.30,
        code = DesignCode.ECP_203,
        notes = listOf("ECP 203 Eq 4-108 applied to the entered stress")
    )
    private val crackArgs = RebarToolSheets.CrackArgs(
        steelStressMpa = 200.0, diameterMm = 16.0, spacingMm = 150.0, coverMm = 50.0
    )

    private val solved = RebarToolSheets.Solved(
        weight = weight, weightArgs = weightArgs,
        dev = dev, devArgs = devArgs,
        lap = lap, lapArgs = lapArgs,
        schedule = schedule,
        crack = crack, crackArgs = crackArgs
    )

    private fun texts(tab: Int): List<String> {
        val sheet = RebarToolSheets.sheetFor(tab, solved)!!
        return DxfLayoutLint.parse(DxfExporter().renderToString(sheet)).texts.map { it.text }
    }

    private fun has(tab: Int, s: String) = assertTrue("tab $tab should print '$s'", texts(tab).contains(s))

    // ── Weight tab ───────────────────────────────────────────────────────────

    @Test
    fun `the weight sheet prints the mass per metre it used and the total it comes to`() {
        has(0, "MASS PER METRE 1.578 kg/m, FROM d2/162.2")
        has(0, "LENGTH EACH 12.00 m   QUANTITY 40")
        has(0, "TOTAL LENGTH 480.00 m   TOTAL MASS 757.58 kg")
        has(0, "DIA 16 mm BAR, 12.00 m")
    }

    @Test
    fun `the weight sheet says the mass is nominal, not weighed`() {
        has(0, "THE MASS IS THE NOMINAL MASS PER METRE TIMES THE LENGTH,")
        has(0, "NOT A WEIGHED MASS AND NOT A DELIVERY QUANTITY.")
        has(0, "REVIEW ONLY - A WEIGHT TAKE-OFF, NOT A CUTTING LIST")
    }

    // ── Development length tab ───────────────────────────────────────────────

    @Test
    fun `the development sheet dimensions the modified length and prints the modifiers`() {
        has(1, "L_d = 920 mm")
        has(1, "BASIC L_d 920 mm   x CONFINEMENT 1.00   x EXCESS 1.00")
        has(1, "MODIFIED L_d 920 mm, THE LONGER OF THE MODIFIED LENGTH AND THE MINIMUM")
    }

    @Test
    fun `the drawn block is not read as a member size`() {
        has(1, "BLOCK 1040 mm SHOWN, NOT A MEMBER SIZE")
        has(1, "BAR DIA 16 mm IN ITS BLOCK")
        has(1, "IT IS NOT A CUTTING LENGTH AND IT CARRIES NO HOOK OR LAP ALLOWANCE.")
    }

    @Test
    fun `the development sheet names the code it applied, not the page`() {
        has(1, "DEVELOPMENT LENGTH PER ACI 318")
    }

    @Test
    fun `a top bar is printed as a top bar`() {
        val topSolved = solved.copy(devArgs = devArgs.copy(isTopBar = true), dev = dev.copy(topBarModifier = 1.3))
        val t = DxfLayoutLint.parse(
            DxfExporter().renderToString(RebarToolSheets.sheetFor(1, topSolved)!!)
        ).texts.map { it.text }
        assertTrue(t.contains("TOP BAR: CONCRETE CAST BELOW THE BAR, eta = 1.30"))
        assertTrue(t.none { it.startsWith("BOTTOM BAR") })
    }

    // ── Lap splice tab ───────────────────────────────────────────────────────

    @Test
    fun `the lap sheet dimensions the overlap and shows the basic length and modifier`() {
        has(2, "L_s = 640 mm")
        has(2, "BASIC L_d 640 mm   MODIFIER 1.00")
        has(2, "LAP LENGTH 640 mm = BASIC L_d x MODIFIER")
        has(2, "LAP SPLICE PER ACI 318")
    }

    @Test
    fun `the lap sheet carries no bend allowance`() {
        has(2, "IT IS NOT A CUTTING LENGTH AND IT CARRIES NO BEND ALLOWANCE.")
    }

    // ── Schedule tab ─────────────────────────────────────────────────────────

    @Test
    fun `the schedule sheet prints one row per mark with the mass it carries`() {
        val t = texts(3)
        listOf("MARK", "DIA", "No.", "LENGTH m", "TOTAL m", "kg/m", "TOTAL kg", "SHAPE").forEach {
            assertTrue("header $it", t.contains(it))
        }
        // The kg/m column is printed to two places, so 1.5783 and 0.6165 print as 1.58 and 0.62.
        listOf("1", "16", "40", "5.00", "200.00", "1.58", "315.66").forEach {
            assertTrue("mark 1 column $it", t.contains(it))
        }
        listOf("2", "10", "80", "4.00", "320.00", "0.62", "197.29").forEach {
            assertTrue("mark 2 column $it", t.contains(it))
        }
    }

    @Test
    fun `the schedule sheet says its bars are scheduled, not cut`() {
        has(3, "TOTAL BARS 120   TOTAL MASS 512.95 kg")
        has(3, "BARS ARE SCHEDULED, NOT CUT: NO CUTTING LENGTH, NO BEND DEDUCTION")
        has(3, "AND NO LAP ALLOWANCE IS INCLUDED IN ANY LENGTH ON THIS SHEET.")
        has(3, "REVIEW ONLY - A SCHEDULE, NOT A CUTTING LIST")
    }

    // ── Crack width tab ──────────────────────────────────────────────────────

    @Test
    fun `the crack sheet prints the calculated width beside the limit it was compared with`() {
        has(4, "w_k 0.28 mm   LIMIT 0.30 mm")
        has(4, "THE CALCULATION FINDS w_k WITHIN THE LIMIT IT APPLIED.")
        has(4, "SPACING 150 mm")
        has(4, "COVER TO CENTRE 50 mm")
    }

    @Test
    fun `the crack sheet names the code the result carries, not the page's selector`() {
        has(4, "CRACK WIDTH PER ECP 203")
        val aci = solved.copy(crack = crack.copy(code = DesignCode.ACI_318))
        val t = DxfLayoutLint.parse(
            DxfExporter().renderToString(RebarToolSheets.sheetFor(4, aci)!!)
        ).texts.map { it.text }
        assertTrue("the label follows the result's code", t.contains("CRACK WIDTH PER ACI 318"))
    }

    @Test
    fun `the crack is drawn at its position, not at its width`() {
        has(4, "THE CRACK IS DRAWN AT ITS POSITION, NOT AT ITS WIDTH: A WIDTH")
        has(4, "OF TENTHS OF A MILLIMETRE CANNOT BE DRAWN TO SCALE ON THIS SHEET.")
    }

    @Test
    fun `a width over the limit is printed as over the limit`() {
        val overSolved = solved.copy(crack = crack.copy(crackWidth = 0.34, isAcceptable = false))
        val t = DxfLayoutLint.parse(
            DxfExporter().renderToString(RebarToolSheets.sheetFor(4, overSolved)!!)
        ).texts.map { it.text }
        assertTrue(t.contains("w_k 0.34 mm   LIMIT 0.30 mm"))
        assertTrue(t.contains("THE CALCULATION FINDS w_k ABOVE THE LIMIT IT APPLIED."))
    }

    // ── The property: one tab's numbers, none of another's ───────────────────

    private val marker = mapOf(
        0 to "757.58",
        1 to "BLOCK 1040 mm SHOWN, NOT A MEMBER SIZE",
        2 to "L_s = 640 mm",
        3 to "TOTAL BARS 120   TOTAL MASS 512.95 kg",
        4 to "w_k 0.28 mm   LIMIT 0.30 mm"
    )

    @Test
    fun `each tab's sheet carries its own numbers and none of the other four`() {
        for (tab in 0..4) {
            val t = texts(tab)
            val mine = marker.getValue(tab)
            assertTrue("tab $tab must carry its own line '$mine'", t.any { it == mine })
            for (other in 0..4) {
                if (other == tab) continue
                val theirs = marker.getValue(other)
                assertTrue(
                    "tab $tab must not carry tab $other's line '$theirs'",
                    t.none { it == theirs }
                )
            }
        }
    }

    @Test
    fun `a tab with no result has no sheet, and the other tabs still have theirs`() {
        for (tab in 0..4) {
            assertNull("tab $tab with nothing solved", RebarToolSheets.sheetFor(tab, RebarToolSheets.Solved()))
        }
        assertEquals(5, (0..4).count { RebarToolSheets.sheetFor(it, solved) != null })
    }

    @Test
    fun `an unknown tab index has no sheet`() {
        assertNull(RebarToolSheets.sheetFor(5, solved))
        assertNull(RebarToolSheets.sheetFor(-1, solved))
    }
}
