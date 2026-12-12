package com.civileg.app.domain.calculations.column

import com.civileg.app.domain.calculations.utils.CalculatorEngine.ColumnResult
import com.civileg.app.domain.entities.DesignCode
import java.util.Locale

/**
 * Cover used by the column engine for its tie perimeter and bar positions, and shown by every
 * drawing (screen, PDF image, DXF). One source so the sheets cannot disagree with the calculation.
 * Values are the engine's existing constants (SBC 50 mm, otherwise 40 mm). Their clause source has
 * NOT been verified against the supplied editions: they are engine constants, not citations.
 */
object ColumnCover {
    fun mm(code: DesignCode): Double = if (code == DesignCode.SBC) 50.0 else 40.0

    /**
     * The cover the design actually used. When the result carries one - an ECP column whose page supplied the
     * exposure class and the durability row - every drawing and the output card read it, so a sheet cannot print a
     * cover the calculation did not use. Otherwise the engine constant, which is what the other codes still read.
     */
    fun of(r: ColumnResult): Double = r.coverMm ?: mm(r.code)
}

/** Containment rule for the column verdict: a failed check outranks incompleteness. */
enum class ColumnStatus(val label: String) {
    FAIL("FAIL"),
    PRELIMINARY("PRELIMINARY - UNVERIFIED"),
    SAFE("SAFE");

    companion object {
        /**
         * The frames column, which knows which of the two happened: a check that ran and failed outranks a check that was
         * skipped, and a pass is SAFE only when nothing was skipped. Same containment rule and the same three words as the
         * standalone column page, so the two pages cannot drift apart on what a verdict means.
         */
        fun of(computedFailure: Boolean, incomplete: Boolean): ColumnStatus = when {
            computedFailure -> FAIL
            incomplete -> PRELIMINARY
            else -> SAFE
        }

        fun of(r: ColumnResult): ColumnStatus {
            // The slenderness row is informational (a slender column is magnified, not failed).
            val failed = r.safetyChecks.any { !it.isSafe && !it.notAssessed && it.name != "Slenderness" }
            return when {
                failed -> FAIL
                // A row that was not assessed, or an unassessed axial value, cannot be presented as a
                // pass: the result stays preliminary. No "NOT ASSESSED" status is shown to the user.
                !r.axialAssessed || r.safetyChecks.any { it.notAssessed } -> PRELIMINARY
                !r.isSafe -> FAIL
                !r.assessmentComplete -> PRELIMINARY
                else -> SAFE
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
    /** The table the cover came from, or null when it came from the engine constant and no rule read it. */
    val coverTable: String? = null,
    /** The row of that table, as the print states it. */
    val coverRow: String? = null,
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
            coverMm = ColumnCover.of(r),
            coverTable = r.coverTable,
            coverRow = r.coverRow,
            concreteVolumeText = f("%.3f", r.concreteVolume) + " m3",
            steelWeightText = f("%.1f", r.steelWeight) + " kg",
            bbsStatusText = bbsStatus(r)
        )

        /** The card quantity is net steel; the drawing schedule adds the foot hook, lap and tie hooks. */
        fun bbsStatus(r: ColumnResult): String =
            "Bar bending schedule: the drawing lists cut lengths with the foot hook, lap and 135 deg tie hooks per SBC 304-CR Table 25.3.1, Table 25.3.2. " +
                "Table 25.3.1 carries the standard hook geometry and minimum inside bend diameter for the main bars; Table 25.3.2 carries the same for stirrups, ties and hoops. " +
                "This card's steel quantity " + f("%.1f", r.steelWeight) + " kg is net (main bars and ties over the clear height, no laps or hooks)."
    }
}
