package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.aci.ACIFlatSlab
import com.civileg.app.domain.calculations.aci.ACIWaffleSlabDesign
import com.civileg.app.domain.calculations.base.WaffleSlabDesign
import com.civileg.app.domain.calculations.ecp.ECPFlatSlab
import com.civileg.app.domain.calculations.ecp.ECPSeismic
import com.civileg.app.domain.calculations.ecp.ECPStrapFooting
import com.civileg.app.domain.calculations.ecp.ECPWaffleSlabDesign
import com.civileg.app.domain.calculations.aci.ACISeismic
import com.civileg.app.domain.calculations.aci.ACIStrapFooting
import com.civileg.app.domain.calculations.sbc.SBCStrapFooting
import com.civileg.app.domain.FlatSlabInput
import com.civileg.app.domain.PileInput
import com.civileg.app.domain.calculations.base.SoilType
import com.civileg.app.domain.calculations.base.SeismicZone
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.core.engineering.StrapFootingDesignEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Guards the technical-office detail expansion (P1):
 * - strap footing is a real design (reactions, checks, steps, code notes) instead of a stub
 * - waffle slab (ECP/ACI) publishes structured safety checks
 * - flat slab overall safety includes flexural capacity
 * - seismic results carry a computed storey drift and drift verdict
 */
class EngineeringDetailExpansionTest {

    // ─── Strap footing ───────────────────────────────────────────────────

    private val strapInputs = StrapFootingDesignEngine.Inputs(
        column1Load = 500.0, column2Load = 300.0,
        distanceBetweenColumns = 4000.0,
        column1Width = 300.0, column1Depth = 500.0,
        column2Width = 300.0, column2Depth = 500.0,
        soilBearingCapacity = 150.0, fcu = 25.0, fy = 360.0,
        strapBeamWidth = 400.0
    )

    @Test
    fun `strap footing produces real reactions, checks and steps`() {
        val r = ECPStrapFooting().design(strapInputs)
        assertTrue("R1 must be positive", r.reactions.first > 0.0)
        assertTrue("R2 must be positive", r.reactions.second > 0.0)
        assertEquals("Vertical equilibrium", 800.0, r.reactions.first + r.reactions.second, 0.5)
        assertTrue("soil pressure 1 must be positive", r.soilPressure1 > 0.0)
        assertTrue("punching capacity must be computed", r.punchingCapacity1 > 0.0)
        assertTrue("strap moment must be computed", r.strapMoment > 0.0)
        assertTrue("calculation steps must be populated", r.calculationSteps.isNotEmpty())
        assertTrue("strap top steel must be provided", r.strapBeam.topReinforcement.areaProvided > 0.0)
    }

    @Test
    fun `strap footing is code-differentiated in its notes`() {
        val ecp = ECPStrapFooting().design(strapInputs)
        val aci = ACIStrapFooting().design(strapInputs)
        val sbc = SBCStrapFooting().design(strapInputs)
        assertTrue(ecp.codeNotes.any { it.contains("ECP 203") })
        assertTrue(aci.codeNotes.any { it.contains("ACI 318") })
        assertTrue(sbc.codeNotes.any { it.contains("SBC 304") })
    }

    @Test
    fun `strap footing reinforcement is not hardcoded`() {
        val light = ECPStrapFooting().design(strapInputs.copy(column1Load = 200.0, column2Load = 150.0))
        val heavy = ECPStrapFooting().design(strapInputs.copy(column1Load = 1200.0, column2Load = 900.0))
        assertTrue(
            "Heavier load must yield a larger edge footing",
            heavy.footing1.length * heavy.footing1.width > light.footing1.length * light.footing1.width
        )
        assertTrue(
            "Heavier load must yield more strap steel",
            heavy.strapBeam.topReinforcement.areaProvided >= light.strapBeam.topReinforcement.areaProvided
        )
    }

    // ─── Waffle slab ─────────────────────────────────────────────────────

    @Test
    fun `waffle slab ECP publishes scoped safety checks`() {
        val r = ECPWaffleSlabDesign().design(WaffleSlabDesign.WaffleSlabInput(supportCase = WaffleSlabDesign.SupportCase.ON_BEAMS))
        assertTrue(r.safetyChecks.size >= 4)
        assertFalse(r.assessed)
        assertFalse(r.isSafe)
    }

    @Test
    fun `waffle slab ACI does not invent whole page checks`() {
        val r = ACIWaffleSlabDesign().design(WaffleSlabDesign.WaffleSlabInput())
        assertFalse(r.assessed)
        assertEquals(4, r.safetyChecks.size)
    }

    // ─── Flat slab ───────────────────────────────────────────────────────

    @Test
    fun `flat slab overall safety includes flexural checks`() {
        val r = ECPFlatSlab().design(FlatSlabInput())
        assertTrue(
            "ECP flat slab must expose flexure checks",
            r.safetyChecks.any { it.name.contains("Col-strip top") }
        )
        assertTrue(
            "ECP flat slab must expose flexure checks",
            r.safetyChecks.any { it.name.contains("Mid-strip bottom") }
        )
        // all {} on an empty list is true, so the strip rows are proven to exist before the verdict is read off them.
        val flexureRows = r.safetyChecks
            .filter { it.name.contains("Col-strip") || it.name.contains("Mid-strip") }
        // Counted from ECPFlatSlab's flexGroups list (X and Y, column and middle strip, top and bottom = 8), never
        // executed: CI is the first test of the number. 8 and not "non-empty": a filter that quietly loses seven of
        // the eight rows would still leave a verdict that looks checked.
        assertEquals("the strip filter must match all eight flexure rows: ${r.safetyChecks.map { it.name }}", 8, flexureRows.size)
        assertEquals("rows by prefix, column strip", 4, flexureRows.count { it.name.contains("Col-strip") })
        assertEquals("rows by prefix, middle strip", 4, flexureRows.count { it.name.contains("Mid-strip") })
        // Guarded, not vacuous: the strip filter is asserted to match all eight rows three lines above.
        val flexureOk = flexureRows.all { it.passed }
        assertTrue("if any flexure check fails, overall must be unsafe", flexureOk || !r.isSafe)
    }

