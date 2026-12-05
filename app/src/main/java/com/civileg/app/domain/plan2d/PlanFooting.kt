package com.civileg.app.domain.plan2d

/**
 * The footing kinds the plan can carry, and what the plan is allowed to draw for one.
 *
 * A footing is drawn from its own design result, never from a size typed into the drawing. The result reaches
 * the plan as a handful of numbers (see [PlanFootingResult]); when the design gave none of them the footing is
 * drawn as a marker with its mark and the legend says it has no result, rather than at a guessed size.
 */
enum class FootingKind(val label: String) {
    ISOLATED("ISOLATED"),
    COMBINED("COMBINED"),
    STRIP("STRIP"),
    RAFT("RAFT"),
    PILE_CAP("PILE CAP")
}

/**
 * What the plan knows about a footing's design verdict.
 *
 * [NO_RESULT] is not a safe footing and not an unsafe one: it is a footing the plan has no verdict for, which
 * is what an element with no design link, a missing design row or an unreadable result gets. Collapsing that
 * into [DESIGNED] would print a footing as passed on the strength of nothing.
 */
enum class FootingStatus(val label: String) {
    DESIGNED("DESIGNED"),
    UNSAFE("UNSAFE"),
    NO_RESULT("NO RESULT")
}

/**
 * What one footing's design result gives the plan.
 *
 * [lengthMm] and [widthMm] are the designed plan dimensions. [thicknessMm] is drawn as part of the label only.
 * [piles] is the pile count for a pile cap and zero otherwise, because the pile design result carries a count
 * and a diameter but no pile positions, so the plan draws the cap and the count and no pile symbols.
 */
data class PlanFootingResult(
    val kind: FootingKind,
    val lengthMm: Double?,
    val widthMm: Double?,
    val thicknessMm: Double? = null,
    val piles: Int = 0,
    val pileDiameterMm: Double? = null,
    val status: FootingStatus = FootingStatus.NO_RESULT
) {
    /** True when the plan has the two numbers it needs to draw an outline. */
    val hasOutline: Boolean get() = lengthMm != null && widthMm != null && lengthMm > 0.0 && widthMm > 0.0
}

/** What the canvas draws for one footing. */
sealed interface FootingDrawing {
    val kind: FootingKind

    /** A designed, passing footing: a real outline at the designed size with its label inside or beside it. */
    data class Outline(
        override val kind: FootingKind,
        val lengthMm: Double,
        val widthMm: Double,
        /** Kind, thickness, pile count: printed beside the mark; empty when the result gave none of them. */
        val note: String
    ) : FootingDrawing

    /**
     * A marker: the mark in a closed box, no designed size.
     *
     * Used for a footing with no result and for one whose design came back unsafe. The status is carried on the
     * marker itself so the drawing reads the same printed in black and white: the box is different, not only
     * the ink, and the legend line names the status in words.
     */
    data class Marker(
        override val kind: FootingKind,
        val status: FootingStatus,
        /** Legend text for this marker: "UNSAFE" or "NO RESULT". Never empty. */
        val legend: String
    ) : FootingDrawing
}

object PlanFooting {

    /**
     * What the plan draws for [result].
     *
     * An unsafe design draws as a marker even when it has a size: a footing that failed its checks must not
     * look like one that passed. A passing design with no dimensions draws as a marker too, because the plan
     * has nothing to size it from.
     */
    fun drawing(result: PlanFootingResult): FootingDrawing = when {
        result.status == FootingStatus.UNSAFE ->
            FootingDrawing.Marker(result.kind, FootingStatus.UNSAFE, LEGEND_UNSAFE)
        !result.hasOutline -> FootingDrawing.Marker(
            result.kind,
            result.status,
            // A design that passed but gave no plan dimensions is not a footing with no result; saying so
            // would blame the design for a gap in the drawing, and saying it passed would print a size that
            // is not there. The legend names what is actually missing.
            if (result.status == FootingStatus.DESIGNED) LEGEND_NO_DIMENSIONS else LEGEND_NO_RESULT
        )
        else -> FootingDrawing.Outline(result.kind, result.lengthMm!!, result.widthMm!!, note(result))
    }

    /** Legend text for a footing whose design came back unsafe. */
    const val LEGEND_UNSAFE: String = "UNSAFE"

    /** Legend text for a footing the plan has no verdict for. */
    const val LEGEND_NO_RESULT: String = "NO RESULT"

    /** Legend text for a footing whose design passed but gave no plan dimensions. */
    const val LEGEND_NO_DIMENSIONS: String = "NO DIMENSIONS"

    private fun note(result: PlanFootingResult): String {
        val parts = ArrayList<String>()
        parts += result.kind.label
        result.thicknessMm?.let { parts += "t ${fmt(it)}" }
        if (result.kind == FootingKind.PILE_CAP && result.piles > 0) {
            parts += "${result.piles} PILES"
            result.pileDiameterMm?.let { parts += "D${fmt(it)}" }
        }
        return parts.joinToString(" ")
    }

    private fun fmt(v: Double): String = Math.round(v).toString()
}
