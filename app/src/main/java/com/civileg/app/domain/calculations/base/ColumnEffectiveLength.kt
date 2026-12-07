package com.civileg.app.domain.calculations.base

import com.civileg.app.domain.entities.EndCondition

/**
 * The buckling length of a column, per code, from each code's own text.
 *
 * The three codes do not answer this the same way, and none of them tabulates a k by the app's own end conditions:
 *
 * - ECP 203-2025 6-4-5-1 gives H0 from Eq (6-33) or (6-34) on the frame's stiffness ratio alpha, and 6-4-5-1-3 permits
 *   Tables 6-10-أ (braced) and 6-10-ب (unbraced) in ordinary buildings, which give H0/H directly from the end cases 1
 *   to 4 defined in that clause. This object carries those two tables.
 * - ACI 318M-14 6.6.4.4.3 and SBC 304-CR-18 6.6.4.4.3 require k to be calculated from Ec and I of the framing, permit
 *   k = 1.0 for a nonsway member and set 1.0 as the floor for a sway member. Neither prints a table of k by end
 *   condition, so the only sourced statement they support is that floor, which is [kNotBelowOne].
 *
 * A note printed from here names the table or the clause it came from. A value this app chose rather than read is said
 * to be the app's, and the case a condition was mapped to is printed so the engineer can check it.
 */
object ColumnEffectiveLength {

    // ── ECP 203-2025 Tables 6-10-أ and 6-10-ب ────────────────────────────────────────────────────────────────────

    /**
     * The end case of ECP 203-2025 6-4-5-1-3 for one end of the column:
     * 1 = cast monolithically with beams or slabs at least as deep as the column in the direction of analysis (a
     *     foundation designed for moments counts as case 1);
     * 2 = cast monolithically with beams or slabs shallower than the column;
     * 3 = connected to members not designed to prevent rotation but giving some restraint;
     * 4 = not restrained against horizontal movement or rotation, a cantilever.
     *
     * The app asks for a mechanical end condition, not for the member depths the cases are written around, so this
     * mapping is the app's own: fixed to case 1, partially fixed to case 2, pinned or roller to case 3, free to case 4.
     * Every note that prints a ratio from these tables also prints the two cases it used.
     */
    fun ecpEndCase(condition: EndCondition): Int = when (condition) {
        EndCondition.FIXED -> 1
        EndCondition.PARTIAL_FIXED -> 2
        EndCondition.PINNED -> 3
        EndCondition.ROLLER -> 3
        EndCondition.FREE -> 4
    }

    private fun key(a: Int, b: Int): Int = minOf(a, b) * 10 + maxOf(a, b)

    // Table 6-10-أ, H0/H for a braced column. Symmetric in the two ends, as printed.
    private val ECP_BRACED = mapOf(11 to 0.75, 12 to 0.80, 13 to 0.90, 22 to 0.85, 23 to 0.95, 33 to 1.00)

    // Table 6-10-ب, H0/H for an unbraced column. Case 3 over case 3 and case 4 over anything but case 1 are not
    // printed in the table; they come back null rather than being filled in from a formula this object does not have.
    private val ECP_UNBRACED = mapOf(11 to 1.20, 12 to 1.30, 13 to 1.60, 22 to 1.50, 23 to 1.80, 14 to 2.20)

    /** H0/H from ECP 203-2025 Table 6-10-أ or 6-10-ب, or null where the table prints no value for that pair. */
    fun ecpHoOverH(braced: Boolean, topCase: Int, bottomCase: Int): Double? =
        (if (braced) ECP_BRACED else ECP_UNBRACED)[key(topCase, bottomCase)]

    fun ecpTableName(braced: Boolean): String = if (braced) "6-10-أ" else "6-10-ب"

    fun ecpNote(braced: Boolean, topCase: Int, bottomCase: Int, hoOverH: Double, hoMm: Double): String {
        val state = if (braced) "braced" else "unbraced"
        return "ECP 203-2025 Table ${ecpTableName(braced)} ($state): end case $topCase over case $bottomCase, " +
            "H0/H = ${String.format("%.2f", hoOverH)}, H0 = ${String.format("%.0f", hoMm)} mm"
    }

    /**
     * What to say when the table prints no value for the pair. It names the pair, says why the pair is not a column
     * that table covers, and gives the way round it, so the engineer is not left at a wall.
     */
    fun ecpRefusal(braced: Boolean, topCase: Int, bottomCase: Int): String {
        val table = ecpTableName(braced)
        val state = if (braced) "braced" else "unbraced"
        val hasFreeEnd = topCase == 4 || bottomCase == 4
        val reason = when {
            braced && hasFreeEnd ->
                "a free end is case 4, a cantilever, and a cantilever is not a braced column: Table $table carries no " +
                    "H0/H for it"
            !braced && hasFreeEnd ->
                "a free end is case 4, a cantilever, and Table $table prints a value for it only over a fixed base " +
                    "(case 1), which is 2.20 H"
            else ->
                "Table $table prints no H0/H for case $topCase over case $bottomCase, because a column pinned at both " +
                    "ends with nothing bracing it takes its buckling length from Eq (6-34) on the frame's stiffness " +
                    "ratio alpha, which this page does not form"
        }
        val wayRound = when {
            braced && hasFreeEnd ->
                "Fix or pin the top and the table covers it, or set the page to unbraced, where case 4 over case 1 " +
                    "gives 2.20 H"
            !braced && hasFreeEnd ->
                "Fix the base of the cantilever, which is the pair the table prints, or fix or pin the top and set the " +
                    "page back to braced"
            else ->
                "Fix or partially fix one end and the table covers it: case 1 over case 3 gives 1.60 H and case 2 over " +
                    "case 3 gives 1.80 H"
        }
        return "ECP 203-2025 $table ($state) has no buckling length for end case $topCase over case $bottomCase: " +
            "$reason. $wayRound."
    }

    // ── ACI 318M-14 and SBC 304-CR-18 6.6.4.4.3 ──────────────────────────────────────────────────────────────────

    /**
     * 6.6.4.4.3 in both codes: k shall be calculated from Ec and I of the framing; for nonsway members k shall be
     * permitted to be taken as 1.0, and for sway members k shall be at least 1.0. Neither code prints a k by end
     * condition, so 1.0 is the only sourced value here, and an end condition can only raise it.
     */
    fun kNotBelowOne(kTop: Double, kBottom: Double): Double = maxOf(1.0, kTop, kBottom)

    fun codeKNote(codeLabel: String, k: Double): String =
        "$codeLabel 6.6.4.4.3: k = ${String.format("%.2f", k)}, where 1.0 is permitted for a nonsway member and is " +
            "the floor for a sway member; a value above 1.0 here comes from the end conditions entered, which the " +
            "clause does not tabulate"
}
