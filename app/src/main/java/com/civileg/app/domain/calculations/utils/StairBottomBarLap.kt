package com.civileg.app.domain.calculations.utils

/**
 * How the bottom bar of a stair flight ends.
 *
 * The shop-drawing rule: the bar turns up at both ends (a U) unless the straight length it has past the
 * support face already reaches the anchorage length, in which case one leg is enough and it alternates
 * from bar to bar. A single leg on every bar leaves half the ends unanchored; a U everywhere adds a leg
 * the anchorage already covers.
 *
 * The straight length past the support face is the overhang. On this page it is not typed in: it is
 * bounded by the landing the page already carries, because the bar cannot run further into the landing
 * than the landing reaches. When the page has no landing there is no such number, and the case is
 * reported as not decided rather than guessed - a default that reached the check would be a fabricated
 * input, and drawing the U because nothing said otherwise is that same defect wearing a drawing.
 */
enum class StairBottomBarLap {
    /** The overhang reaches the anchorage length: one leg, alternating from bar to bar. */
    ONE_LEG_ALTERNATING,
    /** The overhang falls short of it: a leg at both ends. */
    U_TWO_LEGS,
    /** The page does not carry the number that decides it, so neither case is claimed. */
    NOT_DECIDED
}

object StairBottomBarLapRule {

    /**
     * The straight length available past the support face: the landing the page carries, less the cover
     * at its far end. Null when the page carries no landing, which is the case that cannot be decided.
     */
    fun overhangMm(landingLengthMm: Double?, coverMm: Double): Double? {
        if (landingLengthMm == null || !landingLengthMm.isFinite() || landingLengthMm <= 0.0) return null
        return (landingLengthMm - coverMm).coerceAtLeast(0.0)
    }

    /** Which case the numbers select. No case is selected from a missing or non-positive anchorage. */
    fun decide(overhangMm: Double?, anchorageMm: Double): StairBottomBarLap = when {
        overhangMm == null || !overhangMm.isFinite() -> StairBottomBarLap.NOT_DECIDED
        !anchorageMm.isFinite() || anchorageMm <= 0.0 -> StairBottomBarLap.NOT_DECIDED
        overhangMm >= anchorageMm -> StairBottomBarLap.ONE_LEG_ALTERNATING
        else -> StairBottomBarLap.U_TWO_LEGS
    }

    /**
     * The sentence the sheet prints beside the shape: which case it took and on what numbers, or that it
     * could not decide and why. The sheet never picks a case silently.
     */
    fun basis(
        case: StairBottomBarLap,
        overhangMm: Double?,
        anchorageMm: Double,
        legMm: Double
    ): List<String> {
        val leg = "leg = ${fmt(legMm)} mm (waist - 2 x cover)"
        return when (case) {
            StairBottomBarLap.ONE_LEG_ALTERNATING -> listOf(
                "Ends: one leg, alternating from bar to bar - the straight length past the support face " +
                    "(${fmt(overhangMm ?: 0.0)} mm) reaches the anchorage length Ld = ${fmt(anchorageMm)} mm",
                leg
            )
            StairBottomBarLap.U_TWO_LEGS -> listOf(
                "Ends: a leg at both ends (U) - the straight length past the support face " +
                    "(${fmt(overhangMm ?: 0.0)} mm) falls short of the anchorage length Ld = ${fmt(anchorageMm)} mm",
                leg
            )
            StairBottomBarLap.NOT_DECIDED -> listOf(
                "Ends: neither lap case is decided on this page - it has no landing, so the straight " +
                    "length past the support face is not known. The U the rule may require is drawn; " +
                    "the single-leg case is not claimed without the number that selects it",
                leg
            )
        }
    }

    private fun fmt(v: Double): String =
        if (kotlin.math.abs(v - Math.round(v).toDouble()) < 0.5) Math.round(v).toString()
        else String.format(java.util.Locale.US, "%.0f", v)
}
