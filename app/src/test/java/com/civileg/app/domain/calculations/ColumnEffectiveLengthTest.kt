package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.aci.ACIAdvancedColumn
import com.civileg.app.domain.calculations.ecp.ECPAdvancedColumn
import com.civileg.app.domain.calculations.sbc.SBCAdvancedColumn
import com.civileg.app.domain.entities.*
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The effective length factor K on the live advanced-column path, per code, with hand numbers.
 *
 * Section 300 x 600, unsupported length L = 3.5 m, so k L in mm is 3500 k.
 *
 *  - SBC: SBC 304-CR-18 6.6.4.4.3 permits k = 1.0 for a nonsway member and requires at least 1.0 for a sway member,
 *    and it tabulates nothing by end condition. The engine takes the larger of 1.0 and the end-condition factor now.
 *    The table it used to hold was the app's own invention, so two pins move and two hold:
 *        FIXED/FIXED   2275 -> 3500 mm   (k 0.65 -> 1.00)
 *        FIXED/PINNED  2800 -> 3500 mm   (k 0.80 -> 1.00)
 *        PINNED/PINNED 3500 -> 3500 mm   (k 1.00 unchanged)
 *        FREE/FIXED    7000 -> 7000 mm   (k 2.00 unchanged, the end factor stands above the floor)
 *  - ECP: 6-4-5-1, Eq 6-33 braced and 6-34 unbraced, forms He from the two end-restraint factors alpha1 and alpha2 -
 *    the ends do not reach it. At the default alpha 10 He is H0 braced, so the three end-condition pins below collapse
 *    to one number where they used to read 0.65, 1.00 and 2.00; a separate test pins the alphas.
 *  - ACI: the average clamped to [0.5, 1.0] when braced and to at least 1.0 when sway is an open item in the
 *    engine: the clause it is supposed to come from has not been read, so the numbers are untouched.
 */
class ColumnEffectiveLengthTest {

    private fun ends(top: EndCondition, bottom: EndCondition) = ColumnEndConditions(top, bottom)

    private fun ecp(top: EndCondition, bottom: EndCondition, alpha1: Double = 10.0, alpha2: Double = 10.0) =
        ECPAdvancedColumn().designAdvancedColumn(
        columnType = ColumnType.Rectangular(300.0, 600.0), fcu = 30.0, fy = 400.0,
        axialLoad = 1200.0, momentX = 80.0, momentY = 40.0, unsupportedLength = 3.5,
        endConditions = ends(top, bottom), connectedSlab = ConnectedSlabType.SOLID,
        hasCap = false, inventory = null, loadCombination = LoadCombination.DEAD_LIVE,
        columnPlacement = ColumnPlacement(ColumnPosition.INTERIOR)
    , braced = true, alpha1 = alpha1, alpha2 = alpha2).effectiveLength

    private fun aci(top: EndCondition, bottom: EndCondition) = ACIAdvancedColumn().designAdvancedColumn(
        columnType = ColumnType.Rectangular(300.0, 600.0), fcu = 30.0, fy = 400.0,
        axialLoad = 1200.0, momentX = 80.0, momentY = 40.0, unsupportedLength = 3.5,
        endConditions = ends(top, bottom), connectedSlab = ConnectedSlabType.SOLID,
        hasCap = false, inventory = null, loadCombination = LoadCombination.DEAD_LIVE,
        columnPlacement = ColumnPlacement(ColumnPosition.INTERIOR)
    ).effectiveLength

    private fun sbc(top: EndCondition, bottom: EndCondition) = SBCAdvancedColumn().designAdvancedColumn(
        columnType = ColumnType.Rectangular(300.0, 600.0), fcu = 30.0, fy = 400.0,
        axialLoad = 1200.0, momentX = 80.0, momentY = 40.0, unsupportedLength = 3.5,
        endConditions = ends(top, bottom), connectedSlab = ConnectedSlabType.SOLID,
        hasCap = false, inventory = null, loadCombination = LoadCombination.DEAD_LIVE,
        columnPlacement = ColumnPlacement(ColumnPosition.INTERIOR)
    ).effectiveLength

