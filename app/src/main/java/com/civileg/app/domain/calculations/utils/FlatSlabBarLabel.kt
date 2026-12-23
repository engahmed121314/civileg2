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
    fun of(r: RebarResult): String = "${r.bars}φ${r.diameter}@${r.spacing} mm"
}
