package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.base.*
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

/**
 * Unit tests for ECPSeismic — ECP 201-2012 seismic design engine.
 * Covers base shear, response spectrum, force distribution,
 * InputGuard validation, and edge cases.
 * Golden vectors from ECP 201-2012 worked examples:
 * worked example (Fb = 960.85 kN) and the lambda rule.
 */
class ECPSeismicTest {

    private lateinit var seismic: ECPSeismic

    @Before
    fun setup() {
        // The reference example behind the golden vectors is a frame that meets the limited-ductility
        // detailing of ECP 203-2025 clause 6-8-2-2, so its R stands; the 85% reduction of clause 6-8-2-1
        // is exercised in Ecp2025ResponseModificationTest.
        seismic = ECPSeismic(meetsLimitedDuctilityDetailing = true)
    }

    // ═══════════════════════════════════════════════════════════════
    // 1. Happy path — base shear
    // ═══════════════════════════════════════════════════════════════

    @Test
    fun `calculateBaseShear_validInputs_producesResult`() {
        val result = seismic.calculateBaseShear(
            10000.0, SeismicZone.ZONE_3, SoilType.C, 1.0, 5.0, 30.0
        )
        assertNotNull(result)
        assertTrue("Base shear > 0", result.baseShear > 0)
    }

    @Test
    fun `calculateBaseShear_zoneFactorIsSet`() {
        val result = seismic.calculateBaseShear(
            10000.0, SeismicZone.ZONE_3, SoilType.C, 1.0, 5.0, 30.0
        )
        assertEquals(0.15, result.zoneFactor, 0.001) // Zone 3 = 0.15
    }

    @Test
    fun `calculateBaseShear_soilFactorIsSet`() {
        val result = seismic.calculateBaseShear(
            10000.0, SeismicZone.ZONE_3, SoilType.C, 1.0, 5.0, 30.0
        )
        assertEquals(1.5, result.soilFactor, 0.001) // Soil C = 1.5
    }

    @Test
    fun `calculateBaseShear_importanceFactorIsPreserved`() {
        val result = seismic.calculateBaseShear(
            10000.0, SeismicZone.ZONE_3, SoilType.C, 1.2, 5.0, 30.0
        )
        assertEquals(1.2, result.importanceFactor, 0.001)
    }

    @Test
    fun `calculateBaseShear_responseModificationIsPreserved`() {
        val result = seismic.calculateBaseShear(
            10000.0, SeismicZone.ZONE_3, SoilType.C, 1.0, 5.0, 30.0
        )
        assertEquals(5.0, result.responseModification, 0.001)
    }

    @Test
    fun `calculateBaseShear_proportionalToWeight`() {
        val light = seismic.calculateBaseShear(
            5000.0, SeismicZone.ZONE_3, SoilType.C, 1.0, 5.0, 30.0
        )
        val heavy = seismic.calculateBaseShear(
            20000.0, SeismicZone.ZONE_3, SoilType.C, 1.0, 5.0, 30.0
        )
        val ratio = heavy.baseShear / light.baseShear
        assertEquals(4.0, ratio, 0.1) // 20000/5000 = 4
    }

    @Test
    fun `calculateBaseShear_higherZone_largerShear`() {
        val zone1 = seismic.calculateBaseShear(
            10000.0, SeismicZone.ZONE_1, SoilType.C, 1.0, 5.0, 30.0
        )
        val zone5 = seismic.calculateBaseShear(
            10000.0, SeismicZone.ZONE_5, SoilType.C, 1.0, 5.0, 30.0
        )
        assertTrue("Higher zone → larger base shear", zone5.baseShear > zone1.baseShear)
    }

    @Test
    fun `calculateBaseShear_softSoil_largerShear`() {
        val rock = seismic.calculateBaseShear(
            10000.0, SeismicZone.ZONE_3, SoilType.A, 1.0, 5.0, 30.0
        )
        val soft = seismic.calculateBaseShear(
            10000.0, SeismicZone.ZONE_3, SoilType.D, 1.0, 5.0, 30.0
        )
        assertTrue("Soft soil → larger base shear", soft.baseShear >= rock.baseShear)
    }

