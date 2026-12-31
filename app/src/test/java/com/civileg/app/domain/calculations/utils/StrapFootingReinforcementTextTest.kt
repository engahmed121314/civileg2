package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.utils.DxfExporter
import com.civileg.app.utils.ElementDxfDrawings
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The strap report and the strap sheet must print the same steel, from the same source.
 *
 * The sheet printed the pad bars, the strap bars, the stirrups and the engine's refusal of the top mat; the report
 * printed the geometry, the volumes and the verdict, and none of the steel. A reader of the report alone could not
 * tell that the top mat had been refused - the one fact the sheet exists to state on this case.
 */
class StrapFootingReinforcementTextTest {

    private val engine = CalculatorEngine(mockk(relaxed = true))

    /** 600 and 900 kN over 4.0 m, columns 350x450 and 400x500, soil 180, fcu 28, fy 420, strap beam 400 mm. */
    private fun medium() = engine.calculateStrapFooting(
        600.0, 900.0, 4000.0, 350.0, 450.0, 400.0, 500.0, 180.0, 28.0, 420.0, DesignCode.ECP, 20, 400.0
    , coverMm = 50.0)

    /** The same sheet the view model builds for the DXF button, from the same result. */
    private fun sheetDxf(res: CalculatorEngine.StrapFootingResult): String = DxfExporter().renderToString(
        ElementDxfDrawings.strapFootingSheet(
            title = "STRAP FOOTING", distanceMm = res.distanceMm,
            col1WidthMm = res.col1WidthMm, col1DepthMm = res.col1DepthMm,
            col2WidthMm = res.col2WidthMm, col2DepthMm = res.col2DepthMm,
            pad1 = ElementDxfDrawings.StrapPad(
                res.footing1.length, res.footing1.width, res.footing1.thickness,
                res.footing1.barsX, res.footing1.barDiameter.toDouble(), res.footing1.reinforcementBottom.spacing,
                barsAcross = res.footing1.reinforcementAcross?.numBars ?: res.footing1.barsX,
                spacingAcrossMm = res.footing1.reinforcementAcross?.spacing ?: res.footing1.reinforcementBottom.spacing
            ),
            pad2 = ElementDxfDrawings.StrapPad(
                res.footing2.length, res.footing2.width, res.footing2.thickness,
                res.footing2.barsX, res.footing2.barDiameter.toDouble(), res.footing2.reinforcementBottom.spacing,
                barsAcross = res.footing2.reinforcementAcross?.numBars ?: res.footing2.barsX,
                spacingAcrossMm = res.footing2.reinforcementAcross?.spacing ?: res.footing2.reinforcementBottom.spacing
            ),
            strapWidthMm = res.strapBeamWidth, strapDepthMm = res.strapBeamDepth, coverMm = res.coverMm,
            topBars = if (res.strapTopReinforcement.placeable) res.strapTopReinforcement.numBars else 0,
            topRefusalNote = if (res.strapTopReinforcement.placeable) null else res.strapTopReinforcement.placementProblem,
            topDiaMm = res.strapTopReinforcement.diameter.toDouble(),
            bottomBars = res.strapBottomReinforcement.numBars,
            bottomDiaMm = res.strapBottomReinforcement.diameter.toDouble(),
            stirrupDiaMm = res.stirrupDiaMm, stirrupSpacingMm = res.stirrupSpacingMm,
            fyMpa = 420.0, fcuMpa = 28.0, code = "ECP"
        )
    )

    @Test
    fun theSheetStatesEachPadDirectionWithItsOwnCount() {
        // The sheet's pad rows took one count and one spacing for both directions, so its schedule printed one design
        // twice and its note said "N each way". A strap pad is designed twice, so the note and the marks state each
        // direction's own count - pinned against the engine's own rows, not against the sheet's arithmetic.
        val r = medium()
        val dxf = sheetDxf(r)
        val p1 = r.footing1
        val p2 = r.footing2
        val a1 = requireNotNull(p1.reinforcementAcross) { "a strap pad states both directions" }
        val a2 = requireNotNull(p2.reinforcementAcross) { "a strap pad states both directions" }
        assertTrue(
            "the note carries both counts for each pad",
            dxf.contains("PAD BARS: ${p1.barsX} ALONG AND ${a1.numBars} ACROSS IN PAD 1, " +
                "${p2.barsX} ALONG AND ${a2.numBars} ACROSS IN PAD 2")
        )
        // And the two marks of a rectangular pad cannot state one count: this case's first pad is not square.
        assertNotEquals(p1.length, p1.width)
        assertNotEquals(p1.barsX, a1.numBars)
    }

