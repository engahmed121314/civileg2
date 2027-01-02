package com.civileg.app.ui.compose.components.drawings

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The retaining-wall drawing's arguments, decided in a function instead of inside the Composable.
 *
 * Three fixes on this page were parsed-only because the decision lived in a @Composable nothing can call: the drawing no
 * longer adds a shear key no design produced, the sheet draws the design's distribution mesh instead of a fixed 10 @ 200,
 * and the heel row prints heel steel instead of the stem mesh. Those three are asserted here, and so are the four
 * dimension fallbacks the screen held inline - a fallback is a number nobody chose, and it should be a number somebody
 * checked.
 *
 * The key is not among the assertions because it cannot be passed at all: [RetainingWallDrawingArgs] has no key field,
 * so no caller can draw one. That is a compile-time guarantee, which is stronger than a test.
 */
class RetainingWallDrawingArgsTest {

    private fun bar(diameter: Int, spacing: Double) =
        CalculatorEngine.ReinforcementBar(numBars = 0, diameter = diameter, spacing = spacing)

    /** A record of the shape the engine produces: every dimension and steel it carries, filled in. */
    private fun fullRecord(
        code: DesignCode = DesignCode.ECP,
        stemTopThicknessMm: Double = 250.0,
        baseThicknessMm: Double = 400.0,
        toeLengthMm: Double = 600.0,
        heelLengthMm: Double = 1000.0,
        baseWidthMm: Double = 4000.0,
        stemThicknessMm: Double = 300.0,
        coverMm: Double = 75.0,
        checks: List<CalculatorEngine.DesignSafetyCheck> = emptyList()
    ) = CalculatorEngine.RetainingWallResult(
        height = 4.0,
        stemThickness = stemThicknessMm,
        baseWidth = baseWidthMm,
        stemTopThicknessMm = stemTopThicknessMm,
        baseThicknessMm = baseThicknessMm,
        toeLengthMm = toeLengthMm,
        heelLengthMm = heelLengthMm,
        stemReinforcement = bar(16, 200.0),
        baseReinforcement = bar(16, 200.0),
        isSafe = true,
        concreteVolume = 1.0,
        steelWeight = 100.0,
        cost = 0.0,
        code = code,
        stemDistribution = bar(14, 250.0),
        heelReinforcement = bar(16, 150.0),
        stemInnerMesh = bar(12, 200.0),
        ka = 0.3333,
        coverMm = coverMm,
        backfillAngle = 30.0,
        factorOfSafetyOverturning = 2.4,
        factorOfSafetySliding = 1.9,
        maxBearingPressure = 150.0,
        safetyChecks = checks
    )

    // ── The three fixes, each one now callable ────────────────────────────────────────────────────────────────────

    @Test
    fun theDistributionMeshIsTheDesignsNotAFixedTenAtTwoHundred() {
        val args = retainingWallDrawingArgs(fullRecord(), 0)
        assertEquals("the design's distribution mesh, not the fixed 10 @ 200 the sheet used to print", 0.014, args.distRebarDia, 1e-9)
        assertEquals(0.250, args.distRebarSpacing, 1e-9)
        assertNotEquals(0.010, args.distRebarDia, 1e-9)
        assertNotEquals(0.200, args.distRebarSpacing, 1e-9)
    }

    @Test
    fun aRecordWithNoDistributionMeshDrawsNoneRatherThanADefault() {
        val args = retainingWallDrawingArgs(fullRecord().copy(stemDistribution = null), 0)
        assertEquals("a record with no mesh gets no mesh, not this function inventing one", 0.0, args.distRebarDia, 1e-9)
        assertEquals(0.0, args.distRebarSpacing, 1e-9)
    }

    @Test
    fun theHeelRowGetsHeelSteelNotTheStemDistributionMesh() {
        val args = retainingWallDrawingArgs(fullRecord(), 0)
        assertEquals(0.016, args.heelRebarDia, 1e-9)
        assertEquals(0.150, args.heelRebarSpacing, 1e-9)
        assertNotEquals("the heel row must not print the distribution mesh", args.distRebarDia, args.heelRebarDia, 1e-9)
    }

    @Test
    fun theCoverIsTheDesignsOwn() {
        assertEquals(0.075, retainingWallDrawingArgs(fullRecord(coverMm = 75.0), 0).cover, 1e-9)
        assertEquals(0.050, retainingWallDrawingArgs(fullRecord(coverMm = 50.0), 0).cover, 1e-9)
        assertEquals(0.040, retainingWallDrawingArgs(fullRecord(coverMm = 40.0), 0).cover, 1e-9)
    }

    // ── The four dimension fallbacks: the value when the record has it, the page's own value when it does not ─────

    @Test
    fun theDimensionsTheRecordCarriesAreTheOnesDrawn() {
        val args = retainingWallDrawingArgs(fullRecord(), 0)
        assertEquals(0.250, args.wallTopThickness, 1e-9)
        assertEquals(0.400, args.baseThickness, 1e-9)
        assertEquals(0.600, args.toeLength, 1e-9)
        assertEquals(1.000, args.heelLength, 1e-9)
        assertEquals(4.000, args.baseWidth, 1e-9)
        assertEquals(0.300, args.wallBottomThickness, 1e-9)
    }