    @Test
    fun `flat slab steel weight follows the dimensional hand calculation in every code`() {
        // Square panel with equal column sizes: ln_x = ln_y, so the engines' Y steel equals the X steel.
        // The strip areas are totals in mm2 over each strip width; mm2 x mm = mm3; / 1e9 = m3; x 7850 kg/m3.
        val input = FlatSlabInput(lx = 6000.0, ly = 6000.0, columnWidth = 400.0, columnDepth = 400.0)
        val results = listOf(
            "ECP" to ECPFlatSlab().design(input),
            "ACI" to ACIFlatSlab().design(input),
            "SBC" to com.civileg.app.domain.calculations.sbc.SBCFlatSlab().design(input)
        )
        for ((name, r) in results) {
            val asX = r.columnStripTopRebar.providedArea + r.columnStripBotRebar.providedArea +
                r.middleStripTopRebar.providedArea + r.middleStripBotRebar.providedArea
            // All three engines design the Y direction separately (its own effective depth).
            val asY = if (r.columnStripTopRebarY != null) {
                r.columnStripTopRebarY!!.providedArea + r.columnStripBotRebarY!!.providedArea +
                    r.middleStripTopRebarY!!.providedArea + r.middleStripBotRebarY!!.providedArea
            } else asX
            val expectedKg = (asX * 6000.0 + asY * 6000.0) / 1e9 * 7850.0
            assertEquals("$name steel kg/panel", expectedKg, r.steelWeightPerPanel, 1e-6 * expectedKg + 1e-9)
            assertTrue("$name steel must be a few hundred kg for a 36 m2 panel, not 1000x", r.steelWeightPerPanel < 5000.0)
        }
    }

    @Test
    fun `flat slab ACI exposes flexure checks`() {
        val r = ACIFlatSlab().design(FlatSlabInput())
        assertTrue(r.safetyChecks.any { it.name.contains("Col-strip top") })
    }

    @Test
    fun `flat slab engines publish calculation steps`() {
        val ecp = ECPFlatSlab().design(FlatSlabInput())
        val aci = ACIFlatSlab().design(FlatSlabInput())
        // ACI and ECP: six steps each. ECP includes the deflection step (ECP 203-2025 4-3-1, printed pp.4-60..4-66).
        assertEquals("ACI: six traceable steps", 6, aci.calculationSteps.size)
        assertEquals("ECP: six traceable steps (with deflection step)", 6, ecp.calculationSteps.size)
        listOf(ecp, aci).forEach { r ->
            // all{} over an empty list is true: the steps must exist before their references can be checked, or a facade
        // that forwarded nothing passes this line.
        assertTrue(
            "steps must carry code references: ${r.calculationSteps.map { it.codeReference }}",
            r.calculationSteps.isNotEmpty() && r.calculationSteps.all { it.codeReference.isNotBlank() }
        )
            assertTrue("punching step must exist", r.calculationSteps.any { it.title == "Punching Shear" })
        }
    }

    // ─── Seismic drift ───────────────────────────────────────────────────

    @Test
    fun `seismic engines report the roof estimate and claim no drift verdict`() {
        val ecp = ECPSeismic().calculateBaseShear(50000.0, SeismicZone.ZONE_3, SoilType.C, 1.0, 5.0, 30.0)

        listOf(ecp).forEach { r ->
            assertTrue("period must be computed", r.fundamentalPeriod > 0.0)
            assertTrue("roof displacement must be positive", r.roofDisplacement > 0.0)
            // Re-baselined: this test used to require a positive maxStoryDrift, a positive allowableDrift and a
            // drift ratio. None of those was a storey drift - the numbers were the roof estimate and an H/500 limit
            // no held clause states. The page now reports the estimate and no drift verdict.
            assertEquals("no storey drift is computed", 0.0, r.maxStoryDrift, 0.0)
            assertEquals("no allowable drift is claimed", 0.0, r.allowableDrift, 0.0)
            assertEquals("no drift ratio is claimed", 0.0, r.driftRatio, 0.0)
            assertFalse("drift is not assessed on this page", r.driftAssessed)
        }
    }

    @Test
    fun `seismic drift grows with building height`() {
        val short = ECPSeismic().calculateBaseShear(50000.0, SeismicZone.ZONE_3, SoilType.C, 1.0, 5.0, 9.0)
        val tall = ECPSeismic().calculateBaseShear(50000.0, SeismicZone.ZONE_3, SoilType.C, 1.0, 5.0, 45.0)
        assertTrue("taller building should drift more", tall.roofDisplacement > short.roofDisplacement)
        assertFalse("finite estimate expected", tall.roofDisplacement.isNaN() || tall.roofDisplacement.isInfinite())
    }

