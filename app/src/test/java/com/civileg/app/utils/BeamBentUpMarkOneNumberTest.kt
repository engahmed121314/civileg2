package com.civileg.app.utils

import com.civileg.app.domain.calculations.beam.BeamBentUpBars
import com.civileg.app.domain.calculations.utils.BeamSteelTakeoff
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.MaterialPrices
import com.civileg.app.domain.usecases.CalculateElementBoq
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.tan

/**
 * One beam, one set of bent-up bars, one number. The drawing, the schedule and the BOQ all read one
 * BeamSteelTakeoff, so this pins them against each other on a beam that has bent-up bars and, where the width
 * calls for it, the internal legs of a multi-leg stirrup at once: the case where the two marks could collide.
 */
class BeamBentUpMarkOneNumberTest {
    private val engine = CalculatorEngine(mockk(relaxed = true))

    // The co-design case: fcu 30, fy 420, 16 mm bars, 6 m span, a load the stirrups cannot answer at the
    // spacing the design adopts, so the bars are placed and the stirrups are sized for the balance.
    private val design = engine.designBeam(
        width = 250.0, height = 600.0, span = 6.0, fcu = 30.0, fy = 420.0,
        deadLoad = 30.0, liveLoad = 20.0, preferredDiameter = 16,
        code = DesignCode.ECP, supportType = CalculatorEngine.SupportType.HINGED_HINGED
    )
    private val bent = design.bentUp!!
    private val bentN = bent.bentBars.size
    private val staying = design.reinforcementBottom.numBars - bentN

    /**
     * The extra cut length of one bent bar over a straight bar of the same span: the inclines at the ends the
     * drawing cranks. The engine computes it as rise / sin(a) - rise / tan(a) per cranked end and the sheet as
     * the drawn path over a straight bar; for a bend of rise r and run r / tan(a) the two are the same number.
     */
    private val bentExtraMm: Double = run {
        val a = Math.toRadians(bent.angleDeg)
        val inclines = when (bent.ends) {
            BeamBentUpBars.BentEnds.BOTH -> 2
            BeamBentUpBars.BentEnds.FIXED_ONLY -> 1
            BeamBentUpBars.BentEnds.NONE -> 0
        }
        inclines * bent.riseMm * (1.0 / kotlin.math.sin(a) - 1.0 / tan(a))
    }

    /** The takeoff the sheet, the results card and the BOQ all read, built the way each of them builds it. */
    private val takeoff = BeamSteelTakeoff.of(
        spanMm = design.span * 1000.0, widthMm = design.width, depthMm = design.depth,
        coverMm = BeamSteelTakeoff.SHEET_COVER_MM,
        bottomDiaMm = design.reinforcementBottom.diameter.toDouble(), bottomCount = staying,
        topDiaMm = design.reinforcementTop.diameter.toDouble(), topCount = design.reinforcementTop.numBars,
        stirrupDiaMm = design.stirrups.diameter.toDouble(), stirrupLegs = design.stirrups.numLegs,
        supportSpacingMm = design.stirrups.spacing, midSpacingMm = design.stirrups.spacing, supportZoneMm = 0.0,
        code = "ECP", fyMpa = 420.0, fcuMpa = 30.0,
        bentUpCount = bentN, bentUpDiaMm = bent.barDiaMm, bentUpExtraMm = bentExtraMm
    )

    private fun sheet(): String = DxfExporter().renderToString(
        ElementDxfDrawings.beamSheet(
            title = "BEAM B1",
            widthMm = design.width, depthMm = design.depth, spanMm = design.span * 1000.0,
            coverMm = BeamSteelTakeoff.SHEET_COVER_MM,
            bottomDiaMm = design.reinforcementBottom.diameter.toDouble(), bottomCount = design.reinforcementBottom.numBars,
            topDiaMm = design.reinforcementTop.diameter.toDouble(), topCount = design.reinforcementTop.numBars,
            stirrupDiaMm = design.stirrups.diameter.toDouble(),
            supportSpacingMm = design.stirrups.spacing, midSpacingMm = design.stirrups.spacing,
            fyMpa = 420.0, fcuMpa = 30.0, code = "ECP",
            stirrupLegs = design.stirrups.numLegs,
            bentUp = bent, stirrupsReduced = bent.stirrupsReduced
        )
    )

    private fun boqItems() = CalculateElementBoq().calculateBeamBoq(
        width = design.width, depth = design.depth, span = design.span,
        bottomDiaMm = design.reinforcementBottom.diameter.toDouble(), bottomCount = staying,
        topDiaMm = design.reinforcementTop.diameter.toDouble(), topCount = design.reinforcementTop.numBars,
        stirrupDiaMm = design.stirrups.diameter.toDouble(), stirrupLegs = design.stirrups.numLegs,
        stirrupSpacingMm = design.stirrups.spacing,
        prices = MaterialPrices(),
        supportSpacingMm = design.stirrups.spacing, midSpacingMm = design.stirrups.spacing,
        code = "ECP", fyMpa = 420.0, fcuMpa = 30.0,
        bentUpCount = bentN, bentUpDiaMm = bent.barDiaMm, bentUpExtraMm = bentExtraMm
    )

    @Test fun theBentBarsAreOneMarkOnTheSheetOneRowInTheScheduleAndOneLineInTheBoq() {
        assertTrue("the worked case has to place bars for this test to mean anything", bentN > 0)
        val dxf = sheet()

        // The drawing: the bars are mark 4, and nothing on the sheet calls them anything else.
        assertTrue(dxf, dxf.contains("MARK 4 - BENT-UP $bentN"))
        assertTrue(dxf, !dxf.contains("MARK 5 - BENT-UP"))
        // One row in the schedule: mark 1's basis names the bars that left exactly once, as mark 4.
        assertEquals(1, Regex("SCHEDULED AS MARK 4").findAll(dxf).count())
        // The internal legs keep the other number, so the two sets cannot share one.
        if (design.stirrups.numLegs > 2) {
            assertTrue(dxf, dxf.contains("5 INTERNAL LEGS"))
            assertTrue(dxf, !dxf.contains("4 INTERNAL LEGS"))
        }

        // The takeoff: one line per mark, the bent bars counted once and the bars that stay counted without them.
        assertEquals(1, takeoff.lines.count { it.mark == "4" })
        assertEquals(bentN, takeoff.line("4")!!.count)
        assertEquals(staying, takeoff.line("1")!!.count)
        assertTrue(takeoff.kg("4") > 0.0)
        if (design.stirrups.numLegs > 2) {
            assertEquals(1, takeoff.lines.count { it.mark == "5" })
            assertTrue(takeoff.kg("5") > 0.0)
        }

        // The BOQ: one line for the bent bars, and it is that takeoff line with the page's 10 % on it.
        val items = boqItems()
        val bentLines = items.filter { it.itemId == "BEAM_BENT_001" }
        assertEquals(1, bentLines.size)
        assertEquals(takeoff.kg("4") * 1.10 / 1000.0, bentLines.first().quantity, 1e-9)
        assertTrue(bentLines.first().description.contains("${bentN}"))
        // And the stirrup line carries the stirrups, which is mark 3 plus the internal legs.
        val stirrupLine = items.first { it.itemId == "BEAM_STIR_001" }
        assertEquals((takeoff.kg("3") + takeoff.kg("5")) * 1.10 / 1000.0, stirrupLine.quantity, 1e-9)
    }
}
