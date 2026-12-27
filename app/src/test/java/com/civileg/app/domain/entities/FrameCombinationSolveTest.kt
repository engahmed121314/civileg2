// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.entities

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The page shows one combination at a time out of the solves the analysis kept. These assertions pin the two things a
 * selector depends on: a chosen combination shows its own numbers, and a name the result does not hold leaves the page
 * on the base solve instead of blanking it.
 */
class FrameCombinationSolveTest {

    private fun node(id: Int, fx: Double) = NodeResult(nodeId = id, reactionFx = fx)

    @Test
    fun `a chosen combination shows its own solve and an unknown name changes nothing`() {
        val base = FrameAnalysisResult(
            nodeResults = listOf(node(1, 10.0)),
            combinationSolves = listOf(
                CombinationSolve(combination = "C1", nodeResults = listOf(node(1, 14.0))),
                CombinationSolve(combination = "C2", nodeResults = listOf(node(1, 22.0)))
            )
        )
        assertEquals("base solve", 10.0, base.forCombination(null).nodeResults.single().reactionFx, 1e-9)
        assertEquals("first combination", 14.0, base.forCombination("C1").nodeResults.single().reactionFx, 1e-9)
        assertEquals("second combination", 22.0, base.forCombination("C2").nodeResults.single().reactionFx, 1e-9)
        assertEquals("unknown name keeps the base solve", 10.0, base.forCombination("C9").nodeResults.single().reactionFx, 1e-9)
        assertEquals("the retained solves survive the copy", 2, base.forCombination("C1").combinationSolves.size)
    }
}
