package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.entities.*
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * SBC 304-CR-18 18.12.1.1 sets the scope of the diaphragm provisions by seismic design category and by whether
 * the slab is part of the seismic-force-resisting system. Neither input is defaulted, so every unset state has to
 * be reported by name, and a category the section does not reach has to stay silent rather than carry a line.
 */
class SlabSeismicScopeTest {
    private val engine = SBCAdvancedSlab()
    private val plate = SlabType.FlatPlate(thickness = 250.0, panelLength = 6.0, panelWidth = 6.0, columnSize = 400.0)

    private fun design(sdc: SeismicDesignCategory?, sfrs: Boolean?) = engine.designSlab(
        plate, 30.0, 420.0, 6.0, 4.0, null, LoadCombination.DEAD_LIVE, false,
        SBCAdvancedSlab.DEFAULT_HOT_CLIMATE_DEFLECTION_FACTOR, sdc, sfrs
    )

    @Test
    fun noCategoryRefusesAndNamesTheClause() {
        val refusal = requireNotNull(design(null, true).seismicRefusal) {
            "a flat plate computed with no seismic design category must say so; silence would read as a scope decision"
        }
        assertTrue(refusal, refusal.contains("18.12.1.1"))
    }

    @Test
    fun categoryAAndCAreOutsideTheDiaphragmProvisions() {
        assertNull(design(SeismicDesignCategory.A, true).seismicRefusal)
        assertNull(design(SeismicDesignCategory.C, true).seismicRefusal)
    }

    @Test
    fun categoryEOutsideTheSeismicForceResistingSystemIsOutsideTheSection() {
        assertNull(design(SeismicDesignCategory.E, false).seismicRefusal)
    }

    @Test
    fun categoryEInsideTheSystemRefusesNamingTheTwoMissingChecks() {
        val refusal = requireNotNull(design(SeismicDesignCategory.E, true).seismicRefusal) {
            "a seismic case must not read as a result while 18.12.9 and 18.12.7.2 are unimplemented"
        }
        assertTrue(refusal, refusal.contains("18.12.9"))
        assertTrue(refusal, refusal.contains("18.12.7.2"))
    }

    @Test
    fun categoryEWithoutTheSystemAnswerRefusesNamingThatInput() {
        val refusal = requireNotNull(design(SeismicDesignCategory.E, null).seismicRefusal) {
            "an unanswered seismic-force-resisting question must be reported, not assumed either way"
        }
        assertTrue(refusal, refusal.contains("seismic-force-resisting system"))
    }
}
