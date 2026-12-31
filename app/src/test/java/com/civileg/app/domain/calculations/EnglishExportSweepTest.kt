package com.civileg.app.domain.calculations

import com.civileg.app.domain.FlatSlabInput
import com.civileg.app.domain.PanelType
import com.civileg.app.domain.PileInput
import com.civileg.app.domain.ShearWallInput
import com.civileg.app.domain.DesignMethod
import com.civileg.app.domain.calculations.ecp.ECPFlatSlab
import com.civileg.app.domain.calculations.ecp.ECPPileFoundation
import com.civileg.app.domain.calculations.sbc.SBCShearWall
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import io.mockk.mockk
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The coverage sweep: every page that hands the English PDF reporter typed calculation steps, on the guard.
 *
 * Each page's view model passes `calculationSteps = res.calculationSteps`, and the reporter prints each step's title
 * and the rows CalculationStepRows builds, verbatim, with no localisation of its own. Each test here runs the engine
 * the page runs, with the inputs an existing test already uses for that engine, and hands the same list to
 * EnglishExportGuard.assertEnglishSteps - which renders through CalculationStepRows, the function the reporter calls.
 *
 * A page that passes here is a page whose English sheet carries no Arabic. A page that fails names the rows it would
 * print. Both are answers; neither is a claim made by reading the engine.
 *
 * The beam page is covered by BeamEnglishStepsTest, cut before this class.
 */
class EnglishExportSweepTest {

    private val engine = CalculatorEngine(mockk(relaxed = true))

    // ── Column ────────────────────────────────────────────────────────────────────────────────
    // Inputs from ColumnNoteRulesSubjectTest, which runs this call in the suite.
    @Test
    fun column() {
        val res = engine.designColumn(
            width = 300.0, depth = 300.0, pu = 200.0, mx = 5.0, my = 0.0, fcu = 25.0, fy = 420.0,
            code = DesignCode.ECP, clearHeight = 3000.0, preferredDiameter = 16, autoOptimize = false,
            manualNumBars = 8, autoIncludeSelfWeight = false
        )
        EnglishExportGuard.assertEnglishSteps("column", res.calculationSteps)
    }

    // ── Footing ───────────────────────────────────────────────────────────────────────────────
    // Inputs from CombinedFootingScreenBarsTest, which runs this call in the suite.
    @Test
    fun footing() {
        val res = engine.calculateFooting(
            type = CalculatorEngine.FootingType.COMBINED,
            p = 1200.0, fcu = 30.0, fy = 420.0, soil = 200.0, colB = 400.0, colT = 400.0,
            col2B = 400.0, col2T = 400.0,
            code = DesignCode.ECP, p2 = 1200.0, distance = 4000.0, combinedThickness = 600.0,
            coverMm = 75.0, serviceLoad1Kn = 800.0, serviceLoad2Kn = 800.0
        )
        EnglishExportGuard.assertEnglishSteps("footing", res.calculationSteps)
    }

    // ── Slab ──────────────────────────────────────────────────────────────────────────────────
    // Inputs from EngineeringDetailExpansionTest's slab case, which runs this call in the suite.
    @Test
    fun slab() {
        val res = engine.designSlab(
            lxM = 4.0, lyM = 5.0, deadLoad = 5.0, liveLoad = 3.0, fcu = 30.0, fy = 420.0,
            ts = 160.0, preferredDiameter = 12, code = DesignCode.ECP
        )
        EnglishExportGuard.assertEnglishSteps("slab", res.calculationSteps)
    }

    // ── Flat slab ─────────────────────────────────────────────────────────────────────────────
    // Inputs from ECPFlatSlabTest's defaultInput(), which runs this engine in the suite.
    @Test
    fun flatSlab() {
        val res = ECPFlatSlab().design(
            FlatSlabInput(
                PanelType.INTERIOR, DesignMethod.DDM, 6000.0, 7500.0, 250.0,
                0.0, 0.0, 0.0, 400.0, 400.0,
                30.0, 400.0, 3.0, 2.0, 10, 25.0, 3.0
            )
        )
        EnglishExportGuard.assertEnglishSteps("flat slab", res.calculationSteps)
    }

