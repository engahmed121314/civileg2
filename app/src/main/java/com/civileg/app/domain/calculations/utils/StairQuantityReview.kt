package com.civileg.app.domain.calculations.utils

import android.os.Parcelable
import kotlinx.parcelize.Parcelize
import kotlin.math.ceil
import kotlin.math.sqrt

/** Net flight steel only. These are not cutting lengths or a fabrication BBS. */
@Parcelize
data class StairNetBarSet(
    val diameterMm: Int,
    val count: Int,
    val netFlightLengthMm: Double,
    val totalNetWeightKg: Double
) : Parcelable

@Parcelize
data class StairQuantityReview(
    val main: StairNetBarSet,
    val distribution: StairNetBarSet,
    val coverMm: Double,
    val netFlightSteelKg: Double,
    val finalSteelKg: Double? = null,
    val fabricationScheduleAvailable: Boolean = false,
    val qualifications: List<String> = listOf(
        "Net flight bar segments only, not cutting lengths or procurement quantities",
        "Support anchorage, bends, laps, top steel and landing steel are not quantified",
        "Bar count closes both covered edge lines with actual spacing no greater than the design spacing"
    )
) : Parcelable

object StairQuantityReviewer {
    /** What the page states when the schedule rows are not issued: net flight segments only. */
    private val netOnlyQualifications = listOf(
        "Net flight bar segments only, not cutting lengths or procurement quantities",
        "Support anchorage, bends, laps, top steel and landing steel are not quantified",
        "Bar count closes both covered edge lines with actual spacing no greater than the design spacing"
    )

    /**
     * What the page states when the schedule is issued: its rows are the bar shapes the sheet draws, and the number
     * billed is their total. What stays outside it is named, and nothing else.
     */
    private fun scheduleQualifications(topAndLandingDesigned: Boolean) = listOf(
        "Cutting lengths and weights follow the bar shapes on this sheet; hooks and bends per SBC 304-CR Tables 25.3.1 and 25.3.2, and the fabricator confirms the bend allowances. Table 25.3.1 carries the standard hook geometry and minimum inside bend diameter for the bars; Table 25.3.2 carries the same for stirrups, ties and hoops",
        "Stock-length lap splices are not scheduled",
        // Per lane, because it is only true where the lane designs them: on ECP the top and landing steel are designed
        // and are in the number, so claiming they are excluded would be the same defect one line down.
        if (topAndLandingDesigned) "Anchorage beyond the drawn hooks is not quantified"
        else "Top and landing steel are not designed by this lane and are not in this number; anchorage beyond the drawn hooks is not quantified",
        // True on every lane today: the figure is built from the designed bars, and these two rows are additions the
        // page makes from what the user types, which the design never sees.
        "Step bars and the stirrup cage are not in this figure even where they are entered and drawn in the schedule",
        "Bar count closes both covered edge lines with actual spacing no greater than the design spacing"
    )

    /**
     * @param fabricationScheduleAvailable true when the schedule rows carry the sheet's own cut geometry, so the
     * page issues them; false leaves the rows off and reports net flight steel only.
     */
    fun review(widthMm: Double, runMm: Double, riseMm: Double, coverMm: Double,
               mainDiameterMm: Int, mainSpacingMm: Double,
               distributionDiameterMm: Int, distributionSpacingMm: Double,
               fabricationScheduleAvailable: Boolean = false,
               /** True when this lane designs support top steel or landing steel, so both are inside the take-off. */
               topAndLandingDesigned: Boolean = false): StairQuantityReview {
        require(listOf(widthMm, runMm, riseMm, coverMm, mainSpacingMm, distributionSpacingMm)
            .all { it.isFinite() && it > 0.0 })
        require(mainDiameterMm > 0 && distributionDiameterMm > 0)
        val slope = sqrt(runMm * runMm + riseMm * riseMm)
        // Clear cover is to bar surface, so the end centreline offsets include half diameter.
        val mainAcross = widthMm - 2 * coverMm - mainDiameterMm
        val distributionAcross = slope - 2 * coverMm - distributionDiameterMm
        require(mainAcross > 0 && distributionAcross > 0)
        fun bars(dia: Int, across: Double, spacing: Double, netLength: Double): StairNetBarSet {
            require(netLength > 0)
            val count = ceil(across / spacing).toInt() + 1
            return StairNetBarSet(dia, count, netLength,
                count * netLength / 1000.0 * (dia.toDouble() * dia / 162.0))
        }
        val main = bars(mainDiameterMm, mainAcross, mainSpacingMm, slope)
        val distribution = bars(distributionDiameterMm, distributionAcross, distributionSpacingMm,
            widthMm - 2 * coverMm)
        return StairQuantityReview(main, distribution, coverMm,
            main.totalNetWeightKg + distribution.totalNetWeightKg,
            fabricationScheduleAvailable = fabricationScheduleAvailable,
            qualifications = if (fabricationScheduleAvailable) scheduleQualifications(topAndLandingDesigned)
            else netOnlyQualifications)
    }
}