    @Test
    fun `calculateBaseShear_spectrumFloorApplies`() {
        // No arbitrary 2%-of-weight rule: the only floor is the Eq. 8-13 spectrum
        // floor Sd >= 0.2 x ag x gammaI. For Zone 1 (ag=0.10) that floor is 0.02g,
        // which for T1 in the descending branch is what governs here.
        val result = seismic.calculateBaseShear(
            10000.0, SeismicZone.ZONE_1, SoilType.A, 1.0, 5.0, 30.0
        )
        assertEquals(0.02 * 10000.0, result.baseShear, 1.0)
    }

    @Test
    fun `calculateBaseShear_codeReferenceIsSet`() {
        val result = seismic.calculateBaseShear(
            10000.0, SeismicZone.ZONE_3, SoilType.C, 1.0, 5.0, 30.0
        )
        assertTrue("Code reference should be set", result.codeReference.isNotEmpty())
    }

    // ═══════════════════════════════════════════════════════════════
    // 2. Response spectrum
    // ═══════════════════════════════════════════════════════════════

    @Test
    fun `getResponseSpectrum_validInputs_producesResult`() {
        val result = seismic.getResponseSpectrum(0.5, 0.05, SoilType.C, 0.15, 1.0)
        assertNotNull(result)
        assertTrue("Spectral acceleration > 0", result.spectralAcceleration > 0)
    }

    @Test
    fun `getResponseSpectrum_shortPeriod_highAcceleration`() {
        val shortT = seismic.getResponseSpectrum(0.1, 0.05, SoilType.C, 0.15, 1.0)
        val longT = seismic.getResponseSpectrum(2.0, 0.05, SoilType.C, 0.15, 1.0)
        assertTrue("Short period should have higher acceleration", shortT.spectralAcceleration >= longT.spectralAcceleration)
    }

    @Test
    fun `elasticSpectrum_takesEtaFromTable84ByStructuralSystem`() {
        // ECP 201 Table 8-4 gives eta by structural system: reinforced concrete 1.00, welded steel 1.20,
        // reinforced masonry walls 0.95. T = 0.20 s is between TB (0.10) and TC (0.25) on soil C, so
        // Se = 2.5 ag I S eta (Eq. 8-3).
        fun se(system: SeismicStructuralSystem) =
            ECPSeismic(structuralSystem = system)
                .getResponseSpectrum(0.2, 0.05, SoilType.C, 0.15, 1.0).spectralAcceleration
        assertEquals(2.5 * 0.15 * 1.0 * 1.5 * 1.00, se(SeismicStructuralSystem.REINFORCED_CONCRETE), 1e-9)
        assertEquals(2.5 * 0.15 * 1.0 * 1.5 * 1.20, se(SeismicStructuralSystem.WELDED_STEEL), 1e-9)
        assertEquals(2.5 * 0.15 * 1.0 * 1.5 * 0.95, se(SeismicStructuralSystem.REINFORCED_MASONRY_WALLS), 1e-9)
    }

    @Test
    fun `elasticSpectrum_dampingRatioNoLongerChoosesTheFactor`() {
        // The Eurocode 8 damping expression sqrt(10/(5+100 zeta)) that used to sit in this function is not in
        // ECP 201. The damping ratio is reported on the value; it does not scale the spectrum.
        val lowDamp = seismic.getResponseSpectrum(0.2, 0.02, SoilType.C, 0.15, 1.0)
        val highDamp = seismic.getResponseSpectrum(0.2, 0.20, SoilType.C, 0.15, 1.0)
        assertEquals(lowDamp.spectralAcceleration, highDamp.spectralAcceleration, 1e-12)
        assertEquals(0.05, seismic.getResponseSpectrum(0.2, 0.05, SoilType.C, 0.15, 1.0).dampingRatio, 1e-12)
    }

    @Test
    fun `table84_holdsTheFiveRowsOfTheCode`() {
        // ECP 201 Table 8-4, read 2026-12-10: eta for the horizontal elastic spectrum, eta_v for the vertical one.
        assertEquals(5, SeismicStructuralSystem.entries.size)
        assertEquals(1.20, SeismicStructuralSystem.WELDED_STEEL.eta, 1e-9)
        assertEquals(1.00, SeismicStructuralSystem.WELDED_STEEL.etaV, 1e-9)
        assertEquals(1.05, SeismicStructuralSystem.RIVETED_BOLTED_STEEL.eta, 1e-9)
        assertEquals(0.75, SeismicStructuralSystem.RIVETED_BOLTED_STEEL.etaV, 1e-9)
        assertEquals(1.00, SeismicStructuralSystem.REINFORCED_CONCRETE.eta, 1e-9)
        assertEquals(0.70, SeismicStructuralSystem.REINFORCED_CONCRETE.etaV, 1e-9)
        assertEquals(1.05, SeismicStructuralSystem.PRESTRESSED_CONCRETE.eta, 1e-9)
        assertEquals(0.75, SeismicStructuralSystem.PRESTRESSED_CONCRETE.etaV, 1e-9)
        assertEquals(0.95, SeismicStructuralSystem.REINFORCED_MASONRY_WALLS.eta, 1e-9)
        assertEquals(0.65, SeismicStructuralSystem.REINFORCED_MASONRY_WALLS.etaV, 1e-9)
    }

