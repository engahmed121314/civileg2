package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.base.DriftCheckState
import com.civileg.app.domain.calculations.base.SeismicZone
import com.civileg.app.domain.calculations.base.SoilType
import org.junit.Assert.*
import org.junit.Test

/**
 * The 8-7-4 displacement chain and the storey drifts built on the linear shape of 8-7-2-3-3.
 *
 * The pure-chain tests fix the arithmetic; the engine tests check that the chain is wired to the same design
 * spectrum the base shear comes from, and that a result with no limit applied carries no pass flag.
 */
class ECPStoreyDriftTest {

    private fun levels(vararg heights: Double) = heights.toList()

    // ═══════════════════════════════════════════════════════════════
    // 1. The chain itself
    // ═══════════════════════════════════════════════════════════════

    @Test
    fun `chain_equalStoreys_everyDriftIsRoofDsOverStoreyCount`() {
        val chain = ECPStoreyDrift.chain(
            roofDcMm = 10.0,
            roofDsUncappedMm = 10.0,
            roofElasticMm = 100.0,
            levelHeightsM = levels(3.0, 6.0, 9.0, 12.0, 15.0)
        )
        assertNotNull(chain)
        chain!!
        assertEquals(5, chain.rows.size)
        assertEquals(10.0, chain.roofDsMm, 1e-9)
        assertFalse(chain.capGoverned)
        chain.rows.forEach { row ->
            assertEquals("equal storeys carry equal drift", 2.0, row.drMm, 1e-9)
            assertEquals(3.0, row.storeyHeightM, 1e-9)
        }
        assertEquals("the drifts sum to the roof displacement", 10.0, chain.rows.sumOf { it.drMm }, 1e-9)
        assertEquals(2.0, chain.maxDrMm, 1e-9)
        // Equal storeys tie on drift, so the governing row is whichever the max finds first: assert the value, not
        // the index.
        assertEquals(2.0, chain.governing?.drMm ?: 0.0, 1e-9)
    }

    @Test
    fun `chain_unequalStoreys_driftFollowsStoreyHeightNotStoreyCount`() {
        val chain = ECPStoreyDrift.chain(
            roofDcMm = 12.0,
            roofDsUncappedMm = 12.0,
            roofElasticMm = 100.0,
            levelHeightsM = levels(4.0, 7.0, 12.0)
        )
        assertNotNull(chain)
        chain!!
        // Roof ds 12 mm over H = 12 m is 1 mm per metre of height, so each drift is its own storey height.
        assertEquals(4.0, chain.rows[0].drMm, 1e-9)
        assertEquals(3.0, chain.rows[1].drMm, 1e-9)
        assertEquals(5.0, chain.rows[2].drMm, 1e-9)
        assertEquals(3, chain.governing?.storey)
    }

    @Test
    fun `chain_elasticUpperBoundGovernsWhenLowerThanSevenTenthsRdc`() {
        // 0.7 R dc = 35 mm but the elastic spectrum gives 20 mm: 8-7-4 caps ds at the elastic displacement.
        val chain = ECPStoreyDrift.chain(
            roofDcMm = 10.0,
            roofDsUncappedMm = 35.0,
            roofElasticMm = 20.0,
            levelHeightsM = levels(3.0, 6.0)
        )
        assertNotNull(chain)
        chain!!
        assertTrue(chain.capGoverned)
        assertEquals(20.0, chain.roofDsMm, 1e-9)
        assertEquals(10.0, chain.rows[1].drMm, 1e-9)
    }

    @Test
    fun `chain_refusesLevelsItCannotBuildOn`() {
        assertNull("no levels", ECPStoreyDrift.chain(10.0, 10.0, 100.0, emptyList()))
        assertNull("levels not ascending", ECPStoreyDrift.chain(10.0, 10.0, 100.0, levels(6.0, 3.0)))
        assertNull("a zero level", ECPStoreyDrift.chain(10.0, 10.0, 100.0, levels(0.0, 3.0)))
        assertNull("no roof displacement", ECPStoreyDrift.chain(0.0, 10.0, 100.0, levels(3.0)))
    }

    // ═══════════════════════════════════════════════════════════════
    // 2. The engine's own anchors
    // ═══════════════════════════════════════════════════════════════

