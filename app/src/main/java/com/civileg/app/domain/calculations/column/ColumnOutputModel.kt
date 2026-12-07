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
}

/**
 * The provided steel as a percentage of the gross area, the maximum the code allows, and the clause that maximum comes
 * from. Numbers, not a sentence: the screen builds the words from string resources, in the language the screen is in,
 * the way the slenderness row already does.
 */
data class ReinforcementLimit(val percent: Double, val limitPercent: Double, val clause: String)

/** Containment rule for the column verdict: a failed check outranks incompleteness. */
enum class ColumnStatus(val label: String) {
    FAIL("FAIL"),
    PRELIMINARY("PRELIMINARY - UNVERIFIED"),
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
    val concreteVolumeText: String,
    val steelWeightText: String,
    val bbsStatusText: String,
    /**
     * The provided-steel-against-the-code-limit numbers, or null when the section is inside the limit.
     *
     * Read from the "Reinforcement Ratio" row of the result - the row the checks table prints - so the sentence the
     * screen builds from it and the row itself cannot disagree: if the row moves, this moves with it. Nothing here
     * recomputes a percentage or a limit.
     *
     * First field of this kind on this object: every other field is a formatted string. A value with its own type is
     * the shape the engine's warnings will take when they reach this object, rather than a second English sentence.
     */
    val reinforcementLimit: ReinforcementLimit? = null
) {
    companion object {
        private fun f(fmt: String, v: Double) = String.format(Locale.US, fmt, v)

        fun from(r: ColumnResult): ColumnOutputModel = ColumnOutputModel(
            status = ColumnStatus.of(r),
            axialCapacityText = r.axialCapacityLabel,
            appliedPuText = f("%.1f", r.appliedAxial) + " kN",
            reinforcementText = r.reinforcement.barString,
            stirrupsText = r.stirrups.description,
            coverMm = ColumnCover.mm(r.code),
            concreteVolumeText = f("%.3f", r.concreteVolume) + " m3",
            steelWeightText = f("%.1f", r.steelWeight) + " kg",
            bbsStatusText = bbsStatus(r),
            reinforcementLimit = reinforcementLimit(r)
        )

        /**
         * The ratio row's own numbers, or null. The row's value is the provided area as a percentage of the gross area
         * and its limit is the maximum the code allows, so the clause named here is the one the row was formed from.
         */
        fun reinforcementLimit(r: ColumnResult): ReinforcementLimit? {
            val row = r.safetyChecks.firstOrNull { it.name == "Reinforcement Ratio" } ?: return null
            if (row.isSafe || row.notAssessed) return null
            val clause = when (r.code) {
                DesignCode.ECP -> "ECP 203-2025 6-4-7"
                DesignCode.ACI -> "ACI 318 10.6.1.1"
                DesignCode.SBC -> "SBC 304-CR-18 18.7.4.1"
            }
            return ReinforcementLimit(row.value, row.limit, clause)
        }

        /** The card quantity is net steel; the drawing schedule adds the foot hook, lap and tie hooks. */
        fun bbsStatus(r: ColumnResult): String =
            "Bar bending schedule: the drawing lists cut lengths with the foot hook, lap and 135 deg tie hooks per SBC 304-CR Table 25.3.1, Table 25.3.2. " +
                "Table 25.3.1 carries the standard hook geometry and minimum inside bend diameter for the main bars; Table 25.3.2 carries the same for stirrups, ties and hoops. " +
                "This card's steel quantity " + f("%.1f", r.steelWeight) + " kg is net (main bars and ties over the clear height, no laps or hooks)."
    }
}
