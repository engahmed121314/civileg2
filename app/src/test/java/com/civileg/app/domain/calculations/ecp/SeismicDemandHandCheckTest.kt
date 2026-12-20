package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.base.SeismicSpectrumType
import com.civileg.app.domain.calculations.base.SeismicStoreyModel
import com.civileg.app.domain.calculations.base.SeismicZone
import com.civileg.app.domain.calculations.base.SoilType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The seismic page's demand chain pinned to hand numbers, not to the engine's own output.
 *
 * The case, and why this one: 4 storeys at 3.2 m (H = 12.8 m), total weight 6000 kN, zone III, soil class D,
 * spectrum Type (1), importance factor 1.20 (group II) and R = 5.0 with the limited-ductility detailing
 * confirmed, so R is not reduced to 85%.
 *
 * With Ct = 0.075 the period is T1 = 0.075 x 12.8^0.75 = 0.5075 s, which lands on the DESCENDING branch of the
 * design spectrum (TC < T1 <= TD) and satisfies lambda's condition (T1 <= 2 TC and more than two storeys), so
 * the case exercises both the (TC/T) term and the 0.85 reduction. The plateau and the rising branch, where
 * every other case sits, cannot tell a wrong exponent or a swapped TC and TD from a right one.
 *
 * The spectrum constants are the code's: ECP 201-2012 Table 8-3, sub-table Type (1), row Soil Class D gives
 * S = 1.8, TB = 0.10 s, TC = 0.30 s, TD = 1.2 s. Type (1) and not Type (2) because the app defaults to Type (1)
 * for every zone of the Republic, and soil D because it is the class whose TC (0.30 s) puts this building's
 * period on the descending branch at all: the same building on Type (2) soil D has TC = 0.8 s and would sit on
 * the plateau. Table 8-4 gives eta = 1.00 for reinforced concrete, which is what makes the elastic upper bound
 * of 8-4-2-2 exactly R times Sd on this branch.
 */
class SeismicDemandHandCheckTest {

    // The case.
    private val zone = SeismicZone.ZONE_3
    private val soil = SoilType.D
    private val importance = 1.20      // Table 8-9 group II
    private val r = 5.0                // Table 8-A, moment frame with limited ductility
    private val totalWeightKn = 6000.0
    private val nFloors = 4
    private val floorHeightM = 3.2
    private val ct = 0.075

    private fun engine() = ECPSeismic(
        ct = ct,
        storeys = nFloors,
        meetsLimitedDuctilityDetailing = true,
        spectrumType = SeismicSpectrumType.TYPE_1
    )

    private fun sdAt(period: Double) =
        engine().designSpectrumSd(period, zone, soil, importance, r)

    /**
     * The four printed constants, each read back through a period that only that constant decides, so a failure
     * says which one moved instead of only that the demand is off. a_g = 0.15 for zone III (Table 8-2-a).
     */
    @Test
    fun theFourSpectrumConstantsAreThePrintedOnes() {
        // S = 1.8: on the plateau, Sd = a_g I S (2.5/R) = 0.15 x 1.20 x 1.8 x 0.5 = 0.162.
        assertEquals("S (Table 8-3, soil D, Type 1)", 0.162, sdAt(0.20), 1e-12)
        // TB = 0.10: on the rising branch, Sd(0.05) = a_g I S [2/3 + (0.05/0.10)(2.5/R - 2/3)]
        //   = 0.324 x [0.666667 + 0.5 x (-0.166667)] = 0.324 x 0.583333 = 0.189.
        assertEquals("TB (Table 8-3, soil D, Type 1)", 0.189, sdAt(0.05), 1e-12)
        // TC = 0.30: on the descending branch, Sd(0.45) = 0.162 x (0.30/0.45) = 0.108.
        assertEquals("TC (Table 8-3, soil D, Type 1)", 0.108, sdAt(0.45), 1e-12)
        // TD = 1.2: at the end of the descending branch, Sd(1.20) = 0.162 x (0.30/1.20) = 0.0405.
        assertEquals("TD (Table 8-3, soil D, Type 1)", 0.0405, sdAt(1.20), 1e-12)
        // The floor on the last two branches: 0.20 a_g I = 0.20 x 0.15 x 1.20 = 0.036, and Sd(2.40) is under it.
        assertEquals("0.20 a_g I floor (8-11 to 8-14)", 0.036, sdAt(2.40), 1e-12)
    }

