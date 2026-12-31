package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.base.SlabSupportCondition
import com.civileg.app.domain.calculations.utils.HordiDemandBasis
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The Hordi page types the demand per rib and collects no loads, so the page states what the typed demand implies and
 * refuses one the member cannot carry. These tests pin the two statements it forms.
 *
 * Worked case throughout: rib 150 mm wide, 500 mm pitch, 250 mm total with 50 mm topping, clear span 4.00 m.
 * Concrete per metre of width = (1000/500) x 150 x 200 + 1000 x 50 = 110000 mm2/m = 0.11 m2/m, and at the engine's own
 * 25 kN/m3 that is 2.75 kN/m2 of self-weight. On a 0.50 m pitch over a 4.00 m simply-supported span that alone gives
 * 2.75 x 0.50 x 16 / 8 = 2.75 kN.m per rib and 2.75 x 0.50 x 4 / 2 = 2.75 kN per rib.
 *
 * The page calls HordiDemandBasis.of with its own fields and refuses when `refused` is true; the view model that holds
 * that call is Android-bound and has no JVM harness in this tree, so the decision is tested here and the wiring is one
 * call and one `require`.
 */
class HordiDemandBasisTest {

    private fun basis(
        moment: Double = 11.0,
        shear: Double = 6.0,
        support: SlabSupportCondition = SlabSupportCondition.SIMPLY_SUPPORTED
    ) = HordiDemandBasis.of(
        ribWidthMm = 150.0,
        ribSpacingMm = 500.0,
        totalThicknessMm = 250.0,
        toppingThicknessMm = 50.0,
        spanMm = 4000.0,
        momentKnMPerRib = moment,
        shearKnPerRib = shear,
        support = support
    )

    @Test
    fun impliedLoadIsTheSimplySupportedLoadForTheTypedMoment() {
        // 8 x 11.0 / (0.50 x 4.00^2) = 11.0 kN/m2
        assertEquals(11.0, basis(moment = 11.0).impliedLoadKnM2, 1e-9)
        // and it scales with the moment, not with anything else
        assertEquals(22.0, basis(moment = 22.0).impliedLoadKnM2, 1e-9)
    }

    @Test
    fun selfWeightIsOneRibAndItsToppingShareAtTheEnginesUnitWeight() {
        val b = basis()
        assertEquals("concrete 0.11 m2/m at 25 kN/m3", 2.75, b.selfWeightKnM2, 1e-9)
        assertEquals("w s L^2 / 8 on a 0.50 m pitch over 4.00 m", 2.75, b.selfWeightMomentKnMPerRib, 1e-9)
        assertEquals("w s L / 2 on a 0.50 m pitch over 4.00 m", 2.75, b.selfWeightShearKnPerRib, 1e-9)
        assertTrue("a simply-supported span fixes the shape of the demand", b.floorApplies)
    }

    @Test
    fun aDemandBelowSelfWeightIsRefusedOnASimplySupportedSpan() {
        val b = basis(moment = 1.0, shear = 1.0)
        assertTrue("1.00 kN.m per rib is below the 2.75 the rib carries by itself", b.momentBelowFloor)
        assertTrue("1.00 kN per rib is below the 2.75 the rib carries by itself", b.shearBelowFloor)
        assertTrue("the page must not design on it", b.refused)
        assertTrue(
            "the refusal names the floor it was measured against: ${b.refusalEn}",
            b.refusalEn.contains("below the 2.75 kN.m per rib")
        )
        assertTrue(
            "the refusal says why it cannot be right: ${b.refusalEn}",
            b.refusalEn.contains("A design demand below self-weight cannot be right")
        )
    }

    @Test
    fun aDemandAboveSelfWeightIsNotRefused() {
        val b = basis(moment = 11.0, shear = 6.0)
        assertFalse("11.00 kN.m per rib is above the 2.75 floor", b.momentBelowFloor)
        assertFalse("6.00 kN per rib is above the 2.75 floor", b.shearBelowFloor)
        assertFalse("a demand above the floor is designed", b.refused)
    }

    @Test
    fun noFloorIsAppliedWhereTheSupportConditionDoesNotFixTheShape() {
        // A continuous rib has a legal design moment well below the simply-supported value, so a floor there would
        // refuse a correct design. Each of these must report the implied load and leave the demand alone.
        val conditions = listOf(
            SlabSupportCondition.UNSPECIFIED,
            SlabSupportCondition.ONE_END_CONTINUOUS,
            SlabSupportCondition.BOTH_ENDS_CONTINUOUS,
            SlabSupportCondition.CANTILEVER
        )
        for (condition in conditions) {
            val b = basis(moment = 0.01, shear = 0.01, support = condition)
            assertFalse("${condition.name}: no floor is formed", b.floorApplies)
            assertFalse("${condition.name}: a demand below the simply-supported floor is not refused", b.refused)
            assertTrue(
                "${condition.name}: the note says the floor was not applied: ${b.noteEn}",
                b.noteEn.contains("Self-weight floor not applied")
            )
            assertTrue(
                "${condition.name}: the note still reports the implied load: ${b.noteEn}",
                b.noteEn.contains("Demand basis:")
            )
        }
    }

    @Test
    fun theNoteStatesTheCoefficientAndTheAssumptionItCarries() {
        val b = basis()
        assertTrue(
            "the note names the coefficient it used: ${b.noteEn}",
            b.noteEn.contains("simply-supported coefficient 1/8")
        )
        assertTrue(
            "the note says the load is implied, not designed: ${b.noteEn}",
            b.noteEn.contains("not a load the app designed")
        )
        assertTrue(
            "the note carries the same two statements in Arabic: ${b.noteAr}",
            b.noteAr.contains("1/8") && b.noteAr.contains("الوزن الذاتي")
        )
    }
}
