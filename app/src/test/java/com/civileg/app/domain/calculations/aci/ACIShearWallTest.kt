package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.*
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

/**
 * Unit tests for ACIShearWall — ACI 318-19 / ACI 318-25 shear wall design engine.
 * Covers flexural design, shear design, boundary elements, slenderness,
 * InputGuard validation, and edge cases.
 */
class ACIShearWallTest {

    private lateinit var wall: ACIShearWall

    @Before
    fun setup() {
        wall = ACIShearWall()
    }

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
        clearCover: Double = 25.0
    ) = ShearWallInput(
        wallType = wallType,
        wallLength = wallLength,
        wallThickness = wallThickness,
        wallHeight = wallHeight,
        numberOfStories = numberOfStories,
        axialLoad = axialLoad,
        shearForce = shearForce,
        bendingMoment = bendingMoment,
        fcu = fcu,
        fy = fy,
        fyv = fyv,
        clearCover = clearCover
    )

    // ═══════════════════════════════════════════════════════════════
    // 1. Happy path — designWall
    // ═══════════════════════════════════════════════════════════════

    @Test
    fun designWall_validInputs_producesResult() {
        val result = wall.designWall(defaultInput())
        // SBCShearWall.kt:242-268, 283-326. Two curtains of 21 D10 bars at x = 25 + i*197.5 mm.
        // At c = 973.8568 mm, a = 813.8660 mm. Sum 0.85 f'c b a and the steel forces from
        // eps_s = 0.003(c-x)/c (deduct 0.85 f'c for bars within a). With phi = 0.90, the
        // axial sum is 5000 kN and the moments of those forces about mid-length sum to 9789.64 kN.m.
        // The separate axial cap is 0.65 x 0.80 x [0.85 x 30 x (1200000-3298.672) + 400 x 3298.672]/1000.
        assertEquals("moment capacity at Pu = 5000 kN", 9789.64, result.momentCapacity, 1.0)
        assertEquals("axial cap in kN", 16554.38, result.axialCapacity, 0.02)
        // No ACI 318 text is held: the kN shear capacity is not assessed, not a value.
        assertTrue("Shear capacity is not assessed", result.shearCapacity.isNaN())
    }

    @Test
    fun designWall_doesNotAssertBoundaryElementTypeWithoutHeldText() {
        val result = wall.designWall(defaultInput(wallType = WallType.SPECIAL))
        assertNull("Boundary-element type is undecided without held ACI text", result.boundaryElementType)
    }

    @Test
    fun designWall_reinforcementResultsAreValid() {
        val result = wall.designWall(defaultInput())
        // SBCShearWall.kt:285-325, 377-403: two curtains, 0.0025 x 300 = 0.75 mm2/mm.
        // For D10, 2 x pi x 10^2/4 / 0.75 = 209.44 mm; round down to the 5 mm grid (205 mm).
        // Vertical: 2 x (ceil(3950/205)+1) = 42 bars, 3298.672 mm2. Horizontal: two curtains of
        // ceil(1000/205) = 5 bars/m; area per metre at the pitch is 766.242 mm2/m.
        val vertical = result.verticalReinforcement
        assertEquals(42, vertical.bars)
        assertEquals(10, vertical.diameter)
        assertEquals(205, vertical.spacing)
        assertEquals(3000.0, vertical.requiredArea, 1e-6)
        assertEquals(3298.672, vertical.providedArea, 0.001)
        val horizontal = result.horizontalReinforcement
        assertEquals(10, horizontal.bars)
        assertEquals(10, horizontal.diameter)
        assertEquals(205, horizontal.spacing)
        assertEquals(750.0, horizontal.requiredArea, 1e-6)
        assertEquals(766.242, horizontal.providedArea, 0.001)
    }

    @Test
    fun designWall_concreteVolumeAndSafetyChecksExist() {
        val result = wall.designWall(defaultInput())
        // ACIShearWall.kt:191: 4000 x 300 x 3000 mm3 = 3.6 m3 per story, not the 10-story total.
        assertEquals(3.6, result.concreteVolumePerStory, 1e-9)
        // Rows asserted (ACI 318-14 evaluated from SBC 304-CR-18 text, default ORDINARY wall):
        //  - "Wall shear Vu <= phi Vn": SBC 304-CR-18 11.5.4
        //  - "Flexure Mu <= phi Mn": 22.2 and 22.4, phi from Table 21.2.2
        //  - "Axial Pu <= phi Pn,max": 22.4.2.1 and 22.4.2.2 (Pn,max = 0.80 Po)
        val names = result.safetyChecks.map { it.name }
        assertEquals("Exactly three rows: $names", 3, names.size)
        assertTrue(names.any { it.startsWith("Wall shear Vu <= phi Vn") && it.contains("11.5.4") })
        assertTrue(names.any { it.startsWith("Flexure Mu <= phi Mn") && it.contains("22.4") })
        assertTrue(names.any { it.startsWith("Axial Pu <= phi Pn,max") && it.contains("22.4.2.1") })
        // Slenderness has no assessed limit here; the coupling beam clause (18.10.7) is in the references but
        // the beam demand is not computed, so neither is a row and both stay unassessed.
        assertTrue(result.unassessed.any { it.startsWith("Slenderness") && it.contains("no slenderness limit is applied") })
        assertTrue(result.unassessed.any { it.startsWith("Coupling beam (ACI 318-14 18.10.7)") && it.contains("beam demand is not computed") })
        // Every entry reads as a statement of what the page does not cover; no status wording goes to the page.
        assertTrue(result.unassessed.none { it.contains("not assessed") || it.contains("not implemented") })
        // Basis label must be visible in the results (SBC strength entered used as f'c) and must not sit in
        // unassessed: it is a statement about how the input is read, not a gap that could ever clear.
        assertTrue(result.basisNotes.any { it.contains("ACI 318-14 evaluated from SBC 304-CR-18 text") })
        assertTrue(result.unassessed.none { it.contains("evaluated from SBC 304-CR-18 text") })
        assertTrue(result.codeNotes.any { it == "ACI 318-14 evaluated from SBC 304-CR-18 text" })
        // No old unsourced rows.
        assertTrue(result.safetyChecks.none { it.name.startsWith("Slenderness") || it.name.startsWith("Coupling") || it.name.startsWith("Flexure (Mu/") })
    }

    // ═══════════════════════════════════════════════════════════════
    // 2. Wall types
    // ═══════════════════════════════════════════════════════════════

    // ═══════════════════════════════════════════════════════════════
    // 3. Flexural & Shear strength helper functions
    // ═══════════════════════════════════════════════════════════════

    @Test
    fun calculateFlexuralStrength_longerWall_higherMomentCapacity() {
        val shortWall = wall.calculateFlexuralStrength(defaultInput(wallLength = 3000.0))
        val longWall = wall.calculateFlexuralStrength(defaultInput(wallLength = 6000.0))
        assertTrue("Longer wall should have higher moment capacity", longWall.first > shortWall.first)
    }

    @Test
    fun calculateShearStrength_returnsPositiveValues() {
        val (Vc, Vs) = wall.calculateShearStrength(defaultInput())
        // Hand check from ACIShearWall.calculateShearStrength, ACI 18.10.4.1 form as the engine writes it,
        // f'c = 0.8 x 30 = 24 MPa, Lw = 4000 mm, bw = 300 mm, d = 0.8 Lw = 3200 mm, Nu = 5000 kN:
        //   Acv = 300 x 3200 = 960,000 mm2, axialFactor = 1 + 5,000,000 / (4 x 960,000) = 2.30208,
        //   Vc = 0.17 x sqrt(24) x 960,000 x 2.30208 / 1000 = 1840.55 kN, and phiVc = 1380.41 kN.
        // The assertions here used to be Vc >= 0 and Vs >= 0, which a shear capacity of zero passes, and a
        // zero shear capacity is the failure this test is named after.
        assertEquals(1840.55, Vc, 0.5)

        // phiVc alone covers the demand of 800 kN, so the wall needs no shear steel for strength and the
        // bars the engine selects are the minimum ratio. Pinning that relation is what makes the two
        // numbers mean something: the concrete carrying the load is the design decision here.
        assertTrue("phiVc = ${0.75 * Vc} kN must cover Vu = 800 kN", 0.75 * Vc >= 800.0)

        // Vs is deliberately not pinned to a number. The engine returns 600.0 kN from Phi10 at 104.72 mm:
        // 78.5398 / 104.72 = 0.75 mm2/mm, exactly the RHO_H_MIN of 0.0025 x 300. The loop that picks it
        // cannot fail the way the old one did: it computes the spacing each diameter needs and moves on when
        // that falls below the 75 mm buildability floor. The old loop coerced the required 67.02 mm for Phi8
        // up into [75, maxSpacing] and then tested the coerced value against that same range, so the test was
        // always true and the first bar always won: Phi8 at 0.6702 mm2/mm, 10.6 per cent under the function's
        // own minimum, reported as 536.17 kN with a ratio below 1.0 that nothing read. The ACI engine's own
        // horizontal-steel helper carried the same defect; it was never reached - this page takes its steel from
        // the shared SBC function - and it has since been deleted rather than fixed twice.
        assertTrue("Vs must be positive, was $Vs", Vs > 0.0)
    }

    @Test
    fun calculateShearStrength_thickerWall_higherShearCapacity() {
        val thin = wall.calculateShearStrength(defaultInput(wallThickness = 200.0))
        val thick = wall.calculateShearStrength(defaultInput(wallThickness = 400.0))
        val thinTotal = thin.first + thin.second
        val thickTotal = thick.first + thick.second
        assertTrue("Thicker wall should have higher shear capacity", thickTotal > thinTotal)
    }

    // ═══════════════════════════════════════════════════════════════
    // 4. Boundary elements & Slenderness
    // ═══════════════════════════════════════════════════════════════

    @Test
    fun checkSlenderness_returnsTotalHeightOverThickness() {
        // ACIShearWall.kt:657-661. This is the helper's geometry ratio, not a page acceptance limit.
        val (_, ratio) = wall.checkSlenderness(defaultInput())
        assertEquals(100.0, ratio, 1e-9) // (3000 x 10) / 300
    }

    @Test
    fun checkSlenderness_thickWall_betterRatio() {
        val thin = wall.checkSlenderness(defaultInput(wallThickness = 200.0))
        val thick = wall.checkSlenderness(defaultInput(wallThickness = 500.0))
        assertEquals("30 m / 200 mm", 150.0, thin.second, 1e-9)
        assertEquals("30 m / 500 mm", 60.0, thick.second, 1e-9)
    }

    // ═══════════════════════════════════════════════════════════════
    // 5. InputGuard validation
    // ═══════════════════════════════════════════════════════════════

    @Test(expected = IllegalArgumentException::class)
    fun designWall_throwsForZeroFcu() {
        wall.designWall(defaultInput(fcu = 0.0))
    }

    @Test(expected = IllegalArgumentException::class)
    fun designWall_throwsForZeroFy() {
        wall.designWall(defaultInput(fy = 0.0))
    }

    @Test(expected = IllegalArgumentException::class)
    fun designWall_throwsForZeroWallLength() {
        wall.designWall(defaultInput(wallLength = 0.0))
    }

    @Test(expected = IllegalArgumentException::class)
    fun designWall_throwsForZeroWallThickness() {
        wall.designWall(defaultInput(wallThickness = 0.0))
    }

    @Test(expected = IllegalArgumentException::class)
    fun designWall_throwsForZeroWallHeight() {
        wall.designWall(defaultInput(wallHeight = 0.0))
    }

    @Test(expected = IllegalArgumentException::class)
    fun designWall_throwsForZeroClearCover() {
        wall.designWall(defaultInput(clearCover = 0.0))
    }

    // ═══════════════════════════════════════════════════════════════
    // 6. Edge cases & scaling
    // ═══════════════════════════════════════════════════════════════

    @Test
    fun designWall_lowLoads_isSafe() {
        val result = wall.designWall(defaultInput(axialLoad = 500.0, shearForce = 100.0, bendingMoment = 200.0))
        assertTrue("Low loads should be safe for flexure", result.flexuralOk)
    }

    @Test
    fun designWall_highConcreteGrade_producesValidResult() {
        val result = wall.designWall(defaultInput(fcu = 50.0))
        // SBCShearWall.kt:283-307: same minimum D10 layout, but use entered f'c = 50 MPa in Po.
        // phi Pn,max = 0.65 x 0.80 x [0.85 x 50 x (1200000 - 3298.672) + 400 x 3298.672]/1000.
        assertEquals(27133.22, result.axialCapacity, 0.02)
    }

    @Test
    fun designWall_singleStoryHasTheSamePerStoryVolume() {
        val result = wall.designWall(defaultInput(numberOfStories = 1))
        assertEquals(3.6, result.concreteVolumePerStory, 1e-9)
    }

    @Test
    fun designWall_coupledWallDoesNotInventCouplingBeamDemand() {
        val input = defaultInput(wallType = WallType.COUPLED).copy(
            couplingBeamLength = 2000.0,
            couplingBeamHeight = 600.0,
            couplingBeamClearSpan = 1500.0
        )
        val result = wall.designWall(input)
        assertNull(result.couplingBeamResult)
        assertTrue(result.unassessed.any { it.startsWith("Coupling beam") && it.contains("demand is not computed") })
    }
}
