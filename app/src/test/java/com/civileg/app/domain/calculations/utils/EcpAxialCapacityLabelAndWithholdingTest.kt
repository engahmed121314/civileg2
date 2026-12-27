// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.calculations.ColumnPlacement
import com.civileg.app.domain.calculations.ColumnPosition
import com.civileg.app.domain.calculations.aci.ACIAdvancedColumn
import com.civileg.app.domain.calculations.ecp.ECPAdvancedColumn
import com.civileg.app.domain.calculations.ecp.EcpColumnRules
import com.civileg.app.domain.calculations.sbc.SBCAdvancedColumn
import com.civileg.app.domain.entities.ColumnEndConditions
import com.civileg.app.domain.entities.ColumnType
import com.civileg.app.domain.entities.ConnectedSlabType
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.EndCondition
import com.civileg.app.domain.entities.LoadCombination
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The advanced card's axial number is named for the question it answers, and the two pages keep the asymmetry between them.
 *
 * ECP 203 Eq 4-12-a is the design axial resistance for e not above max(0.05 t, 20 mm) (Eq 4-11, the same page). Above that
 * domain the same number is still formed, because the biaxial check's exponent is taken on it - but it is the axial
 * capacity at ZERO eccentricity, and a reader who takes it as the capacity at the eccentricity he entered is reading a
 * larger number than the column has. So the advanced card names the number for what it is and states the limit with the
 * entered e against it.
 *
 * The columns page does the opposite above the same limit: it derives no axial capacity at all. That asymmetry is
 * deliberate - the advanced page needs the number for its exponent, the columns page has no use for it and printing it
 * would overstate the column - and it is pinned here beside the label so that neither half can be "fixed" to match the
 * other without a test going red.
 *
 * The card's label keys off `axialCapacityClause`: a result that carries the clause is labelled the zero-eccentricity
 * capacity, and a code whose engine forms its axial capacity without one equation (ACI, SBC) carries none and keeps the
 * plain label. That branch is what these assertions pin, since the row itself is a Compose literal.
 */
class EcpAxialCapacityLabelAndWithholdingTest {

    private val engine = CalculatorEngine(mockk(relaxed = true))

    private fun ecpAdvanced(momentX: Double) = ECPAdvancedColumn().designAdvancedColumn(
        columnPlacement = ColumnPlacement(ColumnPosition.INTERIOR),
        columnType = ColumnType.Rectangular(300.0, 300.0),
        fcu = 30.0, fy = 420.0, axialLoad = 300.0, momentX = momentX, momentY = 0.0,
        unsupportedLength = 3.0,
        endConditions = ColumnEndConditions(EndCondition.FIXED, EndCondition.FIXED),
        connectedSlab = ConnectedSlabType.SOLID, hasCap = false, inventory = null,
        loadCombination = LoadCombination.DEAD_LIVE
    )

    @Test
    fun `the advanced card names the number the zero-eccentricity capacity, with the limit beside it`() {
        // Pu 300 kN, Mx 3 kN.m on a 300 mm side: e = 10 mm, inside max(0.05 x 300, 20) = 20 mm.
        val inside = ecpAdvanced(3.0)
        val insideClause = inside.axialCapacityClause.orEmpty()
        assertTrue("the card is labelled the zero-eccentricity capacity: $insideClause", insideClause.isNotBlank())
        assertTrue("and the label says so", insideClause.contains("at zero eccentricity"))
        assertTrue("the limit is stated beside it", insideClause.contains("max(0.05 t, 20 mm)"))
        assertTrue("with the entered e against it", insideClause.contains("e = 10 mm is inside it"))

        // Mx 12 kN.m: e = 40 mm, above the same 20 mm limit. The number is still formed - the biaxial exponent is taken
        // on it - and the label has to say it is not the capacity at the entered eccentricity.
        val outside = ecpAdvanced(12.0)
        val outsideClause = outside.axialCapacityClause.orEmpty()
        assertTrue("the number is still formed: ${outside.axialCapacity}", outside.axialCapacity > 0.0)
        assertTrue("and named a reference value", outsideClause.contains("a reference value"))
        assertTrue(
            "and said not to be the capacity at the entered e",
            outsideClause.contains("not the capacity at the entered eccentricity")
        )
    }

    @Test
    fun `a code with no single equation behind its capacity keeps the plain label`() {
        // ACI and SBC form their axial capacity without one equation, so there is no clause to name and the card keeps
        // its plain "Axial capacity" label. The card's branch is isNullOrBlank() on exactly this field.
        val aci = ACIAdvancedColumn().designAdvancedColumn(
            columnType = ColumnType.Rectangular(300.0, 300.0),
            fcu = 30.0, fy = 420.0, axialLoad = 300.0, momentX = 3.0, momentY = 0.0,
            unsupportedLength = 3.0,
            endConditions = ColumnEndConditions(EndCondition.FIXED, EndCondition.FIXED),
            connectedSlab = ConnectedSlabType.SOLID, hasCap = false, inventory = null,
            loadCombination = LoadCombination.DEAD_LIVE,
            columnPlacement = ColumnPlacement(ColumnPosition.INTERIOR)
        )
        val sbc = SBCAdvancedColumn().designAdvancedColumn(
            columnType = ColumnType.Rectangular(300.0, 300.0),
            fcu = 30.0, fy = 420.0, axialLoad = 300.0, momentX = 3.0, momentY = 0.0,
            unsupportedLength = 3.0,
            endConditions = ColumnEndConditions(EndCondition.FIXED, EndCondition.FIXED),
            connectedSlab = ConnectedSlabType.SOLID, hasCap = false, inventory = null,
            loadCombination = LoadCombination.DEAD_LIVE,
            columnPlacement = ColumnPlacement(ColumnPosition.INTERIOR)
        )
        assertTrue("ACI carries no 4-12-a clause: ${aci.axialCapacityClause}", aci.axialCapacityClause.isNullOrBlank())
        assertTrue("SBC carries no 4-12-a clause: ${sbc.axialCapacityClause}", sbc.axialCapacityClause.isNullOrBlank())
        assertTrue("and ECP does, which is the whole branch", !ecpAdvanced(3.0).axialCapacityClause.isNullOrBlank())
    }

    @Test
    fun `above the limit the advanced page keeps the number and the columns page derives none`() {
        // The same column, the same e, two pages, two answers - and both are right for the question each one answers.
        // Pu 600 kN, Mx 90 kN.m on a 300 mm side: e = 150 mm against the 20 mm limit.
        assertFalse("the limit is the same predicate on both pages", EcpColumnRules.eq412aCoversEccentricity(150.0, 300.0))
        val columns = engine.designColumn(
            width = 300.0, depth = 300.0, pu = 600.0, mx = 90.0, my = 0.0,
            fcu = 25.0, fy = 420.0, code = DesignCode.ECP, autoIncludeSelfWeight = false
        )
        assertFalse("the columns page derives no axial capacity there", columns.axialAssessed)
        assertEquals("and prints none", 0.0, columns.axialCapacity, 1e-9)
        val advanced = ecpAdvanced(90.0)
        assertTrue("the advanced page keeps its number for the biaxial exponent: ${advanced.axialCapacity}", advanced.axialCapacity > 0.0)
        assertTrue(
            "and labels it a reference value, not a design capacity",
            advanced.axialCapacityClause.orEmpty().contains("a reference value")
        )
    }
}