    @Test
    fun `designRoofDisplacement_isSevenTenthsOfTableRdc`() {
        val engine = ECPSeismic(ct = 0.075, storeys = 5, meetsLimitedDuctilityDetailing = true)
        val result = engine.calculateBaseShear(
            totalWeight = 5000.0, seismicZone = SeismicZone.ZONE_3, soilType = SoilType.C,
            importanceFactor = 1.0, responseModificationFactor = 5.0, buildingHeight = 15.0
        )
        // R in Eq. 8-25 is the Table 8-أ value typed, not the 85% penalty, so with the detailing confirmed the
        // two are the same number and the relation is exact.
        assertEquals(0.7 * 5.0 * result.roofDisplacement, result.designRoofDisplacementMm, 1e-6)
        assertTrue("the elastic-spectrum displacement is computed", result.roofElasticDisplacementMm > 0.0)
    }

    @Test
    fun `designRoofDisplacement_keepsTheTableRWhenTheBaseShearUsedEightyFivePercent`() {
        val engine = ECPSeismic(ct = 0.075, storeys = 5, meetsLimitedDuctilityDetailing = false)
        val result = engine.calculateBaseShear(
            totalWeight = 5000.0, seismicZone = SeismicZone.ZONE_3, soilType = SoilType.C,
            importanceFactor = 1.0, responseModificationFactor = 5.0, buildingHeight = 15.0
        )
        assertEquals("the base shear used 85% of R", 0.85 * 5.0, result.responseModification, 1e-9)
        assertEquals("ds uses the typed Table 8-أ R", 0.7 * 5.0 * result.roofDisplacement,
            result.designRoofDisplacementMm, 1e-6)
    }

    @Test
    fun `tallBuilding_elasticSpectrumCapsDs`() {
        // At 75 m the design spectrum sits on its 0.2 ag I floor while the elastic spectrum keeps falling, so the
        // 8-7-4 upper bound is the smaller of the two and governs.
        val engine = ECPSeismic(ct = 0.075, storeys = 25)
        val result = engine.calculateBaseShear(
            totalWeight = 25000.0, seismicZone = SeismicZone.ZONE_3, soilType = SoilType.C,
            importanceFactor = 1.0, responseModificationFactor = 5.0, buildingHeight = 75.0
        )
        assertTrue("0.7 R dc is the larger quantity here",
            result.designRoofDisplacementMm > result.roofElasticDisplacementMm)
    }

    // ═══════════════════════════════════════════════════════════════
    // 3. What the result says
    // ═══════════════════════════════════════════════════════════════

    @Test
    fun `assessStoreyDrift_fillsDriftsAndKeepsTheChainNote`() {
        val engine = ECPSeismic(ct = 0.075, storeys = 5)
        val raw = engine.calculateBaseShear(
            totalWeight = 5000.0, seismicZone = SeismicZone.ZONE_3, soilType = SoilType.C,
            importanceFactor = 1.0, responseModificationFactor = 5.0, buildingHeight = 15.0
        )
        val result = engine.assessStoreyDrift(
            raw, List(5) { 1000.0 }, List(5) { (it + 1) * 3.0 },
            ECPStoreyDrift.StructureDescription(ECPStoreyDrift.StructuralElements.BRITTLE_NON_DUCTILE)
        )

        assertEquals(5, result.storeyDrifts.size)
        assertTrue("a drift is now reported", result.maxStoryDrift > 0.0)
        assertTrue("and the limit it is checked against", result.allowableDrift > 0.0)
        assertTrue(result.driftAssessed)
        assertTrue(
            "the note must name the chain and the shape it rests on",
            result.warningsEn.orEmpty().any { it.contains("8-25") && it.contains("8-7-2-3-3") }
        )
        assertTrue(
            "and say it is not a structural analysis",
            result.warningsEn.orEmpty().any { it.contains("not on a structural analysis") }
        )
    }

    @Test
    fun `assessStoreyDrift_driftIsProportionalToStoreyHeight`() {
        val engine = ECPSeismic(ct = 0.075, storeys = 3)
        val raw = engine.calculateBaseShear(
            totalWeight = 3000.0, seismicZone = SeismicZone.ZONE_3, soilType = SoilType.C,
            importanceFactor = 1.0, responseModificationFactor = 5.0, buildingHeight = 12.0
        )
        val result = engine.assessStoreyDrift(
            raw, List(3) { 1000.0 }, listOf(4.0, 7.0, 12.0),
            ECPStoreyDrift.StructureDescription(ECPStoreyDrift.StructuralElements.BRITTLE_NON_DUCTILE)
        )
        val rows = result.storeyDrifts
        assertEquals(3, rows.size)
        assertEquals(4.0, rows[0].storeyHeightM, 1e-9)
        assertEquals(3.0, rows[1].storeyHeightM, 1e-9)
        assertEquals(5.0, rows[2].storeyHeightM, 1e-9)
        // The linear shape gives dr / storey height the same for every storey.
        val perMetre = rows.map { it.drMm / it.storeyHeightM }
        assertEquals(perMetre[0], perMetre[1], 1e-9)
        assertEquals(perMetre[0], perMetre[2], 1e-9)
        // maxStoryDrift carries drv = dr nu, the quantity 8-30 to 8-32 limit, not the raw drift - and the limit
        // beside it comes from the same storey, so the two can be compared. On the linear shape every storey has
        // the same ratio, so which storey is named is a tie; the pair must still come from one storey.
        val governing = rows.first { it.drvMm == result.maxStoryDrift }
        assertEquals(governing.limitMm!!, result.allowableDrift, 1e-12)
        assertTrue(rows.all { it.drvMm == it.drMm * it.nu!! })
    }

