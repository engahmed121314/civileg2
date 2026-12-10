package com.civileg.app.domain.calculations.ecp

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
        // R in Eq. 8-25 is the Table 8-1 value typed, not the 85% penalty, so with the detailing confirmed the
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
        assertEquals("ds uses the typed Table 8-1 R", 0.7 * 5.0 * result.roofDisplacement,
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
    fun `assessStoreyDrift_fillsDriftsAndLeavesTheVerdictUnearned`() {
        val engine = ECPSeismic(ct = 0.075, storeys = 5)
        val raw = engine.calculateBaseShear(
            totalWeight = 5000.0, seismicZone = SeismicZone.ZONE_3, soilType = SoilType.C,
            importanceFactor = 1.0, responseModificationFactor = 5.0, buildingHeight = 15.0
        )
        val result = engine.assessStoreyDrift(raw, List(5) { 1000.0 }, List(5) { (it + 1) * 3.0 })

        assertEquals(5, result.storeyDrifts.size)
        assertTrue("a drift is now reported", result.maxStoryDrift > 0.0)
        assertEquals("no limit is applied yet", 0.0, result.allowableDrift, 0.0)
        assertEquals(0.0, result.driftRatio, 0.0)
        assertFalse("no limit applied means no pass", result.driftIsSafe)
        assertFalse("and nothing is assessed", result.driftAssessed)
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
        val result = engine.assessStoreyDrift(raw, List(3) { 1000.0 }, listOf(4.0, 7.0, 12.0))
        val rows = result.storeyDrifts
        assertEquals(3, rows.size)
        assertEquals(4.0, rows[0].storeyHeightM, 1e-9)
        assertEquals(3.0, rows[1].storeyHeightM, 1e-9)
        assertEquals(5.0, rows[2].storeyHeightM, 1e-9)
        // The linear shape gives dr / storey height the same for every storey.
        val perMetre = rows.map { it.drMm / it.storeyHeightM }
        assertEquals(perMetre[0], perMetre[1], 1e-9)
        assertEquals(perMetre[0], perMetre[2], 1e-9)
        assertEquals(rows.maxOf { it.drMm }, result.maxStoryDrift, 1e-9)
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
        assertEquals(600.0 * (10.0 / 3.0) / (600.0 * 3000.0), withTheta.rows[0].theta, 1e-12)
        assertEquals(300.0 * (10.0 / 3.0) / (300.0 * 3000.0), withTheta.rows[2].theta, 1e-12)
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
        assertEquals(0.1333, withTheta.rows[0].theta, 1e-3)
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
        assertTrue("theta is filled on every storey", result.storeyDrifts.all { it.theta > 0.0 })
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
}
