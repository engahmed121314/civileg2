package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.*
import com.civileg.app.domain.calculations.base.ShearWallDesign
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

/**
 * Unit tests for ECPShearWall — ECP 203-2025 shear wall design engine.
 * Covers flexural design, shear design, boundary elements, slenderness,
 * InputGuard validation, and edge cases.
 */
class ECPShearWallTest {

    private lateinit var wall: ECPShearWall

    @Before
    fun setup() {
        wall = ECPShearWall()
    }

    // ═══════════════════════════════════════════════════════════════
    // Helpers
    // ═══════════════════════════════════════════════════════════════

    private fun defaultInput(
        wallType: WallType = WallType.ORDINARY,
        wallLength: Double = 4000.0,
        wallThickness: Double = 300.0,
        wallHeight: Double = 3000.0,
        numberOfStories: Int = 10,
        axialLoad: Double = 5000.0,
        shearForce: Double = 800.0,
        bendingMoment: Double = 3000.0,
        fcu: Double = 30.0,
        fy: Double = 400.0,
        fyv: Double = 250.0,
        clearCover: Double = 25.0,
        clearHeight: Double? = null
    ) = ShearWallInput(
        wallType, wallLength, wallThickness, wallHeight, numberOfStories,
        axialLoad, shearForce, bendingMoment,
        fcu, fy, fyv, clearCover,
        clearHeight = clearHeight
    )

    // ═══════════════════════════════════════════════════════════════
    // 1. Happy path — designWall
    // ═══════════════════════════════════════════════════════════════

    @Test
    fun `designWall_validInputs_producesResult`() {
        val result = wall.designWall(defaultInput())
        assertNotNull(result)
    }

    @Test
    fun `designWall_flexuralCapacityIsPositive`() {
        val result = wall.designWall(defaultInput())
        assertTrue("Moment capacity > 0", result.momentCapacity > 0)
    }

    @Test
    fun `designWall_axialCapacityIsPositive`() {
        val result = wall.designWall(defaultInput())
        assertTrue("Axial capacity > 0", result.axialCapacity > 0)
    }

    @Test
    fun `designWall_shearCapacityIsNotAssessed`() {
        val result = wall.designWall(defaultInput())
        // No sourced kN wall-shear rule exists: the fields are reported as not assessed, not as a value.
        assertTrue("kN shear capacity is not claimed", result.shearCapacity.isNaN())
        assertTrue("Concrete shear capacity is not claimed", result.concreteShearCapacity.isNaN())
        assertTrue("Steel shear capacity is not claimed", result.steelShearCapacity.isNaN())
    }

    @Test
    fun `designWall_verticalReinforcementIsValid`() {
        val result = wall.designWall(defaultInput())
        assertTrue("Vertical bars > 0", result.verticalReinforcement.bars > 0)
        assertTrue("Vertical diameter > 0", result.verticalReinforcement.diameter > 0)
        assertTrue("Vertical provided area > 0", result.verticalReinforcement.providedArea > 0)
    }

    @Test
    fun `designWall_horizontalReinforcementIsValid`() {
        val result = wall.designWall(defaultInput())
        assertTrue("Horizontal bars > 0", result.horizontalReinforcement.bars > 0)
        assertTrue("Horizontal diameter > 0", result.horizontalReinforcement.diameter > 0)
        assertTrue("Horizontal provided area > 0", result.horizontalReinforcement.providedArea > 0)
    }

    @Test
    fun `designWall_concreteVolumeIsPositive`() {
        val result = wall.designWall(defaultInput())
        assertTrue("Concrete volume > 0", result.concreteVolumePerStory > 0)
    }

    @Test
    fun `designWall_safetyChecksExist`() {
        val result = wall.designWall(defaultInput())
        assertTrue("Should have safety checks", result.safetyChecks.isNotEmpty())
    }