    @Test
    fun `assessStoreyDrift_unusableLevels_saysWhyAndEarnsNoPass`() {
        val engine = ECPSeismic(ct = 0.075, storeys = 5)
        val raw = engine.calculateBaseShear(
            totalWeight = 5000.0, seismicZone = SeismicZone.ZONE_3, soilType = SoilType.C,
            importanceFactor = 1.0, responseModificationFactor = 5.0, buildingHeight = 15.0
        )
        val result = engine.assessStoreyDrift(raw, emptyList(), emptyList())
        assertTrue(result.storeyDrifts.isEmpty())
        assertEquals(0.0, result.maxStoryDrift, 0.0)
        assertFalse(result.driftIsSafe)
        assertFalse(result.driftAssessed)
        assertTrue("the reason rides with the result",
            result.warningsEn.orEmpty().any { it.contains("storey levels passed in cannot carry the chain") })
        assertTrue("and with the drift card", result.driftWarningsEn.orEmpty().isNotEmpty())
    }

    // ═══════════════════════════════════════════════════════════════
    // 4. The P-Delta coefficient of 8-8-2-2, Eq. 8-29
    // ═══════════════════════════════════════════════════════════════

    @Test
    fun `stability_thetaIsPtotDrOverVtotH`() {
        val chain = ECPStoreyDrift.chain(10.0, 10.0, 100.0, levels(3.0, 6.0, 9.0))!!
        // Storey weights 100, 200, 300; shears from the bottom up 600, 500, 300.
        val withTheta = ECPStoreyDrift.stability(chain, listOf(100.0, 200.0, 300.0), listOf(600.0, 500.0, 300.0))
        assertNotNull(withTheta)
        withTheta!!
        // Ptot at the bottom storey is the whole 600, at the top storey only its own 300.
        assertEquals(600.0, withTheta.rows[0].weightAboveKn, 1e-9)
        assertEquals(300.0, withTheta.rows[2].weightAboveKn, 1e-9)
        // dr is 10/3 mm per storey of 3 m, so theta = Ptot dr / (Vtot h) with h = 3000 mm.
        assertEquals(600.0 * (10.0 / 3.0) / (600.0 * 3000.0), withTheta.rows[0].theta!!, 1e-12)
        assertEquals(300.0 * (10.0 / 3.0) / (300.0 * 3000.0), withTheta.rows[2].theta!!, 1e-12)
        // The drifts the chain produced are untouched by the stability pass.
        assertEquals(chain.rows.map { it.drMm }, withTheta.rows.map { it.drMm })
    }

    @Test
    fun `stability_refusesWeightsOrShearsItCannotUse`() {
        val chain = ECPStoreyDrift.chain(10.0, 10.0, 100.0, levels(3.0, 6.0))!!
        assertNull("one weight short", ECPStoreyDrift.stability(chain, listOf(100.0), listOf(500.0, 200.0)))
        assertNull("a zero shear", ECPStoreyDrift.stability(chain, listOf(100.0, 200.0), listOf(500.0, 0.0)))
        assertNull("a negative weight", ECPStoreyDrift.stability(chain, listOf(100.0, -200.0), listOf(500.0, 200.0)))
    }

