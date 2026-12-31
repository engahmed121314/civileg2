package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.calculations.ColumnPlacement
import com.civileg.app.domain.calculations.ColumnPosition
import com.civileg.app.domain.entities.ColumnEndConditions
import com.civileg.app.domain.entities.ColumnType
import com.civileg.app.domain.entities.ConnectedSlabType
import com.civileg.app.domain.entities.EndCondition
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The advanced ACI column and the basic one are two pages designing the same column, and until now they sized the steel
 * by two different methods. The basic engine sizes from a strain-compatibility biaxial contour. The advanced engine
 * sized from max(axial area, Mu/(0.8 d fy)): a lever arm that is not an interaction, and the larger of two areas derived
 * separately, so a column under axial load and moment together was sized as if it carried them one at a time.
 *
 * At 400 x 400, fcu 30, fy 420, Pu 1500 kN, Mx 60 kN.m, My 200 kN.m the advanced page chose 1810 mm2 where the contour
 * needs 7854, and the biaxial check it runs afterwards called that section unsafe while the reinforcement result called
 * it safe. Every assertion here fails on the tree before the advanced engine was given the same sizing method.
 *
 * On a slender column the two pages still differ, and that difference is not a sizing method but a stiffness. Both now
 * magnify about k Lu with k = 1.0 (6.6.4.4.3), so He is the same on both. The columns page takes (EI)eff =
 * (0.2 Ec Ig + Es Ise)/(1 + beta_dns) (6.6.4.4.4(b)) with the steel from its own first, first-order sizing, and
 * re-sizes once with the delta that gives; the advanced page takes 0.4 Ec Ig/(1 + beta_dns) (6.6.4.4.4(a)), per axis,
 * out of ACIColumn.calculateSlendernessEffect. Counting the steel makes the columns page's member the stiffer one, so
 * its delta is the smaller of the two, and on these fixtures the two deltas land on different bar sets. That is the
 * divergence the last two tests assert: the advanced door is never the smaller, and the ratio is pinned.
 */
class AciAdvancedColumnSizingTest {

    private val engine = ACIAdvancedColumn()

    private fun advanced(mx: Double, my: Double, pu: Double = 1500.0) = engine.designAdvancedColumn(
        columnType = ColumnType.Rectangular(400.0, 400.0),
        fcu = 30.0, fy = 420.0, axialLoad = pu, momentX = mx, momentY = my,
        unsupportedLength = 3.0,
        endConditions = ColumnEndConditions(EndCondition.FIXED, EndCondition.FIXED),
        connectedSlab = ConnectedSlabType.FLAT, hasCap = false, inventory = null,
        loadCombination = LoadCombination.DEAD_LIVE,
        columnPlacement = ColumnPlacement(ColumnPosition.INTERIOR)
    )

    private fun basic(mx: Double, my: Double, pu: Double = 1500.0) =
        ACIColumn().calculateReinforcement(30.0, 420.0, 400.0, 400.0, pu, mx, my, LoadCombination.DEAD_LIVE)

    @Test
    fun `the two pages size the same steel for the same section and loads`() {
        val advancedResult = advanced(60.0, 40.0)
        val basicResult = basic(60.0, 40.0)
        assertEquals(
            "the steel the interaction needs, not a lever-arm estimate",
            basicResult.astProvided, advancedResult.reinforcementResult.astProvided, 1e-6
        )
        assertEquals(basicResult.numberOfBars, advancedResult.reinforcementResult.numberOfBars)
    }

    @Test
    fun `a biaxial demand reaches the sizing, and the two doors diverge on a slender column`() {
        // My 200 kN.m with Mx 60: the lever arm chose 1810 mm2, the interaction needs 9651. The two biaxial verdict
        // methods that used to disagree about this section are gone; the sizing contour is the only verdict, so this
        // test pins that the steel is the interaction's. See AciColumnOneBiaxialVerdictTest for the verdict.
        // The column is now magnified about k Lu with k = 1.0 (ACI 6.6.4.4.3) on both doors, so the design moment is
        // larger than the first-order one and the interaction asks for more steel than the 7854 the contour needs
        // first-order. What the two doors no longer do is agree: see the class comment for the two stiffnesses.
        val advancedResult = advanced(60.0, 200.0)
        val basicResult = basic(60.0, 200.0)
        assertEquals("the columns page's own steel, unchanged on this branch", 7853.98, basicResult.astProvided, 0.5)
        assertEquals("and the advanced page's, 23 per cent more", 9650.97,
            advancedResult.reinforcementResult.astProvided, 0.5)
        assertTrue(
            "the advanced door must never size less than the columns page on the same section and loads: " +
                "${advancedResult.reinforcementResult.astProvided} against ${basicResult.astProvided}",
            advancedResult.reinforcementResult.astProvided >= basicResult.astProvided
        )
        assertEquals(
            "the ratio the two stiffnesses make on this fixture: 9650.97 / 7853.98",
            1.2288, advancedResult.reinforcementResult.astProvided / basicResult.astProvided, 1e-3
        )
        assertTrue(
            "and the advanced steel is still well above the 1 per cent minimum",
            advancedResult.reinforcementResult.astProvided > 0.02 * 400.0 * 400.0
        )
    }

    @Test
    fun `the load where the two used to disagree by fifteen per cent now diverges by the stiffness`() {
        // The same 60 / 40 pair at 2500 kN instead of 1500. This pair used to be the one where the lever-arm sizing
        // disagreed with the contour by fifteen per cent; the sizing now agrees, and what is left is the stiffness
        // difference the class comment describes, so the advanced door is the larger here too.
        val advancedResult = advanced(60.0, 40.0, 2500.0)
        val basicResult = basic(60.0, 40.0, 2500.0)
        assertEquals("the columns page's steel on this pair", 4561.59, basicResult.astProvided, 0.5)
        assertEquals("and the advanced page's", 5321.86, advancedResult.reinforcementResult.astProvided, 0.5)
        assertTrue(
            "the advanced door must never size less than the columns page on the same section and loads: " +
                "${advancedResult.reinforcementResult.astProvided} against ${basicResult.astProvided}",
            advancedResult.reinforcementResult.astProvided >= basicResult.astProvided
        )
        assertEquals(
            "the ratio on this pair: 5321.86 / 4561.59",
            1.1667, advancedResult.reinforcementResult.astProvided / basicResult.astProvided, 1e-3
        )
    }
}
