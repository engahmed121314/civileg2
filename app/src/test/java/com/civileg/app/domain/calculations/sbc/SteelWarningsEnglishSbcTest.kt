// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.entities.SteelGrade
import com.civileg.app.domain.entities.SteelSectionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The SBC steel engine composes each warning in both languages, the same contract the AISC member
 * engine now keeps: `warnings` and `warningsEn` are projections of one paired list, so they are the
 * same length and no English entry is a copy of its Arabic original.
 *
 * The beam is overloaded on its face (IPE 200 at 900 kNm over 6 m, in a coastal environment), so the
 * moment warning and the coastal-corrosion warning both fire and the emptiness assertion is a real one.
 *
 * The interpolated values are checked by shape, not by value: whatever number the engine computes, the
 * English twin carries the same label and a number where the Arabic carries one. Pinning the number
 * here would make this test a record of what the engine prints rather than of what it promises.
 */
class SteelWarningsEnglishSbcTest {

    private val engine = SBCSteelDesignEngine()

    private val beam = SteelSectionType.ISection(
        h = 200.0, bf = 100.0, tf = 8.5, tw = 5.6, grade = SteelGrade.S355
    )

    private val overloaded = engine.designBeam(
        section = beam,
        grade = SteelGrade.S355,
        Mu = 900.0,
        Vu = 300.0,
        w_LL = 25.0,
        span = 6.0,
        isCoastal = true
    )

    @Test
    fun `an inadequate beam warns, so the list is not empty`() {
        assertTrue(
            "IPE 200 at 900 kNm must produce at least one warning",
            overloaded.warnings.isNotEmpty()
        )
    }

    @Test
    fun `every Arabic warning has its English twin in the same position`() {
        assertEquals(
            "warnings and warningsEn must be index-parallel",
            overloaded.warnings.size, overloaded.warningsEn.size
        )
    }

    @Test
    fun `no English twin is the Arabic text`() {
        overloaded.warnings.zip(overloaded.warningsEn).forEach { (ar, en) ->
            assertTrue("English twin is empty for: $ar", en.isNotBlank())
            assertTrue("English twin repeats the Arabic original: $ar", en != ar)
        }
    }

    @Test
    fun `the capacity and corrosion warnings keep their values in English`() {
        assertTrue(
            "the Arabic list must carry the moment capacity warning",
            overloaded.warnings.any { it.contains("Mu/φMn=") }
        )
        assertTrue(
            "the English twin of the moment warning must keep the ratio",
            overloaded.warningsEn.any { it.contains("Moment exceeds the capacity") && it.contains("Mu/φMn=") }
        )
        assertTrue(
            "the Arabic list must carry the coastal corrosion warning",
            overloaded.warnings.any { it.contains("معامل التآكل الساحلي") }
        )
        assertTrue(
            "the English twin of the corrosion warning must keep the reduction",
            overloaded.warningsEn.any { it.contains("Coastal corrosion factor applied per SBC 306") && it.contains("%") }
        )
    }
}
