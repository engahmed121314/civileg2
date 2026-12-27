// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.boq

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Every conversion the composite path can perform, with the number it must produce. Each case is a
 * hand calculation stated in the test, so a change in the arithmetic fails here instead of on a
 * page the user is reading.
 */
class BoqUnitConversionTest {

    private fun factor(
        itemUnit: BoqUnit,
        componentUnit: BoqUnit,
        parameter: Double? = null,
        requested: ParameterKind? = null
    ): Double? {
        val plan = BoqUnits.plan(itemUnit, componentUnit, requested) ?: return null
        return BoqUnits.unitsPerItemUnit(plan, itemUnit, componentUnit, parameter)
    }

    @Test
    fun labelsFromThePriceFileMapToUnits() {
        assertEquals(BoqUnit.M3, BoqUnit.fromLabel("م3"))
        assertEquals(BoqUnit.M2, BoqUnit.fromLabel("م2"))
        assertEquals(BoqUnit.LM, BoqUnit.fromLabel("م.ط"))
        assertEquals(BoqUnit.KG, BoqUnit.fromLabel("كجم"))
        assertEquals(BoqUnit.TON, BoqUnit.fromLabel("طن"))
        assertEquals(BoqUnit.NO, BoqUnit.fromLabel("عدد"))
        assertEquals(BoqUnit.LUMP, BoqUnit.fromLabel("مقط"))
        assertEquals(BoqUnit.DAY, BoqUnit.fromLabel(" يوم "))
    }

    @Test
    fun anUnknownLabelKeepsItsOwnTextAndNeverConverts() {
        val odd = BoqUnit.fromLabel("مراوحة")
        assertEquals(UnitDimension.OTHER, odd.dimension)
        assertEquals("مراوحة", odd.symbolAr)
        assertTrue(!odd.convertible)
        assertNull(factor(BoqUnit.M2, odd, 1.0))
    }

    @Test
    fun sameDimensionConvertsOnUnitSizeAlone() {
        // One ton is a thousand kilograms.
        assertEquals(1000.0, factor(BoqUnit.TON, BoqUnit.KG)!!, 1e-9)
        assertEquals(0.001, factor(BoqUnit.KG, BoqUnit.TON)!!, 1e-9)
        assertEquals(1.0, factor(BoqUnit.M2, BoqUnit.M2)!!, 1e-9)
        // A cubic metre is a thousand litres.
        assertEquals(1000.0, factor(BoqUnit.M3, BoqUnit.LITER)!!, 1e-9)
        assertEquals(0.001, factor(BoqUnit.LITER, BoqUnit.M3)!!, 1e-9)
    }

    @Test
    fun thicknessConvertsVolumeAndArea() {
        // Item priced per m2, component per m3, layer 15 cm: 0.15 m3 of component per m2.
        assertEquals(0.15, factor(BoqUnit.M2, BoqUnit.M3, 15.0)!!, 1e-9)
        // Item priced per m3, component per m2, layer 15 cm: 1 / 0.15 = 6.6667 m2 per m3.
        assertEquals(6.6666666, factor(BoqUnit.M3, BoqUnit.M2, 15.0)!!, 1e-6)
    }

    @Test
    fun densityConvertsMassAndVolume() {
        // 2.4 tons per m3.
        assertEquals(2.4, factor(BoqUnit.M3, BoqUnit.TON, 2.4)!!, 1e-9)
        assertEquals(2400.0, factor(BoqUnit.M3, BoqUnit.KG, 2.4)!!, 1e-9)
        // One ton of a 2.4 t/m3 material is 0.41667 m3.
        assertEquals(1.0 / 2.4, factor(BoqUnit.TON, BoqUnit.M3, 2.4)!!, 1e-9)
    }

    @Test
    fun consumptionConvertsMassAndArea() {
        // 12 kg of steel per m2: 0.012 tons per m2, or 12 kg per m2.
        assertEquals(0.012, factor(BoqUnit.M2, BoqUnit.TON, 12.0)!!, 1e-9)
        assertEquals(12.0, factor(BoqUnit.M2, BoqUnit.KG, 12.0)!!, 1e-9)
        // One kilogram at 12 kg per m2 covers 1/12 m2.
        assertEquals(1.0 / 12.0, factor(BoqUnit.KG, BoqUnit.M2, 12.0)!!, 1e-9)
    }

    @Test
    fun pieceAreaConvertsCountAndArea() {
        // A 1.1 x 2.2 m door is 2.42 m2, so one m2 holds 0.4132 doors.
        assertEquals(1.0 / 2.42, factor(BoqUnit.M2, BoqUnit.NO, 2.42)!!, 1e-9)
        assertEquals(2.42, factor(BoqUnit.NO, BoqUnit.M2, 2.42)!!, 1e-9)
    }

    @Test
    fun unitsPerAreaIsTheRateFormOfTheSamePair() {
        // 55 bricks per m2, given directly as a rate instead of an area per brick.
        val requested = factor(BoqUnit.M2, BoqUnit.NO, 55.0, ParameterKind.UNITS_PER_M2)
        assertEquals(55.0, requested!!, 1e-9)
        // The same pair without a request defaults to area per unit.
        val default = factor(BoqUnit.M2, BoqUnit.NO, 55.0)
        assertEquals(1.0 / 55.0, default!!, 1e-9)
    }

