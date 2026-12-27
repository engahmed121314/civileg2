// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ECP 203 6-4-7 (أ) gives the minimum longitudinal steel as 0.80 per cent of the concrete area within Table 6-7, and
 * Eq 6-49 raises it to (0.25 + 0.052 lambda_b) per cent for a slender rectangular column (Eq 6-48, (0.25 + 0.015
 * lambda_i) per cent, for a general section). The engine held every column at a flat 0.80 per cent, so a slender column
 * at lambda_b = 40 was given 0.80 per cent where the code asks 2.33.
 *
 * That is the opposite direction from the steel ceiling: too little steel, not too much, so it is the unsafe half of the
 * same clause. EcpColumnRules.minSteelArea held the rule with tests behind it and the engine never called it.
 *
 * Section 400 x 400 mm (Ag = 160000 mm2) at fcu 30 and fy 420 under Pu = 200 kN and no moment, so the minimum governs and
 * the bars chosen follow it: 0.80 per cent is 1280 mm2, and (0.25 + 0.052 x 40) per cent is 3728 mm2.
 */
class EcpMinSteelSlendernessTest {

    private fun design(lambdaB: Double?) = ECPColumn(40.0).calculateReinforcement(
        fcu = 30.0, fy = 420.0, width = 400.0, depth = 400.0,
        axialLoad = 200.0, momentX = 0.0, momentY = 0.0,
        loadCombination = LoadCombination.DEAD_LIVE, circular = false,
        position = EcpColumnRules.Position.MIDDLE, slenderLambdaB = lambdaB
    )

    @Test
    fun `a short column keeps the 0-80 per cent minimum and the note says the slender minimum was not applied`() {
        val short = design(null)
        assertTrue(
            "0.80 per cent of 160000 mm2 is 1280 mm2, provided ${short.astProvided}",
            short.astProvided >= 1280.0 - 1e-6
        )
        assertTrue(
            "the note names the minimum and why the higher one does not apply: ${short.codeNotes}",
            short.codeNotes.any {
                it.contains("0.80 per cent of the concrete area = 1280 mm2") && it.contains("not applied")
            }
        )
    }

    @Test
    fun `a slender column carries the Eq 6-49 minimum of 2-33 per cent at lambda_b 40`() {
        val slender = design(40.0)
        assertTrue(
            "(0.25 + 0.052 x 40) per cent of 160000 mm2 is 3728 mm2, provided ${slender.astProvided}",
            slender.astProvided >= 3728.0 - 1e-6
        )
        assertTrue(
            "the note names the ratio, the clause and the area: ${slender.codeNotes}",
            slender.codeNotes.any {
                it.contains("(0.25 + 0.052 x 40.0) per cent of the concrete area = 3728 mm2") &&
                    it.contains("Eq 6-49")
            }
        )
    }

    @Test
    fun `the slenderness ratio changes the answer, which is the whole point of the row`() {
        val short = design(null)
        val slender = design(40.0)
        assertTrue(
            "the slender column must be given more steel than the short one: ${short.astProvided} against ${slender.astProvided}",
            slender.astProvided > short.astProvided
        )
    }

    @Test
    fun `a ratio below the Table 6-7 limit cannot lower the floor below 0-80 per cent`() {
        val belowLimit = design(10.0)
        assertTrue(
            "Eq 6-49 at lambda_b = 10 is 0.77 per cent, which must not replace the code's 0.80 per cent floor: provided ${belowLimit.astProvided}",
            belowLimit.astProvided >= 1280.0 - 1e-6
        )
    }
}