    @Test
    fun theReportPrintsEveryReinforcementRowTheCardPrints() {
        val r = medium()
        val rows = StrapFootingReinforcementText.reportRows(r)
        assertEquals(
            listOf("Reinforcement 1", "Reinforcement 2", "Top Rebar", "Bottom Rebar", "Stirrups"),
            rows.keys.toList()
        )
        // One source: every row is the engine's own bar string for that member, not a sentence written here. For a
        // pad that is both directions, because a pad is designed twice and this row used to state only the first -
        // the row is pinned by the engine's two rows rather than by the writer's own function, so the assertion still
        // fails if the second direction is dropped or the two are printed in the other order.
        val pad1Across = requireNotNull(r.footing1.reinforcementAcross) { "a strap pad states both directions" }
        val pad2Across = requireNotNull(r.footing2.reinforcementAcross) { "a strap pad states both directions" }
        assertEquals(
            "${r.footing1.reinforcementBottom.barString} along the length, ${pad1Across.barString} across the width",
            rows["Reinforcement 1"]
        )
        assertEquals(
            "${r.footing2.reinforcementBottom.barString} along the length, ${pad2Across.barString} across the width",
            rows["Reinforcement 2"]
        )
        // A pad with no second direction states the one row it has, with no separator and no empty half.
        assertEquals(
            "a single-direction pad keeps its one row",
            r.footing1.reinforcementBottom.barString,
            StrapFootingReinforcementText.padLine(r.footing1.copy(reinforcementAcross = null))
        )
        assertEquals(r.strapTopReinforcement.barString, rows["Top Rebar"])
        assertEquals(r.strapBottomReinforcement.barString, rows["Bottom Rebar"])
        assertTrue("the medium case carries stirrups: ${r.stirrupDiaMm} @ ${r.stirrupSpacingMm}", r.stirrupDiaMm > 0.0)
        assertEquals(
            "Ø${r.stirrupDiaMm.toInt()} @ ${r.stirrupSpacingMm.toInt()} mm",
            rows["Stirrups"]
        )
    }

    @Test
    fun theRefusedTopMatIsTheEnginesSentenceOnBothSurfaces() {
        val r = medium()
        val problem = r.strapTopReinforcement.placementProblem
        assertFalse("this case refuses the top mat, which is what the row exists to say", r.strapTopReinforcement.placeable)
        assertTrue("the engine states the refusal: $problem", problem.orEmpty().contains("cannot be placed in a 400 mm section"))

        // The report row carries the engine's sentence verbatim - not a paraphrase and not a shortened version.
        assertEquals(problem, StrapFootingReinforcementText.reportRows(r)["Top Rebar"])

        // The sheet prints the same field under its own heading. The note wraps across text entities, so the
        // assertion is on the heading and on the engine's opening clause rather than the whole sentence.
        val dxf = sheetDxf(r)
        assertTrue(
            "the sheet must say the top mat is not placed",
            dxf.contains("TOP MAT NOT PLACED - REFUSED BY THE BAR PLACEMENT CHECK")
        )
        assertTrue(
            "the sheet must carry the engine's own clause, not a second wording",
            dxf.contains("cannot be placed in a 400 mm section")
        )
    }

    @Test
    fun noStirrupRowWhenTheEngineRecordedNone() {
        val r = medium()
        val without = r.copy(stirrupDiaMm = 0.0, stirrupSpacingMm = 0.0)
        assertFalse(StrapFootingReinforcementText.reportRows(without).containsKey("Stirrups"))
        assertNull(StrapFootingReinforcementText.stirrup(without))
    }
}
