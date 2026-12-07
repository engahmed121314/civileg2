package com.civileg.app.domain.calculations.column

import android.os.Parcelable
import com.civileg.app.domain.calculations.beam.RcDevelopmentLength
import com.civileg.app.domain.entities.DesignCode
import kotlinx.parcelize.Parcelize

/**
 * What the column page prints for the development length of the longitudinal bar.
 *
 * The number is RcDevelopmentLength's, the app's one development-length helper, and the engine computes it for every
 * column. This object says only which case that number is and which clause gives it: the app computes exactly one case,
 * and a length printed without its case reads as covering bars and conditions it was never computed for.
 *
 * The case and the clause are stamped on the [Result] beside the number, so a design saved today prints the case it was
 * computed under and not the wording of whatever version is reading it back.
 *
 * Citations. ECP: section 4-2-5, clause (b) at printed 4-50 prints Ld = alpha beta eta (fy/gamma_s) / (4 fbu) phi as
 * Eq. [4-66], and printed 4-51 prints fbu = 0.30 sqrt(fcu/gamma_c) as Eq. [4-67]; both the clause and the equation number
 * are on the page. SBC: the SBC 304-CR-18 print is held and was read, so the row cites SBC's own 25.4.2.1 and Table
 * 25.4.2.2 at printed 202 and 212 rather than borrowing ACI's numbering. No copy of ACI 318M-14 is held, so the ACI row
 * cites the ACI clause the app follows and has not been read on a page here. No edition year prints on either row: the
 * code is named and the clause follows.
 */
object ColumnDevelopmentLength {

    /** The one development-length case this app computes, in the words the sheet prints. */
    const val CASE_WORDS: String =
        "straight deformed bar in tension, uncoated, normalweight, spacing and cover not checked"

    /**
     * The case, per code. ECP's equation carries no spacing/cover row, so the ECP case stops where that formula stops
     * rather than borrowing the SBC/ACI row's words.
     */
    fun caseWords(code: DesignCode): String = when (code) {
        DesignCode.ECP -> "straight deformed bar in tension, uncoated, normalweight"
        DesignCode.SBC, DesignCode.ACI -> CASE_WORDS
    }

    /** The clause that gives the number, without an edition year. */
    fun clause(code: DesignCode): String = when (code) {
        // Clause (b) at printed 4-50 prints Eq. [4-66]; the number is on the page, not in a comment.
        DesignCode.ECP -> "ECP 203 4-2-5-1 (Eq. 4-66)"
        // Read on the held SBC 304-CR-18 print: 25.4.2.1 at printed 202 and Table 25.4.2.2 at printed 212.
        DesignCode.SBC -> "SBC 304 25.4.2.1 with Table 25.4.2.2"
        DesignCode.ACI -> "ACI 318 25.4.2 with Table 25.4.2.2"
    }

    /**
     * Where the code minimum comes from.
     *
     * ECP: 4-2-5-1 (c) at printed 4-50, the greater of 40 phi and 300 mm for deformed bars. For every bar this app
     * designs (12 mm and larger) the 40 phi arm governs, so the 300 mm arm never decides a column: the row names 40 phi
     * rather than inviting a reader to compare two numbers when only one can win.
     *
     * SBC: 300 mm, from 25.4.2.1(b) at printed 202 of the held SBC 304-CR-18 print. ACI: 300 mm from 25.4.2, whose
     * sub-clause has not been read on a page here, so the ACI row cites the clause and no sub-clause.
     */
    fun minimumCitation(code: DesignCode): String = when (code) {
        DesignCode.ECP -> "40 phi"
        // SBC's floor is 25.4.2.1(b), read at printed 202. ACI's sub-clause has not been read here, so the ACI row names
        // the clause and no sub-clause.
        DesignCode.SBC -> "SBC 304 25.4.2.1(b)"
        DesignCode.ACI -> "ACI 318 25.4.2"
    }

    /** Stamp the helper's number with the case and the clause it was computed under. */
    fun of(code: DesignCode, ld: RcDevelopmentLength.Result): Result = Result(
        lengthMm = ld.length,
        minimumMm = ld.minimum,
        clause = clause(code),
        caseWords = caseWords(code),
        minimumCitation = minimumCitation(code),
        code = code
    )

    /**
     * Parcelable because it is stamped on the column result, which is Parcelable and is saved with a design; a plain
     * type there would compile only with @RawValue and then fail when a saved design carried it.
     */
    @Parcelize
    data class Result(
        /** The development length to use, mm: the code formula not less than the code minimum. */
        val lengthMm: Double,
        /** The code minimum that may have governed [lengthMm], mm. */
        val minimumMm: Double,
        /** The clause that gives the number, e.g. "ECP 203 4-2-5-1 (Eq. 4-66)". */
        val clause: String,
        /** The one case the number is, in the sheet's words. */
        val caseWords: String,
        /** Where the minimum comes from, e.g. "40 phi" or "ACI 318 25.4.2". */
        val minimumCitation: String,
        /** The code the number was computed under, so the row's wording never depends on comparing its own strings. */
        val code: DesignCode
    ) : Parcelable {

        /** The row: the length and the clause that gives it. */
        fun value(): String = "${fmt(lengthMm)} mm ($clause)"

        /** The row that says what the number is, the code minimum that may have governed it, and what was not taken. */
        fun caseRow(): String {
            val minimum = "code minimum ${fmt(minimumMm)} mm ($minimumCitation)"
            // ECP 4-2-5-1 (ز) permits the development length to be reduced by As required / As provided. This app has no
            // such input on the page, so the row takes the unreduced length and says so: a reader who knows the clause
            // would otherwise have to guess which side the number is on.
            val notTaken = if (code == DesignCode.ECP)
                "; the As required / As provided reduction of 4-2-5-1 (ز) is not taken"
            else ""
            return "$caseWords; $minimum$notTaken"
        }
    }
}

private fun fmt(v: Double): String = String.format(java.util.Locale.US, "%.1f", v)
