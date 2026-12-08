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
    fun `calculateShearStrength_ordinaryWallReturnsNull`() {
        // ECP 203-2025 prints no in-plane shear strength for an ordinary wall: the chapter 4 rule is a
        // member rule with stirrups, and its applicability to a wall is unverified. The helper returns
        // null rather than that number, so no caller can report it as a capacity.
        assertNull(
            "an ordinary wall has no sourced ECP wall-shear value",
            wall.calculateShearStrength(defaultInput())
        )
    }

    @Test
    fun `calculateShearStrength_thickerDuctileWall_higherShearCapacity`() {
        // A ductile wall carries the sourced 6-8-3-5 value; an ordinary wall returns null, above.
        val thinOrNull = wall.calculateShearStrength(defaultInput(wallType = WallType.SPECIAL, wallThickness = 200.0))
        assertNotNull("a ductile wall has a sourced 6-8-3-5 value", thinOrNull)
        val thin = thinOrNull!!
        val thickOrNull = wall.calculateShearStrength(defaultInput(wallType = WallType.SPECIAL, wallThickness = 400.0))
        assertNotNull("a ductile wall has a sourced 6-8-3-5 value", thickOrNull)
        val thick = thickOrNull!!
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
}
