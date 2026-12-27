// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The mix page took the coarse aggregate volume straight out of ACI 211.1 Table 5.3.6 and used it as if it were the
 * volume the aggregate displaces. The table prints an oven-dry-rodded BULK volume - aggregate plus the voids between
 * the particles - so subtracting it from the unit volume overstated the coarse aggregate by the voids factor and left
 * the fine aggregate starved: 67 kg of sand per cubic metre at f'cr 40, and a negative volume above f'cr 50.
 *
 * The number becomes a weight through the rodded density and the displaced volume through the specific gravity, which
 * is what the guide's own step 7 subtracts. The seven rows below are the ones the defect was measured on, at the page's
 * own water content (185 kg), air (2%), specific gravities (3.15 / 2.70 / 2.65) and table entry (0.630 for 20 mm at
 * FM 2.70).
 */
class ConcreteMixProportioningTest {

    private fun mix(
        targetStrength: Double,
        standardDeviation: Double,
        maxAggregateSize: Double = 20.0,
        finenessModulus: Double = 2.7,
        dryRoddedDensity: Double = 1550.0,
        exposure: ConcreteMixDesigner.Exposure = ConcreteMixDesigner.Exposure.MODERATE
    ) = ConcreteMixDesigner.MixInput(
        targetStrength = targetStrength,
        standardDeviation = standardDeviation,
        maxAggregateSize = maxAggregateSize,
        slump = 75.0,
        exposure = exposure,
        cementType = ConcreteMixDesigner.CementType.OPC,
        finenessModulus = finenessModulus,
        dryRoddedDensity = dryRoddedDensity
    )

    @Test
    fun `the seven measured rows now leave a workable fine aggregate`() {
        // f'cr -> (cement, coarse kg, fine kg, unit weight). f'cr is produced as f'c + 1.34 S with S = 5.0.
        val rows = listOf(
            doubleArrayOf(40.0, 440.0, 977.0, 778.0, 2380.0),
            doubleArrayOf(45.0, 487.0, 977.0, 739.0, 2387.0),
            doubleArrayOf(47.0, 503.0, 977.0, 725.0, 2390.0),
            doubleArrayOf(48.0, 511.0, 977.0, 718.0, 2391.0),
            doubleArrayOf(50.0, 529.0, 977.0, 704.0, 2394.0),
            doubleArrayOf(52.4, 551.0, 977.0, 685.0, 2397.0),
            doubleArrayOf(57.4, 605.0, 977.0, 639.0, 2406.0)
        )
        for (row in rows) {
            val fcr = row[0]
            val r = ConcreteMixDesigner.designMix(mix(targetStrength = fcr - 6.7, standardDeviation = 5.0))
            assertEquals("f'cr for ${fcr}", fcr, r.requiredStrength, 0.05)
            assertEquals("cement at f'cr $fcr", row[1], r.cementContent, 1.0)
            assertEquals("coarse aggregate at f'cr $fcr", row[2], r.coarseAggContent, 1.0)
            assertEquals("fine aggregate at f'cr $fcr", row[3], r.fineAggContent, 1.0)
            assertEquals("unit weight at f'cr $fcr", row[4], r.unitWeight, 1.0)
        }
    }

    @Test
    fun `C45 designs and prints the whole mix with its basis`() {
        // The chip sets S from the grade: 45 + 1.34 x 5.5 = 52.4 MPa.
        val r = ConcreteMixDesigner.designMix(mix(targetStrength = 45.0, standardDeviation = 5.5))
        assertEquals(52.4, r.requiredStrength, 0.05)
        assertEquals(551.0, r.cementContent, 1.0)
        assertEquals(185.0, r.waterContent, 0.5)
        assertEquals(977.0, r.coarseAggContent, 1.0)
        assertEquals(685.0, r.fineAggContent, 1.0)
        assertEquals(2397.0, r.unitWeight, 1.0)
        assertEquals(0.630, r.coarseBulkVolume, 0.001)
        assertEquals(1550.0, r.dryRoddedDensity, 0.5)
        assertTrue(
            "the page does not say the density is the app's assumption: ${r.notes}",
            r.notes.any { it.contains("App basis") && it.contains("1550") }
        )
    }

