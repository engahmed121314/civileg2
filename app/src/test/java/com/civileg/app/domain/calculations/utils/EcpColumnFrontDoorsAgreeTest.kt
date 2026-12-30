package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.calculations.ColumnPlacement
import com.civileg.app.domain.calculations.ColumnPosition
import com.civileg.app.domain.calculations.ecp.ECPAdvancedColumn
import com.civileg.app.domain.calculations.ecp.EcpColumnRules
import com.civileg.app.domain.entities.ColumnBracing
import com.civileg.app.domain.entities.ColumnEndConditions
import com.civileg.app.domain.entities.ColumnType
import com.civileg.app.domain.entities.ConnectedSlabType
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.EndCondition
import com.civileg.app.domain.entities.LoadCombination
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI

/**
 * The two front doors of an ECP column, on one column at a time.
 *
 * A user reaches an ECP column design two ways: the columns page, which calls [CalculatorEngine.designColumn], and the
 * advanced column page, which calls [ECPAdvancedColumn.designAdvancedColumn]. Eighteen test files called the second
 * door and forty-two called the first, and the two that called both did so on different columns, so nothing asserted
 * that one column gets one answer. This test does, on a fixture where the two doors are known to agree on the input
 * they most easily disagree about.
 *
 * WHY PINNED ENDS, and this is the whole design of the fixture. The two doors form the effective length by two
 * different ECP mechanisms: the columns page applies Eq 6-33's alpha formula, EcpColumnRules.effectiveLengthBraced,
 * where a fully fixed end is alpha = 1 and the factor is 0.80; the advanced page applies a table constant,
 * `k = max(top.effectiveLengthFactor, bottom.effectiveLengthFactor)`, where FIXED is 0.65. Both are permitted routes
 * and they disagree by 18.75 per cent on He, which is a question about which mechanism the app should run - it is
 * carried on its own row and is NOT what this test is about. At a pinned end the two mechanisms coincide exactly:
 * alpha = 10 gives min(Ho, Ho(0.7 + 0.05 x 20), Ho(0.85 + 0.05 x 10)) = Ho, and EndCondition.PINNED is 1.0, so both
 * doors form He = Ho and the comparison is of two doors and not of two methods. A first cut of this test used fixed
 * ends and went red on all five cases for that reason alone.
 *
 * WHAT IS COMPARED: the slenderness ratio, the axial capacity and the steel area provided - the three numbers both
 * results carry. Each failure message names both numbers and both bar sets, so a red says which door said what.
 *
 * WHAT IS NOT COMPARED, and why. Three things, each because only one door carries it or because the two carry
 * different quantities under the same name:
 *  - a verdict: the advanced result has no single isSafe flag, its verdict being a set of checks (chapter 18, biaxial,
 *    second order, the steel ratio), so comparing one would mean inventing it on that side. Each case asserts only that
 *    neither door refused the column.
 *  - an axial capacity outside Eq 4-12-a's domain: the columns page derives none there by design, which
 *    EcpAxialCapacityLabelAndWithholdingTest already pins, while the advanced page keeps a reference value for its
 *    biaxial exponent. Inside the domain the two are compared; outside it the asymmetry is asserted.
 *  - a design moment: ECPAdvancedColumn never sets designMomentX on its result, although SBCAdvancedColumn and
 *    ACIAdvancedColumn both do, so on this code the field is always null. That is a finding, not a property of the
 *    column under test, and it is reported as one.
 *
 * ONE CASE IS AN ASYMMETRY, NOT AN AGREEMENT: the columns page refuses a circular section outright, with a sentence
 * that says so, and the advanced page designs it. That is asserted here as the fact it is, so that neither half can be
 * "fixed" to match the other without this test going red first.
 *
 * No expected number is written in this file: each case compares one door to the other, so there is nothing here that
 * could be moved to match output later.
 */
class EcpColumnFrontDoorsAgreeTest {

    private val engine = CalculatorEngine(mockk(relaxed = true))

    private data class Case(
        val name: String,
        val width: Double,
        val depth: Double,
        val fcu: Double,
        val fy: Double,
        val pu: Double,
        val mx: Double,
        val heightM: Double
    )

    private fun ordinary(c: Case) = engine.designColumn(
        width = c.width, depth = c.depth, pu = c.pu, mx = c.mx, my = 0.0,
        fcu = c.fcu, fy = c.fy, code = DesignCode.ECP,
        clearHeight = c.heightM * 1000.0,
        autoIncludeSelfWeight = false,
        bracing = ColumnBracing.Braced,
        // alpha = 10 is a pinned end (1 fully fixed to 10 hinged), which is the same end condition the advanced door
        // is given below and the only pair of values on which the two mechanisms form the same He.
        alpha1 = 10.0, alpha2 = 10.0,
        columnPosition = EcpColumnRules.Position.MIDDLE
    )

    private fun advanced(c: Case) = ECPAdvancedColumn().designAdvancedColumn(
        columnPlacement = ColumnPlacement(ColumnPosition.INTERIOR),
        columnType = ColumnType.Rectangular(c.width, c.depth),
        fcu = c.fcu, fy = c.fy, axialLoad = c.pu, momentX = c.mx, momentY = 0.0,
        unsupportedLength = c.heightM,
        endConditions = ColumnEndConditions(EndCondition.PINNED, EndCondition.PINNED),
        connectedSlab = ConnectedSlabType.SOLID,
        hasCap = false,
        inventory = null,
        loadCombination = LoadCombination.DEAD_LIVE,
        braced = true
    )

    private fun ordinaryArea(c: Case): Double {
        val r = ordinary(c).reinforcement
        return r.numBars * PI * r.diameter * r.diameter / 4.0
    }

