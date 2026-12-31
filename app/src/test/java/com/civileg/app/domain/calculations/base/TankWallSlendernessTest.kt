package com.civileg.app.domain.calculations.base

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The tank wall's slenderness against the printed rule, with every number hand-computed from Eq 6-54 and Tables 6-13-a
 * and 6-13-b. The two limits that decide a design are pinned in both directions, because Table 6-13-b puts the higher
 * limit on the lower steel ratio and a swap there would refuse a heavily reinforced wall and pass a light one.
 */
class TankWallSlendernessTest {

    @Test
    fun `a wall supported at its base and its roof takes k from Eq 6-54-b`() {
        // H 3000, Lf2 3000: H/Lf2 = 1.0, k = 1.5 x 1.0 = 1.5, He = 4500, t 250 -> lambda 18.0.
        val r = TankWallSlenderness.assess(
            clearHeightMm = 3000.0, thicknessMm = 250.0, braced = true,
            supportSpacingMm = 3000.0, steelRatio = 0.006
        ) as TankWallSlenderness.Outcome.Assessed
        assertEquals(1.5, r.k, 1e-12)
        assertEquals(4500.0, r.effectiveHeightMm, 1e-9)
        assertEquals(18.0, r.slenderness, 1e-9)
        // 18.0 is above the 15 that makes a wall short, so it is a slender wall and 45 is its limit at 0.6 per cent.
        assertFalse("18.0 is above the short-wall limit of 15", r.isShort)
        assertEquals(45.0, r.limit, 1e-12)
        assertTrue(r.isOk)
        // The basis travels with the verdict: the bracing answer and the spacing it was computed on.
        assertTrue(r.braced)
        assertEquals(3000.0, r.supportSpacingMm, 1e-9)
    }

    @Test
    fun `below half the support spacing the arm is the height itself`() {
        // H 2000, Lf2 5000: H/Lf2 = 0.4, below 0.5, so k = 1.0 and He = H (Eq 6-54-a).
        val r = TankWallSlenderness.assess(
            clearHeightMm = 2000.0, thicknessMm = 200.0, braced = true,
            supportSpacingMm = 5000.0, steelRatio = 0.006
        ) as TankWallSlenderness.Outcome.Assessed
        assertEquals(1.0, r.k, 1e-12)
        assertEquals(2000.0, r.effectiveHeightMm, 1e-9)
        assertEquals(10.0, r.slenderness, 1e-9)
        assertTrue("10.0 is inside the 15 of a short braced wall", r.isShort)
    }

    @Test
    fun `above the support spacing the arm falls as Eq 6-54-c`() {
        // H 3000, Lf2 1000: H/Lf2 = 3.0, k = 1/(1+9) = 0.1, He = 300, t 250 -> 1.2.
        val r = TankWallSlenderness.assess(
            clearHeightMm = 3000.0, thicknessMm = 250.0, braced = true,
            supportSpacingMm = 1000.0, steelRatio = 0.006
        ) as TankWallSlenderness.Outcome.Assessed
        assertEquals(0.1, r.k, 1e-12)
        assertEquals(300.0, r.effectiveHeightMm, 1e-9)
        assertEquals(1.2, r.slenderness, 1e-9)
        assertTrue(r.isShort)
    }

    @Test
    fun `the braced limit is 40 above one per cent and 45 at or below it, as the print orders them`() {
        // H 3000, Lf2 3000, t 100: He 4500, lambda 45.0.
        val heavy = TankWallSlenderness.assess(
            clearHeightMm = 3000.0, thicknessMm = 100.0, braced = true,
            supportSpacingMm = 3000.0, steelRatio = 0.012
        ) as TankWallSlenderness.Outcome.Assessed
        assertEquals(45.0, heavy.slenderness, 1e-9)
        assertEquals("1.2 per cent takes the 40 of Table 6-13-b", 40.0, heavy.limit, 1e-12)
        assertFalse("45.0 is past the 40 the print allows above 1 per cent", heavy.isOk)

        val light = TankWallSlenderness.assess(
            clearHeightMm = 3000.0, thicknessMm = 100.0, braced = true,
            supportSpacingMm = 3000.0, steelRatio = 0.008
        ) as TankWallSlenderness.Outcome.Assessed
        assertEquals("0.8 per cent takes the 45 of Table 6-13-b", 45.0, light.limit, 1e-12)
        assertTrue("45.0 is exactly the limit at or below 1 per cent", light.isOk)
    }

    @Test
    fun `an unbraced wall is held to 30 and to the 10 that makes it short`() {
        // Same geometry, unbraced: lambda 18.0, limit 30, and 18.0 is past the 10 of a short unbraced wall.
        val r = TankWallSlenderness.assess(
            clearHeightMm = 3000.0, thicknessMm = 250.0, braced = false,
            supportSpacingMm = 3000.0, steelRatio = 0.006
        ) as TankWallSlenderness.Outcome.Assessed
        assertEquals(18.0, r.slenderness, 1e-9)
        assertEquals(30.0, r.limit, 1e-12)
        assertFalse("18.0 is past the 10 of a short unbraced wall", r.isShort)
        assertTrue(r.isOk)

        val thin = TankWallSlenderness.assess(
            clearHeightMm = 3000.0, thicknessMm = 120.0, braced = false,
            supportSpacingMm = 3000.0, steelRatio = 0.006
        ) as TankWallSlenderness.Outcome.Assessed
        assertEquals(37.5, thin.slenderness, 1e-9)
        assertFalse("37.5 is past the 30 an unbraced wall may have", thin.isOk)
    }

    @Test
    fun `a page that was not told the bracing condition is refused, not assumed`() {
        val r = TankWallSlenderness.assess(
            clearHeightMm = 3000.0, thicknessMm = 250.0, braced = null,
            supportSpacingMm = 3000.0, steelRatio = 0.006
        ) as TankWallSlenderness.Outcome.Refused
        assertEquals(TankWallSlenderness.KEY_BRACING, r.missingKey)
        assertEquals(TankWallSlenderness.NOTE_BRACING_REQUIRED, r.noteKey)
    }

    @Test
    fun `an open-top wall with one support is refused, and the row names the case the print does not give`() {
        // The print's two cases are more than one horizontal support (Eq 6-54) and one supporting wall (Eq 6-55).
        // A base support with nothing above it is neither, so there is no k to form - not a 2.0 the print never states.
        val r = TankWallSlenderness.assess(
            clearHeightMm = 3000.0, thicknessMm = 250.0, braced = true,
            supportSpacingMm = null, steelRatio = 0.006
        ) as TankWallSlenderness.Outcome.Refused
        assertEquals(TankWallSlenderness.KEY_SUPPORT_SPACING, r.missingKey)
        assertEquals(TankWallSlenderness.NOTE_SINGLE_SUPPORT, r.noteKey)
    }
}
