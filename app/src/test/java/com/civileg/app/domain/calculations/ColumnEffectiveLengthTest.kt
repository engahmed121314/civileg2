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
 *  - ACI: 6.6.4.4.3 permits k = 1.0 for a nonsway member and requires at least 1.0 for a sway member, and its
 *    commentary recommends 1.0 for a braced member. The engine took the average of the two end factors, clamped to
 *    [0.5, 1.0], which is the alignment-chart value for a member with a frame analysis behind it and is 35 per cent
 *    short of this one on He. The nonsway branch now returns 1.0 and the sway branch keeps the chart floored at 1.0:
 *        FIXED/FIXED   2275 -> 3500 mm   (k 0.65 -> 1.00)
 *        FIXED/PINNED  3500 mm           (the governing end gives 0.80, the sway floor lifts it to 1.00)
 *        PINNED/PINNED 3500 mm           (sway, so k is not below 1.00)
 *        FREE/FIXED    4637.5 -> 7000 mm (k 1.325 -> 2.00: the sway branch takes the larger end factor, not the average)
 */
class ColumnEffectiveLengthTest {

    private fun ends(top: EndCondition, bottom: EndCondition) = ColumnEndConditions(top, bottom)

    private fun ecp(top: EndCondition, bottom: EndCondition) = ECPAdvancedColumn().designAdvancedColumn(
        columnType = ColumnType.Rectangular(300.0, 600.0), fcu = 30.0, fy = 400.0,
        axialLoad = 1200.0, momentX = 80.0, momentY = 40.0, unsupportedLength = 3.5,
        endConditions = ends(top, bottom), connectedSlab = ConnectedSlabType.SOLID,
        hasCap = false, inventory = null, loadCombination = LoadCombination.DEAD_LIVE,
        columnPlacement = ColumnPlacement(ColumnPosition.INTERIOR)
    , braced = true).effectiveLength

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

    // ── ACI: 6.6.4.4.3, k = 1.0 on a nonsway member ──
    @Test fun `ACI braced fixed-fixed takes 1_00, was 0_65`() {
        // 6.6.4.4.3 permits k = 1.0 for a nonsway member and its commentary recommends it for a braced member; a lower
        // value needs a frame analysis with I from 6.6.3.1.1 and Ec from 19.2.2, which this path does not run. The old
        // 0.65 was the average of the two end factors, the alignment-chart value for a member that has had that
        // analysis, and it understated He by 35 per cent on every fixed-ended braced ACI column.
        assertEquals(3500.0, aci(EndCondition.FIXED, EndCondition.FIXED), 1e-6)
    }

    @Test fun `ACI pinned-pinned is sway so k is not below 1_00`() {
        assertEquals(3500.0, aci(EndCondition.PINNED, EndCondition.PINNED), 1e-6)
    }

    @Test fun `ACI fixed-pinned takes the governing end 0_80, and sway lifts it to 1_00`() {
        assertEquals(3500.0, aci(EndCondition.FIXED, EndCondition.PINNED), 1e-6)
    }

    @Test fun `ACI free at the top takes 2_00, not the average 1_325`() {
        // A cantilever is free at one end, and that end is the whole reason it sways. max(2.0, 0.65) = 2.0 gives 7000 mm;
        // the average, 1.325, gives 4637.5 mm on the same 3.5 m member - 34 per cent short, and short in the permissive
        // direction, since a shorter He is a smaller slenderness and a smaller second-order moment.
        assertEquals(7000.0, aci(EndCondition.FREE, EndCondition.FIXED), 1e-6)
    }
}