    // ═══════════════════════════════════════════════════════════════
    // 3. Force distribution
    // ═══════════════════════════════════════════════════════════════

    @Test
    fun `distributeSeismicForces_validInputs_producesResults`() {
        val weights = listOf(2000.0, 2000.0, 1500.0, 1000.0)
        val heights = listOf(3.0, 6.0, 9.0, 12.0)
        val results = seismic.distributeSeismicForces(500.0, weights, heights)
        assertEquals(4, results.size)
    }

    @Test
    fun `distributeSeismicForces_sumOfForcesEqualsBaseShear`() {
        val weights = listOf(2000.0, 2000.0, 1500.0, 1000.0)
        val heights = listOf(3.0, 6.0, 9.0, 12.0)
        val baseShear = 500.0
        val results = seismic.distributeSeismicForces(baseShear, weights, heights)
        val sumForces = results.sumOf { it.lateralForce }
        assertEquals(baseShear, sumForces, 0.1)
    }

    @Test
    fun `distributeSeismicForces_topFloorLargestForce`() {
        val weights = listOf(2000.0, 2000.0, 2000.0, 2000.0)
        val heights = listOf(3.0, 6.0, 9.0, 12.0)
        val results = seismic.distributeSeismicForces(500.0, weights, heights)
        // For equal weights, the top floor (highest) should get the largest force
        val topForce = results.last().lateralForce
        val bottomForce = results.first().lateralForce
        assertTrue("Top floor should have larger force", topForce >= bottomForce)
    }

    @Test
    fun `distributeSeismicForces_storyShearDecreasesUpward`() {
        val weights = listOf(2000.0, 2000.0, 2000.0, 2000.0)
        val heights = listOf(3.0, 6.0, 9.0, 12.0)
        val results = seismic.distributeSeismicForces(500.0, weights, heights)
        // Story shear at base should equal base shear, then decrease going up
        val baseStoryShear = results.first().storyShear
        val topStoryShear = results.last().storyShear
        assertTrue("Base story shear >= top story shear", baseStoryShear >= topStoryShear)
    }

    @Test
    fun `distributeSeismicForces_emptyLists_returnsEmpty`() {
        val results = seismic.distributeSeismicForces(500.0, emptyList(), emptyList())
        assertTrue("Should return empty for empty inputs", results.isEmpty())
    }

    @Test
    fun `distributeSeismicForces_mismatchedSizes_returnsEmpty`() {
        val results = seismic.distributeSeismicForces(
            500.0, listOf(2000.0, 2000.0), listOf(3.0)
        )
        assertTrue("Should return empty for mismatched sizes", results.isEmpty())
    }

    // ═══════════════════════════════════════════════════════════════
    // 4. Zone and soil information
    // ═══════════════════════════════════════════════════════════════

    @Test
    fun `getCodeName_returnsECP`() {
        assertEquals(DesignCode.ECP, seismic.getCodeName())
    }

    @Test
    fun `getSeismicZones_returnsAllZones`() {
        val zones = seismic.getSeismicZones()
        assertEquals(6, zones.size)
    }

    @Test
    fun `getZoneFactors_returnsAllFactors`() {
        // ECP 201 Table 8-2(أ) (ECP 201-2012): six zones incl. 5A/5B
        val factors = seismic.getZoneFactors()
        assertEquals(6, factors.size)
        assertEquals(0.10, factors[SeismicZone.ZONE_1]!!, 1e-9)
        assertEquals(0.125, factors[SeismicZone.ZONE_2]!!, 1e-9)
        assertEquals(0.15, factors[SeismicZone.ZONE_3]!!, 1e-9)
        assertEquals(0.20, factors[SeismicZone.ZONE_4]!!, 1e-9)
        assertEquals(0.25, factors[SeismicZone.ZONE_5]!!, 1e-9)
        assertEquals(0.30, factors[SeismicZone.ZONE_5B]!!, 1e-9)
    }

