package com.civileg.app.domain.calculations.column

import android.os.Parcelable
import com.civileg.app.domain.entities.DesignCode
import kotlinx.parcelize.Parcelize

/**
 * The lap length of a column's longitudinal bar, from the clause that gives it.
 *
 * A lap is not a development length and the two are not interchangeable. The development length is
 * the input ([ldMm], from RcDevelopmentLength, the app's one development-length helper); this object
 * only turns it into the lap the code requires, or refuses to.
 *
 * SBC 304-CR-18 is ACI 318-14 clause for clause, so the SBC and ACI branches are one rule read from
 * the SBC print. ECP is its own rule: the app holds the tension lap (ECP 203-2025 4-2-5-4-1,
 * 1.3 lb) but not the compression lap, and the compression case is refused here rather than filled
 * from another code or from a development-length table.
 *
 * Every value carries the clause that produced it and, where a check could not be made, the reason.
 */
object ColumnLap {

    /**
     * The bar force the lap is sized for. The caller decides it; nothing here inspects a strain state.
     *
     * Parcelable because a [Result] is stamped on the column result, which is Parcelable and is saved with a
     * design; a plain type there would compile only with @RawValue and then fail when a saved design carried it.
     */
    @Parcelize
    enum class Branch : Parcelable { COMPRESSION, TENSION }

    @Parcelize
    data class Result(
        /** False means no lap length is reported: [lengthMm] is 0 and [notAssessedReason] says why. */
        val assessed: Boolean,
        val lengthMm: Double,
        val branch: Branch?,
        /** "A" or "B" for a tension lap, "" for a compression lap. */
        val spliceClass: String,
        /** The clause that produced the number, e.g. "SBC 304-CR-18 25.5.5.1". */
        val clause: String,
        /** What the number means, including every assumption that moved it. Always filled. */
        val note: String,
        val notAssessedReason: String = ""
    ) : Parcelable

    /** SBC 304-CR-18 25.5.1.1: lap splices shall not be permitted for bars larger than Dia 36. */
    const val MAX_LAP_BAR_MM = 36.0

    /** The 300 mm floor the SBC/ACI tension and compression laps share. */
    const val MIN_LAP_MM = 300.0

