package com.civileg.app.domain.calculations.ecp

import kotlin.math.floor

/**
 * The steel a layout delivers per metre: one bar of a given diameter every `spacingMm` is 1000/spacingMm bars per metre.
 *
 * One definition, used by every engine that prints a per-metre bar label, so a label cannot say ten bars where the
 * layout holds nine. A count rounded up puts a bar into the metre that the drawing does not place, and the printed
 * spacing then contradicts the count beside it.
 */
internal object BarDensity {

    /** Bars per metre. Zero when the spacing was never set, so callers print nothing rather than a fabricated number. */
    fun perMetre(spacingMm: Double): Double = if (spacingMm > 0.0) 1000.0 / spacingMm else 0.0

    /** Whole bars that fit in one metre: the count a schedule can use, never the rounded-up one. */
    fun barsThatFit(spacingMm: Double): Int = if (spacingMm > 0.0) floor(1000.0 / spacingMm).toInt() else 0

    /** A printed label stating the density instead of a count: "Ø16 @ 110 mm = 9.1/m".
     *  [atMaximum] adds that the spacing was set by the maximum the rule allows, not by the required area: a density
     *  with a spacing nobody demanded behind it has to say so, or it reads as a designed layout. */
    fun label(spacingMm: Double, diaMm: Double, atMaximum: Boolean = false): String =
        if (spacingMm > 0.0)
            "Ø${diaMm.toInt()} @ ${spacingMm.toInt()} mm = ${"%.1f".format(perMetre(spacingMm))}/m" +
                if (atMaximum) " (at the maximum spacing)" else ""
        else "Ø${diaMm.toInt()} @ spacing not set"
}

/** A chosen bar and spacing, and whether the spacing came from the maximum the rule allows rather than from demand. */
internal data class BarSelection(val diameter: Double, val spacing: Double, val spacingAtMaximum: Boolean)
