package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.aci.ACIAdvancedColumn
import com.civileg.app.domain.calculations.ecp.ECPAdvancedColumn
import com.civileg.app.domain.calculations.sbc.SBCAdvancedColumn
import com.civileg.app.domain.entities.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The effective length factor K on the live advanced-column path, per code, with hand numbers.
 *
 * Section 300 x 600, unsupported length L = 3.5 m, so k L in mm is 3500 k.
 *
 *  - SBC 304-CR-18 6.6.4.4.3: k shall be calculated from Ec and I of the framing; for
 *    nonsway members k shall be permitted to be taken as 1.0, and for sway members k shall be at least 1.0. The
 *    clause tabulates nothing by end condition, so 1.0 is the floor and an end condition can only raise it. The
 *    table the engine used to hold (FIXED/FIXED 0.65, FIXED/PINNED 0.80, average x 0.95 for a partial fixity) was
 *    the app's own, so two pins moved and two hold:
 *        FIXED/FIXED   2275 -> 3500 mm   (k 0.65 -> 1.00)
 *        FIXED/PINNED  2800 -> 3500 mm   (k 0.80 -> 1.00)
 *        PINNED/PINNED 3500 -> 3500 mm   (k 1.00 unchanged)
 *        FREE/FIXED    7000 -> 7000 mm   (k 2.00 unchanged, the end factor stands above the floor)
 *  - ECP 203-2025 6-4-5-1: that clause defines end cases 1 to 4 and takes H0/H from Table 6-10-أ for braced
 *    columns and Table 6-10-ب for unbraced ones. Braced:
 *    case 1 over 1 = 0.75, case 1 over 2 = 0.80, case 3 over 3 = 1.00. Unbraced: case 1 over 1 = 1.20, case 4
 *    over 1 = 2.20. Case 4 is a free end, a cantilever; the braced table carries no row or column for it, so that
 *    pair is refused with the reason and the way round rather than given a number. The max-of-the-two-ends rule
 *    that stood here was the app's own.
 *  - ACI 318M-14 6.6.4.4.3 is the clause SBC 304-CR-18 6.6.4.4.3 reproduces word for word, so the same 1.0 floor
 *    and the same absence of a table by end condition. The
 *    average clamped to [0.5, 1.0] that stood here was the app's own.
 */
class ColumnEffectiveLengthTest {

    private fun ends(top: EndCondition, bottom: EndCondition) = ColumnEndConditions(top, bottom)

    private fun ecp(top: EndCondition, bottom: EndCondition, braced: Boolean = true) =
        ECPAdvancedColumn().designAdvancedColumn(
            columnType = ColumnType.Rectangular(300.0, 600.0), fcu = 30.0, fy = 400.0,
            axialLoad = 1200.0, momentX = 80.0, momentY = 40.0, unsupportedLength = 3.5,
            endConditions = ends(top, bottom), connectedSlab = ConnectedSlabType.SOLID,
            hasCap = false, inventory = null, loadCombination = LoadCombination.DEAD_LIVE,
            columnPlacement = ColumnPlacement(ColumnPosition.INTERIOR), braced = braced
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

    // ── ECP: Tables 6-10-أ and 6-10-ب, H0/H by the pair of end cases ──
    @Test fun `ECP braced fixed-fixed takes 0_75 from Table 6-10-a case 1 over 1`() {
        // Table 6-10-أ, case 1 at both ends: 0.75. It was 0.65 from the app's own rule.
        assertEquals(2625.0, ecp(EndCondition.FIXED, EndCondition.FIXED), 1e-6)
    }

    @Test fun `ECP braced fixed over partially fixed takes 0_80, the pair and not one end`() {
        // Table 6-10-أ, case 1 at the top over case 2 at the bottom: 0.80. A table read with the ends swapped,
        // or read off one end alone, does not give 0.80 for this pair.
        assertEquals(2800.0, ecp(EndCondition.FIXED, EndCondition.PARTIAL_FIXED), 1e-6)
    }

    @Test fun `ECP braced pinned-pinned takes 1_00 from case 3 over 3`() {
        assertEquals(3500.0, ecp(EndCondition.PINNED, EndCondition.PINNED), 1e-6)
    }

    @Test fun `ECP unbraced fixed-fixed takes 1_20 from Table 6-10-b case 1 over 1`() {
        // The unbraced table prints its own values: case 1 over 1 is 1.20, not the braced 0.75.
        assertEquals(4200.0, ecp(EndCondition.FIXED, EndCondition.FIXED, braced = false), 1e-6)
    }

    @Test fun `ECP braced free at the top is refused, the braced table has no cantilever row`() {
        // A free end is case 4, a cantilever, and Table 6-10-أ has no row or column for it, so the engine stops
        // and says which pair it had no row on. The way round it gives, 2.20 H, is the next test.
        val thrown = assertThrows(IllegalArgumentException::class.java) {
            ecp(EndCondition.FREE, EndCondition.FIXED)
        }
        val message = thrown.message.orEmpty()
        assertTrue(message, message.contains("has no buckling length for end case 4 over case 1"))
        assertTrue(message, message.contains("cantilever"))
        assertTrue(message, message.contains("2.20 H"))
    }

    @Test fun `ECP unbraced free at the top takes 2_20 from case 4 over 1`() {
        // Table 6-10-ب prints case 4 over case 1 = 2.20 and case 4 in no other cell. It was 2.00, the app's own
        // max-of-the-two-ends read of the free end's own factor.
        assertEquals(7700.0, ecp(EndCondition.FREE, EndCondition.FIXED, braced = false), 1e-6)
    }

    // ── ACI: 6.6.4.4.3, k = 1.0 whatever the ends ──
    @Test fun `ACI braced fixed-fixed takes 1_00, was 0_65`() {
        assertEquals(3500.0, aci(EndCondition.FIXED, EndCondition.FIXED), 1e-6)
    }

    @Test fun `ACI pinned-pinned is sway so k is not below 1_00`() {
        assertEquals(3500.0, aci(EndCondition.PINNED, EndCondition.PINNED), 1e-6)
    }

    @Test fun `ACI fixed-pinned takes 1_00, the floor and not an average`() {
        assertEquals(3500.0, aci(EndCondition.FIXED, EndCondition.PINNED), 1e-6)
    }
}