    @Test
    fun `C50 designs as well`() {
        // 50 + 1.34 x 5.5 = 57.4 MPa.
        val r = ConcreteMixDesigner.designMix(mix(targetStrength = 50.0, standardDeviation = 5.5))
        assertEquals(57.4, r.requiredStrength, 0.05)
        assertEquals(605.0, r.cementContent, 1.0)
        assertEquals(977.0, r.coarseAggContent, 1.0)
        assertEquals(639.0, r.fineAggContent, 1.0)
        assertEquals(2406.0, r.unitWeight, 1.0)
    }

    @Test
    fun `the density the reader enters moves the printed weights`() {
        // f'cr 40 at the page's own inputs, with the rodded density at the low and the high end of its range.
        val light = ConcreteMixDesigner.designMix(mix(targetStrength = 33.3, standardDeviation = 5.0, dryRoddedDensity = 1450.0))
        assertEquals(914.0, light.coarseAggContent, 1.0)
        assertEquals(840.0, light.fineAggContent, 1.0)

        val dense = ConcreteMixDesigner.designMix(mix(targetStrength = 33.3, standardDeviation = 5.0, dryRoddedDensity = 1650.0))
        assertEquals(1040.0, dense.coarseAggContent, 1.0)
        assertEquals(716.0, dense.fineAggContent, 1.0)

        assertTrue(
            "the coarse aggregate did not follow the density: ${light.coarseAggContent} vs ${dense.coarseAggContent}",
            dense.coarseAggContent - light.coarseAggContent > 100.0
        )
    }

    @Test
    fun `a balance with no room for fine aggregate refuses and names the four volumes`() {
        // The same function designMix uses, with a coarse aggregate that has taken the whole unit volume.
        val e = assertThrows(IllegalArgumentException::class.java) {
            ConcreteMixDesigner.fineAggregateVolume(
                cementVol = 0.192, waterVol = 0.185, airVol = 0.005, coarseDisplacedVol = 0.668
            )
        }
        val m = e.message.orEmpty()
        assertTrue("the refusal does not name the cement volume: $m", m.contains("cement 0.192"))
        assertTrue("the refusal does not name the coarse aggregate volume: $m", m.contains("coarse aggregate 0.668"))
        assertTrue("the refusal does not name the remainder it computed: $m", m.contains("leaving -0.050"))
    }

    @Test
    fun `the exposure limit is still enforced and the mix still prints`() {
        // Extreme exposure caps w/c at 0.40, below the 0.53 the strength would allow, so the cement follows the limit.
        val r = ConcreteMixDesigner.designMix(
            mix(targetStrength = 20.0, standardDeviation = 5.0, exposure = ConcreteMixDesigner.Exposure.EXTREME)
        )
        assertEquals(0.40, r.waterCementRatio, 0.001)
        assertEquals(463.0, r.cementContent, 1.0)
        assertTrue(
            "the page does not say the exposure limit moved the mix: ${r.notes}",
            r.notes.any { it.contains("Exposure requires max w/c") }
        )
    }

    @Test
    fun `the corner of the input range still closes, so the wall is a guard and not a routine refusal`() {
        // Smallest aggregate, lowest fineness modulus, densest coarse aggregate, strongest grade the app covers.
        val r = ConcreteMixDesigner.designMix(
            mix(
                targetStrength = 50.0, standardDeviation = 5.5, maxAggregateSize = 10.0,
                finenessModulus = 2.4, dryRoddedDensity = 2200.0
            )
        )
        assertTrue("the corner case leaves no sand: ${r.fineAggContent}", r.fineAggContent > 100.0)
    }

    @Test
    fun `the new sentences have Arabic twins`() {
        val src = java.io.File("src/main/java/com/civileg/app/utils/ConcreteMixDesigner.kt").readText()
        assertTrue("the basis sentence has no Arabic twin", src.contains("أساس هذا التطبيق"))
        assertTrue("the volume refusal has no Arabic twin", src.contains("لا يتبقى حجم للركام الناعم"))
        assertTrue("the density guard has no Arabic twin", src.contains("الكثافة الجافة المدكوكة"))
        assertTrue("the strength range refusal has no Arabic twin", src.contains("المقاومة المتوسطة المطلوبة"))
        assertTrue(
            "the coarse aggregate volume is still subtracted as a bulk volume",
            !src.contains("val faVol = 1.0 - cementVol - waterVol - airVol - caVolFraction")
        )
    }
}