    /** T1, Sd at T1 and the base shear, all by hand: Fb = Sd lambda W with Sd in g. */
    @Test
    fun theBaseShearOnTheDescendingBranchIsTheHandNumber() {
        val m = SeismicStoreyModel.derive(totalWeightKn, nFloors, floorHeightM)
        assertEquals(12.8, m.buildingHeightM, 1e-12)

        // T1 = Ct H^0.75 = 0.075 x 12.8^0.75 = 0.507538 s.
        val t1 = ct * Math.pow(12.8, 0.75)
        assertEquals(0.5075382, t1, 1e-7)

        // Sd(T1) = 0.15 x 1.20 x 1.8 x 0.5 x (0.30/0.507538) = 0.09575634 g.
        assertEquals(0.09575634, sdAt(t1), 1e-8)

        // lambda = 0.85: T1 = 0.5075 <= 2 TC = 0.60 and the building has more than two storeys.
        // Fb = 0.09575634 x 0.85 x 6000 = 488.357323 kN.
        val result = engine().calculateBaseShear(
            totalWeight = totalWeightKn,
            seismicZone = zone,
            soilType = soil,
            importanceFactor = importance,
            responseModificationFactor = r,
            buildingHeight = m.buildingHeightM
        )
        assertEquals(0.5075382, result.fundamentalPeriod, 1e-7)
        assertEquals(488.357323, result.baseShear, 1e-5)
    }

    /** Eq. 8-18 on the linear shape: Fi = zi Wi Fb / sum(zj Wj), with equal weights and levels 3.2 to 12.8 m. */
    @Test
    fun theDistributionDownFourStoreysIsTheHandNumber() {
        val m = SeismicStoreyModel.derive(totalWeightKn, nFloors, floorHeightM)
        val base = engine().calculateBaseShear(
            totalWeight = totalWeightKn,
            seismicZone = zone,
            soilType = soil,
            importanceFactor = importance,
            responseModificationFactor = r,
            buildingHeight = m.buildingHeightM
        )
        val forces = engine().distributeSeismicForces(
            baseShear = base.baseShear,
            floorWeights = m.storeyWeightsKn,
            floorHeights = m.levelHeightsM,
            fundamentalPeriod = base.fundamentalPeriod
        )

        // sum(zj Wj) = 1500 x (3.2 + 6.4 + 9.6 + 12.8) = 1500 x 32.0 = 48000 kN.m
        // F1 = 3.2 x 1500 / 48000 x 488.357323 = 0.1 Fb = 48.835732 kN, then 0.2, 0.3 and 0.4 of Fb.
        val expectedForces = listOf(48.835732, 97.671465, 146.507197, 195.342929)
        assertEquals(4, forces.size)
        expectedForces.forEachIndexed { i, expected ->
            assertEquals("F${i + 1}", expected, forces[i].lateralForce, 1e-5)
        }
        assertEquals(base.baseShear, forces.sumOf { it.lateralForce }, 1e-6)

        // Storey shears accumulate downward: V1 = Fb, V2 = 0.9 Fb, V3 = 0.7 Fb, V4 = 0.4 Fb.
        val expectedShears = listOf(488.357323, 439.521591, 341.850126, 195.342929)
        expectedShears.forEachIndexed { i, expected ->
            assertEquals("V${i + 1}", expected, forces[i].storyShear, 1e-5)
        }
    }