    @Test
    fun `band_readsTheFourCasesOfEightEightTwoTwo`() {
        assertEquals(ECPStoreyDrift.ThetaBand.NEGLIGIBLE, ECPStoreyDrift.band(0.05))
        // The print states theta <= 0.10 in item 2 and 0.10 <= theta <= 0.20 in item 3, so the two meet at 0.10.
        // Item 2 is read as stated: at exactly 0.10 the second-order effects need not be considered.
        assertEquals(ECPStoreyDrift.ThetaBand.NEGLIGIBLE, ECPStoreyDrift.band(0.10))
        assertEquals(ECPStoreyDrift.ThetaBand.AMPLIFY, ECPStoreyDrift.band(0.1001))
        assertEquals(ECPStoreyDrift.ThetaBand.AMPLIFY, ECPStoreyDrift.band(0.20))
        assertEquals(ECPStoreyDrift.ThetaBand.PDELTA_ANALYSIS, ECPStoreyDrift.band(0.2001))
        assertEquals(ECPStoreyDrift.ThetaBand.PDELTA_ANALYSIS, ECPStoreyDrift.band(0.30))
        assertEquals(ECPStoreyDrift.ThetaBand.NOT_PERMITTED, ECPStoreyDrift.band(0.3001))
    }

    @Test
    fun `thetaNote_amplifyCaseNamesTheFactorAndSaysItWasNotApplied`() {
        // One storey carrying 10000 kN above it, dr 4 mm, Vtot 100 kN, h 3000 mm: theta = 0.1333, inside the
        // 0.10 to 0.20 band where the code permits the 1/(1-theta) approximation.
        val chain = ECPStoreyDrift.chain(4.0, 4.0, 1000.0, levels(3.0))!!
        val withTheta = ECPStoreyDrift.stability(chain, listOf(10000.0), listOf(100.0))!!
        assertEquals(0.1333, withTheta.rows[0].theta!!, 1e-3)
        val (ar, en) = ECPStoreyDrift.thetaNote(withTheta)
        assertTrue(ar.contains("1/(1-θ)"))
        assertTrue(en.contains("1/(1-theta) = 1.154"))
        assertTrue("it must say the forces were not amplified", en.contains("does not amplify the forces"))
    }

    @Test
    fun `assessStoreyDrift_reportsThetaFromTheDistributionsOwnStoreyShears`() {
        val engine = ECPSeismic(ct = 0.075, storeys = 5)
        val raw = engine.calculateBaseShear(
            totalWeight = 5000.0, seismicZone = SeismicZone.ZONE_3, soilType = SoilType.C,
            importanceFactor = 1.0, responseModificationFactor = 5.0, buildingHeight = 15.0
        )
        val result = engine.assessStoreyDrift(raw, List(5) { 1000.0 }, List(5) { (it + 1) * 3.0 })
        assertTrue("theta is filled on every storey", result.storeyDrifts.all { (it.theta ?: 0.0) > 0.0 })
        assertTrue("Vtot is the distribution's own storey shear",
            result.storeyDrifts.all { it.shearKn > 0.0 })
        // The bottom storey carries the whole weight and the whole base shear.
        assertEquals(5000.0, result.storeyDrifts[0].weightAboveKn, 1e-9)
        assertEquals(result.baseShear, result.storeyDrifts[0].shearKn, 1e-9)
        assertTrue(
            "the note must name the equation and the case it falls in",
            result.warningsEn.orEmpty().any { it.contains("Eq. 8-29") && it.contains("theta") }
        )
    }

    // ═══════════════════════════════════════════════════════════════
    // 5. The three limits of 8-8-3-2 and nu of Table 8-10
    // ═══════════════════════════════════════════════════════════════

    @Test
    fun `nu_comesFromTable8_10ByImportanceGroup`() {
        assertEquals(0.4, ECPStoreyDrift.nu(1.40) ?: 0.0, 1e-9)  // group I
        assertEquals(0.4, ECPStoreyDrift.nu(1.20) ?: 0.0, 1e-9)  // group II
        assertEquals(0.5, ECPStoreyDrift.nu(1.00) ?: 0.0, 1e-9)  // group III
        assertEquals(0.5, ECPStoreyDrift.nu(0.80) ?: 0.0, 1e-9)  // group IV
        assertNull("a value that is not one of Table 8-9's four has no group to read nu from",
            ECPStoreyDrift.nu(1.25))
        assertNull(ECPStoreyDrift.nu(Double.NaN))
    }