    @Test
    fun `designWall_codeNotesExist`() {
        val result = wall.designWall(defaultInput())
        assertTrue("Should have code notes", result.codeNotes.isNotEmpty())
    }

    @Test
    fun `designWall_slendernessRatioIsPositive`() {
        // hu/bw = 3000/300 = 10.0; without hu nothing is assessed, so the ratio is NaN and no pass is claimed
        val result = wall.designWall(defaultInput(clearHeight = 3000.0))
        assertEquals(10.0, result.slendernessRatio, 1e-9)
        val noHu = wall.designWall(defaultInput())
        assertTrue("Missing clear height reports no ratio", noHu.slendernessRatio.isNaN())
        assertFalse("Missing clear height is not a pass", noHu.slendernessOk)
    }

    // ═══════════════════════════════════════════════════════════════
    // 2. Wall types
    // ═══════════════════════════════════════════════════════════════

    @Test
    fun `designWall_ordinaryWall_producesResult`() {
        val result = wall.designWall(defaultInput(wallType = WallType.ORDINARY))
        assertNotNull(result)
    }

    @Test
    fun `designWall_specialWall_producesResult`() {
        val result = wall.designWall(defaultInput(wallType = WallType.SPECIAL))
        assertNotNull(result)
    }

    @Test
    fun `designWall_coupledWall_producesResult`() {
        val input = defaultInput(wallType = WallType.COUPLED).copy(
            couplingBeamLength = 2000.0,
            couplingBeamHeight = 600.0,
            couplingBeamClearSpan = 1500.0
        )
        val result = wall.designWall(input)
        assertNotNull(result)
    }

    // ═══════════════════════════════════════════════════════════════
    // 3. Flexural strength
    // ═══════════════════════════════════════════════════════════════

    @Test
    fun `calculateFlexuralStrength_returnsPositiveValues`() {
        val (Mn, Pn) = wall.calculateFlexuralStrength(defaultInput())
        assertTrue("Mn > 0", Mn > 0)
        assertTrue("Pn > 0", Pn > 0)
    }

    @Test
    fun `calculateFlexuralStrength_longerWall_higherMomentCapacity`() {
        val short = wall.calculateFlexuralStrength(defaultInput(wallLength = 3000.0))
        val long = wall.calculateFlexuralStrength(defaultInput(wallLength = 6000.0))
        assertTrue("Longer wall should have higher moment capacity", long.first > short.first)
    }

    // ═══════════════════════════════════════════════════════════════
    // 4. Shear strength
    // ═══════════════════════════════════════════════════════════════

    @Test
    fun `calculateShearStrength_returnsPositiveValues`() {
        val (Vc, Vs) = wall.calculateShearStrength(defaultInput())
        assertTrue("Vc >= 0", Vc >= 0)
        assertTrue("Vs >= 0", Vs >= 0)
    }

    @Test
    fun `calculateShearStrength_thickerWall_higherShearCapacity`() {
        val thin = wall.calculateShearStrength(defaultInput(wallThickness = 200.0))
        val thick = wall.calculateShearStrength(defaultInput(wallThickness = 400.0))
        val thinTotal = thin.first + thin.second
        val thickTotal = thick.first + thick.second
        assertTrue("Thicker wall should have higher shear capacity", thickTotal > thinTotal)
    }

    // ═══════════════════════════════════════════════════════════════
    // 5. Boundary elements
    // ═══════════════════════════════════════════════════════════════

    @Test
    fun `designBoundaryElements_returnsValidType`() {
        val (type, _) = wall.designBoundaryElements(defaultInput())
        assertNotNull(type)
    }

    @Test
    fun `designBoundaryElements_lowMoment_mayNotNeedBoundary`() {
        val input = defaultInput(bendingMoment = 100.0, axialLoad = 500.0)
        val (type, _) = wall.designBoundaryElements(input)
        // Low moment should typically not need boundary element
        assertNotNull(type)
    }

