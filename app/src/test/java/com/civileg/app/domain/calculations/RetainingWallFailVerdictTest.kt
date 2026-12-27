// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.utils.DxfExporter
import com.civileg.app.utils.ElementDxfDrawings
import io.mockk.mockk
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A wall that fails a check is not issued quietly. The report printed a complete fabrication detail - section, five
 * marks, a schedule totalling 443.95 kg - for a wall that fails sliding and overturning, and the only warning on it was
 * the word PRELIMINARY in the schedule header (Ahmed, 23 Dec). The verdict now lives on the result, in the app's own
 * words (the beam card's phrasing, reused word for word), and the card, the sheet and the report all read it from there.
 */
class RetainingWallFailVerdictTest {

    private val engine = CalculatorEngine(mockk(relaxed = true))

    /** The 3.0 m wall the report was built from: overturning and sliding both fail at the app's 1.50 limits. */
    private fun result() = engine.designRetainingWall(
        height = 3.0, soilDensity = 18.0, frictionAngle = 30.0, surcharge = 10.0,
        fcu = 25.0, fy = 360.0, preferredDiameter = 16, code = DesignCode.ECP
    )

    @Test
    fun aFailingDesignCarriesTheAppsOwnVerdictAndNamesTheChecks() {
        val verdict = result().failVerdict
        assertNotNull("this design fails and must carry a verdict", verdict)
        assertTrue("the app's wording: $verdict", verdict!!.startsWith("PRELIMINARY - DESIGN FAILS: "))
        assertTrue("the app's wording: $verdict", verdict.endsWith(". NOT FOR CONSTRUCTION"))
        assertTrue("the verdict must name overturning: $verdict", verdict.contains("OT FS"))
        assertTrue("the verdict must name sliding: $verdict", verdict.contains("Sliding FS"))
    }

    @Test
    fun aPassingDesignCarriesNoVerdict() {
        val r = result()
        val allPass = r.copy(
            safetyChecks = r.safetyChecks.map { it.copy(isSafe = true, notAssessed = false) },
            isSafe = true
        )
        assertNull("a passing design adds no line to the sheet, the card or the report", allPass.failVerdict)
    }

    @Test
    fun theSheetCarriesTheSameVerdictTheCardPrints() {
        val r = result()
        val verdict = r.failVerdict!!
        val s = DxfExporter().renderToString(
            ElementDxfDrawings.retainingWallSection(
                title = "RETAINING WALL - NOT FOR CONSTRUCTION",
                baseWidthMm = r.baseWidth, baseThicknessMm = r.baseThicknessMm,
                stemHeightMm = r.height * 1000.0 - r.baseThicknessMm, stemThicknessMm = r.stemThickness,
                coverMm = r.coverMm, barDiaMm = r.stemReinforcement.diameter.toDouble(),
                barSpacingMm = r.stemReinforcement.spacing,
                stemTopThicknessMm = r.stemTopThicknessMm, toeLengthMm = r.toeLengthMm,
                codeRefs = listOf("FS LIMITS AND PASSIVE REDUCTION ARE APP VALUES, NOT CODE CLAUSES. $verdict")
            )
        )
        // The notes wrap to the paper width, so the test looks for the words that cannot be split, not the whole line.
        assertTrue("the sheet's title must say it is not for construction", s.contains("CONSTRUCTION"))
        assertTrue("the sheet's notes must name the failing check", s.contains("Sliding"))
        assertTrue("the sheet's notes must carry the verdict", s.contains("FAILS"))
    }
}