    @Test
    fun `applyLimit_usesTheCaseEachCategorySelects`() {
        val chain = ECPStoreyDrift.chain(10.0, 10.0, 100.0, levels(3.0))!!
        val brittle = ECPStoreyDrift.applyLimit(chain, ECPStoreyDrift.DriftCase.BRITTLE_STRUCTURAL, 0.5)!!
        val ductile = ECPStoreyDrift.applyLimit(chain, ECPStoreyDrift.DriftCase.DUCTILE_STRUCTURAL, 0.5)!!
        val free = ECPStoreyDrift.applyLimit(chain, ECPStoreyDrift.DriftCase.NON_INTERFERING, 0.5)!!
        assertEquals(0.0050 * 3000.0, brittle.rows[0].limitMm!!, 1e-9)
        assertEquals(0.0075 * 3000.0, ductile.rows[0].limitMm!!, 1e-9)
        assertEquals(0.0100 * 3000.0, free.rows[0].limitMm!!, 1e-9)
        // drv is dr times nu, and the ratio is against the case's own limit.
        assertEquals(5.0, brittle.rows[0].drvMm!!, 1e-9)
        assertEquals(5.0 / 15.0, brittle.rows[0].ratio!!, 1e-12)
        assertEquals(5.0 / 22.5, ductile.rows[0].ratio!!, 1e-12)
    }

    @Test
    fun `applyLimit_givesEveryStoreyTheSameRatioOnALinearShape`() {
        // dr is proportional to the storey height on the linear shape, so dr/h - and with one category the ratio
        // against the limit - is the same at every storey. That is why the check reduces to one number here.
        val uneven = ECPStoreyDrift.chain(10.0, 10.0, 100.0, levels(2.0, 6.0))!!
        val limited = ECPStoreyDrift.applyLimit(uneven, ECPStoreyDrift.DriftCase.BRITTLE_STRUCTURAL, 0.5)!!
        assertEquals(limited.rows[0].ratio!!, limited.rows[1].ratio!!, 1e-12)
        assertEquals(limited.rows[0].ratio!!, ECPStoreyDrift.governingRatio(limited)?.ratio ?: 0.0, 1e-12)
        assertNull("no nu means no limit", ECPStoreyDrift.applyLimit(uneven, ECPStoreyDrift.DriftCase.BRITTLE_STRUCTURAL, 0.0))
    }

    @Test
    fun `assessStoreyDrift_appliesTheLimitAndEarnsTheVerdict`() {
        val engine = ECPSeismic(ct = 0.075, storeys = 5)
        val raw = engine.calculateBaseShear(
            totalWeight = 5000.0, seismicZone = SeismicZone.ZONE_3, soilType = SoilType.C,
            importanceFactor = 1.0, responseModificationFactor = 5.0, buildingHeight = 15.0
        )
        val result = engine.assessStoreyDrift(
            raw, List(5) { 1000.0 }, List(5) { (it + 1) * 3.0 },
            ECPStoreyDrift.StructureDescription(ECPStoreyDrift.StructuralElements.BRITTLE_NON_DUCTILE)
        )
        assertTrue("a drift and a limit are both present now", result.driftAssessed)
        assertEquals("nu = 0.5 for importance group III", 0.5, result.storeyDrifts[0].nu!!, 1e-9)
        assertEquals(0.0050 * 3000.0, result.allowableDrift, 1e-9)
        assertEquals(result.storeyDrifts.maxOf { it.drvMm!! }, result.maxStoryDrift, 1e-9)
        assertEquals(result.maxStoryDrift / 3000.0, result.driftRatio, 1e-12)
        assertTrue("this building is inside 0.0050h", result.driftIsSafe)
        assertTrue(
            "the note must name all three equations",
            result.warningsEn.orEmpty().any {
                it.contains("8-30") && it.contains("8-31") && it.contains("8-32")
            }
        )
        assertFalse("a stated category is not reported as an assumption",
            result.warningsEn.orEmpty().any { it.contains("is not stated") })
    }

    @Test
    fun `assessStoreyDrift_statedCategoryUsesItsOwnLimit`() {
        val engine = ECPSeismic(ct = 0.075, storeys = 5)
        val raw = engine.calculateBaseShear(
            totalWeight = 5000.0, seismicZone = SeismicZone.ZONE_3, soilType = SoilType.C,
            importanceFactor = 1.0, responseModificationFactor = 5.0, buildingHeight = 15.0
        )
        val result = engine.assessStoreyDrift(
            raw, List(5) { 1000.0 }, List(5) { (it + 1) * 3.0 },
            ECPStoreyDrift.StructureDescription(
                ECPStoreyDrift.StructuralElements.DUCTILE,
                nonStructuralInterferenceFree = false
            )
        )
        assertEquals(0.0075 * 3000.0, result.allowableDrift, 1e-9)
        assertFalse("a stated category is not reported as an assumption",
            result.warningsEn.orEmpty().any { it.contains("strictest of the three") })
    }

