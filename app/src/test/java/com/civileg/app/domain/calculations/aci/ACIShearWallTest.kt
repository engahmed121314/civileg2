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
        // No ACI wall flexural capacity is reported. The 9789.64 that stood here was the SBC 304 section's phiMn
        // printed under an ACI label; this page has no ACI wall flexural model, so the field carries no number and the
        // gap is named in unassessed.
        assertTrue("no ACI wall flexural capacity is reported", result.momentCapacity.isNaN())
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
        // Rows asserted (ACI 318 evaluated from SBC 304 text, default ORDINARY wall):
        //  - "Wall shear Vu <= phi Vn": SBC 304 11.5.4
        //  - "Axial Pu <= phi Pn,max": 22.4.2.1 and 22.4.2.2 (Pn,max = 0.80 Po)
        // and no flexure row: the app has no ACI wall flexural model, so that check is a named gap, not a row.
        val names = result.safetyChecks.map { it.name }
        assertEquals("Exactly three rows: $names", 3, names.size)
        // The thickness row replaced the slenderness gap: ACI 318M-14 11.3.1.1 with Table 11.3.1.1 prints the limit
        // the page used to say did not exist, and the row names the table it came from.
        assertTrue(names.any { it.startsWith("Minimum wall thickness") && it.contains("Table 11.3.1.1") })
        assertTrue(names.any { it.startsWith("Wall shear Vu <= phi Vn") && it.contains("11.5.4") })
        assertTrue("no flexure row is printed on the ACI page: $names", names.none { it.startsWith("Flexure") })
        assertTrue("the flexure check is named as a gap, with its reason: ${result.unassessed}",
            result.unassessed.any { it.startsWith("Flexure (ACI 318)") && it.contains("11.5.4.2") && it.contains("distributed") })
        assertTrue(names.any { it.startsWith("Axial Pu <= phi Pn,max") && it.contains("22.4.2.1") })
        // The coupling beam clause (18.10.7) is in the references but the beam demand is not computed, so it stays
        // unassessed. Slenderness does not: it is now a row, so nothing here may claim it as a gap.
        assertTrue("the thickness check is a row, so no slenderness gap may survive: ${result.unassessed}",
            result.unassessed.none { it.startsWith("Slenderness") })
        assertTrue(result.unassessed.any { it.startsWith("Coupling beam (ACI 318 18.10.7)") && it.contains("beam demand is not computed") })
        // Every entry reads as a statement of what the page does not cover; no status wording goes to the page.
        assertTrue(result.unassessed.none { it.contains("not assessed") || it.contains("not implemented") })
        // Basis label must be visible in the results (SBC strength entered used as f'c) and must not sit in
        // unassessed: it is a statement about how the input is read, not a gap that could ever clear.
        assertTrue(result.basisNotes.any { it.contains("ACI 318 evaluated from SBC 304 text") })
        assertTrue(result.unassessed.none { it.contains("evaluated from SBC 304 text") })
        assertTrue(result.codeNotes.any { it == "ACI 318 evaluated from SBC 304 text" })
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
    fun calculateFlexuralStrength_reportsNoCapacityOnThisEngine() {
        // The helper used to return a moment from a section at d = 0.8 Lw, a shear depth. There is no ACI wall
        // flexural model, so it returns no number at all - not a zero, and not another code's section.
        for (length in listOf(3000.0, 6000.0)) {
            val (mn, pn) = wall.calculateFlexuralStrength(defaultInput(wallLength = length))
            assertTrue("no moment capacity on a ${length} mm wall", mn.isNaN())
            assertTrue("and no axial capacity either", pn.isNaN())
        }
    }

    @Test
    fun theWallVerdictIsIncompleteNotFailed() {
        // A gap is not a failure: the wall's flexure could not be assessed, no row failed, so the verdict is the
        // middle state and the report says which checks could not run.
        val result = wall.designWall(defaultInput())
        assertEquals(com.civileg.app.domain.ShearWallVerdict.INCOMPLETE, result.verdict)
        assertTrue("no row failed: ${result.safetyChecks.filter { !it.isSafe }}",
            result.safetyChecks.none { !it.isSafe })
        assertTrue("and the gap is named", result.unassessed.any { it.startsWith("Flexure (ACI 318)") })
    }

    // ═══════════════════════════════════════════════════════════════
    // 4. Boundary elements & Slenderness
    // ═══════════════════════════════════════════════════════════════

    @Test
    fun checkSlenderness_returnsTotalHeightOverThickness() {
        // Table 11.3.1.1 measures against the lesser of the unsupported length and the unsupported height, so the
        // ratio is 4000 / 300 and not the 30000 / 300 a height-only ratio would give.
        val (ok, ratio) = wall.checkSlenderness(defaultInput())
        assertEquals(4000.0 / 300.0, ratio, 1e-9)
        assertTrue("300 mm is above the 133.3 mm the table requires", ok)
    }

    @Test
    fun checkSlenderness_thickWall_betterRatio() {
        val thin = wall.checkSlenderness(defaultInput(wallThickness = 200.0))
        val thick = wall.checkSlenderness(defaultInput(wallThickness = 500.0))
        assertEquals("4 m / 200 mm", 20.0, thin.second, 1e-9)
        assertEquals("4 m / 500 mm", 8.0, thick.second, 1e-9)
        assertTrue("200 mm is above 4 m / 30 = 133.3 mm, so the ratio does not decide it", thin.first)
        assertTrue(thick.first)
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
    fun designWall_lowLoads_claimsNoFlexuralPass() {
        // Light loads do not make a check that does not exist pass. The flexure is a gap on this page whatever the
        // demand is, so no flexural pass is claimed and the wall is not reported safe.
        val result = wall.designWall(defaultInput(axialLoad = 500.0, shearForce = 100.0, bendingMoment = 200.0))
        assertTrue("no flexural pass is claimed", !result.flexuralOk)
        assertTrue("and no flexural capacity is reported", result.momentCapacity.isNaN())
        assertTrue("the wall cannot be called safe with its flexure unassessed", !result.isSafe)
        assertTrue(result.unassessed.any { it.startsWith("Flexure (ACI 318)") })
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
