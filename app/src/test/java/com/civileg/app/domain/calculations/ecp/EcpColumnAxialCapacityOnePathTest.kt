// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.ColumnPlacement
import com.civileg.app.domain.calculations.ColumnPosition
import com.civileg.app.domain.entities.AdvancedColumnResult
import com.civileg.app.domain.entities.ColumnEndConditions
import com.civileg.app.domain.entities.ColumnType
import com.civileg.app.domain.entities.ConnectedSlabType
import com.civileg.app.domain.entities.EndCondition
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * One column, one axial capacity, and one name for it.
 *
 * ECP 203 Eq 4-12-a states the design axial resistance of a column with separate ties as
 * 0.35 fcu (Ac - Asc) + 0.67 fy Asc, compared with Pu(applied), which the symbol list beside the equation names as the
 * largest load under the ultimate combinations. The two coefficients are printed, so they already carry the material
 * factors and the 0.8 of the approximation.
 *
 * The advanced column page used to form the same equation a second time with those factors written out -
 * 0.8 x (0.67 fcu / 1.5 (Ag - Asc) + fy / 1.15 Asc) - which is 2.66 per cent more capacity for the same steel, so the
 * same column was reported at two axial capacities depending on which page ran. It also formed its Capacity card before
 * the steel was designed, on the default 0.8 per cent of Ag, while the 6-4-5-b ratio beside it was formed on the steel
 * designed.
 *
 * Eq 4-12-a is also written for e not above max(0.05 t, 20 mm). Outside that domain the number it gives is the axial
 * capacity at zero eccentricity - the reference a biaxial check forms its exponent on - and not the design capacity at
 * the eccentricity entered, so the result says which of the two a reader is looking at.
 *
 * Every figure below is hand arithmetic, written out, so a reader can repeat it.
 */
class EcpColumnAxialCapacityOnePathTest {

    private val columnsPage = ECPColumn(40.0)

    private fun advanced(momentX: Double = 3.0): AdvancedColumnResult = ECPAdvancedColumn().designAdvancedColumn(
        columnPlacement = ColumnPlacement(ColumnPosition.INTERIOR),
        columnType = ColumnType.Rectangular(300.0, 300.0),
        fcu = 30.0,
        fy = 420.0,
        axialLoad = 300.0,
        momentX = momentX,
        momentY = 0.0,
        unsupportedLength = 3.0,
        endConditions = ColumnEndConditions(EndCondition.FIXED, EndCondition.FIXED),
        connectedSlab = ConnectedSlabType.SOLID,
        hasCap = false,
        inventory = null,
        loadCombination = LoadCombination.DEAD_LIVE
    )

    @Test
    fun `the printed coefficients are the capacity and the written-out factors are not`() {
        // 300 x 300 at fcu 30, fy 420, 8 x 16 mm bars = 1608 mm2 of steel.
        // Printed: 0.35 x 30 x (90 000 - 1 608) = 928 116 N; 0.67 x 420 x 1 608 = 452 491.2 N;
        //          total 1 380 607.2 N = 1380.61 kN.
        assertEquals(1380.607, EcpColumnRules.eq412aAxialCapacity(30.0, 420.0, 90_000.0, 1608.0) / 1000.0, 0.001)
        // Written out: 0.8 x (0.67 x 30 / 1.5 x 88 392 + 420 / 1.15 x 1 608) = 0.8 x (1 184 452.8 + 587 269.6)
        //          = 1 417 377.9 N = 1417.38 kN, which is 2.66 per cent above the equation the code prints.
        val writtenOut = 0.8 * (0.67 * 30.0 / 1.5 * 88_392.0 + 420.0 / 1.15 * 1608.0) / 1000.0
        assertEquals(1417.378, writtenOut, 0.001)
        assertEquals(1.0266, writtenOut / 1380.607, 0.0005)
    }

