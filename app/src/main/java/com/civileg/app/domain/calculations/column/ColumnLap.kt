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
 * the SBC print. ECP is its own rule, 4-2-5-4-1: the tension lap is 1.3 lb, and the compression lap is
 * the bond length lb in compression itself, or the greater of the tension lap and (0.13 fy - 24) db
 * where fy is above 420.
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
        val notAssessedReason: String = "",
        /**
         * The development length [lengthMm] was formed from, mm, stamped by [design] from its own input. 0.0 when no lap
         * is reported. The length was always an input here and was dropped at the return, so the page printed the lap and
         * never the number it came from.
         */
        val ldMm: Double = 0.0,
        /** Where [ldMm] came from, in the caller's words. Empty when the caller gave none. */
        val ldBasis: String = ""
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
     * @param specialMomentFrame true for a column of a special moment frame, which 18.7.4.3 also keeps
     *        to the centre half of the member length.
     * @param ldBasis where [ldMm] came from, in the caller's words, so the printed note says which helper and
     *        which conversion produced the development length and not only the lap. Empty leaves it out.
     * @param tensionLdMm development length of the same bar in tension, mm, from RcDevelopmentLength. Read only
     *        by the ECP compression branch above fy 420, where 4-2-5-4-1 item ذ takes the greater of the
     *        tension lap and (0.13 fy - 24) db; 0.0 everywhere else.
     */
    /** The lap, with [Result.ldMm] and [Result.ldBasis] stamped from this call's own input. */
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
        ldBasis: String = "",
        tensionLdMm: Double = 0.0
    ): Result = designUnstamped(
        code = code,
        branch = branch,
        barDiameterMm = barDiameterMm,
        fyMpa = fyMpa,
        fcuMpa = fcuMpa,
        ldMm = ldMm,
        tiedColumn = tiedColumn,
        tieAreaMeetsReduction = tieAreaMeetsReduction,
        specialMomentFrame = specialMomentFrame,
        ldBasis = ldBasis,
        tensionLdMm = tensionLdMm
    ).copy(ldMm = ldMm, ldBasis = ldBasis)

    private fun designUnstamped(
        code: DesignCode,
        branch: Branch,
        barDiameterMm: Double,
        fyMpa: Double,
        fcuMpa: Double,
        ldMm: Double,
        tiedColumn: Boolean = true,
        tieAreaMeetsReduction: Boolean = false,
        specialMomentFrame: Boolean = false,
        ldBasis: String = "",
        tensionLdMm: Double = 0.0
    ): Result {
        require(barDiameterMm > 0.0) { "Bar diameter must be positive." }
        require(fyMpa > 0.0) { "fy must be positive." }
        require(fcuMpa > 0.0) { "fcu must be positive." }
        require(ldMm > 0.0) { "The development length must be positive." }

        // Class B throughout: the percentage of bars spliced at one section is not an input on this
        // page, so 100 % is assumed and the sheet says so (SBC 304-CR-18 Table 25.5.2.1).
        val classNote = "Class B: the percentage of bars spliced at one section is not entered, so 100 % is assumed"
        val ldNote = if (ldBasis.isNotBlank()) " ld = ${fmt(ldMm)} mm from $ldBasis." else ""

        if (code == DesignCode.ECP) {
            if (branch == Branch.TENSION) {
                // 1.3 lb. The relaxation to 1.0 lb needs As,provided/As,required >= 2.0 AND 50 % or less
                // lapped; with 100 % lapped assumed it cannot apply.
                return Result(
                    assessed = true,
                    lengthMm = 1.3 * ldMm,
                    branch = Branch.TENSION,
                    spliceClass = "B",
                    clause = "ECP 203-2025 4-2-5-4-1",
                    note = "$classNote. Tension lap 1.3 lb = 1.3 x ${fmt(ldMm)} = ${fmt(1.3 * ldMm)} mm.$ldNote"
                )
            }
            // 4-2-5-4-1 item د: at fy 420 or below the compression lap is the bond length in compression itself.
            // Item ذ: above fy 420 it is the greater of the tension lap and (0.13 fy - 24) db. [ldMm] is the
            // compression bond length on this branch, and [tensionLdMm] is the tension one, which only item ذ reads.
            val compressionLap: Double
            val compressionNote: String
            if (fyMpa <= 420.0) {
                compressionLap = ldMm
                compressionNote = "Compression lap lsc = lb in compression = ${fmt(ldMm)} mm."
            } else {
                require(tensionLdMm > 0.0) {
                    "Above fy 420 the compression lap needs the tension development length."
                }
                val tensionLapMm = 1.3 * tensionLdMm
                val flatTermMm = (0.13 * fyMpa - 24.0) * barDiameterMm
                compressionLap = maxOf(tensionLapMm, flatTermMm)
                compressionNote = "Compression lap: fy above 420, so the greater of the tension lap " +
                    "1.3 lb = ${fmt(tensionLapMm)} mm and (0.13 fy - 24) db = ${fmt(flatTermMm)} mm = " +
                    "${fmt(compressionLap)} mm."
            }
            return Result(
                assessed = true,
                lengthMm = compressionLap,
                branch = Branch.COMPRESSION,
                spliceClass = "",
                clause = "ECP 4-2-5-4-1",
                note = "$compressionNote$ldNote"
            )
        }

        // SBC 304-CR-18 = ACI 318-14, read from the SBC print.
        if (barDiameterMm > MAX_LAP_BAR_MM) {
            return Result(
                assessed = false,
                lengthMm = 0.0,
                branch = null,
                spliceClass = "",
                clause = "SBC 304-CR-18 25.5.1.1",
                note = "No lap length for a bar larger than Dia 36.",
                notAssessedReason = "SBC 304-CR-18 25.5.1.1 does not permit lap splices for bars larger " +
                    "than Dia 36 except as provided in 25.5.5.3, which this design does not use."
            )
        }

        if (branch == Branch.TENSION) {
            // Table 25.5.2.1 Class B: the greater of 1.3 ld and 300 mm. 25.5.1.4 forbids the
            // As,provided/As,required reduction of 25.4.10.1 in a lap, so nothing is relaxed.
            val length = maxOf(1.3 * ldMm, MIN_LAP_MM)
            val smfNote = if (specialMomentFrame)
                " Special moment frame, 18.7.4.3: a tension lap, permitted only within the centre half " +
                    "of the member length and enclosed by transverse reinforcement per 18.7.5.2 and 18.7.5.3."
            else ""
            return Result(
                assessed = true,
                lengthMm = length,
                branch = Branch.TENSION,
                spliceClass = "B",
                clause = "SBC 304-CR-18 25.5.2.1 with Table 25.5.2.1" +
                    (if (specialMomentFrame) " and 18.7.4.3" else ""),
                note = "$classNote. lst = greater of 1.3 x ld and 300 mm = greater of " +
                    "${fmt(1.3 * ldMm)} and 300 = ${fmt(length)} mm. The As,provided/As,required " +
                    "reduction of 25.4.10.1 is not permitted in a lap splice length (25.5.1.4).$ldNote$smfNote"
            )
        }

        // Compression lap, 25.5.5.1, then the column factors of 10.7.5.2.1.
        val base = if (fyMpa <= 420.0) 0.071 * fyMpa * barDiameterMm
        else (0.13 * fyMpa - 24.0) * barDiameterMm
        var length = maxOf(base, MIN_LAP_MM)
        val steps = StringBuilder("lsc = greater of ${fmt(base)} and 300 mm = ${fmt(length)} mm")
        if (fcuMpa < 21.0) {
            length *= 4.0 / 3.0
            steps.append("; fcu below 21 MPa, increased by one third = ${fmt(length)} mm")
        }
        var factorNote = "no 10.7.5.2.1 reduction taken: the tie effective area of 0.0015 h s is not checked on this page"
        if (!tiedColumn) {
            length *= 0.75
            factorNote = "0.75 for a spiral column, 10.7.5.2.1(b)"
        } else if (tieAreaMeetsReduction) {
            length *= 0.83
            factorNote = "0.83 for a tied column, 10.7.5.2.1(a), the tie effective area being checked"
        }
        length = maxOf(length, MIN_LAP_MM)
        steps.append("; $factorNote; floored at 300 mm = ${fmt(length)} mm")
        return Result(
            assessed = true,
            lengthMm = length,
            branch = Branch.COMPRESSION,
            spliceClass = "",
            clause = "SBC 304-CR-18 25.5.5.1 with 10.7.5.2.1",
            note = "Compression lap: $steps. The As,provided/As,required reduction of 25.4.10.1 is not " +
                "permitted in a lap splice length (25.5.1.4)."
        )
    }

    private fun fmt(v: Double): String = String.format(java.util.Locale.US, "%.1f", v)
}