    @Test
    fun `getSoilFactors_returnsAllTypes`() {
        // ECP 201 Table 8-3, Type (1) spectrum: subsoil classes A to E (read 2026-12-10)
        val factors = seismic.getSoilFactors()
        assertEquals(5, factors.size)
        assertEquals(1.00, factors[SoilType.A]!!, 1e-9)
        assertEquals(1.35, factors[SoilType.B]!!, 1e-9)
        assertEquals(1.50, factors[SoilType.C]!!, 1e-9)
        assertEquals(1.80, factors[SoilType.D]!!, 1e-9)
        assertEquals(1.60, factors[SoilType.E]!!, 1e-9)
    }

    @Test
    fun `table84_dampingFactorsAndWhereEtaActuallyEntersTheResult`() {
        // ECP 201 Table 8-4 (eta and eta_v by structural system) is attached to the ELASTIC spectra: eta to the
        // horizontal Se (Eqs. 8-2 to 8-5) and eta_v to the vertical Sve (8-4-2-3, Eqs. 8-6 to 8-9). The base shear
        // comes from the design spectrum Sd (Eqs. 8-11 to 8-14), which carries no damping factor - but the page DOES
        // compute Se, at the elastic upper bound on ds, so the note has to say eta enters there and not claim the
        // factor is unused. This test pins the corrected sentence: the three quantities that exclude eta, the one
        // number that carries it, and the reason it cannot change ds.
        val result = ECPSeismic(ct = 0.075, storeys = 5, meetsLimitedDuctilityDetailing = false)
            .calculateBaseShear(5000.0, SeismicZone.ZONE_3, SoilType.C, 1.0, 5.0, 15.0)
        val note = result.warningsEn.orEmpty().joinToString(" ")
        assertTrue("names the table", note.contains("Table 8-4"))
        assertTrue("names the design-spectrum equations", note.contains("8-11 to 8-14"))
        assertTrue("says the design spectrum carries no damping factor", note.contains("no damping factor"))
        assertTrue("names the elastic horizontal equations", note.contains("8-2 to 8-5"))
        assertTrue("names the vertical equations", note.contains("8-6 to 8-9"))
        assertTrue("says eta enters the elastic bound on ds", note.contains("elastic upper bound"))
        assertTrue("names eta's value for this system", note.contains("eta = 1.00"))
        assertTrue("says the bound cannot govern", note.contains("cannot govern"))
        assertTrue("says Sve and eta_v are not computed", note.contains("are not computed"))
        assertFalse(
            "does not claim the page computes no elastic spectrum, because it computes Se",
            note.contains("neither elastic spectrum")
        )
        assertFalse("no verdict word", note.contains("safe") || note.contains("allowed"))
        // Nothing about the numbers changes: the same building on the design spectrum gives the same V.
        assertEquals(289.410246, result.baseShear, 0.001)
    }

    @Test
    fun `theElasticBoundTheNoteDescribesIsTheOneTheEngineApplies`() {
        // The note now says eta enters the elastic bound on ds. That is only true if the bound is computed from Se
        // with the system's eta, so the claim is pinned to the arithmetic rather than to the wording: welded steel
        // (eta 1.20) must give a bound 1.20 times the reinforced concrete one on the same building.
        fun boundFor(system: SeismicStructuralSystem): Double = ECPSeismic(
            ct = 0.075, storeys = 5, meetsLimitedDuctilityDetailing = false,
            spectrumType = SeismicSpectrumType.TYPE_1, structuralSystem = system
        ).calculateBaseShear(5000.0, SeismicZone.ZONE_3, SoilType.C, 1.0, 5.0, 15.0).roofElasticDisplacementMm

        val rc = boundFor(SeismicStructuralSystem.REINFORCED_CONCRETE)
        val steel = boundFor(SeismicStructuralSystem.WELDED_STEEL)
        assertEquals(1.20, steel / rc, 1e-9)
    }

