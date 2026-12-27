// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.column

import kotlin.math.PI

/**
 * The steel actually present in the two extreme layers of each bending axis of a rectangular column, with the bars placed
 * by the app's own perimeter rule ([ColumnBarPlacement], the rule the drawing and the column engine share).
 *
 * Why this exists. `ECPColumn.generateInteractionDiagram` models a section as two layers, one at d' from each face, each
 * carrying half of the Ast it is handed. Calling it once per axis with the same total Ast and b and h swapped therefore
 * assumes the bars are symmetric about both axes. A perimeter layout is not symmetric: the placement rule gives the
 * extra pairs to whichever face direction is longer, so one axis can hold twice the steel the other holds in its extreme
 * layers, and swapping b and h overstates the weaker axis. That is the gap this model closes - it is a statement about
 * where the bars are, not a capacity calculation.
 *
 * What it reports, per axis: the bars and area in each of the two extreme layers, the centroid distance from the face
 * (d'), the distance between the two layers, and the Ast the two-equal-layer capacity model can carry without
 * overstating anything. Where the two layers differ - an odd bar count puts its extra bar on the bottom face - the
 * equivalent uses the smaller layer, so the model never reports more steel than the section holds on its lean side.
 *
 * The bars are read from [ColumnBarPlacement]'s own plan positions rather than re-derived here, so a change to the
 * placement rule reaches this model without a second copy of the rule to keep in step.
 *
 * Scope: rectangular sections only, and only the perimeter layout. A section whose bars the rule cannot place gets a
 * refusal that names the reason; nothing is guessed.
 */
object ColumnBarDistribution {

    /** One bending axis: Mx bends about x (depth h resists), My about y (width b resists). */
    data class AxisSteel(
        val axis: String,
        val layerABars: Int,
        val layerBBars: Int,
        val layerAAreaMm2: Double,
        val layerBAreaMm2: Double,
        val dPrimeMm: Double,
        val leverArmMm: Double,
        /** 2 x the smaller layer: the Ast a two-equal-layer model can be given without overstating the axis. */
        val twoLayerTotalMm2: Double
    )

    data class Split(
        val placed: Boolean,
        val reason: String?,
        val aPrime: Int = 0,
        val bPrime: Int = 0,
        val topBars: Int = 0,
        val bottomBars: Int = 0,
        val leftBars: Int = 0,
        val rightBars: Int = 0,
        val totalBars: Int = 0,
        val totalAreaMm2: Double = 0.0,
        val aboutX: AxisSteel? = null,
        val aboutY: AxisSteel? = null,
        /** What handing the total area to a two-equal-layer model assumes, for comparison against the two axes above. */
        val symmetricTotalMm2: Double = 0.0
    ) {
        /** True when both axes carry exactly what the symmetric assumption would give them. */
        val matchesSymmetric: Boolean
            get() = placed && aboutX != null && aboutY != null &&
                kotlin.math.abs(aboutX.twoLayerTotalMm2 - symmetricTotalMm2) < 1e-6 &&
                kotlin.math.abs(aboutY.twoLayerTotalMm2 - symmetricTotalMm2) < 1e-6
    }

    private const val EPS = 1e-6

    fun of(
        widthMm: Double,
        depthMm: Double,
        coverMm: Double,
        tieDiaMm: Double,
        barDiaMm: Double,
        count: Int
    ): Split {
        val placement = ColumnBarPlacement.rectangular(widthMm, depthMm, coverMm, tieDiaMm, barDiaMm, count)
        if (!placement.placed || placement.points == null) {
            return Split(placed = false, reason = placement.reason ?: "the placement rule returned no positions")
        }
        val inset = coverMm + tieDiaMm + barDiaMm / 2.0
        val x0 = inset
        val x1 = widthMm - inset
        val y0 = inset
        val y1 = depthMm - inset
        val barArea = PI * barDiaMm * barDiaMm / 4.0
        val points = placement.points

        val top = points.count { kotlin.math.abs(it.second - y1) < EPS }
        val bottom = points.count { kotlin.math.abs(it.second - y0) < EPS }
        val left = points.count { kotlin.math.abs(it.first - x0) < EPS }
        val right = points.count { kotlin.math.abs(it.first - x1) < EPS }

        fun axis(label: String, layerA: Int, layerB: Int, leverArm: Double) = AxisSteel(
            axis = label,
            layerABars = layerA,
            layerBBars = layerB,
            layerAAreaMm2 = layerA * barArea,
            layerBAreaMm2 = layerB * barArea,
            dPrimeMm = inset,
            leverArmMm = leverArm,
            twoLayerTotalMm2 = 2.0 * minOf(layerA, layerB) * barArea
        )

        return Split(
            placed = true,
            reason = null,
            aPrime = placement.perHorizontalFace,
            bPrime = placement.perVerticalFace,
            topBars = top,
            bottomBars = bottom,
            leftBars = left,
            rightBars = right,
            totalBars = points.size,
            totalAreaMm2 = points.size * barArea,
            aboutX = axis("x", top, bottom, y1 - y0),
            aboutY = axis("y", left, right, x1 - x0),
            symmetricTotalMm2 = points.size * barArea
        )
    }
}
