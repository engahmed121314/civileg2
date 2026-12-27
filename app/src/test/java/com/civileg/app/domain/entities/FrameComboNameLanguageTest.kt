// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.entities

import com.civileg.app.domain.calculations.FrameAnalysisEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A combination's name is a stored string, and the ECP defaults store the citation in the language they were written in:
 * "مع.3-1" in `name`, "Eq 3-1" in `nameEn`. A page that prints `name` in both languages therefore shows an Arabic citation
 * inside an English label, and a template that writes a member's name in one language shows that script on the other page.
 * These tests pin the rule for both: the page's language decides, and neither prints the other's script.
 */
class FrameComboNameLanguageTest {

    private fun hasArabic(s: String) = s.any { it in '\u0600'..'\u06FF' }

    @Test
    fun `the English page prints the English citation, not the Arabic one`() {
        val ecp = FrameAnalysisSettings.defaultLoadCombinations(DesignCode.ECP).first()

        // The premise: the stored name carries the Arabic citation.
        assertTrue("the ECP default name cites the clause in Arabic", hasArabic(ecp.name))

        val english = ecp.displayName(arabic = false)
        assertFalse("the English label carries no Arabic script: $english", hasArabic(english))
        assertTrue(english.contains("Eq 3-1"))
    }

    @Test
    fun `the Arabic page keeps the Arabic citation`() {
        val ecp = FrameAnalysisSettings.defaultLoadCombinations(DesignCode.ECP).first()

        val arabic = ecp.displayName(arabic = true)

        assertEquals(ecp.name, arabic)
        assertTrue(hasArabic(arabic))
    }

    @Test
    fun `a combination the modeler typed prints as typed`() {
        val custom = LoadCombinationFrame(name = "My case", dlFactor = 1.4, llFactor = 1.6, wlFactor = 0.0)

        assertEquals("My case", custom.displayName(arabic = false))
        assertEquals("My case", custom.displayName(arabic = true))
    }

    @Test
    fun `every default combination has a name for the English page, in English script`() {
        for (code in DesignCode.entries) {
            for (combo in FrameAnalysisSettings.defaultLoadCombinations(code)) {
                assertTrue("${code.name} combination has no English name", combo.nameEn.isNotBlank())
                val english = combo.displayName(arabic = false)
                assertFalse("${code.name} English label carries Arabic: $english", hasArabic(english))
            }
        }
    }

    /** The template's names must be in the page's language, whichever language this run is in. */
    private fun assertNamedInPageLanguage(members: List<FrameMember>) {
        val arabic = com.civileg.app.utils.LocaleHelper.isArabic()
        assertTrue("every template member is named", members.all { it.name.isNotBlank() })
        for (member in members) {
            if (arabic) {
                assertTrue("member ${member.id} is not named in Arabic on an Arabic page: ${member.name}", hasArabic(member.name))
            } else {
                assertFalse("member ${member.id} is named in Arabic on an English page: ${member.name}", hasArabic(member.name))
            }
        }
    }

    @Test
    fun `a template names its members in the page's language, not in Arabic on an English page`() {
        val (_, members, _) = FrameAnalysisEngine.createSimplePortalFrame()
        assertNamedInPageLanguage(members)
    }

    @Test
    fun `the multi-storey template names its members in the page's language too`() {
        val (_, members, _) = FrameAnalysisEngine.createMultiStoryFrame(listOf(6.0), listOf(4.0, 3.5), 15.0)
        assertNamedInPageLanguage(members)
    }
}
