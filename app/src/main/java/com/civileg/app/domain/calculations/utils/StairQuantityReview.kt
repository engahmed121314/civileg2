package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.entities.RebarCatalog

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

    /** What the page states when the schedule is issued: the quantity is that schedule's total, so the
     *  qualifications name what the schedule itself leaves out and nothing else. */
    private val scheduleQualifications = listOf(
        "Cutting lengths and weights follow the bar shapes on this sheet; hooks and bends per SBC 304-CR Tables 25.3.1 and 25.3.2, and the fabricator confirms the bend allowances. Table 25.3.1 carries the standard hook geometry and minimum inside bend diameter for the bars; Table 25.3.2 carries the same for stirrups, ties and hoops",
        "Excluded from the quantity: lap splices, stock-length splices, and anchorage beyond the lengths the scheduled shapes carry",
        "Bar count closes both covered edge lines with actual spacing no greater than the design spacing"
    )

    /**
     * Bars across a cover-to-cover length at a given pitch: one at each closed edge line plus one per
     * pitch inside them, so the actual spacing is never greater than the design spacing. The schedule,
     * the take-off and the sheet's count all read this one function; a second copy of the arithmetic is
     * how the plan came to draw one bar fewer than the schedule issued.
     */
    fun barsAcross(acrossMm: Double, spacingMm: Double): Int {
        require(acrossMm > 0.0 && spacingMm > 0.0)
        return ceil(acrossMm / spacingMm).toInt() + 1
    }

    /**
     * @param fabricationScheduleAvailable true when the schedule rows carry the sheet's own cut geometry, so the
     * page issues them; false leaves the rows off and reports net flight steel only.
     */
    fun review(widthMm: Double, runMm: Double, riseMm: Double, coverMm: Double,
               mainDiameterMm: Int, mainSpacingMm: Double,
               distributionDiameterMm: Int, distributionSpacingMm: Double,
               fabricationScheduleAvailable: Boolean = false): StairQuantityReview {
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
            val count = barsAcross(across, spacing)
            return StairNetBarSet(dia, count, netLength,
                count * netLength / 1000.0 * RebarCatalog.unitWeightKgPerM(dia.toDouble()))
        }
        val main = bars(mainDiameterMm, mainAcross, mainSpacingMm, slope)
        val distribution = bars(distributionDiameterMm, distributionAcross, distributionSpacingMm,
            widthMm - 2 * coverMm)
        return StairQuantityReview(main, distribution, coverMm,
            main.totalNetWeightKg + distribution.totalNetWeightKg,
            fabricationScheduleAvailable = fabricationScheduleAvailable,
            qualifications = if (fabricationScheduleAvailable) scheduleQualifications
            else netOnlyQualifications)
    }
}
