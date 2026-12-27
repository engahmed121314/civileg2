// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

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
    fun `a biaxial demand reaches the sizing`() {
        // My 200 kN.m with Mx 60: the lever arm chose 1810 mm2, the interaction needs 7854. The two biaxial verdict
        // methods that used to disagree about this section are gone; the sizing contour reports it at 0.910 and is the
        // only verdict, so this test now only pins that the steel is the interaction's. See
        // AciColumnOneBiaxialVerdictTest for the verdict itself.
        val advancedResult = advanced(60.0, 200.0)
        val basicResult = basic(60.0, 200.0)
        assertEquals(
            "the interaction's steel, not the lever arm's",
            basicResult.astProvided, advancedResult.reinforcementResult.astProvided, 1e-6
        )
        assertTrue(
            "and it is the steel the interaction demands, well above the 1 per cent minimum: ${basicResult.astProvided}",
            advancedResult.reinforcementResult.astProvided > 0.02 * 400.0 * 400.0
        )
    }

    @Test
    fun `the load where the two used to disagree by fifteen per cent now agrees`() {
        val advancedResult = advanced(60.0, 40.0, 2500.0)
        val basicResult = basic(60.0, 40.0, 2500.0)
        assertEquals(basicResult.astProvided, advancedResult.reinforcementResult.astProvided, 1e-6)
    }
}