    @Test
    fun `annexB1_heightLimit_isStatedAbove60mAndNoReplacementPeriodIsInvented`() {
        // ECP 201 Annex 8-B Eq. B-1 is stated for structures up to 60.0 m. Above that the page says so; it does
        // not substitute another period.
        val tall = ECPSeismic(ct = 0.075, storeys = 25, meetsLimitedDuctilityDetailing = false)
            .calculateBaseShear(25000.0, SeismicZone.ZONE_3, SoilType.C, 1.0, 5.0, 75.0)
        val tallNote = tall.governingWarningsEn.orEmpty().joinToString(" ")
        assertTrue("names the limit", tallNote.contains("up to 60.0 m"))
        assertTrue("names the height", tallNote.contains("H = 75.0 m"))
        assertTrue("names the alternative routes", tallNote.contains("Rayleigh"))
        assertFalse("no verdict", tallNote.contains("safe") || tallNote.contains("not allowed"))
        // The period is still B-1 itself: no replacement was invented.
        assertEquals(0.075 * Math.pow(75.0, 0.75), tall.fundamentalPeriod, 1e-9)

        // At 60.0 m the note is absent: the limit is inclusive.
        val atLimit = ECPSeismic(ct = 0.075, storeys = 20, meetsLimitedDuctilityDetailing = false)
            .calculateBaseShear(20000.0, SeismicZone.ZONE_3, SoilType.C, 1.0, 5.0, 60.0)
        assertFalse(atLimit.governingWarningsEn.orEmpty().joinToString(" ").contains("up to 60.0 m"))
    }

    @Test
    fun `type2_usesItsOwnTableColumnAndCarriesTheType`() {
        // Table 8-3 Type (2), soil C: S = 1.15, TB = 0.20, TC = 0.60, TD = 2.00.
        // Same building as the Type (1) vector: T1 = 0.5716 s, between TB and TC, so
        //   Sd(T1) = 0.15 x 1.0 x 1.15 x (2.5/4.25) = 0.10147 g
        //   lambda = 0.85 because T1 <= 2 TC = 1.20 s and the building has more than two storeys
        //   V = 0.10147 x 0.85 x 5000 = 431.25 kN
        val type2 = ECPSeismic(ct = 0.075, storeys = 5, meetsLimitedDuctilityDetailing = false,
            spectrumType = SeismicSpectrumType.TYPE_2)
            .calculateBaseShear(5000.0, SeismicZone.ZONE_3, SoilType.C, 1.0, 5.0, 15.0)
        assertEquals(SeismicSpectrumType.TYPE_2, type2.spectrumType)
        assertEquals(1.15, type2.soilFactor, 1e-9)
        assertEquals(431.25, type2.baseShear, 0.5)

        // The same building on Type (1) is a different structure, not a rounding difference.
        val type1 = ECPSeismic(ct = 0.075, storeys = 5, meetsLimitedDuctilityDetailing = false)
            .calculateBaseShear(5000.0, SeismicZone.ZONE_3, SoilType.C, 1.0, 5.0, 15.0)
        assertEquals(SeismicSpectrumType.TYPE_1, type1.spectrumType)
        assertEquals(1.50, type1.soilFactor, 1e-9)
        assertEquals(289.41, type1.baseShear, 0.5)
    }

    @Test
    fun `theTwoSpectraAtTheWorkedPoint_theSecondIs53PerCentHigher`() {
        // ECP 201 8-4-2-1 item 3: on the coastal strip within 40 km of the Mediterranean the structure is designed
        // on both spectra, and the two do not agree. Worked point: soil C, T = 0.50 s, ag = 0.15 g (zone 3),
        // I = 1.0, R = 5.0.
        //   Type (1) soil C: S = 1.50, TB = 0.10, TC = 0.25 -> TC < T <= TD,
        //     Sd = 0.15 x 1.50 x (2.5/5) x (0.25/0.50) = 0.05625 g
        //   Type (2) soil C: S = 1.15, TB = 0.20, TC = 0.60 -> TB < T <= TC,
        //     Sd = 0.15 x 1.15 x (2.5/5) = 0.08625 g
        val type1 = ECPSeismic(spectrumType = SeismicSpectrumType.TYPE_1)
        val type2 = ECPSeismic(spectrumType = SeismicSpectrumType.TYPE_2)
        val sd1 = type1.designSpectrumSd(0.5, SeismicZone.ZONE_3, SoilType.C, 1.0, 5.0)
        val sd2 = type2.designSpectrumSd(0.5, SeismicZone.ZONE_3, SoilType.C, 1.0, 5.0)
        assertEquals(0.05625, sd1, 1e-9)
        assertEquals(0.08625, sd2, 1e-9)
        // 53 per cent higher: the whole reason the choice cannot sit on a default nobody stated.
        assertEquals(1.5333, sd2 / sd1, 1e-3)
        assertEquals(53.3, (sd2 / sd1 - 1.0) * 100.0, 0.05)
    }

