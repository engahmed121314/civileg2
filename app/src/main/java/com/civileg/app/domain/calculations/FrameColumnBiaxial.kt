package com.civileg.app.domain.calculations

import android.os.Parcelable
import com.civileg.app.domain.calculations.column.ColumnBarDistribution
import com.civileg.app.domain.calculations.ecp.ECPColumn
import com.civileg.app.domain.calculations.ecp.EcpColumnRules
import kotlinx.parcelize.Parcelize
import kotlin.math.abs
import kotlin.math.pow

/**
 * The biaxial check of a frame column: ECP 203-2025 Eq 6-47 with the αc factor of Table 6-12-ج.
 *
 *   (Mx / M'x)^αc + (My / M'y)^αc <= 1
 *
 * M'x and M'y are the uniaxial moment capacities at the applied axial load, taken per item 6-4-6-2 - the load-contour
 * route, not the αb route of Eq 6-46 and Table 6-12-ب, which needs a' and b' and a different factor.
 *
 * The steel each axis is given is the steel that actually sits in that axis's two extreme layers, from
 * [ColumnBarDistribution]. That matters: the earlier route handed the whole Ast to each axis with b and h swapped, which
 * assumes the bars are symmetric about both axes. A perimeter layout is not, so the weaker axis came out overstated.
 *
 * αc comes from the tabulated row at or below Pu(applied)/Pu: the table's points (1.20 at 0.40, 1.25 at 0.6, 1.3 at 0.8,
 * 1.40 at 1.0) are not interpolated between. The step is the conservative side of the table in every band - a smaller α
 * makes the interaction sum larger - and the ratio and the row taken are both reported so a reviewer can check it.
 *
 * Pu in that ratio is the column's axial capacity by Eq 4-12-a, which is what the table's note names for a separate
 * column. A helical column would take 4-12 b/c; this page has none.
 */
object FrameColumnBiaxial {

    @Parcelize
    data class Result(
        val assessed: Boolean,
        val reason: String = "",
        val momentXKnM: Double = 0.0,
        val momentYKnM: Double = 0.0,
        val capacityXKnM: Double = 0.0,
        val capacityYKnM: Double = 0.0,
        val utilizationX: Double = 0.0,
        val utilizationY: Double = 0.0,
        /** Pu(applied) / Pu, the table's own ratio. */
        val axialRatio: Double = 0.0,
        val alphaC: Double = 0.0,
        /** (Mx/M'x)^αc + (My/M'y)^αc, the number compared with 1.0. */
        val factor: Double = 0.0,
        val passes: Boolean = false,
        /** "x" or "y": the axis whose term is the larger share of the factor. */
        val governingAxis: String = "",
        /** The steel each axis was given, so the row states where the bars are. */
        val steelNote: String = "",
        /** The two-layer steel the x axis was given, mm2 - the same number steelNote prints, as a value. */
        val steelXTwoLayerMm2: Double = 0.0,
        /** The two-layer steel the y axis was given, mm2. */
        val steelYTwoLayerMm2: Double = 0.0
    ) : Parcelable

    fun check(
        fcu: Double,
        fy: Double,
        widthMm: Double,
        depthMm: Double,
        coverMm: Double,
        tieDiaMm: Double,
        barDiaMm: Double,
        barCount: Int,
        puKn: Double,
        momentXKnM: Double,
        momentYKnM: Double,
        axialCapacityKn: Double
    ): Result {
        val split = ColumnBarDistribution.of(widthMm, depthMm, coverMm, tieDiaMm, barDiaMm, barCount)
        val aboutX = split.aboutX
        val aboutY = split.aboutY
        if (!split.placed || aboutX == null || aboutY == null) {
            return Result(
                assessed = false,
                reason = split.reason
                    ?: "the bar layout could not be placed, so neither axis has a capacity to compare against"
            )
        }
        if (axialCapacityKn <= 0.0) {
            // No Eq 4-12-a capacity means no ratio, and a ratio is the table's first column: without it the factor would
            // have to be invented, so the check is refused rather than run on a guessed α.
            return Result(
                assessed = false,
                reason = "the column's Eq 4-12-a axial capacity is not available, so the Pu(applied)/Pu ratio of " +
                    "Table 6-12-c cannot be formed"
            )
        }
        val ratio = (puKn / axialCapacityKn).coerceIn(0.0, 1.0)
        val alpha = EcpColumnRules.alphaN(ratio)
        // The cover reaches these capacities: uniaxialMomentCapacity builds its diagram at dPrimeMm(), which is the
        // engine's cover plus the tie plus half the bar. The bars above were placed at this member's [coverMm], so the
        // engine is constructed with the same one - a hard 40 here formed the capacity of a section whose steel sits
        // 10 mm deeper, and it was above the section's own capacity in the unsafe direction.
        val engine = ECPColumn(coverMm = coverMm)
        // Mx bends about x, so the depth resists it; My bends about y, so the width does. Each axis gets only the steel
        // that sits in its own extreme layers, never the section's whole area.
        val capX = engine.uniaxialMomentCapacity(fcu, fy, widthMm, depthMm, aboutX.twoLayerTotalMm2, puKn)
        val capY = engine.uniaxialMomentCapacity(fcu, fy, depthMm, widthMm, aboutY.twoLayerTotalMm2, puKn)
        val mx = abs(momentXKnM)
        val my = abs(momentYKnM)
        if (capX <= 0.0 || capY <= 0.0) {
            // Pu above the capacity of one axis: no contour to compare against, and the check fails rather than passing
            // on a missing number.
            return Result(
                assessed = true,
                momentXKnM = mx, momentYKnM = my,
                capacityXKnM = capX, capacityYKnM = capY,
                axialRatio = ratio, alphaC = alpha,
                factor = 2.0, passes = false,
                governingAxis = if (capX <= 0.0) "x" else "y",
                steelNote = steelNote(aboutX.twoLayerTotalMm2, aboutY.twoLayerTotalMm2),
                steelXTwoLayerMm2 = aboutX.twoLayerTotalMm2,
                steelYTwoLayerMm2 = aboutY.twoLayerTotalMm2
            )
        }
        val termX = (mx / capX).pow(alpha)
        val termY = (my / capY).pow(alpha)
        val factor = termX + termY
        return Result(
            assessed = true,
            momentXKnM = mx, momentYKnM = my,
            capacityXKnM = capX, capacityYKnM = capY,
            utilizationX = mx / capX, utilizationY = my / capY,
            axialRatio = ratio, alphaC = alpha,
            factor = factor, passes = factor <= 1.0 + 1e-9,
            governingAxis = if (termX >= termY) "x" else "y",
            steelNote = steelNote(aboutX.twoLayerTotalMm2, aboutY.twoLayerTotalMm2),
            steelXTwoLayerMm2 = aboutX.twoLayerTotalMm2,
            steelYTwoLayerMm2 = aboutY.twoLayerTotalMm2
        )
    }

    private fun steelNote(astX: Double, astY: Double): String =
        String.format(
            java.util.Locale.US,
            "about x: 2 layers carrying %.0f mm2; about y: 2 layers carrying %.0f mm2",
            astX, astY
        )
}
