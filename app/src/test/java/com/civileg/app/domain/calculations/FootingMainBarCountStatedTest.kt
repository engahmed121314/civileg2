package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.aci.ACIFooting
import com.civileg.app.domain.calculations.base.BoundaryConstraints
import com.civileg.app.domain.calculations.base.FootingDesign
import com.civileg.app.domain.calculations.ecp.ECPFooting
import com.civileg.app.domain.calculations.sbc.SBCFooting
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Every engine that designs an isolated footing states the governing row's bar count.
 *
 * The adapter reads `res.mainBarCount ?: numBarsX` for the main row, and a comment above that fallback says the engines
 * no longer leave it null. A comment is not a proof: if any engine path returned null, the main row would print the
 * length-spaced row's count while the X row prints its own, which is the disagreement this family of rows exists to
 * remove. This turns the comment into a fact, per engine, and it fails the day one of them stops stating it.
 *
 * The fallback itself is left alone: it is a fallback with no caller today, and removing it is a different change.
 */
class FootingMainBarCountStatedTest {

    private val cover = 75.0

    private fun design(engine: FootingDesign) = engine.also { it.coverMm = cover }.designIsolatedFooting(
        fcu = 30.0, fy = 400.0,
        columnWidth = 400.0, columnDepth = 600.0,
        axialLoad = 1200.0, momentX = 0.0, momentY = 0.0,
        soilBearingCapacity = 200.0, footingDepth = 600.0,
        loadCombination = LoadCombination.DEAD_LIVE,
        constraints = BoundaryConstraints(), serviceAxialLoad = 900.0
    )

    private fun engines(): Map<String, FootingDesign> = mapOf(
        "ECP" to ECPFooting(),
        "ACI" to ACIFooting(),
        "SBC" to SBCFooting()
    )

    @Test
    fun everyEngineStatesTheGoverningRowsCount() {
        engines().forEach { (code, engine) ->
            val d = design(engine)
            assertNotNull("$code designed a footing and stated no main bar count", d.mainBarCount)
        }
    }

    @Test
    fun theStatedCountIsOneOfTheTwoDirectionalCounts() {
        engines().forEach { (code, engine) ->
            val d = design(engine)
            val stated = requireNotNull(d.mainBarCount) { "$code stated no main bar count" }
            val directional = listOfNotNull(d.barsAcrossWidthCount, d.barsAcrossLengthCount)
            assertTrue(
                "$code stated $stated as the governing count, which is neither directional count $directional",
                stated in directional
            )
        }
    }
}
