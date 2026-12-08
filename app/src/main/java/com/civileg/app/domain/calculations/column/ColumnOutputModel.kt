package com.civileg.app.domain.calculations.column

import com.civileg.app.domain.calculations.utils.CalculatorEngine.ColumnResult
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.FrameMemberVerdict
import java.util.Locale

/**
 * Cover used by the column engine for its tie perimeter and bar positions, and shown by every
 * drawing (screen, PDF image, DXF). One source so the sheets cannot disagree with the calculation.
 * Values are the engine's existing constants (SBC 50 mm, otherwise 40 mm). Their clause source has
 * NOT been verified against the supplied editions: they are engine constants, not citations.
 */
object ColumnCover {
    fun mm(code: DesignCode): Double = if (code == DesignCode.SBC) 50.0 else 40.0
}

/** Containment rule for the column verdict: a failed check outranks incompleteness. */
enum class ColumnStatus(val label: String) {
    FAIL("FAIL"),
    PRELIMINARY("PRELIMINARY - UNVERIFIED"),
    SAFE("SAFE");

    companion object {
        /**
         * The one place a column's three states are decided. The sheet's Status row, the PDF and the result card all
         * read this, so they cannot disagree. The order itself is FrameMemberVerdict.of, the same function the frame
         * card uses: a failure is a verdict, then whether anything was assessed, and isSafe only after that.
         */
        fun of(r: ColumnResult): ColumnStatus {
            // The slenderness row is informational (a slender column is magnified, not failed).
            val failedCheck = r.safetyChecks.any { !it.isSafe && !it.notAssessed && it.name != "Slenderness" }
            // Every printed row ran and the axial capacity could be derived: only then is there a verdict to give.
            val assessed = r.axialAssessed && r.safetyChecks.none { it.notAssessed }
            return when (FrameMemberVerdict.of(assessed = assessed, isSafe = r.isSafe, failedCheck = failedCheck)) {
                FrameMemberVerdict.FAIL -> FAIL
                // A row that was not assessed, or an unassessed axial value, cannot be presented as a
                // pass: the result stays preliminary. No "NOT ASSESSED" status is shown to the user.
                FrameMemberVerdict.NOT_ASSESSED -> PRELIMINARY
                // A pass the code has not confirmed is not a verdict yet either.
                FrameMemberVerdict.SAFE -> if (r.assessmentComplete) SAFE else PRELIMINARY
            }
        }
    }
}

/**
 * The values every column output prints, built once from the solved result. The screen, the PDF
 * and the drawing/BOQ read this object, so one input gives one result everywhere.
 */
data class ColumnOutputModel(
    val status: ColumnStatus,
    val axialCapacityText: String,
    val appliedPuText: String,
    val reinforcementText: String,
    val stirrupsText: String,
    val coverMm: Double,
    /** The table and row that decided [coverMm], or null on a record saved before the cover was an input. */
    val coverBasis: String? = null,
    val concreteVolumeText: String,
    val steelWeightText: String,
    val bbsStatusText: String
) {
    companion object {
        private fun f(fmt: String, v: Double) = String.format(Locale.US, fmt, v)

        fun from(r: ColumnResult): ColumnOutputModel = ColumnOutputModel(
            status = ColumnStatus.of(r),
            axialCapacityText = r.axialCapacityLabel,
            appliedPuText = f("%.1f", r.appliedAxial) + " kN",
            reinforcementText = r.reinforcement.barString,
            stirrupsText = r.stirrups.description,
            coverMm = r.effectiveCoverMm,
            coverBasis = r.coverBasis,
            concreteVolumeText = f("%.3f", r.concreteVolume) + " m3",
            steelWeightText = f("%.1f", r.steelWeight) + " kg",
            bbsStatusText = bbsStatus(r)
        )

        /** The card quantity is net steel; the drawing schedule adds the foot hook, lap and tie hooks. */
        fun bbsStatus(r: ColumnResult): String =
            "Bar bending schedule: the drawing lists cut lengths with the foot hook, lap and 135 deg tie hooks per SBC 304-CR Table 25.3.1, Table 25.3.2. " +
                "Table 25.3.1 carries the standard hook geometry and minimum inside bend diameter for the main bars; Table 25.3.2 carries the same for stirrups, ties and hoops. " +
                "This card's steel quantity " + f("%.1f", r.steelWeight) + " kg is net (main bars and ties over the clear height, no laps or hooks)."

        /**
         * The assessment row the sheet and the PDF print under the status, or null when it must not print.
         *
         * Null when the result is complete, because there is nothing pending to say. Null when the status is FAIL:
         * a check that ran and failed does not become less true because the moment model was never confirmed, and a
         * paragraph about the unconfirmed model one line under the status row leaves the reader unable to tell which
         * of the two is the verdict.
         */
        fun assessmentStatusRow(r: ColumnResult): String? {
            if (ColumnStatus.of(r) == ColumnStatus.FAIL) return null
            if (r.assessmentComplete) return null
            return "PRELIMINARY - NOT FULLY CHECKED: the moment capacity is not confirmed for this column; the moment capacity basis line gives the reason."
        }
    }
}
