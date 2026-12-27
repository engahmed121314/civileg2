// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.viewmodel

import com.civileg.app.domain.entities.SteelGrade
import com.civileg.app.domain.entities.SteelSectionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SteelSectionSearchTest {
    private fun i(name: String) = SteelSectionType.ISection(300.0, 150.0, 10.7, 7.1, SteelGrade.ST37, customName = name)
    private val library = listOf(i("IPE 300"), i("IPE 200"), i("HEB 300"), SteelSectionType.CSection(200.0, 75.0, 11.0, 8.5, SteelGrade.ST37, customName = "UPN 200"))

    @Test fun hintExampleListsTheProfile() {
        assertEquals(listOf("IPE 300"), steelSectionMatches(library, "IPE 300").map { it.sectionName })
    }

    @Test fun matchIgnoresCaseAndExtraSpaces() {
        assertEquals(listOf("IPE 300"), steelSectionMatches(library, "  ipe   300 ").map { it.sectionName })
    }

    @Test fun partialNameMatchesEveryProfileOfThatFamily() {
        assertEquals(listOf("IPE 300", "IPE 200"), steelSectionMatches(library, "ipe").map { it.sectionName })
    }

    @Test fun typeLabelStillMatches() {
        assertEquals(3, steelSectionMatches(library, "I/H").size)
        assertEquals(1, steelSectionMatches(library, "Channel").size)
    }

    @Test fun unknownNameAndBlankQueryListNothing() {
        assertTrue(steelSectionMatches(library, "IPE 999").isEmpty())
        assertTrue(steelSectionMatches(library, "   ").isEmpty())
    }
}
