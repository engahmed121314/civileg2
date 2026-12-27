// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.wallopenings

import com.civileg.app.domain.calculations.base.WallOpeningDesign
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The page's verdict covers every row the page publishes.
 *
 * The status line in each engine reads one thing - the chosen trial, or the trial plus the side steel - and the rows it
 * publishes are built elsewhere. That is correct today and it is the coupling a later edit drops without noticing: a
 * seventh row is added, the page renders it, and the status line never learns about it. So the invariant is asserted
 * over the published rows rather than over the engines' internals, and it is swept over a grid because one design
 * cannot reach both a passing and a failing trial.
 *
 * The grid is deliberately coarse: it has to run in the normal suite. The wide sweep that found nothing is an audit,
 * not a test.
 */
class WallOpeningVerdictRowsTest {

    private val grid: List<WallOpeningDesign.Inputs> = buildList {
        for (t in listOf(150.0, 250.0, 400.0))
            for (openingWidth in listOf(1000.0, 2000.0, 3000.0))
                for (openingHeight in listOf(600.0, 1500.0))
                    for (fromBase in listOf(0.0, 800.0))
                        for (load in listOf(0.0, 50.0, 250.0))
                            for (confirmed in listOf(true, false))
                                for (state in listOf(
                                    WallOpeningDesign.WallStressState.UNSTATED,
                                    WallOpeningDesign.WallStressState.BENDING
                                ))
                                    add(
                                        WallOpeningDesign.Inputs(
                                            wallHeightMm = 3000.0,
                                            wallThicknessMm = t,
                                            openingWidthMm = openingWidth,
                                            openingHeightMm = openingHeight,
                                            openingFromBaseMm = fromBase,
                                            wallLengthMm = 5000.0,
                                            fcu = 30.0,
                                            fy = 420.0,
                                            loadAboveOpeningKNm = load,
                                            loadBasisConfirmed = confirmed,
                                            openingOffsetFromLeftMm = 300.0,
                                            coverMm = 25.0,
                                            stressState = state,
                                            exposure = com.civileg.app.domain.calculations.exposure.Exposure(
                                                com.civileg.app.domain.calculations.exposure.SurfaceExposure.INTERIOR
                                            ),
                                            ecpDurabilityRow = com.civileg.app.domain.calculations.exposure.EcpDurabilityRow.CARBONATION_DRY
                                        )
                                    )
    }

    private val engines: List<Pair<String, WallOpeningDesign>> = listOf(
        "ECP" to ECPWallOpening(),
        "ACI" to ACIWallOpening(),
        "SBC" to SBCWallOpening()
    )

    /** The rows the page publishes, named here so a new one has to be added to this list to be judged. */
    private fun rows(res: WallOpeningDesign.Result): List<Pair<String, WallOpeningDesign.ReinforcementResult>> = listOf(
        "openingReinforcement" to res.openingReinforcement,
        "headerBeamReinforcement" to res.headerBeamReinforcement,
        "sillReinforcement" to res.sillReinforcement,
        "verticalReinforcementEachSide" to res.verticalReinforcementEachSide
    )

    @Test
    fun `a passing page publishes no row that is unsafe`() {
        var passed = 0
        for ((name, engine) in engines) {
            for (inputs in grid) {
                val res = engine.design(inputs)
                if (res.status != WallOpeningDesign.Status.PASS) continue
                passed++
                rows(res).forEach { (rowName, row) ->
                    assertTrue(
                        "$name reported PASS with $rowName unsafe " +
                            "(provided ${row.areaProvidedMm2}, required ${row.areaRequiredMm2}) " +
                            "for t=${inputs.wallThicknessMm} opening=${inputs.openingWidthMm}x${inputs.openingHeightMm} " +
                            "load=${inputs.loadAboveOpeningKNm}",
                        row.isSafe
                    )
                }
            }
        }
        // A sweep that never reaches PASS would pass this test without testing anything.
        assertTrue("the grid must reach a PASS to mean anything", passed > 0)
    }

    @Test
    fun `the grid reaches both a passing and a refused page`() {
        val statuses = mutableSetOf<WallOpeningDesign.Status>()
        for ((_, engine) in engines) for (inputs in grid) statuses.add(engine.design(inputs).status)
        assertEquals(
            "the grid must reach PASS and something other than it, or the invariant above is vacuous",
            setOf(
                WallOpeningDesign.Status.PASS,
                WallOpeningDesign.Status.FAIL,
                WallOpeningDesign.Status.NOT_ASSESSED
            ),
            statuses
        )
    }
}