    /**
     * The drift demand: dc from the design spectrum, ds = 0.7 R dc (Eq. 8-25), dr as the difference between the
     * average lateral movement above and below the storey (8-7-4) on the linear shape, drv = dr nu against the
     * ductile limit 0.0075 h (Eq. 8-31), with nu = 0.4 from Table 8-10 for importance group II.
     */
    @Test
    fun theDriftDemandThroughDsAndNuIsTheHandNumber() {
        val m = SeismicStoreyModel.derive(totalWeightKn, nFloors, floorHeightM)
        val base = engine().calculateBaseShear(
            totalWeight = totalWeightKn,
            seismicZone = zone,
            soilType = soil,
            importanceFactor = importance,
            responseModificationFactor = r,
            buildingHeight = m.buildingHeightM
        )

        // dc at the roof = Sd g / omega^2, omega = 2 pi / T1 = 12.3796 rad/s: 0.09575634 x 9.81 / 153.25 = 6.1293 mm.
        assertEquals(6.1293, base.roofDisplacement, 1e-3)
        // ds = 0.7 x 5.0 x dc = 3.5 dc = 21.4527 mm, and the elastic upper bound of 8-4-2-2 is R dc = 30.6467 mm
        // (eta = 1.00 for reinforced concrete, Table 8-4), so the bound does not govern: 0.7 R < R.
        assertEquals(21.4527, base.designRoofDisplacementMm, 1e-3)
        assertEquals(30.6467, base.roofElasticDisplacementMm, 1e-3)

        val drift = engine().assessStoreyDrift(
            base = base,
            floorWeightsKn = m.storeyWeightsKn,
            levelHeightsM = m.levelHeightsM,
            // A ductile structure whose non-structural elements are not fixed to avoid interference: case (ب), the
            // 0.0075 h the old DUCTILE value stood for. The limit this test expects does not change.
            structure = ECPStoreyDrift.StructureDescription(
                ECPStoreyDrift.StructuralElements.DUCTILE,
                nonStructuralInterferenceFree = false
            )
        )

        // On the linear shape every storey moves ds/H x h = 21.4527 x 3.2/12.8 = 5.36318 mm relative to the one
        // below it, and nu = 0.4 for group II, so drv = 2.145272 mm against 0.0075 x 3200 = 24.0 mm.
        assertEquals(4, drift.storeyDrifts.size)
        drift.storeyDrifts.forEach { row ->
            assertEquals("dr at storey ${row.storey}", 5.36318, row.drMm, 1e-4)
            assertNotNull("nu at storey ${row.storey}", row.nu)
            assertEquals("nu at storey ${row.storey}", 0.4, row.nu!!, 1e-12)
            assertEquals("drv at storey ${row.storey}", 2.145272, row.drvMm!!, 1e-5)
            assertEquals("limit at storey ${row.storey}", 24.0, row.limitMm!!, 1e-9)
            assertEquals("ratio at storey ${row.storey}", 0.089386, row.ratio!!, 1e-5)
        }
        assertEquals(24.0, drift.allowableDrift, 1e-9)
        assertTrue("drv is inside the ductile limit on this case", drift.driftIsSafe)
    }