    // ── Shear wall ────────────────────────────────────────────────────────────────────────────
    // Inputs from ShearWallBarBasisTest's wall(), which runs this engine in the suite.
    @Test
    fun shearWall() {
        val res = SBCShearWall().designWall(
            ShearWallInput(
                wallLength = 2000.0, wallThickness = 200.0,
                axialLoad = 500.0, shearForce = 100.0, bendingMoment = 700.0
            )
        )
        EnglishExportGuard.assertEnglishSteps("shear wall", res.calculationSteps)
    }

    // ── Pile foundation ───────────────────────────────────────────────────────────────────────
    // Inputs from PileDrawingSummaryTest, which runs this engine in the suite.
    @Test
    fun pileFoundation() {
        val res = ECPPileFoundation().designPile(PileInput(settlingLayerDepth = 13.5))
        EnglishExportGuard.assertEnglishSteps("pile foundation", res.calculationSteps)
    }

    // ── Retaining wall ────────────────────────────────────────────────────────────────────────
    // Inputs from EngineeringDetailExpansionTest's retaining-wall case, which runs this call in the suite.
    @Test
    fun retainingWall() {
        val res = engine.designRetainingWall(
            height = 4.0, soilDensity = 18.0, frictionAngle = 30.0, surcharge = 10.0,
            fcu = 25.0, fy = 360.0, preferredDiameter = 16, code = DesignCode.ECP
        )
        EnglishExportGuard.assertEnglishSteps("retaining wall", res.calculationSteps)
    }

    // ── Stair ─────────────────────────────────────────────────────────────────────────────────
    // Inputs from EngineeringDetailExpansionTest's stair case, which runs this call in the suite.
    @Test
    fun stair() {
        val res = engine.designStaircase(
            type = CalculatorEngine.StairType.SINGLE_FLIGHT, span = 3.6, riser = 175.0, tread = 280.0,
            deadLoad = 4.0, liveLoad = 3.0, fcu = 30.0, fy = 420.0,
            code = DesignCode.ECP
        )
        EnglishExportGuard.assertEnglishSteps("stair", res.calculationSteps)
    }

    // ── Strap footing ─────────────────────────────────────────────────────────────────────────
    // Inputs from EngineeringDetailExpansionTest's strap case, which runs this call in the suite.
    @Test
    fun strapFooting() {
        val res = engine.calculateStrapFooting(
            col1Load = 1500.0, col2Load = 2000.0, distance = 5000.0,
            col1W = 300.0, col1D = 600.0, col2W = 300.0, col2D = 700.0,
            soil = 150.0, fcu = 25.0, fy = 360.0, code = DesignCode.ECP, preferredDiameter = 18,
            coverMm = 50.0
        )
        EnglishExportGuard.assertEnglishSteps("strap footing", res.calculationSteps)
    }

    // ── Tank ──────────────────────────────────────────────────────────────────────────────────
    // Inputs from EngineeringDetailExpansionTest's tank case, which runs this call in the suite.
    @Test
    fun tank() {
        val res = engine.designTank(
            CalculatorEngine.TankType.RECTANGULAR_GROUND,
            capacity = 50.0, heightM = 3.0, fcu = 25.0, fy = 360.0
        )
        EnglishExportGuard.assertEnglishSteps("tank", res.calculationSteps)
    }

    @Test
    fun theSweepActuallyRanAnEngine() {
        // A page test that never reached an engine would pass vacuously. This pins that at least one call returns the
        // steps the guard is supposed to see, so a signature drift shows up as a failure here rather than as ten
        // silent passes.
        val res = engine.designStaircase(
            type = CalculatorEngine.StairType.SINGLE_FLIGHT, span = 3.6, riser = 175.0, tread = 280.0,
            deadLoad = 4.0, liveLoad = 3.0, fcu = 30.0, fy = 420.0,
            code = DesignCode.ECP
        )
        assertTrue("the stair engine writes steps", res.calculationSteps.isNotEmpty())
    }
}
