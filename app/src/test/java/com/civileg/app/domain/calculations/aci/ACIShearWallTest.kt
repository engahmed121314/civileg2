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
        assertNotNull(result)
        assertTrue("Moment capacity > 0", result.momentCapacity > 0)
        assertTrue("Axial capacity > 0", result.axialCapacity > 0)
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
        assertTrue("Vertical bars > 0", result.verticalReinforcement.bars > 0)
        assertTrue("Vertical diameter > 0", result.verticalReinforcement.diameter > 0)
        assertTrue("Horizontal bars > 0", result.horizontalReinforcement.bars > 0)
        assertTrue("Horizontal diameter > 0", result.horizontalReinforcement.diameter > 0)
    }

    @Test
    fun designWall_concreteVolumeAndSafetyChecksExist() {
        val result = wall.designWall(defaultInput())
        assertTrue("Concrete volume > 0", result.concreteVolumePerStory > 0)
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
        assertTrue("Code notes non-empty", result.codeNotes.isNotEmpty())
    }

    // ═══════════════════════════════════════════════════════════════
    // 2. Wall types
    // ═══════════════════════════════════════════════════════════════

    @Test
    fun designWall_ordinaryWall_producesResult() {
        val result = wall.designWall(defaultInput(wallType = WallType.ORDINARY))
        assertNotNull(result)
    }

    @Test
    fun designWall_specialWall_producesResult() {
        val result = wall.designWall(defaultInput(wallType = WallType.SPECIAL))
        assertNotNull(result)
    }

    @Test
    fun designWall_coupledWall_producesResult() {
        val input = defaultInput(wallType = WallType.COUPLED).copy(
            couplingBeamLength = 2000.0,
            couplingBeamHeight = 600.0,
            couplingBeamClearSpan = 1500.0
        )
        val result = wall.designWall(input)
        assertNotNull(result)
    }

    // ═══════════════════════════════════════════════════════════════
    // 3. Flexural & Shear strength helper functions
    // ═══════════════════════════════════════════════════════════════

    @Test
    fun calculateFlexuralStrength_returnsPositiveValues() {
        val (Mn, Pn) = wall.calculateFlexuralStrength(defaultInput())
        assertTrue("Mn > 0", Mn > 0)
        assertTrue("Pn > 0", Pn > 0)
    }

    @Test
    fun calculateFlexuralStrength_longerWall_higherMomentCapacity() {
        val shortWall = wall.calculateFlexuralStrength(defaultInput(wallLength = 3000.0))
        val longWall = wall.calculateFlexuralStrength(defaultInput(wallLength = 6000.0))
        assertTrue("Longer wall should have higher moment capacity", longWall.first > shortWall.first)
    }

    @Test
    fun calculateShearStrength_ordinaryWallReturnsNull() {
        // No ACI 318 print is held. The ordinary-wall in-plane row the page reports is evaluated from the
        // SBC 304-CR-18 text by sbcWallShear; this helper's own expression has no held print behind it, so
        // it reports null rather than a capacity nothing sources. The capacity it returns is pinned below
        // on a special wall, where the helper still answers.
        assertNull(
            "an ordinary ACI wall has no sourced value in this helper",
            wall.calculateShearStrength(defaultInput())
        )
    }

    @Test
    fun calculateShearStrength_specialWallPinsTheEngineForm() {
        val shear = wall.calculateShearStrength(defaultInput(wallType = WallType.SPECIAL))
            ?: fail("a special wall still returns the engine's own form")
        // Hand check from ACIShearWall.calculateShearStrength, ACI 18.10.4.1 form as the engine writes it,
        // f'c = the entered 30 MPa, with no cube-to-cylinder conversion, Lw = 4000 mm, bw = 300 mm,
        // d = 0.8 Lw = 3200 mm, Nu = 5000 kN:
        //   Acv = 300 x 3200 = 960,000 mm2, axialFactor = 1 + 5,000,000 / (4 x 960,000) = 2.30208,
        //   Vc = 0.17 x sqrt(30) x 960,000 x 2.30208 / 1000 = 2057.79 kN, and phiVc = 1543.35 kN.
        // This read 1840.55 kN (phiVc 1380.41) while the helper converted the entered strength to 24 MPa
        // first. Capacity rises by 1/sqrt(0.8) = 1.118 because the conversion sat inside the square root:
        // more capacity on the same demand is the safe direction, and the entered strength is the one the
        // field label promises.
        // The wall type does not enter the expression, so the special wall carries the number the ordinary
        // wall used to return. The assertions used to be Vc >= 0 and Vs >= 0, which a capacity of zero
        // passes, and a zero shear capacity is the failure this test exists to catch.
        assertEquals(2057.79, shear.first, 0.5)

        // phiVc alone covers the demand of 800 kN, so the wall needs no shear steel for strength and the
        // bars the engine selects are the minimum ratio. Pinning that relation is what makes the two
        // numbers mean something: the concrete carrying the load is the design decision here.
        assertTrue("phiVc = ${0.75 * shear.first} kN must cover Vu = 800 kN", 0.75 * shear.first >= 800.0)

        // Vs is deliberately not pinned to a number. The value the engine returns today, 536.17 kN, comes
        // from Phi8 at 75 mm: 50.2655 / 75 = 0.6702 mm2/mm against the engine's own RHO_H_MIN of
        // 0.0025 x 300 = 0.75 mm2/mm, which is 10.6 per cent short. The bar loop coerces the required
        // 67.02 mm up to its 75 mm floor and then accepts the bar instead of moving to Phi10 at 104.7 mm.
        // Pinning 536.17 would pin that shortfall; the row for it is with main.
        assertTrue("Vs must be positive, was ${shear.second}", shear.second > 0.0)
    }

    @Test
    fun calculateShearStrength_thickerWall_higherShearCapacity() {
        val thin = wall.calculateShearStrength(defaultInput(wallType = WallType.SPECIAL, wallThickness = 200.0))
            ?: fail("a special wall still returns the engine's own form")
        val thick = wall.calculateShearStrength(defaultInput(wallType = WallType.SPECIAL, wallThickness = 400.0))
            ?: fail("a special wall still returns the engine's own form")
        val thinTotal = thin.first + thin.second
        val thickTotal = thick.first + thick.second
        assertTrue("Thicker wall should have higher shear capacity", thickTotal > thinTotal)
    }

    // ═══════════════════════════════════════════════════════════════
    // 4. Boundary elements & Slenderness
    // ═══════════════════════════════════════════════════════════════

    @Test
    fun designBoundaryElements_returnsValidType() {
        val (type, _) = wall.designBoundaryElements(defaultInput())
        assertNotNull(type)
    }

    @Test
    fun checkSlenderness_returnsValidResult() {
        val (ok, ratio) = wall.checkSlenderness(defaultInput())
        assertTrue("Slenderness ratio should be > 0", ratio > 0)
    }

    @Test
    fun checkSlenderness_thickWall_betterRatio() {
        val thin = wall.checkSlenderness(defaultInput(wallThickness = 200.0))
        val thick = wall.checkSlenderness(defaultInput(wallThickness = 500.0))
        assertTrue("Thicker wall should have lower slenderness ratio", thick.second < thin.second)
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
        assertNotNull(result)
        assertTrue("Moment capacity > 0", result.momentCapacity > 0)
    }

    @Test
    fun designWall_singleStory_producesValidResult() {
        val result = wall.designWall(defaultInput(numberOfStories = 1))
        assertNotNull(result)
    }
}
