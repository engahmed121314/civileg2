package com.civileg.app.domain.site

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sqrt

/** A point on the user's image, in pixels of the decoded image (x right, y down). */
data class PixelPoint(val x: Double, val y: Double)

enum class CalibrationMethod { KNOWN_DISTANCE, KNOWN_AREA }

/** How pixels were turned into metres. Exactly one method is used; the other value is null. */
data class MapCalibration(
    val method: CalibrationMethod,
    val metersPerPixel: Double,
    val knownDistanceM: Double?,
    val knownAreaM2: Double?
)

/**
 * Scale for a user-supplied image. Nothing here reads a map service. With no known distance and no known area there is
 * no scale, so no area and no quantities.
 */
object MapScale {

    fun polygonAreaPx(poly: List<PixelPoint>): Double {
        var s = 0.0
        for (i in poly.indices) { val a = poly[i]; val b = poly[(i + 1) % poly.size]; s += a.x * b.y - b.x * a.y }
        return abs(s) / 2.0
    }

    /** Metres per pixel from two tapped points that are a known distance apart. */
    fun fromDistance(a: PixelPoint, b: PixelPoint, distanceM: Double): MapCalibration? {
        val px = hypot(b.x - a.x, b.y - a.y)
        if (!(px > 0.0) || !(distanceM > 0.0) || !distanceM.isFinite()) return null
        return MapCalibration(CalibrationMethod.KNOWN_DISTANCE, distanceM / px, distanceM, null)
    }

    /** Metres per pixel so that the traced polygon has the typed total area. */
    fun fromArea(poly: List<PixelPoint>, areaM2: Double): MapCalibration? {
        val px2 = polygonAreaPx(poly)
        if (poly.size < 3 || !(px2 > 0.0) || !(areaM2 > 0.0) || !areaM2.isFinite()) return null
        return MapCalibration(CalibrationMethod.KNOWN_AREA, sqrt(areaM2 / px2), null, areaM2)
    }

    /** The traced polygon in metres (y flipped so north is up). Null for fewer than 3 points or a zero-area polygon. */
    fun toLand(poly: List<PixelPoint>, cal: MapCalibration): LandModel? {
        if (poly.size < 3 || !(polygonAreaPx(poly) > 0.0)) return null
        val s = cal.metersPerPixel
        val minX = poly.minOf { it.x }; val maxY = poly.maxOf { it.y }
        return LandModel(LandSource.MAP_IMAGE, poly.map { LandPoint((it.x - minX) * s, (maxY - it.y) * s) })
    }

    /** True when no two edges that do not share a vertex cross. */
    fun isSimple(poly: List<PixelPoint>): Boolean {
        val n = poly.size
        if (n < 3) return false
        fun cross(o: PixelPoint, a: PixelPoint, b: PixelPoint) = (a.x - o.x) * (b.y - o.y) - (a.y - o.y) * (b.x - o.x)
        fun crosses(p1: PixelPoint, p2: PixelPoint, p3: PixelPoint, p4: PixelPoint): Boolean {
            val d1 = cross(p3, p4, p1); val d2 = cross(p3, p4, p2); val d3 = cross(p1, p2, p3); val d4 = cross(p1, p2, p4)
            return d1 * d2 < 0 && d3 * d4 < 0
        }
        for (i in 0 until n) for (j in i + 1 until n) {
            if (j == i + 1 || (i == 0 && j == n - 1)) continue
            if (crosses(poly[i], poly[(i + 1) % n], poly[j], poly[(j + 1) % n])) return false
        }
        return true
    }
}
