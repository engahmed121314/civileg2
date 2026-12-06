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
 *  - ECP: k = max(top, bottom) is the app's own rule - no ECP 203 clause read here tabulates k by end condition -
 *    and it is unchanged, so these pins hold.
 *  - ACI: ACI 318-14 6.6.4.4.3, read from the SBC 304-CR-18 print, permits k = 1.0 for a nonsway member and requires
 *    at least 1.0 for a sway member. The engine takes 1.0 when braced, so one pin moves and two hold:
 *        FIXED/FIXED   2275 -> 3500 mm   (k 0.65 -> 1.00, the clamp was the app's rule)
 *        PINNED/PINNED 3500 -> 3500 mm   (sway, floor 1.00)
 *        FIXED/PINNED  3500 -> 3500 mm   (sway, average 0.825 lifted to the floor)
 */
class ColumnEffectiveLengthTest {

    private fun ends(top: EndCondition, bottom: EndCondition) = ColumnEndConditions(top, bottom)

    private fun ecp(top: EndCondition, bottom: EndCondition) = ECPAdvancedColumn().designAdvancedColumn(
        columnType = ColumnType.Rectangular(300.0, 600.0), fcu = 30.0, fy = 400.0,
        axialLoad = 1200.0, momentX = 80.0, momentY = 40.0, unsupportedLength = 3.5,
        endConditions = ends(top, bottom), connectedSlab = ConnectedSlabType.SOLID,
        hasCap = false, inventory = null, loadCombination = LoadCombination.DEAD_LIVE,
        columnPlacement = ColumnPlacement(ColumnPosition.INTERIOR)
    ).effectiveLength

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

    // ── ECP: k = max of the two ends, the app's own rule ──
    @Test fun `ECP braced fixed-fixed takes 0_65`() {
        assertEquals(2275.0, ecp(EndCondition.FIXED, EndCondition.FIXED), 1e-6)
    }

    @Test fun `ECP pinned-pinned takes 1_00`() {
        assertEquals(3500.0, ecp(EndCondition.PINNED, EndCondition.PINNED), 1e-6)
    }

    @Test fun `ECP free at the top takes 2_00, the larger end and not the smaller`() {
        // max(2.0, 0.65) = 2.0. A min() here would give 2275, which is the value this assertion is written to reject.
        assertEquals(7000.0, ecp(EndCondition.FREE, EndCondition.FIXED), 1e-6)
    }

    // ── ACI: 6.6.4.4.3's permitted 1.0 for a nonsway member ──
    @Test fun `ACI braced fixed-fixed takes 1_00, was 0_65`() {
        // The clamp that produced 0.65 was the app's own rule, not the clause's: ACI 318-14 6.6.4.4.3 permits k = 1.0
        // for a nonsway member, and the computed path needs beam and column stiffnesses this page does not take.
        assertEquals(3500.0, aci(EndCondition.FIXED, EndCondition.FIXED), 1e-6)
    }

    @Test fun `ACI pinned-pinned is sway so k is not below 1_00`() {
        assertEquals(3500.0, aci(EndCondition.PINNED, EndCondition.PINNED), 1e-6)
    }

    @Test fun `ACI fixed-pinned averages 0_825 but sway lifts it to 1_00`() {
        assertEquals(3500.0, aci(EndCondition.FIXED, EndCondition.PINNED), 1e-6)
    }
}
