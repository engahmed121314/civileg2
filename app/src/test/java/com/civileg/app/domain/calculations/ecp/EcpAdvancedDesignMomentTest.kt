package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.ColumnPlacement
import com.civileg.app.domain.calculations.ColumnPosition
import com.civileg.app.domain.entities.ColumnEndConditions
import com.civileg.app.domain.entities.ColumnType
import com.civileg.app.domain.entities.ConnectedSlabType
import com.civileg.app.domain.entities.EndCondition
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * 6-38's design moment, carried on the ECP result.
 *
 * The card prints "Design moment X = delta x M2" only when the result carries one
 * (AdvancedDesignScreen: r.designMomentX?.let { ... }), and ECPAdvancedColumn never set the field while
 * SBCAdvancedColumn and ACIAdvancedColumn both did - so on the Egyptian code that row could not appear at all, on a
 * slender column whose whole point is that a second-order moment exists.
 *
 * The number is 6-38's largest of four, not the entered moment: M2, M1 + Madd, M1 + Madd/2 and P e_min. The arithmetic
 * is written beside each assertion rather than recorded from a run.
 *
 * Section 300 x 600, fcu 30, fy 400, Pu 900 kN, Mx 80 kN.m, My 40 kN.m, fixed ends braced, so Eq 6-33a gives
 * He = 0.80 Ho (alpha = 1 at each end). t is the side in the plane of bending: the depth, 600 mm, for a moment about X
 * and the width, 300 mm, for a moment about Y, which is what the engine passes as sectionDepth and sectionWidth.
 */
class EcpAdvancedDesignMomentTest {

    private fun design(lengthM: Double) = ECPAdvancedColumn().designAdvancedColumn(
        columnPlacement = ColumnPlacement(ColumnPosition.INTERIOR),
        columnType = ColumnType.Rectangular(300.0, 600.0),
        fcu = 30.0, fy = 400.0, axialLoad = 900.0, momentX = 80.0, momentY = 40.0,
        unsupportedLength = lengthM,
        endConditions = ColumnEndConditions(EndCondition.FIXED, EndCondition.FIXED),
        connectedSlab = ConnectedSlabType.SOLID, hasCap = false, inventory = null,
        loadCombination = LoadCombination.DEAD_LIVE, braced = true
    )

    @Test
    fun `a slender column carries 6-38's design moment about both axes`() {
        // He = 0.80 x 7000 = 5600 mm. About X, t = 600: lambda = 5600 / 600 = 9.333, below the braced 15, so no Madd
        // about X. About Y, t = 300: lambda = 18.667, above 15, so delta = lambda^2 t / 2000 = 348.44 x 300 / 2000 =
        // 52.267 mm and Madd = P delta = 900 x 52.267 / 1000 = 47.04 kN.m (6-36, 6-37b).
        // About Y the candidates are M2 = 40, M1 + Madd = 0.4 x 40 + 0.6 x 40 + 47.04 = 87.04, M1 + Madd/2 = 63.52 and
        // P e_min = 900 x max(0.05 x 300, 20) / 1000 = 18, so the design moment about Y is 87.04 kN.m.
        // About X nothing is slender, so 6-38 is not entered: M2 = 80 governs and the design moment is the entered 80.
        val r = design(7.0)
        val mx = r.designMomentX
        val my = r.designMomentY
        assertNotNull("a slender column carries a design moment about X", mx)
        assertNotNull("and about Y", my)
        assertEquals("about X, short, so M2 = 80 kN.m stands", 80.0, mx!!, 1e-6)
        assertEquals("about Y: M1 + Madd = 87.04 kN.m governs", 87.04, my!!, 0.05)
    }

    @Test
    fun `a short column carries none, because 6-38 is not entered`() {
        // He = 0.80 x 3000 = 2400 mm: lambda is 2400/600 = 4.0 about X and 2400/300 = 8.0 about Y, both below the braced
        // 15, so the column is short and no second-order moment exists. Null here is the statement that 6-38 did not
        // run - a zero or the first-order moment would both read as a design moment that was computed.
        val r = design(3.0)
        assertNull("no design moment about X on a short column", r.designMomentX)
        assertNull("nor about Y", r.designMomentY)
    }
}