    // ─── Beam / column traceability ──────────────────────────────────────

    private val engine = CalculatorEngine(io.mockk.mockk(relaxed = true))

    @Test
    fun `beam result exposes calculation steps, warnings and code notes`() {
        val r = engine.designBeam(
            width = 300.0, height = 600.0, span = 6.0, fcu = 30.0, fy = 420.0,
            deadLoad = 15.0, liveLoad = 10.0, preferredDiameter = 16,
            code = DesignCode.ECP, supportType = CalculatorEngine.SupportType.HINGED_HINGED
        )
        assertEquals("six traceable design steps expected", 6, r.calculationSteps.size)
        assertTrue("code notes must be surfaced", r.codeNotes.isNotEmpty())
        // all{} over an empty list is true: the steps must exist before their references can be checked, or a facade
        // that forwarded nothing passes this line.
        assertTrue(
            "steps must carry code references: ${r.calculationSteps.map { it.codeReference }}",
            r.calculationSteps.isNotEmpty() && r.calculationSteps.all { it.codeReference.isNotBlank() }
        )
        assertEquals("step numbering must be sequential", (1..6).toList(), r.calculationSteps.map { it.stepNumber })
    }

    @Test
    fun `column result exposes calculation steps and code notes`() {
        val r = engine.designColumn(
            width = 400.0, depth = 600.0, pu = 1500.0, mx = 120.0, my = 80.0,
            fcu = 30.0, fy = 420.0, code = DesignCode.ECP
        )
        assertEquals("five traceable design steps expected", 5, r.calculationSteps.size)
        assertTrue("code notes must be surfaced", r.codeNotes.isNotEmpty())
        // all{} over an empty list is true: the steps must exist before their references can be checked, or a facade
        // that forwarded nothing passes this line.
        assertTrue(
            "steps must carry code references: ${r.calculationSteps.map { it.codeReference }}",
            r.calculationSteps.isNotEmpty() && r.calculationSteps.all { it.codeReference.isNotBlank() }
        )
        assertTrue("eccentricity step must exist", r.calculationSteps.any { it.title == "Eccentricity" })
    }

    @Test
    fun `slab result exposes calculation steps`() {
        val r = engine.designSlab(
            lx = 4.0, ly = 5.0, deadLoad = 5.0, liveLoad = 3.0, fcu = 30.0, fy = 420.0,
            ts = 160.0, preferredDiameter = 12, code = DesignCode.ECP
        )
        assertEquals("six traceable design steps expected", 6, r.calculationSteps.size)
        // all{} over an empty list is true: the steps must exist before their references can be checked, or a facade
        // that forwarded nothing passes this line.
        assertTrue(
            "steps must carry code references: ${r.calculationSteps.map { it.codeReference }}",
            r.calculationSteps.isNotEmpty() && r.calculationSteps.all { it.codeReference.isNotBlank() }
        )
        assertTrue("flexural steel step must exist", r.calculationSteps.any { it.title == "Main Flexural Steel" })
    }

    @Test
    fun `unstable slender column is never reported safe`() {
        val r = engine.designColumn(
            width = 200.0, depth = 200.0, pu = 3000.0, fcu = 25.0, fy = 360.0,
            code = DesignCode.ECP, clearHeight = 6000.0
        )
        assertFalse("Pu above the buckling load must not pass", r.isSafe)
    }

    @Test
    fun `unstable column output carries no infinity or NaN`() {
        val r = engine.designColumn(width = 200.0, depth = 200.0, pu = 3000.0, fcu = 25.0, fy = 360.0, code = DesignCode.ECP, clearHeight = 6000.0)
        val nums = listOf(r.pu, r.mx, r.my, r.axialCapacity, r.mxCapacity, r.myCapacity, r.slenderness, r.utilizationRatio, r.steelWeight, r.cost)
        assertTrue(nums.all { it.isFinite() })
        assertTrue(
            "every check row must carry finite numbers: ${r.safetyChecks.map { it.name to (it.value to it.limit) }}",
            r.safetyChecks.isNotEmpty() && r.safetyChecks.all { it.value.isFinite() && it.limit.isFinite() }
        )
        assertTrue(r.calculationSteps.none { it.formulaWithValues.contains("Infinity") || it.result.contains("Infinity") })
    }

    @Test
    fun `tank delivers the requested capacity at the design water depth`() {
        val rect = engine.designTank(CalculatorEngine.TankType.RECTANGULAR_GROUND, capacity = 50.0, heightM = 3.0, freeboardMm = 300.0, allowableBearingKpa = 150.0, fcu = 25.0, fy = 360.0)
        assertEquals(50.0, rect.capacity, 0.01)
        assertEquals(50.0, rect.length * rect.width * 2.7, 0.01)
        val circ = engine.designTank(CalculatorEngine.TankType.CIRCULAR_GROUND, capacity = 50.0, heightM = 3.0, freeboardMm = 300.0, allowableBearingKpa = 150.0, fcu = 25.0, fy = 360.0)
        val d = circ.length
        assertEquals(50.0, Math.PI * d * d / 4.0 * 2.7, 0.01)
        assertEquals(50.0, circ.capacity, 0.01)
        assertEquals("height stays in metres", 3.0, rect.height, 1e-9)
    }

