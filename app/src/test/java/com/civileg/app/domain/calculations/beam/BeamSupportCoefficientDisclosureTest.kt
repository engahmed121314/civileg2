// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.beam

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The beam page names the moment coefficient it applied, says the analysis is elastic, and says what a fixed end
 * has to be able to do.
 *
 * The ratios here are read off the coefficients, not off the engine's output: a fixed-ended beam carries wL²/12 at
 * the support and wL²/24 at midspan, so the two moments stand in the ratio 2 to 1; a propped cantilever carries wL²/8
 * and 9wL²/128, the ratio 16 to 9. If either number in the engine moved, these fail without anyone having to know
 * what wu came out as.
 */
class BeamSupportCoefficientDisclosureTest {

    private val engine = CalculatorEngine(mockk(relaxed = true))

    private fun design(
        support: CalculatorEngine.SupportType,
        customMoment: Double? = null
    ) = engine.designBeam(
        width = 300.0, height = 600.0, span = 6.0, fcu = 30.0, fy = 420.0,
        deadLoad = 20.0, liveLoad = 10.0, preferredDiameter = 16, code = DesignCode.ECP,
        supportType = support, customMoment = customMoment
    )

    private fun momentStep(support: CalculatorEngine.SupportType, customMoment: Double? = null) =
        design(support, customMoment).calculationSteps.first { it.stepNumber == 2 }

    private fun notes(support: CalculatorEngine.SupportType) = design(support).codeNotes

    private fun row(r: CalculatorEngine.BeamResult, name: String) = r.safetyChecks.first { it.name == name }

    @Test
    fun `a fixed ended beam names both coefficients and the moments stand two to one`() {
        val r = design(CalculatorEngine.SupportType.FIXED_FIXED)
        val step = r.calculationSteps.first { it.stepNumber == 2 }
        assertTrue("support coefficient named: ${step.formula}", step.formula.contains("wu·L²/12"))
        assertTrue("midspan coefficient named: ${step.formula}", step.formula.contains("wu·L²/24"))
        // The two moments the row carries, in the ratio the coefficients set: (1/12) / (1/24) = 2.
        assertEquals("wL²/12 against wL²/24", 2.0,
            row(r, "Flexure - Top").value / row(r, "Flexure - Bottom").value, 1e-9)
        assertTrue("the analysis is stated", notes(CalculatorEngine.SupportType.FIXED_FIXED)
            .any { it.startsWith("Analysis: linear elastic, no moment redistribution") })
        assertTrue("and what a fixed end has to do is stated", notes(CalculatorEngine.SupportType.FIXED_FIXED)
            .any { it.startsWith("A fixed end is a support that restrains rotation") })
    }

    @Test
    fun `a propped cantilever names its coefficients and the moments stand sixteen to nine`() {
        val r = design(CalculatorEngine.SupportType.FIXED_HINGED)
        val step = r.calculationSteps.first { it.stepNumber == 2 }
        // (1/8) / (9/128) = 16/9.
        assertEquals("wL²/8 against 9wL²/128", 16.0 / 9.0,
            row(r, "Flexure - Top").value / row(r, "Flexure - Bottom").value, 1e-9)
        assertTrue("fixed-end coefficient named: ${step.formula}", step.formula.contains("wu·L²/8"))
        assertTrue("midspan coefficient named: ${step.formula}", step.formula.contains("9·wu·L²/128"))
        assertTrue(notes(CalculatorEngine.SupportType.FIXED_HINGED)
            .any { it.startsWith("The fixed end is a support that restrains rotation") })
    }

    @Test
    fun `a simply supported beam names its one coefficient and carries no fixity note`() {
        for (support in listOf(CalculatorEngine.SupportType.HINGED_HINGED, CalculatorEngine.SupportType.ROLLER_HINGED)) {
            val r = design(support)
            val step = r.calculationSteps.first { it.stepNumber == 2 }
            assertTrue("$support coefficient named: ${step.formula}", step.formula.contains("wu·L²/8"))
            assertEquals("$support has no hogging moment", 0.0, row(r, "Flexure - Top").value, 0.0)
            val n = notes(support)
            assertTrue("$support states the analysis", n.any { it.startsWith("Analysis: linear elastic") })
            assertFalse("$support has no fixed end to explain",
                n.any { it.startsWith("A fixed end is a support") || it.startsWith("The fixed end is a support") })
        }
    }

    @Test
    fun `every disclosure line the card prints has Arabic wording`() {
        // The card renders these through BeamNoteArabic, which falls through to the English text when nobody has
        // worded a note yet. The coverage guard reads `codeNotes.add("...")` literals; these are built in a list and
        // merged into codeNotes, so the wording is pinned here instead.
        val fixedFixed = notes(CalculatorEngine.SupportType.FIXED_FIXED)
        val propped = notes(CalculatorEngine.SupportType.FIXED_HINGED)
        val english = listOf(
            "Analysis: linear elastic, no moment redistribution. The support and midspan moments are the elastic coefficients for the declared support condition, and the design uses the larger of the two.",
            "A fixed end is a support that restrains rotation and can develop the hogging moment at the support. If it cannot, the beam is simply supported: the midspan moment is wu·L²/8, three times the wu·L²/24 designed here, and the hogging number this page prints, wu·L²/12, is two thirds of the wu·L²/8 the span would actually carry.",
            "The fixed end is a support that restrains rotation and can develop the hogging moment there. If it cannot, the beam is simply supported: the midspan moment is wu·L²/8 against the 9·wu·L²/128 designed here, 1.78 times as much, and the hogging steel has nothing to resist."
        )
        assertTrue("the first line is on both cards", fixedFixed.contains(english[0]) && propped.contains(english[0]))
        assertTrue("the fixed-ended card carries the second", fixedFixed.contains(english[1]))
        assertTrue("the propped card carries the third", propped.contains(english[2]))
        for (text in english) {
            val arabic = BeamNoteArabic.note(text)
            assertTrue("worded, not passed through in English: ${text.take(40)}", arabic != null && arabic != text)
            assertTrue("and it is Arabic: ${text.take(40)}", arabic != null && arabic.any { it.code in 0x0600..0x06FF })
        }
    }

    @Test
    fun `a cantilever names its coefficient`() {
        val step = momentStep(CalculatorEngine.SupportType.CANTILEVER)
        assertTrue("cantilever coefficient named: ${step.formula}", step.formula.contains("wu·L²/2"))
    }

    @Test
    fun `a moment entered on the page is not given a coefficient`() {
        val step = momentStep(CalculatorEngine.SupportType.HINGED_HINGED, customMoment = 120.0)
        assertTrue("entered moment is stated as entered: ${step.formula}",
            step.formula.contains("entered on the page"))
        assertFalse("and no coefficient is claimed for it: ${step.formula}", step.formula.contains("wu·L²/8"))
    }
}
