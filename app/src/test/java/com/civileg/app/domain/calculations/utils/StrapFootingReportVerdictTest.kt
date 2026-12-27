// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.utils.exporters.ProfessionalEnglishPdfReporter
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The strap footing report must not sign off a design the engine refused.
 *
 * The medium case's strap beam top mat needs 3607 mm² over a 400 mm beam. The flexure row passes on area alone -
 * 2827 provided against 2768 required is correct arithmetic - so before this, the Safety Verification table had no
 * row that could fail and the report printed "SAFE - Design Complies with Code" over a top mat the engine had
 * already refused. The placement check is its own row, and the verdict band names it.
 */
class StrapFootingReportVerdictTest {

    private val engine = CalculatorEngine(mockk(relaxed = true))

    /**
     * The clear gap this row reported before the footing cover became an input.
     *
     * The ECP cover default was a hardcoded 75 mm then, so the usable width inside an Ø8 stirrup was
     * 400 - 2 x (75 + 8) = 234 mm and the design chose 9Ø20: (234 - 180) / 8 = 6.75 mm. FootingCover's
     * ECP default is 50 mm now, so the usable width is 284 mm, the design chooses 10Ø20 and the gap is
     * (284 - 200) / 9 = 9.33 mm. The row is refused on either number, which is what this test is about.
     */
    private val clearGapBeforeTheCoverBecameAnInputMm = 6.75

    /** 600 and 900 kN over 4.0 m, columns 350x450 and 400x500, soil 180, fcu 28, fy 420, strap beam 400 mm. */
    private fun medium(code: DesignCode = DesignCode.ECP) = engine.calculateStrapFooting(
        600.0, 900.0, 4000.0, 350.0, 450.0, 400.0, 500.0, 180.0, 28.0, 420.0, code, 20, 400.0
    , coverMm = 50.0)

    @Test
    fun aRefusedTopRowIsItsOwnFailedCheckAndTheFlexureRowStillPassesOnArea() {
        val r = medium(DesignCode.ECP)
        val placement = r.safetyChecks.first { it.name == "Strap Beam Top Bar Placement" }
        val flexure = r.safetyChecks.first { it.name == "Strap Beam Flexure (As)" }
        // The two facts are separate rows, and they disagree: that is the whole point of the row.
        assertFalse("a row that cannot be placed is not a pass", placement.isSafe)
        assertFalse("it ran; it is not a check that did not run", placement.notAssessed)
        assertTrue("the area the row needs is provided, which says nothing about whether it fits", flexure.isSafe)
        // The row carries its own limit and the gap the chosen bars actually leave, so the table can be read alone.
        assertEquals(30.0, placement.limit, 1e-6)
        assertEquals(
            "10Ø20 in a 400 mm beam at the ECP 50 mm cover leave (284 - 200) / 9 = 9.33 mm; before the " +
                "cover became an input this row read $clearGapBeforeTheCoverBecameAnInputMm mm",
            9.3333, placement.value, 0.01
        )
        assertEquals("mm", placement.unit)
        assertTrue("the row carries the engine's refusal: ${placement.reason}", placement.reason.orEmpty().contains("cannot be placed in a 400 mm section"))
        assertFalse("the design is not safe over a refused row", r.isSafe)
    }

    @Test
    fun theReportVerdictNamesTheRefusedRowAndNeverReadsSafe() {
        val r = medium(DesignCode.ECP)
        val checks = r.safetyChecks.map {
            ProfessionalEnglishPdfReporter.SafetyCheck(
                it.name, it.value, it.limit, it.unit, it.isSafe, null, it.notAssessed, false, it.reason, it.direction
            )
        }
        val text = ProfessionalEnglishPdfReporter.statusBannerText(checks, r.isSafe, assessmentPending = false)
        assertTrue("the verdict is a failure: $text", text.startsWith("STATUS: UNSAFE"))
        assertTrue("it names the refused row: $text", text.contains("Strap Beam Top Bar Placement"))
        assertTrue("it gives the reason: $text", text.contains("cannot be placed in a 400 mm section"))
        assertTrue("it carries the clause and the assumed aggregate: $text", text.contains("ECP 203 7-3-3-1, 20 mm nominal maximum aggregate assumed"))
        assertFalse("it must not claim compliance: $text", text.contains("Complies"))
        assertFalse("it must not read SAFE: $text", text.contains("STATUS: SAFE"))
    }
}
