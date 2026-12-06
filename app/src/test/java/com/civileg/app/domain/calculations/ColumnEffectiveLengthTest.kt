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
 * Nothing pinned this before: `effectiveLengthFactor` appears in no test, so the factor each engine reads from
 * the end conditions (EndCondition.effectiveLengthFactor: FIXED 0.65, PINNED 1.0, ROLLER 1.0, FREE 2.0,
 * PARTIAL_FIXED 0.8) was free to move under every column number on the advanced page.
 *
 * The three codes combine the two ends differently, and this pins each mechanism on its own entry point:
 *  - ECP  ECPAdvancedColumn: k = max(top, bottom), He = k L.
 *  - ACI  ACIAdvancedColumn.calculateEffectiveLengthFactor: k = (top + bottom) / 2, clamped to [0.5, 1.0] when
 *         not sway, and to >= 1.0 when sway (any end PINNED, ROLLER or FREE).
 *  - SBC  SBCAdvancedColumn.getSBCEffectiveLengthFactor: its own table, FIXED/FIXED 0.65, PINNED/FIXED and
 *         FIXED/PINNED 0.80, PINNED/PINNED 1.00, otherwise max(top, bottom).
 *
 * Section 300 x 600, unsupported length L = 3.5 m, so k L in mm is 3500 k. The case the three codes disagree on
 * is FIXED/PINNED: ECP takes max(0.65, 1.0) = 1.0 and ACI is sway so k = 1.0, but SBC's table gives 0.80.
 */
class ColumnEffectiveLengthTest {

    private fun ends(top: EndCondition, bottom: EndCondition) = ColumnEndConditions(top, bottom)

    private fun ecp(top: EndCondition, bottom: EndCondition) = ECPAdvancedColumn().designAdvancedColumn(
        columnType = ColumnType.Rectangular(300.0, 600.0), fcu = 30.0, fy = 400.0,
        axialLoad = 1200.0, momentX = 80.0, momentY = 40.0, unsupportedLength = 3.5,
        endConditions = ends(top, bottom), connectedSlab = ConnectedSlabType.SOLID,
        hasCap = false, inventory = null, loadCombination = LoadCombination.DEAD_LIVE
    ).effectiveLength

    private fun aci(top: EndCondition, bottom: EndCondition) = ACIAdvancedColumn().designAdvancedColumn(
        columnType = ColumnType.Rectangular(300.0, 600.0), fcu = 30.0, fy = 400.0,
        axialLoad = 1200.0, momentX = 80.0, momentY = 40.0, unsupportedLength = 3.5,
        endConditions = ends(top, bottom), connectedSlab = ConnectedSlabType.SOLID,
        hasCap = false, inventory = null, loadCombination = LoadCombination.DEAD_LIVE
    ).effectiveLength

    private fun sbc(top: EndCondition, bottom: EndCondition) = SBCAdvancedColumn().designAdvancedColumn(
        columnType = ColumnType.Rectangular(300.0, 600.0), fcu = 30.0, fy = 400.0,
        axialLoad = 1200.0, momentX = 80.0, momentY = 40.0, unsupportedLength = 3.5,
        endConditions = ends(top, bottom), connectedSlab = ConnectedSlabType.SOLID,
        hasCap = false, inventory = null, loadCombination = LoadCombination.DEAD_LIVE
    ).effectiveLength

    // ── ECP: k = max of the two ends ──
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

    // ── ACI: average of the two ends, clamped by sway ──
    @Test fun `ACI braced fixed-fixed averages to 0_65`() {
        assertEquals(2275.0, aci(EndCondition.FIXED, EndCondition.FIXED), 1e-6)
    }

    @Test fun `ACI pinned-pinned is sway so k is not below 1_00`() {
        assertEquals(3500.0, aci(EndCondition.PINNED, EndCondition.PINNED), 1e-6)
    }

    @Test fun `ACI fixed-pinned averages 0_825 but sway lifts it to 1_00`() {
        assertEquals(3500.0, aci(EndCondition.FIXED, EndCondition.PINNED), 1e-6)
    }

    // ── SBC: its own table ──
    @Test fun `SBC braced fixed-fixed takes 0_65`() {
        assertEquals(2275.0, sbc(EndCondition.FIXED, EndCondition.FIXED), 1e-6)
    }

    @Test fun `SBC pinned-pinned takes 1_00`() {
        assertEquals(3500.0, sbc(EndCondition.PINNED, EndCondition.PINNED), 1e-6)
    }

    @Test fun `SBC fixed-pinned takes 0_80, where ECP and ACI take 1_00`() {
        assertEquals(2800.0, sbc(EndCondition.FIXED, EndCondition.PINNED), 1e-6)
    }
}