    /**
     * The P-Delta coefficient of Eq. 8-29, theta = Ptot dr / (Vtot h), on the same case: Ptot at storey 1 is the
     * whole 6000 kN, at storey 2 the 4500 kN above it, and so on, against the storey shear V1 = 488.357 kN.
     */
    @Test
    fun thePDeltaThetaOfTheSameCaseIsTheHandNumber() {
        val m = SeismicStoreyModel.derive(totalWeightKn, nFloors, floorHeightM)
        val base = engine().calculateBaseShear(
            totalWeight = totalWeightKn,
            seismicZone = zone,
            soilType = soil,
            importanceFactor = importance,
            responseModificationFactor = r,
            buildingHeight = m.buildingHeightM
        )
        val forces = engine().distributeSeismicForces(
            baseShear = base.baseShear,
            floorWeights = m.storeyWeightsKn,
            floorHeights = m.levelHeightsM,
            fundamentalPeriod = base.fundamentalPeriod
        )
        val drift = engine().assessStoreyDrift(
            base = base,
            floorWeightsKn = m.storeyWeightsKn,
            levelHeightsM = m.levelHeightsM,
            // A ductile structure whose non-structural elements are not fixed to avoid interference: case (ب), the
            // 0.0075 h the old DUCTILE value stood for. The limit this test expects does not change.
            structure = ECPStoreyDrift.StructureDescription(
                ECPStoreyDrift.StructuralElements.DUCTILE,
                nonStructuralInterferenceFree = false
            )
        )
        val chain = ECPStoreyDrift.chain(
            roofDcMm = base.roofDisplacement,
            roofDsUncappedMm = base.designRoofDisplacementMm,
            roofElasticMm = base.roofElasticDisplacementMm,
            levelHeightsM = m.levelHeightsM
        )
        assertNotNull(chain)
        val withTheta = ECPStoreyDrift.stability(chain!!, m.storeyWeightsKn, forces.map { it.storyShear })
        assertNotNull("the stability pass must run on a chain with shears", withTheta)

        // theta_1 = 6000 x 0.00536318 / (488.357323 x 3.2) = 0.020591, the largest of the four: below 0.10, the
        // band where 8-8-2-2 says P-Delta may be neglected.
        val expected = listOf(0.020591, 0.017160, 0.014708, 0.012870)
        val rows = withTheta!!.rows
        assertEquals(4, rows.size)
        expected.forEachIndexed { i, value ->
            assertNotNull("theta at storey ${i + 1}", rows[i].theta)
            assertEquals("theta at storey ${i + 1}", value, rows[i].theta!!, 1e-5)
        }
        assertEquals(ECPStoreyDrift.ThetaBand.NEGLIGIBLE, ECPStoreyDrift.band(rows.first().theta!!))
        assertEquals(4, drift.storeyDrifts.size)
    }

    /**
     * The 0.20 a_g gamma_I floor of 8-4-2-5, hand-numbered, and the page saying when it governs.
     *
     * Case: 20 storeys at 3.0 m, H = 60.0 m, W = 6000 kN, zone III (a_g = 0.15), soil D, Type (1), I = 1.00 and
     * R = 5.0 with the detailing confirmed. T1 = 0.075 x 60^0.75 = 1.6168 s, past TD = 1.2 s, so the fourth branch
     * applies: Sd = 0.15 x 1.00 x 1.8 x 0.5 x (0.30 x 1.2 / 1.6168^2) = 0.018591 g. The floor is
     * 0.20 x 0.15 x 1.00 = 0.030000 g, so the floor governs. lambda = 1.00 because T1 > 2 TC = 0.60 s, so
     * Fb = 0.030000 x 1.00 x 6000 = 180.000 kN - a round number precisely because the floor, not the spectrum,
     * decides it. The print puts no other minimum under the base shear: 8-7-3-2-2 gives Eq. 8-16 and nothing more.
     */
    @Test
    fun theDesignSpectrumFloorGovernsALongPeriodBaseShearAndTheResultSaysSo() {
        val e = ECPSeismic(
            ct = 0.075, storeys = 20, meetsLimitedDuctilityDetailing = true,
            spectrumType = SeismicSpectrumType.TYPE_1
        )
        val r = e.calculateBaseShear(
            totalWeight = 6000.0, seismicZone = SeismicZone.ZONE_3, soilType = SoilType.D,
            importanceFactor = 1.0, responseModificationFactor = 5.0, buildingHeight = 60.0
        )
        assertEquals("T1 = 0.075 x 60^0.75", 1.6168, r.fundamentalPeriod, 1e-4)
        // The spectrum value the floor replaced, from the fourth branch, and the floor itself.
        val spectral = 0.15 * 1.0 * 1.8 * 0.5 * (0.30 * 1.2 / (r.fundamentalPeriod * r.fundamentalPeriod))
        assertEquals(0.018591, spectral, 1e-5)
        assertEquals("0.20 a_g gamma_I", 0.030, 0.2 * 0.15 * 1.0, 1e-12)
        assertEquals("Fb = floor x lambda x W", 180.0, r.baseShear, 1e-6)
        assertTrue("the spectrum's own value would have given less", 0.030 * 6000.0 > spectral * 6000.0)

        // The floor reaches the drift figures too: dc = Sd g / omega squared with the RAISED Sd, so a note that
        // stopped at the base shear would leave a reader unsure which numbers it covers.
        val omega = 2.0 * Math.PI / r.fundamentalPeriod
        assertEquals("dc from the raised Sd", 0.030 * 9.81 / (omega * omega) * 1000.0, r.roofDisplacement, 1e-6)

        val note = r.governingWarningsEn.orEmpty().joinToString(" ")
        assertTrue("the floor is named as governing", note.contains("floor of 8-4-2-5 governs"))
        assertTrue("the note says it reaches dc, ds and the drifts", note.contains("roof displacement estimate dc"))
        assertTrue("its value is on the result", note.contains("0.03000"))
        assertTrue("the equations that carry it are named", note.contains("8-13 and 8-14"))

        // And a case that stays above the floor carries no such note, so the sentence means something.
        val short = ECPSeismic(
            ct = 0.075, storeys = 4, meetsLimitedDuctilityDetailing = true,
            spectrumType = SeismicSpectrumType.TYPE_1
        ).calculateBaseShear(
            totalWeight = 6000.0, seismicZone = SeismicZone.ZONE_3, soilType = SoilType.D,
            importanceFactor = 1.20, responseModificationFactor = 5.0, buildingHeight = 12.8
        )
        assertFalse(
            "no floor note when the spectrum is above the floor",
            short.governingWarningsEn.orEmpty().joinToString(" ").contains("floor of 8-4-2-5 governs")
        )
    }

