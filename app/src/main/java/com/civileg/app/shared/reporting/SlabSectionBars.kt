// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.shared.reporting

import com.civileg.app.domain.calculations.utils.BarRun

/**
 * How many bars a slab cross-section draws, and the note that says they are a representation.
 *
 * A section is not a census of the reinforcement. The drawing has a few hundred pixels for the width of the slab, and
 * a 10 m slab at 100 mm holds 101 bars: drawing all of them would fill the section with ink and show nothing. The
 * section therefore draws at most a stated number of bars, and when it draws fewer than the run holds, the drawing
 * carries a note saying so, in the words an engineer reads as indicative.
 *
 * The rule underneath: no quantity is ever taken from the circles on a drawing. Every count in a schedule comes from
 * the engine, through the take-off. These three limits are a drawing decision only, and nothing reads a number back
 * from this class or from the bitmap it helps draw.
 */
object SlabSectionBars {

    /** The most main bars the section draws. */
    const val MAIN_LIMIT = 12

    /** The most distribution bars the section draws. */
    const val DIST_LIMIT = 8

    /** The most top support bars the section draws at each support. */
    const val TOP_LIMIT = 6

    /** What the drawing says when it draws fewer bars than the run holds. */
    const val INDICATIVE_NOTE = "Indicative bars - spacing on the schedule, counts from the take-off"

    /**
     * The bars a run of [lengthMm] at [spacingMm] holds, both ends included, or 0 when there is no spacing to divide
     * by. The count itself is [BarRun]'s rule, so the drawing and the schedule cannot disagree about it.
     */
    fun held(lengthMm: Double, spacingMm: Double): Int =
        if (lengthMm.isFinite() && spacingMm.isFinite() && lengthMm > 0.0 && spacingMm > 0.0) {
            BarRun.count(lengthMm, spacingMm)
        } else {
            0
        }

    /**
     * How many bars the section draws for a run of [lengthMm] at [spacingMm], never more than [limit].
     *
     * A run with no usable spacing keeps drawing [limit], which is what the section drew before this rule existed:
     * a drawing must still draw a section for an input the engine should not have produced, and the note below says
     * the bars are indicative either way.
     */
    fun drawn(lengthMm: Double, spacingMm: Double, limit: Int): Int {
        val heldBars = held(lengthMm, spacingMm)
        return if (heldBars in 1 until limit) heldBars else limit
    }

    /** True when the section draws fewer bars than the run holds, so the drawing owes the reader the note. */
    fun indicative(lengthMm: Double, spacingMm: Double, limit: Int): Boolean {
        val heldBars = held(lengthMm, spacingMm)
        return heldBars == 0 || heldBars > limit
    }
}