    @Test
    fun `assessStoreyDrift_driftOverTheLimit_isNotSafe`() {
        // A synthetic result whose roof displacement is far past the storey height: the check must be able to fail.
        val base = com.civileg.app.domain.calculations.base.SeismicBaseShearResult(
            baseShear = 100.0,
            zoneFactor = 0.15,
            soilFactor = 1.5,
            importanceFactor = 1.0,
            responseModification = 4.25,
            calculationFormula = "synthetic",
            codeReference = "synthetic",
            fundamentalPeriod = 0.5,
            roofDisplacement = 1000.0,
            roofElasticDisplacementMm = 20000.0,
            designRoofDisplacementMm = 7000.0
        )
        val engine = ECPSeismic(ct = 0.075, storeys = 1)
        val result = engine.assessStoreyDrift(
            base, listOf(100.0), listOf(3.0),
            ECPStoreyDrift.StructureDescription(ECPStoreyDrift.StructuralElements.BRITTLE_NON_DUCTILE)
        )
        assertTrue("a drift of 7000 mm over a 3 m storey is outside 0.0050h", result.maxStoryDrift > result.allowableDrift)
        assertFalse(result.driftIsSafe)
        assertTrue(result.storeyDrifts[0].ratio!! > 1.0)
    }

    @Test
    fun `driftAssessed_followsTheAppliedLimit_notTheSizeOfTheDrift`() {
        fun r(drift: Double, limit: Double, ok: Boolean) =
            com.civileg.app.domain.calculations.base.SeismicBaseShearResult(
                baseShear = 100.0, zoneFactor = 0.15, soilFactor = 1.5, importanceFactor = 1.0,
                responseModification = 4.25, calculationFormula = "synthetic", codeReference = "synthetic",
                maxStoryDrift = drift, allowableDrift = limit, driftIsSafe = ok
            )
        assertTrue("a computed drift of exactly zero against a positive limit is a real pass", r(0.0, 15.0, true).driftAssessed)
        assertFalse("no limit applied: never computed, whatever the drift", r(0.0, 0.0, false).driftAssessed)
        assertFalse("a drift with no limit to compare is no verdict", r(12.0, 0.0, false).driftAssessed)
        assertTrue(r(12.0, 15.0, true).driftAssessed)
        assertTrue(r(30.0, 15.0, false).driftAssessed)
        assertFalse(r(Double.NaN, 15.0, true).driftAssessed)
    }

    @Test
    fun `driftCheckState_distinguishesRoofOnlyWithinAndExceeds`() {
        val engine = ECPSeismic(ct = 0.075, storeys = 5)
        val raw = engine.calculateBaseShear(
            totalWeight = 5000.0, seismicZone = SeismicZone.ZONE_3, soilType = SoilType.C,
            importanceFactor = 1.0, responseModificationFactor = 5.0, buildingHeight = 15.0
        )
        val levels5 = List(5) { (it + 1) * 3.0 }
        assertEquals("the base shear alone is a roof estimate", DriftCheckState.ROOF_ONLY, raw.driftCheckState)
        assertEquals(
            "levels given but the category not stated: still no limit, still roof only",
            DriftCheckState.ROOF_ONLY, engine.assessStoreyDrift(raw, List(5) { 1000.0 }, levels5, null).driftCheckState
        )
        assertEquals(
            "a stated category on a building inside 0.0050h",
            DriftCheckState.WITHIN,
            engine.assessStoreyDrift(
                raw, List(5) { 1000.0 }, levels5,
                ECPStoreyDrift.StructureDescription(ECPStoreyDrift.StructuralElements.BRITTLE_NON_DUCTILE)
            ).driftCheckState
        )
        val tall = com.civileg.app.domain.calculations.base.SeismicBaseShearResult(
            baseShear = 100.0, zoneFactor = 0.15, soilFactor = 1.5, importanceFactor = 1.0,
            responseModification = 4.25, calculationFormula = "synthetic", codeReference = "synthetic",
            fundamentalPeriod = 0.5, roofDisplacement = 1000.0, roofElasticDisplacementMm = 20000.0,
            designRoofDisplacementMm = 7000.0
        )
        assertEquals(
            "a stated category on a drift far past the limit",
            DriftCheckState.EXCEEDS,
            ECPSeismic(ct = 0.075, storeys = 1).assessStoreyDrift(
                tall, listOf(100.0), listOf(3.0),
                ECPStoreyDrift.StructureDescription(ECPStoreyDrift.StructuralElements.BRITTLE_NON_DUCTILE)
            ).driftCheckState
        )
    }

