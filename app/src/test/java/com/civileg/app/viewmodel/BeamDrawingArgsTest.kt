package com.civileg.app.viewmodel

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The beam export's two decisions, now callable.
 *
 * Both used to be made inside the PDF export coroutine, which nothing off-device can reach: the fallback sheet drew at
 * a literal 50 mm cover, and a record with no cover produced detailing notes cut at a cover of zero. Neither could be
 * asserted while it lived there. Here they are, including the refusal for a record with no cover - the answer
 * sheetUnavailableReason() gives at :341 and the DXF builder gives at :359.
 */
class BeamDrawingArgsTest {

    private fun bar(diameter: Int, numBars: Int) =
        CalculatorEngine.ReinforcementBar(numBars = numBars, diameter = diameter, spacing = 0.0)

    private fun stirrups(
        diameter: Int = 10,
        spacing: Double = 200.0,
        legs: Int = 2,
        spacingAtSupport: Double = 0.0,
        zone: Double = 0.0,
        nominal: Boolean = false
    ) = CalculatorEngine.StirrupReinforcement(
        diameter = diameter, spacing = spacing, numLegs = legs,
        spacingAtSupport = spacingAtSupport, condensationZoneLength = zone, spacingIsNominal = nominal
    )

    private fun record(
        coverMm: Double? = 40.0,
        width: Double = 250.0,
        depth: Double = 500.0,
        span: Double = 4.0,
        bottom: CalculatorEngine.ReinforcementBar = bar(16, 3),
        top: CalculatorEngine.ReinforcementBar = bar(12, 2),
        stirrup: CalculatorEngine.StirrupReinforcement = stirrups()
    ) = CalculatorEngine.BeamResult(
        width = width, depth = depth, span = span,
        reinforcementBottom = bottom, reinforcementTop = top, stirrups = stirrup,
        coverMm = coverMm, code = DesignCode.ECP
    )

    // ── The fallback sheet ────────────────────────────────────────────────────────────────────────────────────────

    @Test
    fun theFallbackSheetDrawsTheDesignsCoverNotAFiftyMillimetreLiteral() {
        assertEquals(40.0, beamDrawingArgs(record(coverMm = 40.0), 4.0).coverMm!!, 1e-9)
        assertEquals(75.0, beamDrawingArgs(record(coverMm = 75.0), 4.0).coverMm!!, 1e-9)
        assertTrue(beamDrawingArgs(record(coverMm = 50.0), 4.0).coverMm!! == 50.0)
    }

    @Test
    fun aRecordWithNoCoverHasNoSheet() {
        val args = beamDrawingArgs(record(coverMm = null), 4.0)
        assertNull("no cover means no sheet, not a sheet at an invented cover", args.coverMm)
        assertFalse(args.drawable)
        assertTrue(beamDrawingArgs(record(coverMm = 40.0), 4.0).drawable)
    }

    @Test
    fun theSteelAndTheSpanComeFromTheResult() {
        val args = beamDrawingArgs(record(), lastSpan = 4.0)
        assertEquals(250.0, args.beamWidth, 1e-9)
        assertEquals(500.0, args.beamDepth, 1e-9)
        assertEquals(4000.0, args.spanMm, 1e-9)
        assertEquals(16.0, args.mainRebarDia, 1e-9)
        assertEquals(3, args.mainRebarCount)
        assertEquals(10.0, args.stirrupDia, 1e-9)
        assertEquals(200.0, args.stirrupSpacing, 1e-9)
        assertTrue(args.hasTopSteel)
        assertEquals(12.0, args.topRebarDia, 1e-9)
        assertEquals(2, args.topRebarCount)
    }

    @Test
    fun aBeamWithNoTopBarsIsNotDrawnAsThoughItHadSome() {
        val args = beamDrawingArgs(record(top = bar(12, 0)), 4.0)
        assertFalse(args.hasTopSteel)
    }

    @Test
    fun theSpanTheDrawingGetsIsThePageSpanInMillimetres() {
        // lastSpan is the page's metres; the drawing takes millimetres. A 6.5 m beam is 6500, not 6.5.
        assertEquals(6500.0, beamDrawingArgs(record(), lastSpan = 6.5).spanMm, 1e-9)
    }

    // ── The detailing notes ─────────────────────────────────────────────────────────────────────────────────────

    @Test
    fun theDetailingNotesAreBuiltFromTheDesignsCover() {
        val args = beamDetailingNotesArgs(record(coverMm = 40.0), fyMpa = 400.0, fcuMpa = 25.0)!!
        assertEquals(40.0, args.coverMm, 1e-9)
        assertEquals(4000.0, args.spanMm, 1e-9)
        assertEquals(400.0, args.fyMpa, 1e-9)
        assertEquals(25.0, args.fcuMpa, 1e-9)
        assertEquals("ECP", args.code)
    }

    @Test
    fun aRecordWithNoCoverGetsNoDetailingNotesAndASentenceSayingWhy() {
        assertNull(
            "notes cut at a cover of zero are bar lengths the design never had",
            beamDetailingNotesArgs(record(coverMm = null), 400.0, 25.0)
        )
        // The sentence names what is missing and what the notes would have been wrong about, rather than saying
        // "not available" and leaving the reader to guess.
        assertTrue(BEAM_NOTES_NO_COVER.contains("no cover"))
        assertTrue(BEAM_NOTES_NO_COVER.contains("span less that cover"))
    }

    @Test
    fun theSupportZoneSpacingIsUsedOnlyWhenTheDesignSetOne() {
        assertEquals(
            100.0,
            beamDetailingNotesArgs(record(stirrup = stirrups(spacing = 200.0, spacingAtSupport = 100.0)), 400.0, 25.0)!!.supportSpacingMm,
            1e-9
        )
        assertEquals(
            "no support-zone spacing means the design's own spacing, not zero",
            200.0,
            beamDetailingNotesArgs(record(stirrup = stirrups(spacing = 200.0, spacingAtSupport = 0.0)), 400.0, 25.0)!!.supportSpacingMm,
            1e-9
        )
    }

    @Test
    fun theStirrupLegsAndTheNominalFlagReachTheNotes() {
        val args = beamDetailingNotesArgs(
            record(stirrup = stirrups(legs = 4, nominal = true)), 400.0, 25.0
        )!!
        assertEquals(4, args.stirrupLegs)
        assertTrue("a nominal spacing must reach the note that explains it", args.stirrupSpacingNominal)
        assertEquals(2, beamDetailingNotesArgs(record(), 400.0, 25.0)!!.stirrupLegs)
    }
}
