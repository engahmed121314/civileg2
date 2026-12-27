// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.frameview

import com.civileg.app.domain.entities.CombinationSolve
import com.civileg.app.domain.entities.FrameAnalysisResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FrameDesignBasisTest {

    private fun solved(designCombination: String? = null, combinations: Int = 2) = FrameAnalysisResult(
        isSolved = true,
        combinationSolves = List(combinations) { CombinationSolve(combination = "C$it") },
        designCombination = designCombination
    )

    @Test
    fun aBaseSolveBesideAnEnvelopeDesignSaysBoth() {
        // The sheet used to print "Base solve" beside an envelope design: it named the numbers and not the verdicts.
        assertEquals(
            "Base solve · design on envelope (2)",
            FrameDesignBasis.label(arabic = false, solve = null, result = solved())
        )
        assertEquals(
            "الحل الأساسي · التصميم على المغلف (2)",
            FrameDesignBasis.label(arabic = true, solve = null, result = solved())
        )
    }

    @Test
    fun aSelectedCombinationAndACombinationDesignAgreeWithTheResultTheyDescribe() {
        val perCombination = solved(designCombination = "B")
        assertFalse(perCombination.designedOnEnvelope)
        assertEquals("Solve: B · design for B", FrameDesignBasis.label(false, "B", perCombination))
        // No result yet: the label names only the solve, never a design basis that does not exist.
        assertEquals("Base solve", FrameDesignBasis.label(false, null, null))
    }

    @Test
    fun anEnvelopeDesignWithNoRetainedSolvesStillSaysEnvelope() {
        assertTrue(solved(combinations = 0).designedOnEnvelope)
        assertEquals("Base solve · design on envelope", FrameDesignBasis.label(false, null, solved(combinations = 0)))
    }

    @Test
    fun theGoverningLineNamesOnlyRealCombinations() {
        assertEquals("M A · V B", FrameDesignBasis.governing("A", "B"))
        assertEquals("M A", FrameDesignBasis.governing("A", "—"))
        assertEquals("", FrameDesignBasis.governing("", "—"))
    }
}
