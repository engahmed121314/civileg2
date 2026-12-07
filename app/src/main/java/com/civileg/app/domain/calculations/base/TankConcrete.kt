package com.civileg.app.domain.calculations.base

import kotlin.math.PI

/**
 * The tank's concrete, measured on the members that exist.
 *
 * The block this replaces measured the walls as the inner perimeter times the height times the wall thickness
 * (2(L+B)Ht, or the inner circumference for a circular tank) and the base as the inner footprint times its
 * thickness. Two errors followed: the wall term under-counted, because the walls stand outside the clear span
 * the engine designs on, and the corner where two walls meet was counted twice, because each wall was measured
 * along its own inner face and the corner belongs to both. The base slab, which already occupies the footprint
 * under the walls, was counted once, so the quantity was neither the outer envelope nor the inner void.
 *
 * Here the wall volume is the outer envelope minus the inner void: the corners are inside the difference once,
 * the base is the outer footprint, and a roof, where the tank has one, is the same footprint. Nothing is added
 * for a member the tank does not have, and the roof thickness is the base thickness, an app rule stated on the
 * page rather than a code value.
 */
object TankConcrete {

    /** The member volumes, in m3, and the roof thickness used (0 when the tank has no roof). */
    data class Members(
        val baseM3: Double,
        val wallsM3: Double,
        val roofM3: Double,
        val totalM3: Double,
        val roofThicknessMm: Double
    ) {
        val hasRoof: Boolean get() = roofThicknessMm > 0.0
    }

    /**
     * [lengthM] and [widthM] are the CLEAR span the engine designs on; the walls stand outside it.
     * [hasRoof] is true for a covered tank (the underground case); an open-top tank has no roof slab.
     */
    fun of(
        lengthM: Double,
        widthM: Double,
        heightM: Double,
        wallThicknessMm: Double,
        baseThicknessMm: Double,
        isCircular: Boolean,
        hasRoof: Boolean
    ): Members {
        val t = wallThicknessMm / 1000.0
        val tb = baseThicknessMm / 1000.0
        val roofT = if (hasRoof) tb else 0.0
        return if (isCircular) {
            val d = minOf(lengthM, widthM)
            val outer = PI / 4.0 * (d + 2.0 * t) * (d + 2.0 * t)
            val inner = PI / 4.0 * d * d
            val base = outer * tb
            val walls = (outer - inner) * heightM
            val roof = outer * roofT
            Members(base, walls, roof, base + walls + roof, if (hasRoof) baseThicknessMm else 0.0)
        } else {
            val outer = (lengthM + 2.0 * t) * (widthM + 2.0 * t)
            val inner = lengthM * widthM
            val base = outer * tb
            val walls = (outer - inner) * heightM
            val roof = outer * roofT
            Members(base, walls, roof, base + walls + roof, if (hasRoof) baseThicknessMm else 0.0)
        }
    }
}