    @Test
    fun aRecordSavedBeforeThoseFieldsFallsBackToThePagesOwnValues() {
        val args = retainingWallDrawingArgs(
            fullRecord(
                stemTopThicknessMm = 0.0, baseThicknessMm = 0.0, toeLengthMm = 0.0, heelLengthMm = 0.0,
                baseWidthMm = 3000.0, stemThicknessMm = 300.0
            ),
            0
        )
        // Stem top: the least of 200 mm and half the stem, and half of 300 is 150, so 200 governs.
        assertEquals(0.200, args.wallTopThickness, 1e-9)
        // Toe: a third of the base.
        assertEquals(1.000, args.toeLength, 1e-9)
        // Heel: what the base has left after the toe and the stem.
        assertEquals(1.700, args.heelLength, 1e-9)
        // Base thickness: the stem's own.
        assertEquals(0.300, args.baseThickness, 1e-9)
    }

    @Test
    fun aStemTallEnoughToGovernTheStemTopFallbackDoes() {
        // Half of a 500 mm stem is 250, above the 200 mm floor, so the stem governs rather than the floor.
        val args = retainingWallDrawingArgs(
            fullRecord(stemTopThicknessMm = 0.0, stemThicknessMm = 500.0), 0
        )
        assertEquals(0.250, args.wallTopThickness, 1e-9)
    }

    @Test
    fun aHeelThatWouldGoNegativeIsDrawnAtZero() {
        // A base narrower than toe plus stem leaves nothing: 1.000 m of base, a 0.333 m toe and a 0.900 m stem leave
        // -0.233 m, and the drawing gets 0 rather than a negative length it would draw backwards.
        val args = retainingWallDrawingArgs(
            fullRecord(toeLengthMm = 0.0, heelLengthMm = 0.0, baseWidthMm = 1000.0, stemThicknessMm = 900.0), 0
        )
        assertEquals(0.0, args.heelLength, 1e-9)
    }

    // ── The values carried straight through, so a later change to one of them shows up here ───────────────────────

    @Test
    fun theBearingCapacityIsTheRowsOwnAndAbsentWhenTheRowIs() {
        val withRow = fullRecord(
            checks = listOf(
                CalculatorEngine.DesignSafetyCheck("Bearing", 150.0, 180.0, "kN/m2", true)
            )
        )
        assertEquals(180.0, retainingWallDrawingArgs(withRow, 0).allowableBearingPressure!!, 1e-9)
        assertNull(
            "no Bearing row means no capacity to print, not a default",
            retainingWallDrawingArgs(fullRecord(checks = emptyList()), 0).allowableBearingPressure
        )
    }

    @Test
    fun aBearingRowThatDidNotRunCarriesItsReasonToTheDrawing() {
        val notRun = fullRecord(
            checks = listOf(
                CalculatorEngine.DesignSafetyCheck(
                    "Bearing", 0.0, 0.0, "kN/m2", false, notAssessed = true,
                    reason = "soil bearing capacity not entered"
                )
            )
        )
        assertEquals(
            "soil bearing capacity not entered",
            retainingWallDrawingArgs(notRun, 0).bearingNote
        )
        val ran = fullRecord(
            checks = listOf(CalculatorEngine.DesignSafetyCheck("Bearing", 150.0, 180.0, "kN/m2", true))
        )
        assertNull("a check that ran has no note to print", retainingWallDrawingArgs(ran, 0).bearingNote)
    }

    @Test
    fun theViewModeReachesTheDrawingAndTheCodeIsTheResultsOwn() {
        assertEquals(0, retainingWallDrawingArgs(fullRecord(), 0).viewMode)
        assertEquals(2, retainingWallDrawingArgs(fullRecord(), 2).viewMode)
        assertEquals(DesignCode.ACI, retainingWallDrawingArgs(fullRecord(code = DesignCode.ACI), 0).designCode)
    }

    /**
     * A row the engine refused carries the flag, not a bar.
     *
     * parseBarSpec answers a blank spec or "None" with a ReinforcementBar holding the constructor's defaults - diameter
     * 12, spacing 0.0 - and placeable = false. The sheet printed those two numbers, so a refused base row read
     * "Ø12 @0mm". The flag is what the table reads now, and this is the point where it is carried across.
     */
    @Test
    fun a_refused_base_row_carries_the_flag_and_no_bar_numbers() {
        val refused = CalculatorEngine.ReinforcementBar(description = "None", placeable = false)
        val args = retainingWallDrawingArgs(fullRecord().copy(baseReinforcement = refused), 0)
        assertFalse("a refused base row must not read as placeable", args.basePlaceable)
        // The defaults it carries are the reason the flag, not the number, has to decide.
        assertEquals(12, refused.diameter)
        assertEquals(0.0, refused.spacing, 1e-9)
        assertEquals("\u2014", retainingWallBarDiaLabel(args.baseRebarDia, args.basePlaceable))
        assertEquals("\u2014", retainingWallBarSpacingLabel(args.baseRebarSpacing, args.basePlaceable))
    }

    @Test
    fun a_placed_row_is_still_placeable_and_prints_its_numbers() {
        val args = retainingWallDrawingArgs(fullRecord(), 0)
        assertEquals(true, args.basePlaceable)
        assertEquals("\u00D816", retainingWallBarDiaLabel(args.baseRebarDia, args.basePlaceable))
        assertEquals("@200mm", retainingWallBarSpacingLabel(args.baseRebarSpacing, args.basePlaceable))
    }
}