    /**
     * The elastic upper bound on ds of 8-7-4 item 1 cannot govern for any system in Table 8-4, and
     * that is a property of the code's own arithmetic, not a defect in the app.
     *
     * The print defines dc on the DESIGN spectrum (8-4-2-5) and then caps ds = 0.7 R dc at the displacement from
     * the ELASTIC spectrum (8-4-2-2). The two spectra differ by exactly R eta: Sd carries 2.5/R and no eta, Se
     * carries 2.5 eta and no R. So the cap is met whenever 0.7 R dc <= R eta dc, which reduces to 0.7 <= eta, and
     * Table 8-4's smallest eta is 0.95. With R taken at 85% the test is 0.7 <= 0.85 eta, which needs eta < 0.824
     * and is equally unreachable. The check stays because the code prints it; what this pin stops is anyone
     * reading a sheet line about the bound as a check that fired, or "fixing" the cap by moving a factor.
     */
    @Test
    fun theElasticUpperBoundOnDsCannotGovernForAnySystemInTableEightFour() {
        for (system in com.civileg.app.domain.calculations.base.SeismicStructuralSystem.entries) {
            for (detailing in listOf(true, false)) {
                val e = ECPSeismic(
                    ct = ct,
                    storeys = nFloors,
                    meetsLimitedDuctilityDetailing = detailing,
                    spectrumType = SeismicSpectrumType.TYPE_1,
                    structuralSystem = system
                )
                val base = e.calculateBaseShear(
                    totalWeight = totalWeightKn,
                    seismicZone = zone,
                    soilType = soil,
                    importanceFactor = importance,
                    responseModificationFactor = r,
                    buildingHeight = 12.8
                )
                assertTrue(
                    "${system.name} eta=${system.eta} detailing=$detailing: 0.7 R dc " +
                        "(${base.designRoofDisplacementMm} mm) must stay under the elastic bound " +
                        "(${base.roofElasticDisplacementMm} mm)",
                    base.designRoofDisplacementMm < base.roofElasticDisplacementMm
                )
            }
        }
    }
}
