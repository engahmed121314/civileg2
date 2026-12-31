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
 *  - ECP: the length comes from Eq 6-33a/b with the end-stiffness ratio alpha of Eq 6-35 (6-4-5-1: alpha is 1 at a
 *    fully fixed end and 10 at a hinged one), which is the same selection the columns page makes. It used to be
 *    k = max(top, bottom) of EndCondition.effectiveLengthFactor, and that number was wrong: ECP 203-2025 item 3 of the
 *    same clause permits Tables 6-10a and 6-10b as an alternative, whose braced fixed-fixed ratio is 0.75, while the
 *    alpha equation gives 0.80 - so 0.65 was in neither route, being the ACI alignment-chart value. One pin moves and
 *    two hold:
 *        FIXED/FIXED   2275 -> 2800 mm   (0.65 Ho -> Eq 6-33a at alpha 1, 1 = 0.80 Ho)
 *        PINNED/PINNED 3500 -> 3500 mm   (Eq 6-33a at alpha 10, 10 is capped at Ho)
 *        FREE/FIXED    7000 -> 7000 mm   (a free end has no alpha, so the end factor stands; see the note below)
 *  - ACI: the average clamped to [0.5, 1.0] when braced was the app's own, and 6.6.4.4.3 is now read: k = 1.0 for a
 *    nonsway member and at least 1.0 for a sway one. One pin moves: FIXED/FIXED 2275 -> 3500 mm (k 0.65 -> 1.00).
 *    PINNED/PINNED and FIXED/PINNED were already at 1.00 and hold.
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

    // ── ECP: Eq 6-33a with alpha from the end condition ──
    @Test fun `ECP braced fixed-fixed takes 0_80 of Ho`() {
        // 3500 x min(1.0, 0.7 + 0.05 x (1 + 1), 0.85 + 0.05 x 1) = 3500 x 0.80 = 2800. This read 2275 before, which is
        // 0.65 Ho: the ACI alignment-chart factor, which is in neither Eq 6-33 nor Table 6-10a (0.75 for case 1-1).
        assertEquals(2800.0, ecp(EndCondition.FIXED, EndCondition.FIXED), 1e-6)
    }

    @Test fun `ECP pinned-pinned takes 1_00`() {
        assertEquals(3500.0, ecp(EndCondition.PINNED, EndCondition.PINNED), 1e-6)
    }

    @Test fun `ECP free at the top takes 2_00, the larger end and not the smaller`() {
        // A free end has no alpha on the clause's 1-to-10 range, so this column keeps the end factor: max(2.0, 0.65) =
        // 2.0, and a min() here would give 2275, which is the value this assertion is written to reject.
        assertEquals(7000.0, ecp(EndCondition.FREE, EndCondition.FIXED), 1e-6)
    }

    // ── ACI: unchanged, and an open item in the engine ──
    @Test fun `ACI braced fixed-fixed takes 1_00 per 6_6_4_4_3`() {
        // ACI 318 6.6.4.4.3: for a nonsway member k shall be permitted to be taken as 1.0. The 0.65 this read before
        // was the app's own average of the alignment-chart factors clamped to [0.5, 1.0], which is not a route the
        // clause offers, so k Lu is the unsupported length itself: 3500 mm.
        assertEquals(3500.0, aci(EndCondition.FIXED, EndCondition.FIXED), 1e-6)
    }

    @Test fun `ACI pinned-pinned is sway so k is not below 1_00`() {
        assertEquals(3500.0, aci(EndCondition.PINNED, EndCondition.PINNED), 1e-6)
    }

    @Test fun `ACI fixed-pinned averages 0_825 but sway lifts it to 1_00`() {
        assertEquals(3500.0, aci(EndCondition.FIXED, EndCondition.PINNED), 1e-6)
    }
}
