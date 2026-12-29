package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.calculations.aci.ACIFooting
import com.civileg.app.domain.calculations.base.FootingCover
import com.civileg.app.domain.calculations.base.PlacedBarCount
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * One source for each directional bar count on a combined footing, and the source is the design.
 *
 * The adapter used to answer both counts itself, by reading the bottom row's `numberOfBars` as a count across the
 * width. On the combined paths that field is a per-metre design - `ceil(1000 / spacing)` - so a 2100 mm footing at
 * 125 mm reported 8 bars where 16 fit between the covers, and the report, the schedule and the drawing all printed the
 * 8. These hold the property that replaces it: the design states the count it places, and the number is the
 * covers-aware one rather than the rate.
 *
 * The case is rectangular with the two rows on different spacings on purpose: on a square pad with equal spacings both
 * formulas can land on the same number, and an assertion that passes either way is the mistake that let the transverse
 * row through on #2035.
 */
class CombinedFootingDirectionalCountSourceTest {

    private fun sbc() = SBCFooting().designCombinedFooting(
        30.0, 400.0, 1500.0, 1000.0, 3000.0, 200.0, 600.0, LoadCombination.DEAD_ONLY,
        400.0, 400.0, 400.0, 400.0, 1500.0 / 1.4, 1000.0 / 1.4
    )

    private fun aci() = ACIFooting().designCombinedFooting(
        30.0, 400.0, 1500.0, 1000.0, 3000.0, 200.0, 600.0, LoadCombination.DEAD_LIVE,
        400.0, 400.0, 400.0, 400.0, 1500.0 / 1.5, 1000.0 / 1.5
    )

    @Test
    fun theCombinedDesignStatesBothCounts() {
        listOf("SBC" to sbc(), "ACI" to aci()).forEach { (name, r) ->
            val across = r.barsAcrossWidthCount
            val along = r.barsAcrossLengthCount
            assertTrue("$name states a count across the width", (across ?: 0) > 0)
            assertTrue("$name states a count along the length", (along ?: 0) > 0)
        }
    }

    @Test
    fun theCountAcrossTheWidthIsTheBarsPlacedAndNotThePerMetreRate() {
        listOf(
            Triple("SBC", sbc(), FootingCover.defaultMm(DesignCode.SBC)),
            Triple("ACI", aci(), FootingCover.defaultMm(DesignCode.ACI))
        ).forEach { (name, r, cover) ->
            val stated = r.barsAcrossWidthCount!!
            assertEquals(
                "$name states the covers-aware count across the width",
                PlacedBarCount.across(r.requiredWidth, r.reinforcement.spacing, cover), stated
            )
            // The row states that same count now. It used to state the per-metre rate, and this case asserted the
            // two differed so that the adapter could not print the rate as a count; the difference was the defect -
            // one fewer bar than placed, floor(clear / s) with no bar at the far cover - so the row was changed to
            // state the placed count and this case holds that instead. The assertion above still pins the number
            // against the geometry, so an adapter that recomputed it would still fail here.
            assertEquals(
                "$name states the placed count on the row itself, not the per-metre rate",
                r.reinforcement.numberOfBars, stated
            )
        }
    }

    @Test
    fun theCountAlongTheLengthIsTheTransverseRowTheDesignPlaces() {
        listOf(
            Triple("SBC", sbc(), FootingCover.defaultMm(DesignCode.SBC)),
            Triple("ACI", aci(), FootingCover.defaultMm(DesignCode.ACI))
        ).forEach { (name, r, cover) ->
            val governing = r.transverseReinforcement
                .filter { it.barDiameter > 0.0 && it.spacing > 0.0 }
                .maxByOrNull { it.astProvided }!!
            val stated = r.barsAcrossLengthCount!!
            assertEquals(
                "$name states the count of the governing transverse strip",
                PlacedBarCount.across(r.requiredLength, governing.spacing, cover), stated
            )
            assertTrue("$name places more than one transverse bar", stated > 1)
        }
    }
}