    @Test
    fun `redSeaCoast_theItem4FloorRaisesAgTo015`() {
        // ECP 201 8-4-2-1 item 4: on the Red Sea coast south of Safaga within 40 km, ag is not less than 0.15 g.
        // Zone 1's own ag is 0.10 g; with the site stated on that coast the run is computed at 0.15 g.
        val plain = ECPSeismic(storeys = 5)
            .calculateBaseShear(5000.0, SeismicZone.ZONE_1, SoilType.C, 1.0, 5.0, 15.0)
        val coastEngine = ECPSeismic(storeys = 5, redSeaCoast = true)
        val coast = coastEngine
            .calculateBaseShear(5000.0, SeismicZone.ZONE_1, SoilType.C, 1.0, 5.0, 15.0)
        assertEquals(0.10, plain.zoneFactor, 1e-9)
        assertFalse(plain.redSeaCoastFloorApplied)
        assertEquals(0.15, coast.zoneFactor, 1e-9)
        assertTrue(coast.redSeaCoastFloorApplied)
        // The floor is the only difference: the coast's base shear is the one a zone-3 site gets.
        val zone3 = ECPSeismic(storeys = 5)
            .calculateBaseShear(5000.0, SeismicZone.ZONE_3, SoilType.C, 1.0, 5.0, 15.0)
        assertEquals(zone3.baseShear, coast.baseShear, 1e-9)
        assertEquals(1.5, coast.baseShear / plain.baseShear, 1e-9)
        // Said where the base shear is, with both accelerations and the item that floors it.
        val governing = coast.governingWarningsEn.orEmpty().joinToString(" ")
        assertTrue("names the clause", governing.contains("8-4-2-1"))
        assertTrue("names the item", governing.contains("item 4"))
        assertTrue("names the zone's ag", governing.contains("0.100 g"))
        assertTrue("names the floored ag", governing.contains("0.150 g"))
        // The spectrum the page plots is on the same ag as the base shear.
        assertEquals(0.05625, coastEngine.designSpectrumSd(0.5, SeismicZone.ZONE_1, SoilType.C, 1.0, 5.0), 1e-9)
        // The label the page, the sheet and the PDF print comes from the result, and it says which zone, which ag,
        // and that the floor produced it.
        assertEquals("Zone 1 - Low  (ag = 0.150g, floor of 8-4-2-1 item 4)", coast.zoneAndAgLabel)
        assertEquals("Zone 1 - Low  (ag = 0.100g)", plain.zoneAndAgLabel)
        // A zone already at or above the floor keeps its own ag, and no floor is claimed.
        val zone4 = ECPSeismic(storeys = 5, redSeaCoast = true)
            .calculateBaseShear(5000.0, SeismicZone.ZONE_4, SoilType.C, 1.0, 5.0, 15.0)
        assertEquals(0.20, zone4.zoneFactor, 1e-9)
        assertFalse(zone4.redSeaCoastFloorApplied)
        assertFalse(zone4.governingWarningsEn.orEmpty().joinToString(" ").contains("8-4-2-1"))
    }

    @Test
    fun `everySoilClass_thePageOffersHasAnEcp201TableRow`() {
        // The page offers all five classes on the ECP lane, so the engine must hold a Table 8-3 row for each one:
        // a class with no row would come back as a refusal built on a table this code does not have.
        assertEquals(SoilType.entries.toSet(), seismic.getSoilFactors().keys)
    }