    @Test
    fun `tank quantities agree with the same engine result in metres`() {
        val rect = engine.designTank(CalculatorEngine.TankType.RECTANGULAR_GROUND, capacity = 50.0, heightM = 3.0, freeboardMm = 300.0, allowableBearingKpa = 150.0, fcu = 25.0, fy = 360.0)
        val rows = com.civileg.app.domain.calculations.utils.BoqEstimator.tankRows(rect, "T")
        assertEquals(2 * (rect.length + rect.width) * rect.height, rows[2].quantity, 1e-6)
        assertEquals(rect.length * rect.width, rows[3].quantity, 1e-6)
        assertTrue("plan side is metres, not millimetres", rect.length in 1.0..30.0)
        val bbs = com.civileg.app.domain.calculations.utils.BbsGenerator.generateTankBbs("T", rect)
        // Guarded by the isNotEmpty on this line, which is part of the assertion.
        assertTrue(bbs.isNotEmpty() && bbs.all { it.totalWeightKg.isFinite() && it.totalWeightKg > 0.0 })
        val circ = engine.designTank(CalculatorEngine.TankType.CIRCULAR_GROUND, capacity = 50.0, heightM = 3.0, freeboardMm = 300.0, allowableBearingKpa = 150.0, fcu = 25.0, fy = 360.0)
        val crows = com.civileg.app.domain.calculations.utils.BoqEstimator.tankRows(circ, "T")
        assertEquals(Math.PI * circ.length * circ.height, crows[2].quantity, 1e-6)
        assertEquals(Math.PI * circ.length * circ.length / 4.0, crows[3].quantity, 1e-6)
        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
            com.civileg.app.domain.calculations.utils.BbsGenerator.generateTankBbs("T", circ)
        }
    }

    @Test
    fun `strap footing verdict includes footing flexure and the unbounded ratio`() {
        val r = engine.calculateStrapFooting(
            col1Load = 1500.0, col2Load = 2000.0, distance = 5000.0,
            col1W = 300.0, col1D = 600.0, col2W = 300.0, col2D = 700.0,
            soil = 150.0, fcu = 25.0, fy = 360.0, code = DesignCode.ECP, preferredDiameter = 18
        )
        assertTrue(r.safetyChecks.any { it.name == "Flexure Steel - Footing 1" })
        assertTrue(r.safetyChecks.any { it.name == "Flexure Steel - Footing 2" })
        if (r.safetyChecks.any { !it.isSafe }) assertFalse(r.isSafe)
        assertTrue(r.utilizationRatio.isFinite() && r.utilizationRatio >= 0.0)
    }

    @Test
    fun `strap footing steel weight equals the bar schedule total`() {
        val r = engine.calculateStrapFooting(
            col1Load = 1500.0, col2Load = 2000.0, distance = 5000.0,
            col1W = 300.0, col1D = 600.0, col2W = 300.0, col2D = 700.0,
            soil = 150.0, fcu = 25.0, fy = 360.0, code = DesignCode.ECP, preferredDiameter = 18
        )
        val bbs = com.civileg.app.domain.calculations.utils.BbsGenerator.generateStrapFootingBbs("SF", r, 5000.0)
        assertEquals(bbs.sumOf { it.totalWeightKg }, r.steelWeight, 1e-6)
    }

    @Test
    fun `ECP tank selected spacing provides at least the required steel unless the bar cap is reached`() {
        // Rounding spacing up used to deliver less steel than required while the bar count looked adequate.
        // A shortfall is only acceptable when the 20 bars/m cap (50 mm spacing) was hit: a genuine failure.
        for (h in listOf(2500.0, 3000.0, 3500.0, 4000.0)) {
            val res = com.civileg.app.domain.calculations.ecp.ECPTank().calculateTank(
                length = 4000.0, width = 4000.0, height = h, waterDepth = h - 300.0, fcu = 30.0, fy = 400.0,
                type = com.civileg.app.domain.calculations.base.TankType.RECTANGULAR_GROUND
            )
            for ((name, r) in listOf("wall" to res.wallReinforcement, "base" to res.baseReinforcement)) {
                val capped = r.spacing <= 50.0
                assertTrue("h=$h $name provided ${r.astProvided} < required ${r.astRequired} without the bar cap", r.astProvided >= r.astRequired - 1e-6 || capped)
                assertTrue("$name spacing must be a positive multiple of 10 mm", r.spacing > 0.0 && r.spacing % 10.0 == 0.0)
            }
        }
    }

    @Test
    fun `ECP circular tank base takes the wall perimeter moment and the printed minima`() {
        // The circular base used to be a cantilever from the wall face to the centre under water plus self weight, a
        // model the print does not give: it put the base moment at 121.83 kN.m/m on this case. A base bearing on soil
        // is carried by the soil, so the moment that designs the slab is the wall's base moment at the perimeter,
        // gamma_w h^3/15, the same moment the circular wall is designed for. The one-way shear row went with the
        // cantilever: its load was the cantilever's arm, and a base shear row needs a sourced load path before it
        // returns.
        val r = com.civileg.app.domain.calculations.ecp.ECPTank().calculateTank(
            length = 5000.0, width = 5000.0, height = 3500.0, waterDepth = 2700.0, fcu = 30.0, fy = 400.0,
            type = com.civileg.app.domain.calculations.base.TankType.CIRCULAR_GROUND
        )
        val hW = 2.70
        assertEquals(9.81 * hW * hW * hW / 15.0, r.maxMomentBase, 0.01)
        assertTrue(
            "the engine must emit its check rows, or the absence below proves nothing: ${r.safetyChecks.map { it.name }}",
            r.safetyChecks.isNotEmpty()
        )
        assertTrue("the cantilever shear row must be gone", r.safetyChecks.none { it.name.contains("Base One-Way Shear") })
        // At the page's own base thickness the 4-3-2-7 top-face minimum governs, and it is above the 6-4-7-4 minimum of
        // 0.3 fctr/fy = 0.2465% at fcu 30 and fy 400. Both are in the engine; the greater is what the bars come from.
        val rho = 0.0015 + 0.0015 * (r.baseThickness - 200.0) / 400.0
        assertEquals(rho * 1000.0 * r.baseThickness, r.baseReinforcement.astRequired, 1.0)
    }

    @Test
    fun `tank height not above freeboard is rejected`() {
        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
            engine.designTank(CalculatorEngine.TankType.RECTANGULAR_GROUND, capacity = 50.0, heightM = 0.3, freeboardMm = 300.0, allowableBearingKpa = 150.0, fcu = 25.0, fy = 360.0)
        }
    }

    @Test
    fun `footing displayed bars cover the steel the flexure check reports as required per metre`() {
        // Flexure rows are per metre of footing: As = (1000/spacing) * bar area. An earlier version of this test compared
        // the total bars across the width with the per-metre requirement, so it passed while the screen showed a failed
        // row (1131 provided vs 1143 required, because spacing was clamped up to the 100 mm minimum).
        for (soil in listOf(100.0, 150.0, 250.0)) {
            for (p in listOf(800.0, 1200.0, 2000.0)) {
                val r = engine.calculateFooting(
                    type = CalculatorEngine.FootingType.ISOLATED, p = p, ps = p / 1.5, fcu = 25.0, fy = 360.0,
                    soil = soil, colB = 300.0, colT = 500.0, code = DesignCode.ECP
                )
                val flex = r.safetyChecks.first { it.name == "Flexure Steel" }
                val barArea = Math.PI / 4.0 * r.barDiameter * r.barDiameter
                val perMetre = 1000.0 / r.reinforcementBottom.spacing * barArea
                assertTrue("soil=$soil P=$p: row provided ${flex.value} < required ${flex.limit}", flex.value >= flex.limit - 1e-6)
                assertTrue("soil=$soil P=$p: displayed ${r.barDiameter} @ ${r.reinforcementBottom.spacing} gives $perMetre mm2/m vs required ${flex.limit}", perMetre >= flex.limit - 1e-6)
            }
        }
    }

    @Test
    fun `footing pressure times plan area equals the entered service load`() {
        // Hand calculation: the entered service load is 800 kN, so q * B * L must be 800 kN. The wrapper once printed
        // A = 1200/150 = 8.00 m2 beside a 6.1 m2 plan.
        val r = engine.calculateFooting(
            type = CalculatorEngine.FootingType.ISOLATED, p = 1200.0, ps = 800.0, fcu = 25.0, fy = 360.0,
            soil = 150.0, colB = 300.0, colT = 500.0, code = DesignCode.ECP
        )
        val area = r.width * r.length / 1e6
        assertEquals(800.0, r.soilPressure * area, 0.5)
        val step1 = r.calculationSteps.first { it.stepNumber == 1 }
        assertTrue(step1.formulaWithValues, step1.formulaWithValues.contains("Ps = 800 kN (entered); Pu = 1200 kN (entered)"))
        assertTrue(step1.result, !step1.result.contains("8.00"))
    }

    @Test
    fun `footing drawing status never reads SAFE and a failing footing reads FAIL`() {
        val ok = engine.calculateFooting(
            type = CalculatorEngine.FootingType.ISOLATED, p = 1200.0, ps = 800.0, fcu = 25.0, fy = 360.0,
            soil = 150.0, colB = 300.0, colT = 500.0, code = DesignCode.ECP
        )
        assertTrue(ok.isSafe)
        val okSummary = com.civileg.app.ui.compose.components.drawings.footingDrawingSummary(ok)
        assertFalse(okSummary.codeAcceptanceComplete)
        assertFalse(okSummary.listedChecksFailed)
        assertEquals("UNVERIFIED", okSummary.safetyLabel)
        val bad = ok.copy(isSafe = false)
        val badSummary = com.civileg.app.ui.compose.components.drawings.footingDrawingSummary(bad)
        assertFalse("incomplete stays incomplete when a check fails", badSummary.codeAcceptanceComplete)
        assertTrue(badSummary.listedChecksFailed)
        assertEquals("FAIL", badSummary.safetyLabel)
    }

    @Test
    fun `footing plan needs an entered service load and uses it instead of a ratio to Pu`() {
        // No Ps: no plan is designed, the error names the field.
        val e = org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
            engine.calculateFooting(
                type = CalculatorEngine.FootingType.ISOLATED, p = 1200.0, fcu = 25.0, fy = 360.0,
                soil = 150.0, colB = 300.0, colT = 500.0, code = DesignCode.ECP
            )
        }
        assertTrue(e.message, e.message!!.contains("Service load Ps"))
        // Ps = 900 with the same Pu = 1200: pressure x area must be 900 (hand value), not 1200/1.5 = 800.
        val r = engine.calculateFooting(
            type = CalculatorEngine.FootingType.ISOLATED, p = 1200.0, ps = 900.0, fcu = 25.0, fy = 360.0,
            soil = 150.0, colB = 300.0, colT = 500.0, code = DesignCode.ECP
        )
        assertEquals(900.0, r.soilPressure * r.width * r.length / 1e6, 0.5)
        assertEquals(900.0, r.serviceLoadKn!!, 1e-9)
    }

    @Test
    fun `footing engines reject moments together with an entered service load`() {
        for (code in listOf(DesignCode.ECP, DesignCode.ACI, DesignCode.SBC)) {
            val e = org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
                com.civileg.app.domain.calculations.CalculationFactory.getFootingDesign(code).designIsolatedFooting(
                    fcu = 25.0, fy = 360.0, columnWidth = 300.0, columnDepth = 500.0, axialLoad = 1200.0,
                    momentX = 50.0, momentY = 0.0, soilBearingCapacity = 150.0, footingDepth = 600.0,
                    loadCombination = com.civileg.app.domain.entities.LoadCombination.DEAD_LIVE, serviceAxialLoad = 800.0
                )
            }
            assertTrue("$code: ${e.message}", e.message!!.contains("Moments are not supported"))
        }
    }

    @Test
    fun `footing net length note uses the design cover and the independently computed net steel`() {
        val r = engine.calculateFooting(
            type = CalculatorEngine.FootingType.ISOLATED, p = 1200.0, ps = 800.0, fcu = 25.0, fy = 360.0,
            soil = 150.0, colB = 300.0, colT = 500.0, code = DesignCode.ECP
        )
        val netX = r.length - 2 * r.coverMm
        val netY = r.width - 2 * r.coverMm
        val kg = (r.barsX * netX + r.barsY * netY) / 1000.0 * (r.barDiameter * r.barDiameter / 162.0)
        val note = com.civileg.app.domain.calculations.utils.BbsGenerator.footingNetLengthNote(r)
        assertTrue(note, note.contains("X ${r.barsX} x ${"%.0f".format(netX)} mm"))
        assertTrue(note, note.contains("Y ${r.barsY} x ${"%.0f".format(netY)} mm"))
        assertTrue(note, note.contains("net steel ${"%.1f".format(kg)} kg"))
        assertTrue(note, note.contains("not a cutting schedule"))
    }

    @Test
    fun `ECP footing punching row is a stress in MPa equal to the hand calculation`() {
        // qp = Qup*1000/(b0*d) [MPa] with the net force Qup (ECP 203-2025 Eq 4-44), b0 = 2(c1+c2)+4d [mm], d = t - cover - 0.75*dia (mean of the two layers, the diameter actually selected). The row used to be labelled kN.
        val r = engine.calculateFooting(
            type = CalculatorEngine.FootingType.ISOLATED, p = 1200.0, ps = 800.0, fcu = 25.0, fy = 360.0,
            soil = 150.0, colB = 300.0, colT = 500.0, code = DesignCode.ECP
        )
        val row = r.safetyChecks.first { it.name == "Punching Shear" }
        assertEquals("MPa", row.unit)
        val d = r.thickness - r.coverMm - 0.75 * r.barDiameter
        val b0 = 2.0 * (300.0 + 500.0) + 4.0 * d
        // Net punching force (column load minus soil reaction inside the critical perimeter) is below the gross load and positive.
        val netForce = row.value * b0 * d / 1000.0
        assertTrue("net punching force $netForce kN", netForce > 0.0 && netForce < 1200.0)
        assertEquals(com.civileg.app.domain.calculations.ecp.ECP2025ConcreteShear.punchingQcup(25.0, d, b0, 300.0, 500.0), row.limit, 1e-6)
    }

    @Test
    fun `ECP isolated footing plan size equals the independently computed B and L`() {
        // Hand calculation: P_service = P / factor; A = P_service / (q_allow - 25 kN/m3 * t); ratio = sqrt(colT/colB * 1.2);
        // B = sqrt(A/ratio), L = ratio*B, each rounded UP to 50 mm. t = 0.6 m (the engine's initial depth).
        // Earlier B = A/ratio gave B*L = A^2/ratio: 22.9 m2 for an 8 m2 requirement.
        val factor = com.civileg.app.domain.entities.LoadCombination.DEAD_LIVE.getFactorForCode(DesignCode.ECP)
        for ((p, soil, colB, colT) in listOf(
            listOf(1200.0, 150.0, 300.0, 600.0), listOf(1200.0, 250.0, 300.0, 600.0),
            listOf(800.0, 100.0, 400.0, 400.0), listOf(2000.0, 200.0, 300.0, 500.0)
        )) {
            val r = engine.calculateFooting(type = CalculatorEngine.FootingType.ISOLATED, p = p, ps = p / factor, fcu = 25.0, fy = 360.0,
                soil = soil, colB = colB, colT = colT, code = DesignCode.ECP)
            val area = (p / factor) / (soil - 25.0 * 0.6)
            val ratio = Math.sqrt(colT / colB * 1.2)
            val b = Math.sqrt(area / ratio)
            val expectedB = Math.ceil(b * 1000.0 / 50.0) * 50.0
            val expectedL = Math.ceil(ratio * b * 1000.0 / 50.0) * 50.0
            assertEquals("P=$p soil=$soil width", expectedB, r.width, 1e-9)
            assertEquals("P=$p soil=$soil length", expectedL, r.length, 1e-9)
            assertTrue("area ${r.width * r.length / 1e6} must cover required $area", r.width * r.length / 1e6 >= area - 1e-9)
            assertTrue("area ${r.width * r.length / 1e6} must stay within the 50 mm rounding of $area", r.width * r.length / 1e6 <= area * 1.25)
        }
    }

    @Test
    fun `ECP footing effective depth follows the bar diameter actually selected`() {
        // d (mean of the two layers) = t - cover - 0.75*dia. The engine must not keep a fixed 10 mm allowance when it steps the diameter up.
        val res = com.civileg.app.domain.calculations.ecp.ECPFooting().designIsolatedFooting(
            fcu = 25.0, fy = 360.0, columnWidth = 300.0, columnDepth = 600.0, axialLoad = 1200.0, momentX = 0.0, momentY = 0.0,
            soilBearingCapacity = 150.0, footingDepth = 600.0,
            loadCombination = com.civileg.app.domain.entities.LoadCombination.DEAD_LIVE,
            constraints = com.civileg.app.domain.calculations.base.BoundaryConstraints(),
            serviceAxialLoad = 1200.0 / com.civileg.app.domain.entities.LoadCombination.DEAD_LIVE.getFactorForCode(com.civileg.app.domain.entities.DesignCode.ECP)
        )
        val d = Regex("d=([0-9]+) mm").find(res.codeNotes.first { it.contains("d=") && it.startsWith("B=") })!!.groupValues[1].toDouble()
        val dia = res.reinforcement.barDiameter
        assertTrue("d=$d must not exceed t - cover - 0.75*dia for the displayed dia $dia", d <= 600.0 - 50.0 - 0.75 * dia + 1.0)
        assertTrue("flexure row provides at least the requirement", res.reinforcement.astProvided >= res.reinforcement.astRequired - 1e-6)
    }

    @Test
    fun `footing property line limits are rejected not silently ignored`() {
        val e = org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
            engine.calculateFooting(
                type = CalculatorEngine.FootingType.ISOLATED, p = 800.0, ps = 540.0, fcu = 25.0, fy = 360.0,
                soil = 150.0, colB = 300.0, colT = 500.0, code = DesignCode.ECP, maxLeft = 1000.0
            )
        }
        assertTrue(e.message!!.contains("not supported"))
    }

    @Test
    fun `footing result exposes calculation steps`() {
        val r = engine.calculateFooting(
            type = CalculatorEngine.FootingType.ISOLATED, p = 800.0, ps = 540.0, fcu = 25.0, fy = 360.0,
            soil = 150.0, colB = 300.0, colT = 500.0, code = DesignCode.ECP
        )
        assertEquals("five traceable design steps expected", 5, r.calculationSteps.size)
        // all{} over an empty list is true: the steps must exist before their references can be checked, or a facade
        // that forwarded nothing passes this line.
        assertTrue(
            "steps must carry code references: ${r.calculationSteps.map { it.codeReference }}",
            r.calculationSteps.isNotEmpty() && r.calculationSteps.all { it.codeReference.isNotBlank() }
        )
        assertTrue("punching check step must exist", r.calculationSteps.any { it.title == "Punching Shear" })
    }

    @Test
    fun `strap footing facade forwards calculation steps`() {
        val r = engine.calculateStrapFooting(
            col1Load = 500.0, col2Load = 300.0, distance = 4000.0,
            col1W = 300.0, col1D = 500.0, col2W = 300.0, col2D = 500.0,
            soil = 150.0, fcu = 25.0, fy = 360.0, code = DesignCode.ECP,
            preferredDiameter = 16, strapWidth = 400.0
        )
        // Guarded by the isNotEmpty on this line: the reference check below cannot pass on an empty list.
        assertTrue("strap steps must be forwarded to the facade result", r.calculationSteps.isNotEmpty())
        // all{} over an empty list is true: the steps must exist before their references can be checked, or a facade
        // that forwarded nothing passes this line.
        assertTrue(
            "steps must carry code references: ${r.calculationSteps.map { it.codeReference }}",
            r.calculationSteps.isNotEmpty() && r.calculationSteps.all { it.codeReference.isNotBlank() }
        )
    }

    @Test
    fun `stair result exposes calculation steps`() {
        val r = engine.designStaircase(
            type = CalculatorEngine.StairType.SINGLE_FLIGHT, span = 3.6, riser = 175.0, tread = 280.0,
            deadLoad = 4.0, liveLoad = 3.0, fcu = 30.0, fy = 420.0,
            preferredDiameter = 12, code = DesignCode.ECP
        )
        assertEquals("five traceable steps expected", 5, r.calculationSteps.size)
        // all{} over an empty list is true: the steps must exist before their references can be checked, or a facade
        // that forwarded nothing passes this line.
        assertTrue(
            "steps must carry code references: ${r.calculationSteps.map { it.codeReference }}",
            r.calculationSteps.isNotEmpty() && r.calculationSteps.all { it.codeReference.isNotBlank() }
        )
    }

    @Test
    fun `retaining wall result exposes calculation steps`() {
        val r = engine.designRetainingWall(
            height = 4.0, soilDensity = 18.0, frictionAngle = 30.0, surcharge = 10.0,
            fcu = 25.0, fy = 360.0, preferredDiameter = 16, code = DesignCode.ECP
        )
        assertEquals("ten traceable steps expected (step 7 is the ECP stem anchorage check, step 8 the heel top steel, step 9 the toe bottom steel, step 10 the stem shear)", 10, r.calculationSteps.size)
        // all{} over an empty list is true: the steps must exist before their references can be checked, or a facade
        // that forwarded nothing passes this line.
        assertTrue(
            "steps must carry code references: ${r.calculationSteps.map { it.codeReference }}",
            r.calculationSteps.isNotEmpty() && r.calculationSteps.all { it.codeReference.isNotBlank() }
        )
        assertTrue("stability checks must be present", r.calculationSteps.any { it.title == "Overturning Stability" })
        assertEquals("step 7 is now the computed ECP anchorage check (this wall's 542 mm hooked embedment is short of the 640 mm floor)",
            com.civileg.app.domain.entities.StepStatus.CHECK_FAIL, r.calculationSteps.first { it.stepNumber == 7 }.status)
    }

    @Test
    fun `tank result exposes calculation steps`() {
        val r = engine.designTank(
            type = CalculatorEngine.TankType.RECTANGULAR_GROUND,
            capacity = 100.0, heightM = 3.0, freeboardMm = 300.0, allowableBearingKpa = 150.0, fcu = 30.0, fy = 420.0,
            preferredDiameter = 12, code = DesignCode.ECP
        )
        assertEquals("six design steps; the base punching row is removed (no source), the note stays in codeNotes", 6, r.calculationSteps.size)
        // all{} over an empty list is true: the steps must exist before their references can be checked, or a facade
        // that forwarded nothing passes this line.
        assertTrue(
            "steps must carry code references: ${r.calculationSteps.map { it.codeReference }}",
            r.calculationSteps.isNotEmpty() && r.calculationSteps.all { it.codeReference.isNotBlank() }
        )

        // The verdict step MAY read NOT ASSESSED, but only with the reason attached. For this ground tank the
        // floor rests on soil and only the wall-supported floor slab is sourced (the tank design notes),
        // so the page is honestly NOT ASSESSED; forbidding that line would force a fake SAFE.
        val notAssessedSteps = r.calculationSteps.filter { it.result.contains("NOT ASSESSED") }
        assertTrue("at most the verdict step may read NOT ASSESSED: $notAssessedSteps", notAssessedSteps.size <= 1)
        notAssessedSteps.forEach { step ->
            assertEquals("only the safety-checks verdict step may read NOT ASSESSED", "Safety Checks", step.title)
            assertTrue("the NOT ASSESSED line must say why: ${step.result}", step.result.contains("outside sourced scope"))
        }

        // Every value step (all but the verdict line) must carry real computed values, never a placeholder.
        // Guarded below by an exact count of five value steps, so the all{} cannot pass on an empty list.
        val valueSteps = r.calculationSteps.filterNot { it.title == "Safety Checks" }
        assertEquals("five value steps stay assessed with real numbers", 5, valueSteps.size)
        assertTrue("value steps must show computed numbers: $valueSteps",
            valueSteps.all { step -> step.result.any { it.isDigit() } })
        r.calculationSteps.filter { it.title == "Wall Reinforcement" || it.title == "Base Reinforcement" }.forEach {
            assertTrue("step text must show provided steel: ${it.formulaWithValues}", it.formulaWithValues.contains("provided"))
        }
        assertTrue("wall steel step must exist", r.calculationSteps.any { it.title == "Wall Reinforcement" })
    }

    @Test
    fun `tank SBC and ACI pages never report SAFE`() {
        // SBC 304-CR-18 1.4.8 excludes tanks and reservoirs, and no ACI 350 reference is verified,
        // so the SBC/ACI tank pages are generic member checks: the verdict step must read NOT ASSESSED, never SAFE.
        for (code in listOf(DesignCode.SBC, DesignCode.ACI)) {
            val r = engine.designTank(
                type = CalculatorEngine.TankType.RECTANGULAR_GROUND,
                capacity = 100.0, heightM = 3.0, freeboardMm = 300.0, allowableBearingKpa = 150.0, fcu = 30.0, fy = 420.0,
                preferredDiameter = 12, code = code
            )
            val verdict = r.calculationSteps.last()
            assertEquals("Safety Checks", verdict.title)
            assertTrue("$code tank verdict must read NOT ASSESSED: ${verdict.result}", verdict.result.contains("NOT ASSESSED"))
            assertFalse("$code tank page must never read SAFE", r.safetyCheck == "SAFE")
            assertTrue("$code tank checks must carry the scope row",
                r.safetyChecks.any { it.name == "Code Scope" && it.notAssessed })
        }
    }

    @Test
    fun `pile result exposes calculation steps`() {
        // PILE-STEP-OMIT-1: the default page has no settlement row (Es and the allowable settlement are
        // blank) and does have a lateral row (100 kN on clay), so the sheet is five steps in this order.
        val r = engine.designPileFoundation(PileInput(), DesignCode.ECP)
        assertEquals("five traceable steps expected on the default input", 5, r.calculationSteps.size)
        assertEquals(
            listOf(
                "Single Pile Capacity",
                "Group Efficiency",
                "Pile Reinforcement",
                "Lateral Capacity (per pile)",
                "Overall Safety"
            ),
            r.calculationSteps.map { it.title }
        )
        // all{} over an empty list is true: the steps must exist before their references can be checked, or a facade
        // that forwarded nothing passes this line.
        assertTrue(
            "steps must carry code references: ${r.calculationSteps.map { it.codeReference }}",
            r.calculationSteps.isNotEmpty() && r.calculationSteps.all { it.codeReference.isNotBlank() }
        )
        assertTrue("capacity step must exist", r.calculationSteps.any { it.title == "Single Pile Capacity" })
    }
}
