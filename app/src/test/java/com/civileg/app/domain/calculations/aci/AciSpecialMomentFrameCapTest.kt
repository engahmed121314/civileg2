package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ACI's ceiling depends on the frame, and the frame is a thing the caller has to say.
 *
 * ACI 318M-14 10.6.1.1 caps every column at 0.08Ag; 18.7.4.1 caps a column of a special moment frame at 0.06Ag - "Area of
 * longitudinal reinforcement, Ast, shall be at least 0.01Ag and shall not exceed 0.06Ag". The engine applied 0.08 to
 * every column, so a special moment frame column at 7 per cent passed a check against the wrong ceiling. The flag now
 * travels, and this is the pair that proves both halves: the same input with the frame flag off still passes at 8 per
 * cent, and with it on refuses at 6.
 *
 * The fixture is the case the grid found, 300 x 300 at fcu 25 and Pu 2000 kN pure axial, where the design lands at 7.15
 * per cent - inside the general ceiling and outside the special one.
 */
class AciSpecialMomentFrameCapTest {

    private val engine = ACIColumn()

    private fun design(specialMomentFrame: Boolean) = engine.calculateReinforcement(
        fcu = 25.0, fy = 420.0, width = 300.0, depth = 300.0,
        axialLoad = 2000.0, momentX = 0.0, momentY = 0.0,
        loadCombination = LoadCombination.DEAD_LIVE,
        specialMomentFrame = specialMomentFrame
    )

    @Test
    fun `a column at 7 per cent passes the general ceiling and refuses the special one`() {
        val ordinary = design(specialMomentFrame = false)
        val special = design(specialMomentFrame = true)

        assertEquals(
            "the general ceiling is 10.6.1.1's 8 per cent and this design sits at 7.15, so it passes",
            7.15, 100.0 * ordinary.astProvided / (300.0 * 300.0), 0.01
        )
        assertTrue("the general column passes", ordinary.isSafe)

        assertEquals(
            "the special moment frame ceiling is 18.7.4.1's 6 per cent, so the same design refuses",
            false, special.isSafe
        )
        assertEquals(
            "and it reports the largest set the section legally holds inside that ceiling - four bars of the " +
                "smallest diameter, because nothing on a 300 square clears 6 per cent and the clear-spacing rule together",
            616.0, special.astProvided, 1.0
        )
        assertTrue(
            "the reported set is inside the 6 per cent ceiling: ${special.astProvided} mm2",
            special.astProvided <= 0.06 * 300.0 * 300.0 + 1e-6
        )
    }

    @Test
    fun `the advanced card's row names the ceiling the design was formed at, not a constant`() {
        fun row(specialMomentFrame: Boolean) = ACIAdvancedColumn().designAdvancedColumn(
            columnPlacement = com.civileg.app.domain.calculations.ColumnPlacement(
                com.civileg.app.domain.calculations.ColumnPosition.INTERIOR
            ),
            columnType = com.civileg.app.domain.entities.ColumnType.Rectangular(400.0, 400.0),
            fcu = 30.0, fy = 420.0, axialLoad = 1500.0, momentX = 90.0, momentY = 0.0,
            unsupportedLength = 3.5,
            endConditions = com.civileg.app.domain.entities.ColumnEndConditions(
                com.civileg.app.domain.entities.EndCondition.FIXED,
                com.civileg.app.domain.entities.EndCondition.FIXED
            ),
            connectedSlab = com.civileg.app.domain.entities.ConnectedSlabType.SOLID,
            hasCap = false, inventory = null, loadCombination = LoadCombination.DEAD_LIVE,
            isSeismicZone = specialMomentFrame
        ).longitudinalSteelCheck

        val general = row(specialMomentFrame = false)
        val special = row(specialMomentFrame = true)

        assertTrue("the row is formed on both columns", general != null && special != null)
        assertEquals("10.6.1.1 allows 8 per cent", 8.0, general!!.limitPercent, 1e-9)
        assertEquals("18.7.4.1 allows 6 per cent", 6.0, special!!.limitPercent, 1e-9)
        assertTrue("the general row names its clause", general.clause.contains("10.6.1.1"))
        assertTrue("the special row names its clause", special.clause.contains("18.7.4.1"))
        assertEquals(
            "and the row's verdict is the ratio against that ceiling, not two numbers side by side",
            special.ratioPercent <= special.limitPercent, special.isSafe
        )
    }
}