    @Test
    fun `classE_computesFromTheTableRowInsteadOfRefusing`() {
        // Class E (soft soil), Table 8-3 Type (1): S = 1.60, TB = 0.05, TC = 0.25, TD = 1.20.
        // Hand calculation, 5 storeys x 3.0 m (H = 15.0 m), W = 5000 kN, Zone 3 (ag = 0.15 g), I = 1.0,
        // R typed 5.00 with the limited-ductility detailing unconfirmed (6-8-2-1 -> R = 4.25), Ct = 0.075:
        //   T1 = 0.075 x 15^0.75                        = 0.5716 s
        //   Sd(T1) = 0.15 x 1.0 x 1.60 x (2.5/4.25) x (0.25/0.5716) = 0.06174 g   (TC < T1 <= TD)
        //   lambda = 1.00 because T1 > 2 TC = 0.50 s
        //   V = 0.06174 x 1.00 x 5000                  = 308.70 kN
        val engine = ECPSeismic(ct = 0.075, storeys = 5, meetsLimitedDuctilityDetailing = false)
        val result = engine.calculateBaseShear(
            totalWeight = 5000.0,
            seismicZone = SeismicZone.ZONE_3,
            soilType = SoilType.E,
            importanceFactor = 1.0,
            responseModificationFactor = 5.0,
            buildingHeight = 15.0
        )
        assertEquals(1.60, result.soilFactor, 1e-9)
        assertEquals(4.25, result.responseModification, 1e-9)
        assertEquals(0.5716, result.fundamentalPeriod, 1e-3)
        assertEquals(0.06174, engine.designSpectrumSd(0.571649, SeismicZone.ZONE_3, SoilType.E, 1.0, 4.25), 1e-5)
        assertEquals(308.70, result.baseShear, 0.5)
    }

    // ═══════════════════════════════════════════════════════════════
    // 5. InputGuard validation
    // ═══════════════════════════════════════════════════════════════

