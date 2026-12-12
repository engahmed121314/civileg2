package com.civileg.app.domain.calculations.beam

import android.os.Parcelable
import kotlinx.parcelize.Parcelize
import kotlin.math.PI
import kotlin.math.ceil

/**
 * The hanger bars: the top steel in the span whose job is to hold the stirrup cage.
 *
 * The reference sheet gives them (0.1-0.2) of As, so they are sized off the steel area at the section where they are
 * needed - mid-span, where the cage runs longest - and not off a fraction of the bottom bar count. Which area was used
 * is part of the result, because a ratio without its basis is a number nobody can check.
 *
 * This row computes the requirement and says what the design already provides. It does not raise the top steel: the
 * top layer is the hogging design's, and moving it moves a capacity check and a weight, which is the next step and not
 * this one.
 */
@Parcelize
data class BeamHanger(
    /** The bottom steel provided at mid-span, mm2: the As the band is a fraction of. */
    val asMainMidspanMm2: Double,
    /** The lower end of the band, 0.1 As, mm2. */
    val asRequiredMm2: Double,
    /** The bar the hanger group would use, mm. */
    val barDiaMm: Double,
    /** The fewest bars of that diameter that reach the lower end of the band, and never fewer than two. */
    val barsNeeded: Int,
    /** What those bars give, mm2. */
    val asProvidedMm2: Double,
    /** asProvided / asMainMidspan: where in the band the group sits, or above it when the two-bar floor does that. */
    val ratioOfMainAs: Double,
    /** The top steel the design itself provides, mm2, from the hogging moment or its own minimum. */
    val asDesignedTopMm2: Double,
    /** True when the designed top steel already covers the hanger requirement, so nothing needs to move. */
    val coveredByDesignedTop: Boolean
) : Parcelable {

    val isInsideBand: Boolean get() = ratioOfMainAs >= 0.10 - 1e-9 && ratioOfMainAs <= 0.20 + 1e-9

    /** One sentence for the sheet: the rule, the As it was taken off, and what the design provides against it. */
    val note: String
        get() {
            val band = if (isInsideBand) "inside the 0.1 to 0.2 As band"
            else "outside the 0.1 to 0.2 As band, which the two-bar floor does when the main steel is light"
            val cover = if (coveredByDesignedTop)
                "the top steel the design provides (${asDesignedTopMm2.toInt()} mm2) already covers it"
            else "the top steel the design provides (${asDesignedTopMm2.toInt()} mm2) is below it"
            return "Hanger bars hold the stirrup cage: ${barsNeeded} x ${barDiaMm.toInt()} mm = ${asProvidedMm2.toInt()} mm2, " +
                "${(ratioOfMainAs * 100.0).toInt()} per cent of the main steel at mid-span (${asMainMidspanMm2.toInt()} mm2), " +
                "$band; $cover"
        }

    companion object {
        /**
         * [mainAsMm2] is the bottom steel provided at mid-span. The band's lower end is taken rather than its middle,
         * because a hanger is a detailing bar and the sheet's rule gives a range, not a value; the achieved ratio is
         * reported so a reader can see where in the range the group landed.
         */
        fun of(mainAsMm2: Double, barDiaMm: Double, asDesignedTopMm2: Double): BeamHanger {
            val area = PI * (barDiaMm / 2.0) * (barDiaMm / 2.0)
            val required = 0.10 * mainAsMm2
            val bars = if (area > 0.0) ceil(required / area).toInt().coerceAtLeast(2) else 0
            val provided = bars * area
            return BeamHanger(
                asMainMidspanMm2 = mainAsMm2,
                asRequiredMm2 = required,
                barDiaMm = barDiaMm,
                barsNeeded = bars,
                asProvidedMm2 = provided,
                ratioOfMainAs = if (mainAsMm2 > 0.0) provided / mainAsMm2 else 0.0,
                asDesignedTopMm2 = asDesignedTopMm2,
                coveredByDesignedTop = asDesignedTopMm2 + 1e-9 >= required
            )
        }
    }
}
