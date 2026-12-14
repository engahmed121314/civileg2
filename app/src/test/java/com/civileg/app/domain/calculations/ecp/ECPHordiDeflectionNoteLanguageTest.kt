package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.base.DeflectionLoadingApplicability
import com.civileg.app.domain.calculations.base.SlabSupportCondition
import com.civileg.app.domain.entities.BarBondClass
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The hordi card's deflection sentence in both languages. The note carries an English text and an Arabic twin, and
 * the warning prints both: the Arabic is what the reader sees, the English is what the report exports.
 *
 * Both cases are non-assessment - nothing was computed - so the sentence has to name the check and what is missing,
 * and it must not read as a pass in either language.
 */
class ECPHordiDeflectionNoteLanguageTest {

    private fun design(
        support: SlabSupportCondition = SlabSupportCondition.SIMPLY_SUPPORTED,
        loading: DeflectionLoadingApplicability = DeflectionLoadingApplicability.ORDINARY_NO_SENSITIVE_ELEMENTS
    ) = ECPHordiSlabDesign().designHordiSlab(
        fcu = 30.0, fy = 400.0, ribWidth = 150.0, ribSpacing = 600.0,
        totalThickness = 250.0, toppingThickness = 50.0, span = 4000.0,
        designMoment = 10.0, designShear = 5.0, loadCombination = LoadCombination.DEAD_LIVE,
        barBondClass = BarBondClass.DEFORMED, supportCondition = support, loadingApplicability = loading
    )

    @Test
    fun anUndeclaredSupportCarriesTheSentenceInBothLanguages() {
        val r = design(support = SlabSupportCondition.UNSPECIFIED)
        assertFalse("an undeclared support is not assessed", r.serviceabilityAssessed)
        // The result hands back two parallel lists - warnings is the display side, warningsEn the export side - so the
        // same index has to hold the same sentence in both languages. That alignment is what this test proves.
        // warningsEn is nullable on the result: a payload that predates the field carries no English side at all.
        val enList = r.warningsEn ?: error("the result carries no English warnings list")
        assertEquals("the two lists line up", r.warnings.size, enList.size)
        val i = enList.indexOfFirst { it.contains("Enter the inputs for the deflection check") }
        assertTrue("no deflection warning; warningsEn was $enList", i >= 0)
        val en = enList[i]
        val ar = r.warnings[i]
        assertTrue("the English sentence names what to enter: $en",
            en.contains("enter the support condition and the loading applicability"))
        assertTrue("the Arabic twin is carried, not left empty: $ar",
            ar.contains("أدخل مدخلات فحص الترخيم"))
        assertTrue("the Arabic twin names what to enter: $ar",
            ar.contains("أدخل حالة الاستناد وتطبيق الأحمال"))
    }

    @Test
    fun aSensitiveLoadingCarriesItsReasonInBothLanguages() {
        val r = design(loading = DeflectionLoadingApplicability.SENSITIVE_OR_IRREGULAR)
        assertFalse("sensitive loading is not assessed here", r.serviceabilityAssessed)
        val enList = r.warningsEn ?: error("the result carries no English warnings list")
        assertEquals("the two lists line up", r.warnings.size, enList.size)
        val i = enList.indexOfFirst { it.contains("Enter the inputs for the deflection check") }
        assertTrue("no deflection warning; warningsEn was $enList", i >= 0)
        val ar = r.warnings[i]
        // A sensitive or irregular loading is a missing declaration on this path, not a computed ratio, so the note is
        // the missing-input one. This engine carries no Arabic summary on that path, so the twin is the instruction
        // alone - and it must not end on a colon with nothing after it.
        assertTrue("the Arabic twin carries the instruction: $ar", ar.contains("أدخل حالة الاستناد وتطبيق الأحمال"))
        assertFalse("the Arabic twin does not dangle on a colon: $ar", ar.trimEnd().endsWith(":"))
    }
}
