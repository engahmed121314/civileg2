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
 * No edition year prints. The code is named as ECP 203 / SBC 304 / ACI 318 and the clause follows; the clause numbers
 * are the ones RcDevelopmentLength's own documentation records for the formula it applies.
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
        DesignCode.ECP -> "ECP 203 4-2-5-1 Eq. 4-66"
        DesignCode.SBC -> "SBC 304 25.4.2 with Table 25.4.2.2"
        DesignCode.ACI -> "ACI 318 25.4.2 with Table 25.4.2.2"
    }

    /** Stamp the helper's number with the case and the clause it was computed under. */
    fun of(code: DesignCode, ld: RcDevelopmentLength.Result): Result = Result(
        lengthMm = ld.length,
        minimumMm = ld.minimum,
        clause = clause(code),
        caseWords = caseWords(code)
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
        /** The clause that gives the number, e.g. "ECP 203 4-2-5-1 Eq. 4-66". */
        val clause: String,
        /** The one case the number is, in the sheet's words. */
        val caseWords: String
    ) : Parcelable {

        /** The row: the length and the clause that gives it. */
        fun value(): String = "${fmt(lengthMm)} mm ($clause)"

        /** The row that says what the number is, including the code minimum that may have governed it. */
        fun caseRow(): String = "$caseWords; code minimum ${fmt(minimumMm)} mm"
    }
}

private fun fmt(v: Double): String = String.format(java.util.Locale.US, "%.1f", v)
