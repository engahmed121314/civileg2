package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.calculations.ecp.CombinedFootingResult

/**
 * The bars a combined footing drawing places, read from the design's own count and diameter fields.
 *
 * [CombinedFootingResult] carries [CombinedFootingResult.longBottomBarCount] and its siblings because the designation
 * strings beside them are display text. The drawing fallback read those strings back with a digit regex and fell back
 * to 8 dia 16 and 6 dia 12 whenever the wording did not parse, so a reworded label printed a footing the design never
 * made, and a record saved before the count fields existed printed the same two defaults. Both are numbers nobody
 * entered.
 *
 * The spacing is the design's layout, not a clamp: the count is the design's, so the spacing that follows from it is
 * the spacing the bars are at, and a clamp printed a number the design did not use in the drawing's own rebar table.
 */
object CombinedFootingDrawingBars {

    /** One bar group: [count] bars of [diaMm] at [spacingMm] centres over the dimension they are spread across. */
    data class Group(val count: Int, val diaMm: Double, val spacingMm: Double)

    /** The groups a drawing places. Null means the design holds no bars for that group, and nothing is drawn. */
    data class Groups(
        val longBottom: Group?,
        val transBottom: Group?,
        val longTop: Group?
    )

    /**
     * Spacing of [count] bars over [clearMm] between the cover lines: clear / (count - 1). Zero when there is no
     * spacing to state, which is fewer than two bars or no clear length.
     */
    fun spacingMm(clearMm: Double, count: Int): Double =
        if (count < 2 || clearMm <= 0.0) 0.0 else clearMm / (count - 1)

    /**
     * The drawing's groups for [result], at the [coverMm] the design used for its effective depth.
     *
     * Each group is spread over the dimension the engine spreads it over: the longitudinal bottom bars and the top mat
     * run along the length and are distributed across the width, and the transverse bars run across the width and are
     * distributed along the length. The longitudinal group uses the layout number the result already carries when it
     * has one, because that is the number the schedule and the weight were drawn from.
     *
     * The top mat is placed only when the design selected one ([CombinedFootingResult.longTopAs] above zero), so a
     * count left on a record from another run cannot put bars back on a footing that needs none.
     */
    fun of(result: CombinedFootingResult, coverMm: Double): Groups = Groups(
        longBottom = group(
            count = result.longBottomBarCount,
            diaMm = result.longBottomBarDia,
            designSpacingMm = result.longBottomBarSpacing,
            spreadMm = result.footingWidth * 1000.0,
            coverMm = coverMm
        ),
        transBottom = group(
            count = result.transBottomBarCount,
            diaMm = result.transBottomBarDia,
            designSpacingMm = 0.0,
            spreadMm = result.footingLength * 1000.0,
            coverMm = coverMm
        ),
        longTop = if (result.longTopAs > 0.0) {
            group(
                count = result.longTopBarCount,
                diaMm = result.longTopBarDia,
                designSpacingMm = 0.0,
                spreadMm = result.footingWidth * 1000.0,
                coverMm = coverMm
            )
        } else {
            null
        }
    )

    /**
     * A group from the design's count and diameter. Null when the design holds no bars (a count or a diameter of zero,
     * which is also what a record saved before these fields existed reads) or fewer than two bars, a group with no
     * spacing to state.
     */
    private fun group(
        count: Int,
        diaMm: Int,
        designSpacingMm: Double,
        spreadMm: Double,
        coverMm: Double
    ): Group? {
        if (count < 2 || diaMm <= 0) return null
        return Group(
            count = count,
            diaMm = diaMm.toDouble(),
            spacingMm = if (designSpacingMm > 0.0) {
                designSpacingMm
            } else {
                spacingMm(spreadMm - 2.0 * coverMm, count)
            }
        )
    }
}
