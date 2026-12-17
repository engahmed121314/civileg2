package com.civileg.app.domain.calculations.base

/**
 * The lap-and-waste factor a steel take-off carries, in one place.
 *
 * The BOQ applied five of these as local values inside the functions that compute each member - 5% on slabs, 7% on
 * columns, 8% on footings, combined footings and pile caps, 10% on beams - with the reason in a trailing comment that
 * only the code could see. A reader of the priced BOQ met the number without the reason, and a reader of the code met
 * four different numbers with no statement of whether the difference was deliberate.
 *
 * Each rule below is the number AND the sentence that says what it covers, so an item can print both. The values are
 * unchanged from what the engines applied before this object existed: this is one home for a decision that was already
 * being made in five places, not a new decision. Whether 5/7/8/10 are the right numbers for a given site is a separate
 * question that this object now makes askable in one place.
 */
object SteelWaste {

    /** A factor and the words that go on the BOQ item beside the figure it produced. */
    data class Rule(val factor: Double, val label: String) {
        /** The percentage as a whole number, for a caller that wants to print it on its own. */
        val percent: Int get() = Math.round((factor - 1.0) * 100.0).toInt()
    }

    /** Slabs: the lightest allowance of the four, because a slab's bars are cut to the panel and rarely lapped. */
    val SLAB = Rule(1.05, "Incl. 5% waste")

    /** Columns: 7%, for the laps at the construction joint and the waste in cut lengths. */
    val COLUMN = Rule(1.07, "Incl. 7% lap/waste")

    /** Footings, combined footings and pile caps: 8%, for hooks and chair bars. */
    val FOOTING = Rule(1.08, "Incl. 8% waste, hooks and chair bars")

    /** Beams: the heaviest allowance, for the laps in the main bars over the span. */
    val BEAM = Rule(1.10, "Incl. 10% lap/waste")

    /** Every rule, for a guard or a screen that lists what the BOQ applies. */
    val all: List<Rule> = listOf(SLAB, COLUMN, FOOTING, BEAM)

    /**
     * The words an item carries for [rule], given the quantity they were applied to.
     *
     * A zero or absent quantity gets no percentage at all: "Incl. 8% waste" over a line of 0.000 t is a claim about a
     * figure that does not exist, which is the same false-claim shape as a utilization ratio printed over no capacity.
     * The suffix is empty in that case, so the item says what it is and nothing more.
     */
    fun suffix(quantity: Double, rule: Rule): String =
        if (quantity > 0.0) ", ${rule.label}" else ""
}
