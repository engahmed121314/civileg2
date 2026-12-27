// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.RebarResult

/**
 * The label the flat slab drawing prints beside a strip's bars: the count the design holds, the diameter and the
 * spacing.
 *
 * The plan and both sections printed [RebarResult.barString], which is the diameter and the spacing only, so a strip
 * whose design holds a count of bars carried that count on the sheet and nowhere on the drawing. A reader counting
 * bars off the page had no number to check the count against, and a drawing that leaves the count out is the same
 * member drawn as if the number were unknown.
 *
 * The count is the design's own: nothing here is derived from the spacing and the strip width, because a count formed
 * that way would be a second answer to a question the engine already answered.
 */
object FlatSlabBarLabel {
    /**
     * The label, or an empty string when there is no bar to label.
     *
     * A result that was refused at the geometry gate carries a zero bar in each of the four positions, and the label
     * used to print it: "0φ0@0 mm" beside every strip, on the plan and in both sections. A drawing that labels bars
     * that do not exist is worse than a drawing with no label, because it reads as a design. Nothing is printed here
     * for a bar that was never designed.
     */
    fun of(r: RebarResult): String =
        if (r.diameter <= 0 || r.spacing <= 0) "" else "${r.bars}φ${r.diameter}@${r.spacing} mm"
}