    // ═══════════════════════════════════════════════════════════════
    // 6. Slenderness check
    // ═══════════════════════════════════════════════════════════════

    @Test
    fun `checkSlenderness_returnsValidResult`() {
        val (ok, ratio) = wall.checkSlenderness(defaultInput(clearHeight = 3000.0))  // 3000/300 = 10.0
        assertEquals(10.0, ratio, 1e-9)
    }

    @Test
    fun `checkSlenderness_thickWall_betterRatio`() {
        val thin = wall.checkSlenderness(defaultInput(wallThickness = 200.0, clearHeight = 3000.0))   // 15.0
        val thick = wall.checkSlenderness(defaultInput(wallThickness = 500.0, clearHeight = 3000.0)) // 6.0
        assertTrue("Thicker wall should have lower slenderness ratio", thick.second < thin.second)
    }

    // ═══════════════════════════════════════════════════════════════
    // 7. Coupling beam
    // ═══════════════════════════════════════════════════════════════

    @Test
    fun `designCouplingBeam_noCoupling_returnsNull`() {
        val result = wall.designCouplingBeam(defaultInput())
        // No coupling beam dimensions set → should return null
        assertNull(result)
    }

    // ═══════════════════════════════════════════════════════════════
    // 8. InputGuard validation
    // ═══════════════════════════════════════════════════════════════

