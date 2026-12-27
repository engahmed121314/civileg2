// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.entities.BoltConnectionType
import com.civileg.app.domain.entities.BoltGrade
import com.civileg.app.domain.entities.BoltPattern
import com.civileg.app.domain.entities.ConnectionType
import com.civileg.app.domain.entities.SteelGrade
import com.civileg.app.domain.entities.SteelSectionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The steel member engines compose each warning in both languages.
 *
 * `SteelDesignScreen` shows `res.warningsEn.ifEmpty { res.warnings }`, so an engine that fills only
 * `warnings` shows Arabic on an English device - the fallback is silent, and it looks like a page that
 * simply has no English. This test holds the contract the screen relies on: the two lists are the same
 * length, one entry per warning, and no English entry is a copy of its Arabic original.
 *
 * The section and load are chosen so the design is inadequate on its face (L 100x100x10 at 5000 kN is
 * several times its tensile capacity), which is what makes the emptiness assertion meaningful rather
 * than a check that passes on an empty list.
 */
class SteelWarningsEnglishTest {

    private val engine = AISCSteelDesignEngine()

    /** L 100x100x10, Ag = 1900 mm2, A36 - the section used by [AISCSteelShearLagTest]. */
    private val angle = SteelSectionType.LSection(
        legA = 100.0, legB = 100.0, thickness = 10.0, grade = SteelGrade.A36
    )

    private val overloaded = engine.designTensionMember(
        section = angle,
        grade = SteelGrade.A36,
        Pu = 5000.0,
        connectionType = ConnectionType.Bolted(
            boltDiameter = 16.0, boltGrade = BoltGrade.A325,
            numberOfBolts = 3, boltPattern = BoltPattern.SINGLE_ROW,
            connectionType = BoltConnectionType.BEARING
        )
    )

    @Test
    fun `an inadequate member warns, so the list is not empty`() {
        assertTrue(
            "L 100x100x10 at 5000 kN must produce at least one warning",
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
    fun `the capacity warning reads as a capacity warning in both languages`() {
        assertTrue(
            "the Arabic list must carry the tension capacity warning",
            overloaded.warnings.any { it.contains("غير كافٍ للشد") }
        )
        assertTrue(
            "the English list must carry the same warning in English",
            overloaded.warningsEn.any { it.contains("not adequate in tension") }
        )
    }
}
