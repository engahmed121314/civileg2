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
 * What one footing's design result gives the plan.
 *
 * [lengthMm] and [widthMm] are the designed plan dimensions. [thicknessMm] is drawn as part of the label only.
 * [piles] is the pile count for a pile cap and zero otherwise, because the pile design result carries a count
 * and a diameter but no pile positions, so the plan draws the cap and the count and no pile symbols.
 * [confirmed] is the design's own verdict; a footing whose design is not a confirmed pass is drawn on the
 * unconfirmed layer and named under the sheet, exactly as the plan does today for a column.
 */
data class PlanFootingResult(
    val kind: FootingKind,
    val lengthMm: Double?,
    val widthMm: Double?,
    val thicknessMm: Double? = null,
    val piles: Int = 0,
    val pileDiameterMm: Double? = null,
    val confirmed: Boolean = true
) {
    /** True when the plan has the two numbers it needs to draw an outline. */
    val hasOutline: Boolean get() = lengthMm != null && widthMm != null && lengthMm > 0.0 && widthMm > 0.0
}

/** One footing as the plan draws it: an outline when there is a result, a marker when there is not. */
data class FootingOutline(
    val kind: FootingKind,
    val lengthMm: Double,
    val widthMm: Double,
    /** Text the sheet prints beside the footing; empty when the result gave no thickness. */
    val note: String
)

object PlanFooting {

    /**
     * The outline for [result], or null when the design gave no plan dimensions.
     *
     * Null is the honest answer and the caller must draw a marker instead: a footing drawn at a size the
     * design never produced would put a number on the sheet that nothing behind it supports.
     */
    fun outline(result: PlanFootingResult, mark: String): FootingOutline? {
        if (!result.hasOutline) return null
        val l = result.lengthMm!!
        val w = result.widthMm!!
        val parts = ArrayList<String>()
        parts += result.kind.label
        result.thicknessMm?.let { parts += "t ${fmt(it)}" }
        if (result.kind == FootingKind.PILE_CAP && result.piles > 0) {
            parts += "${result.piles} PILES"
            result.pileDiameterMm?.let { parts += "D${fmt(it)}" }
        }
        return FootingOutline(result.kind, l, w, parts.joinToString(" "))
    }

    private fun fmt(v: Double): String = Math.round(v).toString()
}
