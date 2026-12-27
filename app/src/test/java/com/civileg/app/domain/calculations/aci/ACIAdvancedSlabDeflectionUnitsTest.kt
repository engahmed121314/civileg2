// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.entities.LoadCombination
import com.civileg.app.domain.entities.SlabType
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The ACI advanced page has no sourced deflection calculation: ACI 24.2 needs the effective inertia Ie from Mcr and
 * Ma and the long-term multiplier from sustained load and compression steel, and the page computes neither. The
 * estimate that used to sit here (rho 0.005, 5 kN/m2, x3, L/240) was pinned by a test that hand-checked the code's
 * own arithmetic, not an ACI equation, so it is removed with it. The row is absent and the notes say what is out of
 * scope.
 */
class ACIAdvancedSlabDeflectionUnitsTest {
    private val engine = ACIAdvancedSlab()

    private fun design(span: Double) = engine.designSlab(
        SlabType.OneWay(200.0, span, 1.0), 30.0, 420.0, 5.0, 3.0, null, LoadCombination.DEAD_LIVE
    )

    @Test
    fun aSixMetreSlabHasNoDeflectionRowAndNoVerdict() {
        val r = design(6.0)
        assertNull(r.deflectionCheck)
        assertTrue(r.warnings.none { it.contains("eflection") })
    }

    @Test
    fun theNotesStateWhatThePageDoesNotComputeInBothLanguages() {
        val r = design(3.0)
        assertNull(r.deflectionCheck)
        assertTrue(r.codeNotes.any { it.contains("effective inertia Ie") && it.contains("no deflection is reported") })
        assertTrue(r.codeNotes.any { it.contains("Ie") && it.contains("لا يُعرض ترخيم") })
    }
}
