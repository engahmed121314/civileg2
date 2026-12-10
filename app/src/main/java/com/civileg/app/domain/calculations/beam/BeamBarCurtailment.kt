package com.civileg.app.domain.calculations.beam

import android.os.Parcelable
import kotlinx.parcelize.Parcelize
import kotlin.math.ceil

/**
 * Where the bottom bars that are not needed at the support stop: the curtailment of a single span's bottom layer.
 *
 * The rule, and it is the one the bent-up placement already applies: a bar may leave the bottom layer only past the
 * point where the bars left carry the moment, extended by the larger of d and (0.3 d + 10 db), and at least one third
 * of the bottom bars, and never fewer than two (the stirrup corners), run straight into the support. The clause numbers
 * are the ones BeamBentUpBars cites for that same rule.
 *
 * This type is the shape of the answer, not the arithmetic: the cut-off is solved by CalculatorEngine, which owns the
 * case's statics (the moment at the support and the shear at it) and the one flexure formula the design was made with.
 * A second solver here would be a second opinion about the same length.
 *
 * What it does not cover: an interior support. This page designs one span, so the 0.15 L each side of an interior
 * support that a continuous beam's sheet shows has nothing to land on here, and the sheet says so in a note instead of
 * drawing a rule the page cannot apply.
 *
 * No length here is a default. A case whose cut-off cannot be solved, or whose bars that stay carry the whole span,
 * comes back with a status and a reason, never with a span fraction standing in for a computed length.
 */
object BeamBarCurtailment {

    enum class Status {
        /** Bottom bars are curtailed: [Result.barsCurtailed] of them stop at [Result.cutFromSupportAxisMm]. */
        CURTAILED,

        /** Every bottom bar runs into the support, or the bars that stay carry the whole span: nothing to curtail. */
        NONE_NEEDED,

        /** The cut-off could not be solved from the inputs; no bar length is invented. */
        NOT_COMPUTABLE
    }

    /**
     * The bottom-bar curtailment of one span, as the engine solved it. It carries the numbers, not the diagram: a
     * refusal or a no-bar answer must still be readable by the sheet and the takeoff, which print the reason.
     */
    @Parcelize
    data class Result(
        val status: Status = Status.NOT_COMPUTABLE,
        /** The user's sentence for why there is no curtailment; empty when one was computed. */
        val reason: String = "",
        /** Bottom bars that run the full length into both supports. */
        val barsKeptFullLength: Int = 0,
        /** Bottom bars that stop short of both supports. */
        val barsCurtailed: Int = 0,
        /** Distance from the support axis where the curtailed bars stop, mm. */
        val cutFromSupportAxisMm: Double = 0.0,
        /** Cut length of one curtailed bar, mm: support axis to support axis less the two cut-offs. */
        val curtailedBarLengthMm: Double = 0.0,
        /** The extension past the cut-off, mm: the larger of d and 0.3 d + 10 db. */
        val extensionMm: Double = 0.0,
        /** The moment the bars that stay carry, kN.m: the case's own moment at the cut-off. */
        val momentAtCutKnM: Double = 0.0,
        /** The largest sagging moment on the case's own diagram, kN.m. */
        val maxMomentKnM: Double = 0.0
    ) : Parcelable {
        val isCurtailed: Boolean get() = status == Status.CURTAILED && barsCurtailed > 0
    }

    /** The clause basis the sheet prints for this row, the same rule the bent-up placement follows. */
    const val REFERENCE =
        "Cut-off where the bars that stay carry the moment; the stopped bars run past it by the greater of d, " +
            "0.3 d + 10 db, 0.3 d + L/20, 0.7 d, 10 db and L/20 (ECP 203-2025 4-2-5-4 (a), printed page 4-56, applied in " +
            "full - the figure on page 4-55 labels the same distance differently, so the greater of the two readings is " +
            "taken, and the positive-moment clause 4-2-5-3 prints no extension of its own, so this is borrowed); at " +
            "least one third of the bottom bars run into the support (ECP 203-2025 4-2-5-3 (a), printed page 4-56), and " +
            "never fewer than two is an app rule for the stirrup corners"

    /**
     * The fewest bottom bars that may be kept full length: two, because the stirrup corners need them, and one third of
     * the layer, because the code requires that much of the bottom steel into the support.
     */
    fun keptFullLength(barsStaying: Int): Int =
        if (barsStaying <= 0) 0 else maxOf(2, ceil(barsStaying / 3.0).toInt()).coerceAtMost(barsStaying)

    fun noneNeeded(reason: String, kept: Int, maxMomentKnM: Double = 0.0, momentAtCutKnM: Double = 0.0) =
        Result(
            status = Status.NONE_NEEDED, reason = reason, barsKeptFullLength = kept,
            momentAtCutKnM = momentAtCutKnM, maxMomentKnM = maxMomentKnM
        )

    fun notComputable(reason: String, kept: Int, extensionMm: Double = 0.0, maxMomentKnM: Double = 0.0) =
        Result(
            status = Status.NOT_COMPUTABLE, reason = reason, barsKeptFullLength = kept,
            extensionMm = extensionMm, maxMomentKnM = maxMomentKnM
        )
}