    // ── SBC: 6.6.4.4.3, k = 1.0 whatever the ends ──
    @Test fun `SBC fixed-fixed takes 1_00, was 0_65`() {
        assertEquals(3500.0, sbc(EndCondition.FIXED, EndCondition.FIXED), 1e-6)
    }

    @Test fun `SBC fixed-pinned takes 1_00, was 0_80`() {
        assertEquals(3500.0, sbc(EndCondition.FIXED, EndCondition.PINNED), 1e-6)
    }

    @Test fun `SBC pinned-pinned takes 1_00, unchanged`() {
        assertEquals(3500.0, sbc(EndCondition.PINNED, EndCondition.PINNED), 1e-6)
    }

    @Test fun `SBC free at the top keeps 2_00, the end factor stands above the 1_0 floor`() {
        // 1.0 is the floor for a sway member. A free end's own factor, 2.0, is above it, so it stands: k = 2.0.
        assertEquals(7000.0, sbc(EndCondition.FREE, EndCondition.FIXED), 1e-6)
    }

    // ── ECP: 6-4-5-1 Eq 6-33, He from alpha1 and alpha2, and the ends no longer reach it ──
    @Test fun `ECP fixed-fixed takes He = H0 at alpha 10, was 0_65 H0`() {
        assertEquals(3500.0, ecp(EndCondition.FIXED, EndCondition.FIXED), 1e-6)
    }

    @Test fun `ECP pinned-pinned is unchanged at He = H0`() {
        assertEquals(3500.0, ecp(EndCondition.PINNED, EndCondition.PINNED), 1e-6)
    }

    @Test fun `ECP free at the top is He = H0 as well, was 2_00 H0`() {
        // max(2.0, 0.65) = 2.0. A min() here would give 2275, which is the value this assertion is written to reject.
        assertEquals(3500.0, ecp(EndCondition.FREE, EndCondition.FIXED), 1e-6)
    }

    /**
     * The clause's own numbers, at the fixture's 3.5 m: Eq 6-33 is the least of H0, H0 (0.7 + 0.05 (alpha1 + alpha2))
     * and H0 (0.85 + 0.05 min(alpha1, alpha2)), with both alphas held to 1..10. So alpha 1 gives 0.8 H0 = 2800 mm, and
     * a value outside the range clamps to the nearest end of it rather than shortening He.
     */
    @Test fun `ECP alphas form He and the rule clamps them to 1 and 10`() {
        assertEquals("alpha 1 gives 0.8 H0", 2800.0, ecp(EndCondition.FIXED, EndCondition.FIXED, 1.0, 1.0), 1e-6)
        assertEquals("alpha 0 clamps up to 1", 2800.0, ecp(EndCondition.FIXED, EndCondition.FIXED, 0.0, 0.0), 1e-6)
        assertEquals("alpha 50 clamps down to 10", 3500.0, ecp(EndCondition.FIXED, EndCondition.FIXED, 50.0, 50.0), 1e-6)
        assertEquals("the two alphas enter separately: 0.85 + 0.05 min = 0.95 H0",
            3325.0, ecp(EndCondition.FIXED, EndCondition.FIXED, 5.0, 2.0), 1e-6)
    }

    // ── ACI: unchanged, and an open item in the engine ──
    @Test fun `ACI braced fixed-fixed averages to 0_65`() {
        assertEquals(2275.0, aci(EndCondition.FIXED, EndCondition.FIXED), 1e-6)
    }

    @Test fun `ACI pinned-pinned is sway so k is not below 1_00`() {
        assertEquals(3500.0, aci(EndCondition.PINNED, EndCondition.PINNED), 1e-6)
    }

    @Test fun `ACI fixed-pinned averages 0_825 but sway lifts it to 1_00`() {
        assertEquals(3500.0, aci(EndCondition.FIXED, EndCondition.PINNED), 1e-6)
    }
}
