package com.civileg.app.domain.calculations.base

import java.util.Locale

/**
 * The sentence the retaining wall sheet carries when the design had water above its base, and nothing when it did not.
 *
 * The sheet draws the water line at the depth the design ran with, and the pressure block appends the water's part of
 * the thrust, but neither of them says the depth: a reader sees a line across the backfill and has to scale it off the
 * drawing. The summary block is where the sheet states things in words, so the depth goes there.
 *
 * A dry wall gets no sentence at all rather than one saying there is no water: the sheet prints nothing about water on
 * a dry wall, and a line saying "no water" on every dry sheet trains the reader to skip the block where the wet one
 * appears.
 */
object RetainingWallWaterNote {

    fun of(waterTableDepthM: Double, heightM: Double): String? {
        // Past the wall height there is no water above the base - the derived default for a dry wall is H + 1.0 - so
        // the sheet says nothing rather than printing a depth that is below the concrete.
        if (waterTableDepthM <= 0.0 || waterTableDepthM > heightM) return null
        return "Water table ${String.format(Locale.US, "%.2f", waterTableDepthM)} m below the top of the wall: the " +
            "pressure profile and the thrust include the water above the base."
    }
}