    @Test
    fun productivityConvertsTimeAndArea() {
        // 40 m2 per day: 0.025 days per m2.
        assertEquals(0.025, factor(BoqUnit.M2, BoqUnit.DAY, 40.0)!!, 1e-9)
        assertEquals(40.0, factor(BoqUnit.DAY, BoqUnit.M2, 40.0)!!, 1e-9)
    }

    @Test
    fun weightPerLengthConvertsLengthAndMass() {
        // 1.21 kg per metre: 1.21 kg of component per metre of item.
        assertEquals(1.21, factor(BoqUnit.LM, BoqUnit.KG, 1.21)!!, 1e-9)
        // One kilogram of a 1.21 kg/m bar is 0.8264 m.
        assertEquals(1.0 / 1.21, factor(BoqUnit.KG, BoqUnit.LM, 1.21)!!, 1e-9)
    }

    @Test
    fun sectionAreaConvertsLengthAndVolume() {
        // A 0.02 m2 section gives 50 m of length per m3.
        assertEquals(50.0, factor(BoqUnit.M3, BoqUnit.LM, 0.02)!!, 1e-9)
        assertEquals(0.02, factor(BoqUnit.LM, BoqUnit.M3, 0.02)!!, 1e-9)
    }

    @Test
    fun coverageConvertsLitreAndArea() {
        // 12 m2 per litre: 0.08333 litres per m2.
        assertEquals(1.0 / 12.0, factor(BoqUnit.M2, BoqUnit.LITER, 12.0)!!, 1e-9)
        assertEquals(12.0, factor(BoqUnit.LITER, BoqUnit.M2, 12.0)!!, 1e-9)
    }

    @Test
    fun aMissingParameterIsNeverReplacedByAValue() {
        assertNull(factor(BoqUnit.M2, BoqUnit.M3))
        assertNull(factor(BoqUnit.M3, BoqUnit.M2))
        assertNull(factor(BoqUnit.M2, BoqUnit.TON))
        assertNull(factor(BoqUnit.M3, BoqUnit.KG))
        assertNull(factor(BoqUnit.M2, BoqUnit.DAY))
    }

    @Test
    fun aZeroOrNegativeParameterIsNotAValue() {
        assertNull(factor(BoqUnit.M2, BoqUnit.M3, 0.0))
        assertNull(factor(BoqUnit.M2, BoqUnit.M3, -15.0))
        assertNull(factor(BoqUnit.M3, BoqUnit.TON, 0.0))
    }

    @Test
    fun pairsThatCannotConvertSaySo() {
        assertNull(BoqUnits.plan(BoqUnit.M2, BoqUnit.LUMP))
        assertNull(BoqUnits.plan(BoqUnit.LUMP, BoqUnit.M2))
        assertNull(BoqUnits.plan(BoqUnit.M2, BoqUnit.fromLabel("مراوحة")))
        assertNull(BoqUnits.plan(BoqUnit.DAY, BoqUnit.M3))
    }

    @Test
    fun aParameterThatDoesNotFitTheUnitPairIsRejected() {
        // Area per unit is not a rule for an area item with a volume component.
        assertNull(BoqUnits.plan(BoqUnit.M2, BoqUnit.M3, ParameterKind.PIECE_AREA_M2))
        assertNull(BoqUnits.plan(BoqUnit.M3, BoqUnit.TON, ParameterKind.THICKNESS_CM))
    }

    @Test
    fun everyParameterKindBelongsToARule() {
        val kindsInRules = ConversionRule.entries.mapNotNull { it.parameter }.toSet()
        ParameterKind.entries.forEach { kind ->
            assertTrue("$kind is in no rule", kindsInRules.contains(kind))
        }
    }

    @Test
    fun thePlanNamesTheParameterTheUserHasToSupply() {
        val plan = BoqUnits.plan(BoqUnit.M2, BoqUnit.M3)
        assertNotNull(plan)
        assertEquals(ParameterKind.THICKNESS_CM, plan!!.parameter)
        assertNull(BoqUnits.plan(BoqUnit.M2, BoqUnit.M2)!!.parameter)
    }
    @Test
    fun aLinearItemWithAnAreaComponentTakesTheDevelopedWidth() {
        // Item 46: granite treads and risers measured per linear metre of stair, priced from a
        // granite row per square metre. A real pairing, converted by the developed width.
        val plan = BoqUnits.plan(BoqUnit.LM, BoqUnit.M2)
        assertNotNull(plan)
        assertEquals(ParameterKind.DEVELOPED_WIDTH_M, plan!!.parameter)
        assertEquals(0.35, BoqUnits.unitsPerItemUnit(plan, BoqUnit.LM, BoqUnit.M2, 0.35)!!, 1e-9)
        assertNull(BoqUnits.unitsPerItemUnit(plan, BoqUnit.LM, BoqUnit.M2, null))

        // The mirror case stays impossible on purpose: an area item cannot be filled by a
        // length-priced material, which is the printed م.ط on the epoxy paint row of item 31.
        assertNull(BoqUnits.plan(BoqUnit.M2, BoqUnit.LM))
    }

}