    @Test(expected = IllegalArgumentException::class)
    fun `designWall_throwsForZeroFcu`() {
        wall.designWall(defaultInput(fcu = 0.0))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `designWall_throwsForNegativeFcu`() {
        wall.designWall(defaultInput(fcu = -30.0))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `designWall_throwsForZeroFy`() {
        wall.designWall(defaultInput(fy = 0.0))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `designWall_throwsForZeroFyv`() {
        wall.designWall(defaultInput(fyv = 0.0))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `designWall_throwsForZeroWallLength`() {
        wall.designWall(defaultInput(wallLength = 0.0))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `designWall_throwsForZeroWallThickness`() {
        wall.designWall(defaultInput(wallThickness = 0.0))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `designWall_throwsForZeroWallHeight`() {
        wall.designWall(defaultInput(wallHeight = 0.0))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `designWall_throwsForZeroClearCover`() {
        wall.designWall(defaultInput(clearCover = 0.0))
    }

    // ═══════════════════════════════════════════════════════════════
    // 9. Edge cases
    // ═══════════════════════════════════════════════════════════════

    @Test
    fun `designWall_lowLoads_isSafe`() {
        val result = wall.designWall(defaultInput(axialLoad = 500.0, shearForce = 100.0, bendingMoment = 200.0))
        assertTrue("Low loads should be safe for flexure", result.flexuralOk)
    }

    @Test
    fun `designWall_highStrengthConcrete_producesResult`() {
        val result = wall.designWall(defaultInput(fcu = 50.0))
        assertNotNull(result)
        assertTrue("Moment capacity > 0", result.momentCapacity > 0)
    }

    @Test
    fun `designWall_singleStory_producesResult`() {
        val result = wall.designWall(defaultInput(numberOfStories = 1))
        assertNotNull(result)
    }

    @Test
    fun `designWall_longWall_higherMomentCapacity`() {
        val shortResult = wall.designWall(defaultInput(wallLength = 2000.0))
        val longResult = wall.designWall(defaultInput(wallLength = 8000.0))
        assertTrue("Longer wall should have higher moment capacity",
            longResult.momentCapacity > shortResult.momentCapacity)
    }

    @Test
    fun `designWall_compressionDepthIsPositive`() {
        val result = wall.designWall(defaultInput())
        assertTrue("Compression depth >= 0", result.compressionDepth >= 0)
    }

    // ═══════════════════════════════════════════════════════════════
    // Quantities: the saved figure is the whole wall, not one storey
    // ═══════════════════════════════════════════════════════════════

    /** kg per metre of one bar of this diameter: area (m²) x 7850 kg/m³. */
    private fun kgPerM(diameter: Double): Double =
        Math.PI * (diameter / 2.0) * (diameter / 2.0) / 1e6 * 7850.0

    @Test
    fun `quantities_sixStoreys_totalIsTheWholeWallAndTheHorizontalLayersAreCountedAtHw`() {
        val stories = 6
        val storyHeight = 3000.0
        val wallLength = 4000.0
        val hw = storyHeight * stories
        val r = wall.designWall(defaultInput(numberOfStories = stories, wallHeight = storyHeight, wallLength = wallLength))

        val v = r.verticalReinforcement
        val h = r.horizontalReinforcement
        assertTrue("a vertical bar and a horizontal bar are placed", v.bars > 0 && h.spacing > 0.0)

        // One storey, as the engine defines it: the bars crossing one storey height, and the layers over one
        // storey height on both faces.
        val layersPerStory = 2.0 * ((storyHeight / h.spacing) + 1)
        val vPerStory = v.bars * storyHeight / 1000.0 * kgPerM(v.diameter.toDouble())
        val hPerStory = layersPerStory * wallLength / 1000.0 * kgPerM(h.diameter.toDouble())
        assertEquals("per-storey steel is the storey's own bars", vPerStory + hPerStory, r.steelWeightPerStory, 1e-6)

        // The whole wall: the same bars over Hw, and the layers at Hw - not the per-storey count times the
        // storeys. The per-storey count carries a layer at the top of every storey, so multiplying it would count
        // the layer at each floor level twice: (stories - 1) x 2 faces too many.
        val layersAtHw = 2.0 * ((hw / h.spacing) + 1)
        val vTotal = v.bars * hw / 1000.0 * kgPerM(v.diameter.toDouble())
        val hTotal = layersAtHw * wallLength / 1000.0 * kgPerM(h.diameter.toDouble())
        assertEquals("total steel is the whole wall", vTotal + hTotal, r.steelWeightTotal, 1e-6)

        val boundaryLayers = (stories - 1) * 2.0
        assertEquals(
            "multiplying the per-storey figure would over-count by (stories - 1) x 2 layers",
            stories * r.steelWeightPerStory - boundaryLayers * wallLength / 1000.0 * kgPerM(h.diameter.toDouble()),
            r.steelWeightTotal, 1e-6)
        assertTrue("the total is not the per-storey figure", r.steelWeightTotal > r.steelWeightPerStory)

        // Concrete: one storey against the whole wall.
        assertEquals("total concrete is the whole wall",
            stories * r.concreteVolumePerStory, r.concreteVolumeTotal, 1e-9)
    }

    // 10. Were the bars sized, or are they the code's minimum?
    // ═══════════════════════════════════════════════════════════════

    // The page states this beside the quantities, so it has to be a fact the engine sets where the bars are chosen,
    // not a reading of whether some check ran. The two directions differ, which is why one flag cannot carry both.

    @Test
    fun `bars_ordinaryWall_horizontalIsTheCodeMinimumAndTheVerticalIsSearched`() {
        val result = wall.designWall(defaultInput(wallType = WallType.ORDINARY))
        // The two flags answer different questions and the page prints both. The distributed vertical bars are the
        // least layout that covers the moment (6-5-2-1-1 (a), sized from the demand), so the vertical flag is true
        // and the page must say the flexure row is that layout's own capacity. The horizontal bars are still the
        // minimum ratio, because shear steel is chosen from the shear demand and this wall's is the floor. A test
        // that asserted false for the vertical flag was asserting the pre-search behaviour and is why the flag is
        // asserted here at all: a later change that silently stops searching has to break this line.
        assertEquals("vertical bars are the searched layout, not the minimum", true, result.verticalBarsSizedFromDemand)
        assertEquals("horizontal bars are the minimum layout", false, result.horizontalBarsSizedFromDemand)
        // 6-5-2-2-2: fyv = 250 takes the 0.30 % column, 0.003 x 300 x 1000 = 900 mm2/m on both faces.
        assertEquals(900.0, result.horizontalReinforcement.requiredArea, 1e-6)
    }

    @Test
    fun `bars_ductileWallAtTheMinimum_areStillTheMinimum`() {
        val input = defaultInput(wallType = WallType.SPECIAL, numberOfStories = 1, shearForce = 400.0)
            .copy(shearDepth = 3600.0)
        val result = wall.designWall(input)
        assertEquals("a demand below the minimum does not size the bars", false, result.horizontalBarsSizedFromDemand)
        // Ductile walls: 0.25 % of 300 x 1000 = 750 mm2/m on both faces (6-8-3-3-1/2).
        assertEquals(750.0, result.horizontalReinforcement.requiredArea, 1e-6)
    }

    @Test
    fun `bars_ductileWallSizedByShear_keepsTheVerticalFlagFalse`() {
        // The pair a single "bars are designed" boolean could not express, and the case that catches anyone who
        // collapses the two flags later: the horizontal bars are sized from the Eq 6-65 demand while the distributed
        // vertical bars are still the code's minimum, which no function on this page sizes from a required area.
        //
        // Pu = 1000 kN is below 0.05 fcu Ac = 0.05 x 30 x 1.2e6 = 1800 kN, so 6-8-3-5 item (ج) neglects the concrete
        // term and the demand carries the whole stress: qu = 1.25 x 800e3 / (300 x 3600) = 0.9259 N/mm2,
        // mu_req = 0.9259 / (250/1.15 = 217.39) = 0.004259, over the 0.0025 minimum, so the required area is
        // 0.004259 x 300 x 1000 = 1277.8 mm2/m against the 750 floor. This test used to run at Pu 5000 kN, where
        // the concrete term counts and the wall came to the 750 minimum - the flag was right and the premise was
        // stale, which the test below now states as its own case.
        val input = defaultInput(wallType = WallType.SPECIAL, numberOfStories = 1, shearForce = 800.0, axialLoad = 1000.0)
            .copy(shearDepth = 3600.0)
        val result = wall.designWall(input)
        assertEquals("the shear demand set the horizontal required area", true, result.horizontalBarsSizedFromDemand)
        assertEquals("the demand put the required area above the 750 mm2/m minimum",
            1277.8, result.horizontalReinforcement.requiredArea, 0.1)
        assertEquals("the vertical distributed bars are still the minimum", false, result.verticalBarsSizedFromDemand)
    }

    @Test
    fun `bars_ductileWallAboveTheNeglectThreshold_keepsTheMinimumHorizontalSteel`() {
        // The mirror case, and the one 6-8-3-5 item (ج) puts on the page: at Pu = 5000 kN, above 0.05 fcu Ac =
        // 1800 kN, the concrete term is not neglected. qu = 0.9259 N/mm2, qc = 0.5353 N/mm2, so
        // mu_req = (0.9259 - 0.5353) / 217.39 = 0.001797, under the 0.0025 minimum, and the horizontal steel is the
        // 750 mm2/m floor. The flag says the minimum sized it, which is true; a wall this well axially loaded does
        // not need shear steel beyond the code floor at this demand.
        val input = defaultInput(wallType = WallType.SPECIAL, numberOfStories = 1, shearForce = 800.0)
            .copy(shearDepth = 3600.0)
        val result = wall.designWall(input)
        assertEquals("the concrete term counted, so the demand did not size the bars", false, result.horizontalBarsSizedFromDemand)
        assertEquals("the horizontal steel is the 750 mm2/m minimum",
            750.0, result.horizontalReinforcement.requiredArea, 1e-6)
        assertEquals("the vertical distributed bars are the minimum too", false, result.verticalBarsSizedFromDemand)
    }
}
