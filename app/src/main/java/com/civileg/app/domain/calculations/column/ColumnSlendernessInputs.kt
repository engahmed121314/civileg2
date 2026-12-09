package com.civileg.app.domain.calculations.column

/**
 * The two inputs the columns page must be given before the ECP slenderness row can be assessed, and what is missing when
 * it is not. No default: a default bracing condition or end restraint would be a design decision taken for the engineer,
 * so a missing input leaves the row NOT ASSESSED, and every other check on the page still runs.
 *
 * This object carries KEYS, never sentences: the words come from the screen's string resources, so the row explains
 * itself in the user's own language instead of printing an English sentence on an Arabic page.
 *
 * alpha is the clause's own range (Eq 6-35): 1 at a fully fixed end, 10 at a hinged end. Nothing here is
 * an effective-length factor - He comes from EcpColumnRules.effectiveLengthBraced / effectiveLengthUnbraced.
 *
 * Pure on purpose, so the rule that decides "assessed or not" is testable without a screen.
 */
object ColumnSlendernessInputs {

    const val BRACED = "BRACED"
    const val UNBRACED = "UNBRACED"
    const val FIXED_FIXED = "FIXED_FIXED"
    const val FIXED_PINNED = "FIXED_PINNED"
    const val PINNED_PINNED = "PINNED_PINNED"

    /** Keys for the two inputs a slenderness check needs. They are stored on the result and resolved by the screen. */
    const val KEY_BRACING = "BRACING"
    const val KEY_END_CONDITION = "END_CONDITION"

    private val BRACING = setOf(BRACED, UNBRACED)
    private val END_CONDITIONS = setOf(FIXED_FIXED, FIXED_PINNED, PINNED_PINNED)

    /** The keys of the inputs that are missing, in a stable order. Empty means the row can be assessed. */
    fun missingKeys(bracing: String, endCondition: String): List<String> {
        val missing = ArrayList<String>(2)
        if (bracing !in BRACING) missing += KEY_BRACING
        if (endCondition !in END_CONDITIONS) missing += KEY_END_CONDITION
        return missing
    }

    /**
     * The same two keys decided from what the ENGINE was actually given, which is the state the row reports: the page
     * hands its choice to designColumn, and the engine - not the page - says what was missing. A null bracing condition or
     * a null end ratio is a missing input; Eq 6-33 / 6-34 cannot be evaluated without both alpha values.
     */
    fun missingKeys(
        bracing: com.civileg.app.domain.entities.ColumnBracing?,
        alpha1: Double?,
        alpha2: Double?
    ): List<String> {
        val missing = ArrayList<String>(2)
        if (bracing == null) missing += KEY_BRACING
        if (alpha1 == null || alpha2 == null) missing += KEY_END_CONDITION
        return missing
    }

    /**
     * Why the column cannot be designed at all, or null when it can. Pure, so the rule that refuses is testable without a
     * screen and without the engine.
     *
     * Two refusals, both of them a missing governing assumption rather than a warning printed on top of a design:
     *
     *  - the bracing condition or the end condition has not been entered. Braced is not a harmless default: on ECP it
     *    gives He/Ho of 0.80, 0.90 and 1.35 across the three end conditions, against 1.30, 2.30 and 4.00 unbraced. The
     *    default therefore shortened the effective length, lowered the slenderness ratio and raised the capacity the
     *    sheet reported, for a column nobody had said was laterally restrained.
     *  - an unbraced ACI or SBC column. Those two codes are designed here on k = 1.0, the non-sway bound, and this
     *    engine holds no k for a sway member: k = 1.0 understates He, the slenderness ratio and the magnified moment, so
     *    the design would rest on the same assumption one step later. A refusal costs the engineer one row of work; a
     *    k = 1.0 sway design costs him a column.
     */
    fun refusal(
        bracing: com.civileg.app.domain.entities.ColumnBracing?,
        alpha1: Double?,
        alpha2: Double?,
        code: com.civileg.app.domain.entities.DesignCode
    ): String? {
        val missing = missingKeys(bracing, alpha1, alpha2)
        if (missing.isNotEmpty()) {
            return "The column is not designed until " + missing.joinToString(" and ") {
                if (it == KEY_BRACING) "the bracing condition (braced / unbraced)"
                else "the end condition (fixed/fixed, fixed/pinned or pinned/pinned)"
            } + " is entered: it decides the effective length this design rests on, and no default is taken for it."
        }
        if (bracing == com.civileg.app.domain.entities.ColumnBracing.Unbraced &&
            code != com.civileg.app.domain.entities.DesignCode.ECP
        ) {
            return "An unbraced " + code.name + " column is not designed on this page: the effective length needs k for " +
                "a sway member and this page uses k = 1.0, the non-sway bound. Enter the column as braced if it is " +
                "laterally restrained, or design it as a frame member."
        }
        return null
    }

    /** The engine's bracing input from the page's key, or null when the page has not been told. No default. */
    fun bracingOf(key: String): com.civileg.app.domain.entities.ColumnBracing? =
        when (key) {
            BRACED -> com.civileg.app.domain.entities.ColumnBracing.Braced
            UNBRACED -> com.civileg.app.domain.entities.ColumnBracing.Unbraced
            else -> null
        }

    /** Stores the keys on a Parcelable result without a list field: a comma-separated string of known keys. */
    fun encode(keys: List<String>): String = keys.joinToString(",")

    fun decode(encoded: String): List<String> =
        if (encoded.isBlank()) emptyList() else encoded.split(",").map { it.trim() }.filter { it.isNotEmpty() }

    /**
     * Builds the sentence from LOCALIZED parts: [label] resolves a key to the user's language, [joiner], [prefix] and
     * [suffix] come from the same string resources. Nothing here is English, so the Arabic page prints Arabic.
     */
    fun describe(
        keys: List<String>,
        label: (String) -> String,
        joiner: String,
        prefix: String,
        suffix: String
    ): String = if (keys.isEmpty()) "" else prefix + keys.joinToString(joiner) { label(it) } + suffix

    /** alpha1 to alpha2 for Eq 6-33 / 6-34, or null when the end condition is blank. */
    fun alphas(endCondition: String): Pair<Double, Double>? = when (endCondition) {
        FIXED_FIXED -> 1.0 to 1.0
        FIXED_PINNED -> 1.0 to 10.0
        PINNED_PINNED -> 10.0 to 10.0
        else -> null
    }
}
