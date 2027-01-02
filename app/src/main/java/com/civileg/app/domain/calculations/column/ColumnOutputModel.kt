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

    /**
     * What a plan take-off states about the cover the columns it designs are sized on, in the table's own words.
     *
     * The 2D plan collects no exposure class, so no cover table is read on that path and every column it designs is
     * sized on this constant. The column page reads the code's table - ECP 203-2025 Table 4-13 in the group for all
     * elements except walls and solid slabs, SBC 304-CR-18 and ACI 318M-14 Table 20.6.1.3.1 - so the same column can
     * carry two covers, and the plan's is the one nobody sees. This sentence is the statement that fixes that: the
     * number stays as it is until the plan collects the class, and the take-off says which number it is and why.
     *
     * Stated, not changed. The constant is below Table 4-13 for an ECP class 4 column at fcu at or below 25 N/mm2
     * (40 against 45 mm), so moving it is an engineering decision about every column on the plan and not a tidy-up.
     */
    fun planStatement(code: DesignCode): String {
        val cover = mm(code).toInt()
        val table = when (code) {
            DesignCode.ECP -> "ECP 203 Table 4-13"
            DesignCode.SBC -> "SBC 304-CR Table 20.6.1.3.1"
            DesignCode.ACI -> "ACI 318M Table 20.6.1.3.1"
        }
        return "Columns on this plan are sized on a fixed $cover mm cover: the plan does not collect the " +
            "exposure class, so $table is not read here. The column page reads it."
    }
}

/** Containment rule for the column verdict: a failed check outranks incompleteness. */
enum class ColumnStatus(val label: String) {
    FAIL("FAIL"),
    /**
     * The preliminary state, in the words the badge prints.
     *
     * The screen renders this state through R.string.column_status_preliminary, whose English text is this label,
     * and the ViewModel writes this label into the result dump: one sentence, so the page and the file cannot tell a
     * reader two different things about one design. It says what happened - the rows below name what did not run -
     * rather than asserting a verdict, which is what "PRELIMINARY - UNVERIFIED" did.
     */
    PRELIMINARY("NOT FULLY CHECKED - the rows below name what did not run"),
    SAFE("SAFE");

    companion object {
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
            "Bar bending schedule: the drawing lists cut lengths with the foot hook, lap and 135 deg tie hooks. " +
                com.civileg.app.domain.calculations.detailing.HookGeometry.LEG_NOTE + ". " +
                "The tie hook is SBC 304-CR Table 25.3.2, the table the ties are cut from. " +
                "This card's steel quantity " + f("%.1f", r.steelWeight) + " kg is net (main bars and ties over the clear height, no laps or hooks)."
    }
}