    private fun compare(c: Case) {
        val o = ordinary(c)
        val a = advanced(c)
        assertNull("${c.name}: the columns page refused the column: ${o.refusalReason}", o.refusalReason)
        assertTrue(
            "${c.name}: the advanced door provided no steel (${a.reinforcementResult.astProvided} mm2)",
            a.reinforcementResult.astProvided > 0.0
        )

        val oLambda = o.slenderness
        assertTrue("${c.name}: the columns page formed no slenderness", oLambda != null)
        assertEquals(
            "${c.name}: slenderness - columns page ${oLambda}, advanced page ${a.slendernessRatio}",
            oLambda!!, a.slendernessRatio, 1e-6
        )

        // Axial capacity is compared only inside Eq 4-12-a's domain. That clause covers e <= max(0.05 t, 20 mm), and
        // outside it the columns page derives NO axial capacity - a deliberate asymmetry pinned by
        // EcpAxialCapacityLabelAndWithholdingTest, because a capacity formed at zero eccentricity would overstate a
        // column bent past that limit - while the advanced page keeps a number for its biaxial exponent and labels it a
        // reference value. Outside the domain the asymmetry is asserted, not the equality.
        if (o.axialAssessed) {
            assertEquals(
                "${c.name}: axial capacity - columns page ${o.axialCapacity} kN, advanced page ${a.axialCapacity} kN",
                o.axialCapacity, a.axialCapacity, 1e-6
            )
        } else {
            assertEquals(
                "${c.name}: the columns page withholds the axial capacity outside Eq 4-12-a's domain",
                0.0, o.axialCapacity, 1e-9
            )
            assertTrue(
                "${c.name}: and the advanced page labels its number a reference value: ${a.axialCapacityClause}",
                a.axialCapacityClause.orEmpty().contains("a reference value")
            )
        }

        val oArea = ordinaryArea(c)
        assertEquals(
            "${c.name}: steel area - columns page ${oArea} mm2 (${o.reinforcement.numBars} D${o.reinforcement.diameter}), " +
                "advanced page ${a.reinforcementResult.astProvided} mm2 " +
                "(${a.reinforcementResult.numberOfBars} D${a.reinforcementResult.barDiameter})",
            oArea, a.reinforcementResult.astProvided, 1e-6
        )

        // No assertion on designMomentX: ECPAdvancedColumn never sets that field on its result, while SBCAdvancedColumn
        // and ACIAdvancedColumn both do, so it is null on every ECP column and the card's "Design moment X" row can
        // never print on this code. That is a finding of its own and is reported as one, not asserted here as if it
        // were a property of the column under test.
    }

    @Test
    fun `a short column answers the same through both doors`() {
        compare(Case("short 300x300, L 3.0, Mx 30", 300.0, 300.0, 30.0, 420.0, 500.0, 30.0, 3.0))
    }

    @Test
    fun `a column slender about one axis answers the same through both doors`() {
        // 400 x 300 at 5.0 m: 5000/300 = 16.7 against the braced rectangular limit of 15, so the 300 side is slender
        // while the 400 side at 12.5 is not. The pair is the case the per-axis Madd gate exists for.
        compare(Case("slender one axis 400x300, L 5.0, Mx 90", 400.0, 300.0, 30.0, 420.0, 1000.0, 90.0, 5.0))
    }

    @Test
    fun `a column slender about both axes answers the same through both doors`() {
        // 300 x 300 at 6.0 m: 6000/300 = 20 both ways, above 15 and below the Table 6-8 ceiling of 30.
        compare(Case("slender both 300x300, L 6.0, Mx 60", 300.0, 300.0, 30.0, 420.0, 800.0, 60.0, 6.0))
    }

    @Test
    fun `a heavily loaded column answers the same through both doors`() {
        compare(Case("high axial 400x400, L 3.5, Mx 50", 400.0, 400.0, 35.0, 420.0, 2500.0, 50.0, 3.5))
    }

    @Test
    fun `a circular column is refused by the columns page and designed by the advanced page`() {
        // Not a divergence to be closed by making the numbers agree: the columns page has no circular P-M interaction
        // and says so in the result, which is what the takeoff and the card read. The advanced page forms the circle's
        // own capacity. Both halves are pinned so that neither can drift to match the other silently.
        val o = engine.designColumn(
            width = 400.0, depth = 400.0, pu = 900.0, mx = 70.0, my = 0.0,
            fcu = 30.0, fy = 420.0, code = DesignCode.ECP,
            isCircular = true,
            clearHeight = 4000.0,
            autoIncludeSelfWeight = false,
            bracing = ColumnBracing.Braced,
            alpha1 = 10.0, alpha2 = 10.0,
            columnPosition = EcpColumnRules.Position.MIDDLE
        )
        val refusal = o.refusalReason.orEmpty()
        assertTrue(
            "the columns page refuses a circular section and says why: '$refusal'",
            refusal.contains("circular") && refusal.contains("no circular P-M interaction")
        )
        assertTrue("and it does not report the design as safe", !o.isSafe)

        val a = ECPAdvancedColumn().designAdvancedColumn(
            columnPlacement = ColumnPlacement(ColumnPosition.INTERIOR),
            columnType = ColumnType.Circular(400.0),
            fcu = 30.0, fy = 420.0, axialLoad = 900.0, momentX = 70.0, momentY = 0.0,
            unsupportedLength = 4.0,
            endConditions = ColumnEndConditions(EndCondition.PINNED, EndCondition.PINNED),
            connectedSlab = ConnectedSlabType.SOLID,
            hasCap = false,
            inventory = null,
            loadCombination = LoadCombination.DEAD_LIVE,
            braced = true
        )
        assertTrue(
            "the advanced page designs the same circle: ${a.reinforcementResult.astProvided} mm2",
            a.reinforcementResult.astProvided > 0.0
        )
    }
}
