// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.site

import kotlin.math.abs
import kotlin.math.hypot

/** How the land was described. All sources fill the same [LandModel]. */
enum class LandSource { LENGTH_WIDTH, MAP_IMAGE, SURVEY_FILE }

/** A point in the land's own plan frame, metres. */
data class LandPoint(val x: Double, val y: Double)

/**
 * The land to be built on: a closed boundary polygon in local metres. Area and perimeter come from the polygon,
 * whichever way it was entered. Levels are not part of it; ground levels come from a [GroundSurface] when a survey
 * exists, or from the user's own depth input.
 */
data class LandModel(val source: LandSource, val boundary: List<LandPoint>) {

    val areaM2: Double
        get() {
            var s = 0.0
            for (i in boundary.indices) {
                val a = boundary[i]; val b = boundary[(i + 1) % boundary.size]
                s += a.x * b.y - b.x * a.y
            }
            return abs(s) / 2.0
        }

    val perimeterM: Double
        get() {
            var p = 0.0
            for (i in boundary.indices) {
                val a = boundary[i]; val b = boundary[(i + 1) % boundary.size]
                p += hypot(b.x - a.x, b.y - a.y)
            }
            return p
        }

    companion object {
        /** A rectangle with its lower-left corner at the origin. Returns null unless both sides are positive. */
        fun fromLengthWidth(length: Double, width: Double): LandModel? {
            if (!(length > 0.0) || !(width > 0.0) || !length.isFinite() || !width.isFinite()) return null
            return LandModel(
                LandSource.LENGTH_WIDTH,
                listOf(LandPoint(0.0, 0.0), LandPoint(length, 0.0), LandPoint(length, width), LandPoint(0.0, width))
            )
        }
    }
}