    @Test(expected = IllegalArgumentException::class)
    fun `calculateBaseShear_throwsForZeroWeight`() {
        seismic.calculateBaseShear(0.0, SeismicZone.ZONE_3, SoilType.C, 1.0, 5.0, 30.0)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `calculateBaseShear_throwsForNegativeWeight`() {
        seismic.calculateBaseShear(-10000.0, SeismicZone.ZONE_3, SoilType.C, 1.0, 5.0, 30.0)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `calculateBaseShear_throwsForZeroImportanceFactor`() {
        seismic.calculateBaseShear(10000.0, SeismicZone.ZONE_3, SoilType.C, 0.0, 5.0, 30.0)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `calculateBaseShear_throwsForZeroResponseModification`() {
        seismic.calculateBaseShear(10000.0, SeismicZone.ZONE_3, SoilType.C, 1.0, 0.0, 30.0)
    }

    // ═══════════════════════════════════════════════════════════════
    // 6. Edge cases
    // ═══════════════════════════════════════════════════════════════

    @Test
    fun `calculateBaseShear_veryLowWeight_producesSmallShear`() {
        val result = seismic.calculateBaseShear(
            100.0, SeismicZone.ZONE_1, SoilType.A, 1.0, 8.0, 30.0
        )
        assertTrue("Small weight → small base shear", result.baseShear < 100.0)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `calculateBaseShear_requiresPositiveBuildingHeight`() {
        // No weight-based height estimate: T1 = Ct x H^0.75 needs the real height.
        seismic.calculateBaseShear(10000.0, SeismicZone.ZONE_3, SoilType.C, 1.0, 5.0, 0.0)
    }

    @Test
    fun `calculateBaseShear_rockSoil_lowerShearThanSoftSoil`() {
        val rock = seismic.calculateBaseShear(
            10000.0, SeismicZone.ZONE_3, SoilType.B, 1.0, 5.0, 30.0
        )
        val soft = seismic.calculateBaseShear(
            10000.0, SeismicZone.ZONE_3, SoilType.D, 1.0, 5.0, 30.0
        )
        assertTrue("Rock should give lower shear than soft soil", rock.baseShear <= soft.baseShear)
    }

    // ═══════════════════════════════════════════════════════════════
    // 7. Golden vectors — ECP 201-2012 (ECP 201-2012)
    // ═══════════════════════════════════════════════════════════════

    @Test
    fun `goldenVector_ecpWorkedExample_baseShear`() {
        // ECP 201-2012: Aswan (Zone 2, ag=0.125g), subsoil D, RC moment
        // frames (Ct=0.075), H=32 m, R=5.0, gammaI=1.0, W=28768 kN.
        // Hand calc: T1 = 0.075 x 32^0.75 = 1.0091 s (TC=0.30 < T1 < TD=1.20)
        //   Sd = 0.125 x 1.0 x 1.8 x (2.5/5) x (0.30/1.0091) = 0.03345 g
        //   T1 > 2TC -> lambda = 1.00
        //   Fb = 0.03345 x 28768 = 962.2 kN (book: 960.85 kN with Sd rounded to 0.0334)
        val result = seismic.calculateBaseShear(
            28768.0, SeismicZone.ZONE_2, SoilType.D, 1.0, 5.0, 32.0
        )
        assertEquals(1.0091, result.fundamentalPeriod, 0.001)
        assertEquals(960.85, result.baseShear, 960.85 * 0.005) // book value, 0.5% rounding tolerance
    }

    @Test
    fun `goldenVector_lambda085_whenPeriodBelowTwoTc`() {
        // ECP 201-2012: lambda = 0.85 when T1 < 2TC, else 1.00.
        // H=8 m, Zone 3 (ag=0.15), soil D (TC=0.30), R=5, gammaI=1, W=10000 kN.
        // Hand calc: T1 = 0.075 x 8^0.75 = 0.3568 s < 2TC = 0.60 -> lambda = 0.85
        //   Sd = 0.15 x 1.8 x 0.5 x (0.30/0.3568) = 0.11352 g
        //   Fb = 0.11352 x 0.85 x 10000 = 964.9 kN
        // The golden example is a frame that meets the limited-ductility detailing of ECP 203 clause 6-8-2-2, so
        // R stands at the typed 5.0; the 85% reduction of clause 6-8-2-1 applies only where that detailing is not met.
        val result = ECPSeismic(storeys = 3, meetsLimitedDuctilityDetailing = true).calculateBaseShear(
            10000.0, SeismicZone.ZONE_3, SoilType.D, 1.0, 5.0, 8.0
        )
        assertEquals(964.93, result.baseShear, 0.5)
        // Same case, 2 storeys: lambda = 1.00 -> 1135.2 kN
        assertEquals(1135.21, ECPSeismic(storeys = 2, meetsLimitedDuctilityDetailing = true).calculateBaseShear(
            10000.0, SeismicZone.ZONE_3, SoilType.D, 1.0, 5.0, 8.0).baseShear, 0.5)
        assertEquals(1135.21, seismic.calculateBaseShear(
            10000.0, SeismicZone.ZONE_3, SoilType.D, 1.0, 5.0, 8.0).baseShear, 0.5)
    }

    @Test
    fun `ct_parameter_matchesStructuralSystem`() {
        // ECP 201-2012: Ct = 0.050 for shear walls / other systems.
        val shearWalls = ECPSeismic(ct = 0.050).calculateBaseShear(
            10000.0, SeismicZone.ZONE_3, SoilType.C, 1.0, 5.0, 30.0
        )
        val rcFrames = ECPSeismic(ct = 0.075).calculateBaseShear(
            10000.0, SeismicZone.ZONE_3, SoilType.C, 1.0, 5.0, 30.0
        )
        assertEquals(0.050 * Math.pow(30.0, 0.75), shearWalls.fundamentalPeriod, 1e-9)
        assertEquals(0.075 * Math.pow(30.0, 0.75), rcFrames.fundamentalPeriod, 1e-9)
    }

    @Test
    fun `driftEstimate_matchesDesignSpectrumSdofModel`() {
        // Equivalent-SDOF displacement from the DESIGN spectrum (already R-reduced):
        // delta = Sd x g x (T1/2pi)^2. No extra R multiplier.
        // Golden example: delta = 0.03345 x 9.81 x (1.0091/2pi)^2 = 8.46 mm.
        // The H/500 comparison that used to be asserted here is gone: no held clause states a total roof
        // displacement limit, so the estimate is reported alone, with no allowable drift, no ratio and no verdict.
        // The chain of 8-7-4 (ds = 0.7 R dc and its elastic-spectrum upper bound) is reported from here on; the
        // storey drifts need the storey levels and come from assessStoreyDrift, exercised in ECPStoreyDriftTest.
        val result = seismic.calculateBaseShear(
            28768.0, SeismicZone.ZONE_2, SoilType.D, 1.0, 5.0, 32.0
        )
        assertEquals(8.46, result.roofDisplacement, 0.05)
        assertEquals(0.0, result.maxStoryDrift, 0.0)
        assertEquals(0.0, result.allowableDrift, 0.0)
        assertEquals(0.0, result.driftRatio, 0.0)
        assertFalse("no drift is assessed on this page", result.driftAssessed)
        assertFalse("and the roof estimate carries no pass flag", result.driftIsSafe)
        assertTrue(
            "the note must name the chain the displacement now follows and its upper bound",
            result.warnings.any { it.contains("8-25") && it.contains("8-4-2-2") }
        )
    }
}