    /**
     * @param branch COMPRESSION for a column designed as a compression member, which is the ordinary
     *        case and the one this page designs for; TENSION where the code makes the lap a tension
     *        splice regardless of the bar force, which is SBC 304-CR-18 18.7.4.3 for a column of a
     *        special moment frame.
     * @param ldMm development length of the bar, mm, from RcDevelopmentLength. Not recomputed here.
     * @param tiedColumn true for a tied column, false for a spiral one.
     * @param tieAreaMeetsReduction the caller has checked SBC 304-CR-18 10.7.5.2.1(a): ties throughout
     *        the lap have an effective area not less than 0.0015 h s in both directions. False takes no
     *        reduction, which is the safe side and the one the column page can justify today.
     * @param fcuMpa cube strength, MPa. The one-third increase of 25.5.5.1 is applied for f'c below
     *        21 MPa, and f'c = 0.8 fcu is the app's conversion, so it applies for fcu below 26.25 MPa.
     * @param specialMomentFrame true for a column of a special moment frame, which 18.7.4.3 also keeps
     *        to the centre half of the member length.
     * @param spliceClass "A" or "B" for a tension lap. Class A is the shorter class and is conditional on
     *        As provided at least twice As required and 50 per cent or less of the bars spliced within the
     *        lap length; neither number is an input here, so Class B is the default and the note says so.
     *        Ignored for a compression lap.
     * @param spiralMeets2573 true only where the spirals throughout the lap have been checked against 25.7.3,
     *        which the 0.75 of 10.7.5.2.1(b) needs. False leaves the lap at its full length.
     * @param conditionBasis the caller's sentence on why the class or the reduction is what it is, with the
     *        numbers it used. Blank leaves the rule's own default sentence in the note.
     * @param ldBasis where [ldMm] came from, in the caller's words, so the printed note says which helper and
     *        which conversion produced the development length and not only the lap. Empty leaves it out.
     */
    fun design(
        code: DesignCode,
        branch: Branch,
        barDiameterMm: Double,
        fyMpa: Double,
        fcuMpa: Double,
        ldMm: Double,
        tiedColumn: Boolean = true,
        tieAreaMeetsReduction: Boolean = false,
        specialMomentFrame: Boolean = false,
        spliceClass: String = "B",
        spiralMeets2573: Boolean = true,
        conditionBasis: String = "",
        ldBasis: String = ""
    ): Result {
        // The tension branch reads the development length and the class only; the bar, the grade and the
        // concrete enter the compression branch, which states the length from them. Each branch is validated
        // on the terms it uses, so a caller that has only the development length can ask for a tension lap.
        require(ldMm > 0.0) { "The development length must be positive." }
        if (branch == Branch.COMPRESSION) {
            require(barDiameterMm > 0.0) { "Bar diameter must be positive." }
            require(fyMpa > 0.0) { "fy must be positive." }
            require(fcuMpa > 0.0) { "fcu must be positive." }
        }

        // Class B by default: the percentage of bars spliced at one section is not an input on this page,
        // so 100 % is assumed and the row says so (SBC 304-CR-18 Table 25.5.2.1). Class A is the shorter
        // class and needs two numbers this page does not ask for, which the note states rather than assumes.
        // The clause names the code that is asked for. SBC 304-CR-18 and ACI 318 carry the same numbering here,
        // read off the two supplied prints; the ACI label carries no edition, the app's rule for a code family.
        val clauseDoc = if (code == DesignCode.ACI) "ACI 318" else "SBC 304-CR-18"
        val classA = spliceClass == "A"
        val defaultClassNote = if (classA)
            "Class A chosen: the shorter class needs As provided at least twice As required and 50 per cent or " +
                "less of the bars spliced within the lap length, and neither number is entered here"
        else
            "Class B: the percentage of bars spliced at one section is not entered, so 100 % is assumed"
        val classNote = conditionBasis.ifBlank { defaultClassNote }
        val ldNote = if (ldBasis.isNotBlank()) " ld = ${fmt(ldMm)} mm from $ldBasis." else ""

        if (code == DesignCode.ECP) {
            if (branch == Branch.TENSION) {
                // 1.3 lb. The relaxation to 1.0 lb needs As,provided/As,required >= 2.0 AND 50 % or less
                // lapped. The class is the caller's choice, and the note says the condition was not checked.
                val factor = if (classA) 1.0 else 1.3
                return Result(
                    assessed = true,
                    lengthMm = factor * ldMm,
                    branch = Branch.TENSION,
                    spliceClass = if (classA) "A" else "B",
                    clause = "ECP 203-2025 4-2-5-4-1",
                    note = "$classNote. Tension lap ${fmt(factor)} lb = ${fmt(factor)} x ${fmt(ldMm)} = " +
                        "${fmt(factor * ldMm)} mm.$ldNote"
                )
            }
            return Result(
                assessed = false,
                lengthMm = 0.0,
                branch = Branch.COMPRESSION,
                spliceClass = "",
                clause = "",
                note = "The compression lap of an ECP column is not computed.",
                notAssessedReason = "The ECP 203-2025 compression lap clause is not held in readable form: " +
                    "the 2025 print is an image scan with no text layer. A lap is not a development " +
                    "length, so the development-length table cannot supply it, and this app does not " +
                    "take a compression lap from another code."
            )
        }

        // SBC 304-CR-18 = ACI 318-14, read from the SBC print.
        if (barDiameterMm > MAX_LAP_BAR_MM) {
            return Result(
                assessed = false,
                lengthMm = 0.0,
                branch = null,
                spliceClass = "",
                clause = "$clauseDoc 25.5.1.1",
                note = "No lap length for a bar larger than Dia 36.",
                notAssessedReason = "$clauseDoc 25.5.1.1 does not permit lap splices for bars larger " +
                    "than Dia 36 except as provided in 25.5.5.3, which this design does not use."
            )
        }

        if (branch == Branch.TENSION) {
            // Table 25.5.2.1 Class B: the greater of 1.3 ld and 300 mm. 25.5.1.4 forbids the
            // As,provided/As,required reduction of 25.4.10.1 in a lap, so nothing is relaxed.
            val factor = if (classA) 1.0 else 1.3
            val length = maxOf(factor * ldMm, MIN_LAP_MM)
            val smfNote = if (specialMomentFrame)
                " Special moment frame, 18.7.4.3: a tension lap, permitted only within the centre half " +
                    "of the member length and enclosed by transverse reinforcement per 18.7.5.2 and 18.7.5.3."
            else ""
            return Result(
                assessed = true,
                lengthMm = length,
                branch = Branch.TENSION,
                spliceClass = if (classA) "A" else "B",
                clause = "$clauseDoc 25.5.2.1 with Table 25.5.2.1" +
                    (if (specialMomentFrame) " and 18.7.4.3" else ""),
                note = "$classNote. lst = greater of ${fmt(factor)} ld and 300 mm = greater of " +
                    "${fmt(factor * ldMm)} and 300 = ${fmt(length)} mm. The As,provided/As,required " +
                    "reduction of 25.4.10.1 is not permitted in a lap splice length (25.5.1.4).$ldNote$smfNote"
            )
        }

        // Compression lap, 25.5.5.1, then the column factors of 10.7.5.2.1.
        val base = if (fyMpa <= 420.0) 0.071 * fyMpa * barDiameterMm
        else (0.13 * fyMpa - 24.0) * barDiameterMm
        var length = maxOf(base, MIN_LAP_MM)
        val steps = StringBuilder("lsc = greater of ${fmt(base)} and 300 mm = ${fmt(length)} mm")
        // 25.5.5.1 triggers the one-third increase on f'c below 21 MPa, and the app's conversion is
        // f'c = 0.8 fcu, so the threshold on the cube strength the caller passes is fcu below 26.25 MPa.
        if (0.8 * fcuMpa < 21.0) {
            length *= 4.0 / 3.0
            steps.append("; f'c = 0.8 fcu = ${fmt(0.8 * fcuMpa)} MPa is below 21 MPa, increased by one third = ${fmt(length)} mm")
        }
        // 10.7.5.2.1's two factors. A spiral column takes 0.75 only where its spirals satisfy 25.7.3
        // throughout the lap, and a tied column takes 0.83 only where the tie effective area has been checked;
        // neither is taken otherwise, which leaves the longer length.
        val factor = when {
            !tiedColumn && spiralMeets2573 -> 0.75
            tiedColumn && tieAreaMeetsReduction -> 0.83
            else -> 1.0
        }
        length *= factor
        val defaultFactorNote = when (factor) {
            0.75 -> "0.75 for a spiral column, 10.7.5.2.1(b)"
            0.83 -> "0.83 for a tied column, 10.7.5.2.1(a), the tie effective area being checked"
            else -> "no 10.7.5.2.1 reduction taken: the tie effective area of 0.0015 h s is not checked on this page"
        }
        val factorNote = conditionBasis.ifBlank { defaultFactorNote }
        length = maxOf(length, MIN_LAP_MM)
        steps.append("; $factorNote; floored at 300 mm = ${fmt(length)} mm")
        return Result(
            assessed = true,
            lengthMm = length,
            branch = Branch.COMPRESSION,
            spliceClass = "",
            clause = "$clauseDoc 25.5.5.1 with 10.7.5.2.1",
            note = "Compression lap: $steps. The As,provided/As,required reduction of 25.4.10.1 is not " +
                "permitted in a lap splice length (25.5.1.4)."
        )
    }

    private fun fmt(v: Double): String = String.format(java.util.Locale.US, "%.1f", v)
}
