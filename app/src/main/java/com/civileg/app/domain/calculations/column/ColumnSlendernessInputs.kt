package com.civileg.app.domain.calculations.column

/**
 * The two inputs the columns page must be given before the ECP slenderness row can be assessed, and what to print when
 * it is not. No default: a default bracing condition or end restraint would be a design decision taken for the engineer,
 * so a missing input leaves the row NOT ASSESSED and names what is missing, while every other check on the page runs.
 *
 * alpha is the clause's own range (Eq 6-35, printed p.6-44): 1 at a fully fixed end, 10 at a hinged end. Nothing here is
 * an effective-length factor - He comes from EcpColumnRules.effectiveLengthBraced / effectiveLengthUnbraced.
 *
 * Pure on purpose, so the rule that decides "assessed or not" can be tested without a screen.
 */
object ColumnSlendernessInputs {

    const val BRACED = "BRACED"
    const val UNBRACED = "UNBRACED"
    const val FIXED_FIXED = "FIXED_FIXED"
    const val FIXED_PINNED = "FIXED_PINNED"
    const val PINNED_PINNED = "PINNED_PINNED"

    private val BRACING = setOf(BRACED, UNBRACED)
    private val END_CONDITIONS = setOf(FIXED_FIXED, FIXED_PINNED, PINNED_PINNED)

    /** null when both inputs are present; otherwise the reason to print, naming exactly what is missing. */
    fun missingReason(bracing: String, endCondition: String): String? {
        val missing = ArrayList<String>(2)
        if (bracing !in BRACING) missing += "bracing (braced / unbraced)"
        if (endCondition !in END_CONDITIONS) missing += "end condition (fixed / pinned at each end)"
        if (missing.isEmpty()) return null
        return "Not assessed: " + missing.joinToString(" and ") + " not entered."
    }

    /** alpha1 to alpha2 for Eq 6-33 / 6-34, or null when the end condition is blank. */
    fun alphas(endCondition: String): Pair<Double, Double>? = when (endCondition) {
        FIXED_FIXED -> 1.0 to 1.0
        FIXED_PINNED -> 1.0 to 10.0
        PINNED_PINNED -> 10.0 to 10.0
        else -> null
    }
}