    @Test
    fun `scopeReasons_readsTheHeightAndPeriodConditionsThePrintStates`() {
        assertTrue("inside both", ECPStoreyDrift.scopeReasons(15.0, 0.9, 0.25).isEmpty())
        assertEquals("above 60 m", 1, ECPStoreyDrift.scopeReasons(75.0, 0.5, 0.5).size)
        assertEquals("T1 above 4 Tc but within 2.0 s: item b is met by either branch", 0, ECPStoreyDrift.scopeReasons(15.0, 1.5, 0.25).size)
        assertEquals("T1 above both", 1, ECPStoreyDrift.scopeReasons(15.0, 2.5, 0.25).size)
        assertEquals("T1 above 2.0 s but within 4 Tc", 0, ECPStoreyDrift.scopeReasons(15.0, 2.5, 1.0).size)
        assertEquals("both", 2, ECPStoreyDrift.scopeReasons(75.0, 4.5, 1.0).size)
        assertEquals("Tc unknown: only the 2.0 s reading", 1, ECPStoreyDrift.scopeReasons(15.0, 2.5, null).size)
    }

    @Test
    fun `scopeReasons_readsTheEitherOrAsPrintedAndSpeaksForOneDirection`() {
        assertTrue("between the two limits item b is not failed", ECPStoreyDrift.scopeReasons(15.0, 1.5, 0.25).isEmpty())
        val above = ECPStoreyDrift.scopeReasons(15.0, 2.5, 0.25).single().second
        assertTrue(above.contains("neither branch is met"))
        assertTrue("one period only", above.contains("This page computes one period"))
        assertFalse("no smaller-limit rule is stated", above.contains("smaller"))
    }

    @Test
    fun `thetaNote_insideTheScope_isConditionalOnTheUnconfirmedConditions`() {
        val chain = ECPStoreyDrift.chain(4.0, 4.0, 1000.0, levels(3.0))!!
        for ((weight, shear) in listOf(500.0 to 100.0, 10000.0 to 100.0, 20000.0 to 100.0, 40000.0 to 100.0)) {
            val t = ECPStoreyDrift.stability(chain, listOf(weight), listOf(shear))!!
            val en = ECPStoreyDrift.thetaNote(t, inScope = true).second
            assertTrue("theta ${t.rows[0].theta}: no unconditional conclusion", en.contains("if the conditions of 8-7-3-2-1 hold") ||
                en.contains("as given (this page does not confirm them)"))
        }
    }

    @Test
    fun `assessStoreyDrift_insideTheScope_labelsTheComparisonAsConditional`() {
        val engine = ECPSeismic(ct = 0.075, storeys = 5)
        val raw = engine.calculateBaseShear(
            totalWeight = 5000.0, seismicZone = SeismicZone.ZONE_3, soilType = SoilType.C,
            importanceFactor = 1.0, responseModificationFactor = 5.0, buildingHeight = 15.0
        )
        val result = engine.assessStoreyDrift(
            raw, List(5) { 1000.0 }, List(5) { (it + 1) * 3.0 },
            ECPStoreyDrift.StructureDescription(ECPStoreyDrift.StructuralElements.BRITTLE_NON_DUCTILE)
        )
        assertEquals(DriftCheckState.WITHIN, result.driftCheckState)
        val all = result.warningsEn.orEmpty().joinToString(" ")
        assertTrue(all.contains("Conditional interstorey drift comparison"))
        assertTrue(all.contains("8-7-3-2-1"))
        assertTrue(all.contains("this page confirms neither"))
    }

    @Test
    fun `assessStoreyDrift_unknownImportanceFactor_appliesNoLimitAndSaysWhy`() {
        val engine = ECPSeismic(ct = 0.075, storeys = 5)
        val raw = engine.calculateBaseShear(
            totalWeight = 5000.0, seismicZone = SeismicZone.ZONE_3, soilType = SoilType.C,
            importanceFactor = 1.1, responseModificationFactor = 5.0, buildingHeight = 15.0
        )
        val result = engine.assessStoreyDrift(raw, List(5) { 1000.0 }, List(5) { (it + 1) * 3.0 })
        assertEquals("no nu, no limit", 0.0, result.allowableDrift, 0.0)
        assertFalse("and no pass either", result.driftIsSafe)
        assertFalse(result.driftAssessed)
        assertTrue(
            "the reason must name the table the group is read from",
            result.warningsEn.orEmpty().any { it.contains("Table 8-9's four values") && it.contains("Table 8-10") }
        )
    }