    @Test
    fun `the advanced page and the columns page report one axial capacity for one section`() {
        val result = advanced()
        val ast = result.reinforcementResult.astProvided

        // The columns page, on the steel this page designed.
        val onColumnsPage = columnsPage.calculateAxialCapacity(
            fcu = 30.0, fy = 420.0, width = 300.0, depth = 300.0, reinforcementArea = ast,
            loadCombination = LoadCombination.DEAD_LIVE, ColumnPosition.INTERIOR
        )
        assertEquals(onColumnsPage, result.axialCapacity, 1e-9)

        // The same steel through the printed equation, in the test's own arithmetic.
        val hand = (0.35 * 30.0 * (90_000.0 - ast) + 0.67 * 420.0 * ast) / 1000.0
        assertEquals(hand, result.axialCapacity, 1e-6)

        // And not the written-out form, which is what this test exists to keep off the page.
        val writtenOut = 0.8 * (0.67 * 30.0 / 1.5 * (90_000.0 - ast) + 420.0 / 1.15 * ast) / 1000.0
        assertTrue(
            "the reported capacity ${result.axialCapacity} kN is the printed equation, not the ${writtenOut} kN the factors written out give",
            result.axialCapacity < writtenOut - 1.0
        )
    }

    @Test
    fun `the Capacity card is formed on the steel designed, not on the default 0 point 8 per cent of Ag`() {
        val result = advanced()
        val ast = result.reinforcementResult.astProvided
        // 0.8 per cent of 90 000 mm2 is 720 mm2: 0.35 x 30 x 89 280 = 937 440 N; 0.67 x 420 x 720 = 202 608 N;
        // 1 140 048 N = 1140.05 kN. That was the card's number before the steel was designed, for a column carrying
        // more steel than that.
        val onDefaultSteel = EcpColumnRules.eq412aAxialCapacity(30.0, 420.0, 90_000.0, 0.008 * 90_000.0) / 1000.0
        assertEquals(1140.048, onDefaultSteel, 0.001)
        assertTrue("the design provides more than the 0.8 per cent default: $ast mm2", ast > 0.008 * 90_000.0 + 1.0)
        assertTrue(
            "the card reports ${result.axialCapacity} kN, which must be the capacity of the ${ast} mm2 designed, not of 720 mm2",
            result.axialCapacity > onDefaultSteel + 1.0
        )
    }

    @Test
    fun `the result names the capacity as the zero-eccentricity one, with the domain limit beside it`() {
        // e = M / Pu. Pu 300 kN with Mx 3 kN.m gives e = 10 mm on a 300 mm side, and the limit of Eq 4-12-a's domain is
        // max(0.05 x 300, 20) = 20 mm, so that e is inside it.
        val inside = advanced(momentX = 3.0)
        // The two numbers go through the same formatter the label uses, so the test pins the wording and where each
        // number sits, not the digits of a default locale.
        val expectedInside = ("ECP 203 Eq 4-12-a: 0.35 fcu (Ac - Asc) + 0.67 fy Asc at zero eccentricity; " +
            "valid for e not above max(0.05 t, 20 mm) = %.0f mm, and e = %.0f mm is inside it").format(20.0, 10.0)
        assertEquals(expectedInside, inside.axialCapacityClause)
        // Mx 12 kN.m gives e = 40 mm, above the same 20 mm limit. The same number is then a reference value, and the
        // label must say so: it is not the capacity at the eccentricity entered.
        val outside = advanced(momentX = 12.0)
        val expectedOutside = ("ECP 203 Eq 4-12-a: 0.35 fcu (Ac - Asc) + 0.67 fy Asc at zero eccentricity, " +
            "a reference value; valid for e not above max(0.05 t, 20 mm) = %.0f mm, and e = %.0f mm is above it, " +
            "so this is not the capacity at the entered eccentricity").format(20.0, 40.0)
        assertEquals(expectedOutside, outside.axialCapacityClause)
        assertTrue(EcpColumnRules.eq412aCoversEccentricity(10.0, 300.0))
        assertTrue(!EcpColumnRules.eq412aCoversEccentricity(40.0, 300.0))
    }
}
