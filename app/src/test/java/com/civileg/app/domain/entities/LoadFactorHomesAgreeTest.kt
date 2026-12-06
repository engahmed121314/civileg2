package com.civileg.app.domain.entities

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The gravity load pair for a code is written in four places: CodeProvisions, DesignCode,
 * LoadCombination and FrameAnalysisSettings. Until this test existed nothing compared them, and on
 * 2026-12-06 they disagreed: three of the four said 1.4D + 1.7L for SBC (SBC 304-CR-18 Table 5.3.1
 * Eq 5.3.1b) while CodeProvisions, which drives the beam and slab pages, said 1.2D + 1.6L. Each
 * home was pinned by its own test, so both the right pair and the wrong one were green.
 *
 * This is the one place that reads all four and requires them to agree for every code.
 */
class LoadFactorHomesAgreeTest {

    private fun frameGravity(code: DesignCode): Pair<Double, Double> {
        val first = FrameAnalysisSettings.defaultLoadCombinations(code).first()
        return first.dlFactor to first.llFactor
    }

    @Test
    fun `all four homes give the same gravity pair for every code`() {
        for (code in DesignCode.entries) {
            val provisions = CodeProvisions.forCode(code)
            val dead = provisions.loadFactorDead
            val live = provisions.loadFactorLive

            assertEquals("$code: DesignCode dead factor against CodeProvisions", dead, code.getDeadLoadFactor(), 1e-12)
            assertEquals("$code: DesignCode live factor against CodeProvisions", live, code.getLiveLoadFactor(), 1e-12)

            val combination = LoadCombination.DEAD_LIVE.getLoadFactors(code)
            assertEquals("$code: LoadCombination dead factor against CodeProvisions", dead, combination.first, 1e-12)
            assertEquals("$code: LoadCombination live factor against CodeProvisions", live, combination.second, 1e-12)

            val frame = frameGravity(code)
            assertEquals("$code: FrameAnalysisSettings dead factor against CodeProvisions", dead, frame.first, 1e-12)
            assertEquals("$code: FrameAnalysisSettings live factor against CodeProvisions", live, frame.second, 1e-12)
        }
    }
}