    @Test
    fun `driftCase_isDerivedFromTheStructureAndNeverChosen`() {
        val brittle = ECPStoreyDrift.StructureDescription(ECPStoreyDrift.StructuralElements.BRITTLE_NON_DUCTILE)
        assertEquals(ECPStoreyDrift.DriftCase.BRITTLE_STRUCTURAL, brittle.driftCase())
        assertFalse("a brittle structure is not asked the second question", brittle.asksNonStructural)
        assertEquals(
            "the most favourable answer to the second question does not move a brittle structure",
            ECPStoreyDrift.DriftCase.BRITTLE_STRUCTURAL,
            brittle.copy(nonStructuralInterferenceFree = true).driftCase()
        )
        assertEquals(
            ECPStoreyDrift.DriftCase.NON_INTERFERING,
            ECPStoreyDrift.StructureDescription(ECPStoreyDrift.StructuralElements.DUCTILE, true).driftCase()
        )
        assertEquals(
            ECPStoreyDrift.DriftCase.DUCTILE_STRUCTURAL,
            ECPStoreyDrift.StructureDescription(ECPStoreyDrift.StructuralElements.DUCTILE, false).driftCase()
        )
        assertNull("no structural answer, no case", ECPStoreyDrift.StructureDescription().driftCase())
        assertNull(
            "a ductile structure with the second question unanswered has no case either: nothing is defaulted",
            ECPStoreyDrift.StructureDescription(ECPStoreyDrift.StructuralElements.DUCTILE).driftCase()
        )
    }

    @Test
    fun `driftCase_aBrittleStructureCannotTakeTheNonInterferingLimit`() {
        // drv = 24 mm over a 3000 mm storey: 0.0080 h. Under case (ج)'s 0.0100 h, which the page let this building
        // be given while the case was a pick, it passes. Under case (أ)'s 0.0050 h, which the clause gives a
        // structure with brittle non-ductile structural elements, it fails. That is the defect, as a number.
        val chain = ECPStoreyDrift.chain(40.0, 48.0, 200.0, listOf(3.0))!!
        val nu = 0.5
        val description = ECPStoreyDrift.StructureDescription(
            ECPStoreyDrift.StructuralElements.BRITTLE_NON_DUCTILE,
            nonStructuralInterferenceFree = true
        )
        val picked = ECPStoreyDrift.applyLimit(chain, ECPStoreyDrift.DriftCase.NON_INTERFERING, nu)!!
        val pickedRow = ECPStoreyDrift.governingRatio(picked)!!
        assertEquals(24.0, pickedRow.drvMm!!, 1e-9)
        assertEquals(30.0, pickedRow.limitMm!!, 1e-9)
        assertTrue("the least strict limit the clause states passes this building", pickedRow.ratio!! <= 1.0)

        val derived = ECPStoreyDrift.applyLimit(chain, description.driftCase()!!, nu)!!
        val derivedRow = ECPStoreyDrift.governingRatio(derived)!!
        assertEquals(15.0, derivedRow.limitMm!!, 1e-9)
        assertTrue("the clause's own case for this structure fails it", derivedRow.ratio!! > 1.0)
    }

    @Test
    fun `assessStoreyDrift_categoryUnstated_appliesNoLimitAndNamesTheThree`() {
        val engine = ECPSeismic(ct = 0.075, storeys = 5)
        val raw = engine.calculateBaseShear(
            totalWeight = 5000.0, seismicZone = SeismicZone.ZONE_3, soilType = SoilType.C,
            importanceFactor = 1.0, responseModificationFactor = 5.0, buildingHeight = 15.0
        )
        val result = engine.assessStoreyDrift(raw, List(5) { 1000.0 }, List(5) { (it + 1) * 3.0 })
        assertEquals("no category, no limit", 0.0, result.allowableDrift, 0.0)
        assertEquals(0.0, result.maxStoryDrift, 0.0)
        assertFalse("and no verdict on a case nobody chose", result.driftIsSafe)
        assertFalse(result.driftAssessed)
        // The rows still carry the drift, but nothing that reads like a computed limit.
        assertTrue("the drift itself is still there", result.storeyDrifts.all { it.drMm > 0.0 })
        assertTrue("and no row pretends to have a limit", result.storeyDrifts.all { it.ratio == null && it.limitMm == null })
        assertTrue(
            "the note must name the answer that is missing, print all three limits, and say the case is derived",
            result.warningsEn.orEmpty().any {
                it.contains("is incomplete") && it.contains("the structural elements are not stated") &&
                    it.contains("8-30") && it.contains("8-31") && it.contains("8-32") &&
                    it.contains("derived from the description, not chosen")
            }
        )
    }
}
