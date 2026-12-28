package com.civileg.app.domain.calculations.column

import android.os.Parcelable
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.calculations.aci.ACIAdvancedColumn
import com.civileg.app.domain.calculations.ecp.ECPColumn
import com.civileg.app.domain.calculations.sbc.SBCAdvancedColumn
import com.civileg.app.domain.entities.ColumnType
import kotlinx.parcelize.Parcelize
import kotlin.math.PI

/**
 * One point of a column's P-M interaction curve, as the page draws it: moment kN.m against axial load kN.
 *
 * A dedicated type rather than a Pair: the result travels through the view model and a saved-instance bundle, so it has
 * to be Parcelable, and a Pair<Double, Double> is not. It also fixes the order once - the three engines disagree about
 * it (ECP returns (M, P), ACI returns (P, M)) and the chart must not inherit that.
 */
@Parcelize
data class PmCurvePoint(val momentKnM: Double, val axialKn: Double) : Parcelable

/**
 * The two curves the biaxial card draws, one per bending axis, and the sentence that says where they came from.
 *
 * Empty lists mean no curve is drawn, and [basis] says why: a card that draws an empty box and says nothing is the
 * defect this type exists to prevent.
 */
@Parcelize
data class ColumnPmCurves(
    val aboutX: List<PmCurvePoint> = emptyList(),
    val aboutY: List<PmCurvePoint> = emptyList(),
    val basis: String = ""
) : Parcelable {
    val isEmpty: Boolean get() = aboutX.isEmpty() && aboutY.isEmpty()
}

/**
 * Builds the interaction curves for a designed column from the engine that designed it.
 *
 * The page used to hand the chart `emptyList()` with a "needs wiring" comment, so the card was a white box with one dot
 * for two commits' worth of history. The curve is not a second construction: each code's own diagram generator produces
 * it, and this object only decides which one and with what steel.
 *
 * ECP is the one code whose diagram can be built per axis: [ColumnBarDistribution] gives each axis the steel in its own
 * extreme layers, and d' is the same expression the engine's own capacity check uses (its 40 mm minimum cover, the tie
 * for this bar, half the bar). SBC and ACI diagrams take the section's total steel and do not split the axes, so both
 * axes carry the same curve there and [basis] says so rather than implying a split that was never computed.
 */
object ColumnPmCurve {

    fun of(
        code: DesignCode,
        fcu: Double,
        fy: Double,
        widthMm: Double,
        depthMm: Double,
        coverMm: Double,
        tieDiaMm: Double,
        barDiaMm: Double,
        barCount: Int,
        /**
         * A circular section's own curve, when the caller has one. The circle's diagram is CircularSectionPm's - the
         * compression segment against the bars on the ring - and it is not the rectangle generators below, so it is
         * returned as it stands: handing a circle the curve of the square that encloses it is the approximation this
         * whole change exists to remove. Null means no circular curve, and the code's own generator answers.
         */
        circularCurves: ColumnPmCurves? = null
    ): ColumnPmCurves {
        if (circularCurves != null) return circularCurves
        if (widthMm <= 0.0 || depthMm <= 0.0 || barDiaMm <= 0.0 || barCount <= 0) {
            return ColumnPmCurves(basis = "no section or no bars, so there is no curve to draw")
        }
        val barArea = PI * barDiaMm * barDiaMm / 4.0
        val totalAs = barArea * barCount
        return when (code) {
            DesignCode.ECP -> ecp(fcu, fy, widthMm, depthMm, coverMm, tieDiaMm, barDiaMm, barCount)
            DesignCode.SBC -> {
                val points = SBCAdvancedColumn()
                    .generateInteractionDiagram(
                        fcu = fcu, fy = fy,
                        columnType = ColumnType.Rectangular(widthMm, depthMm),
                        totalAs = totalAs, isSpiral = false, cover = coverMm
                    )
                    .map { PmCurvePoint(momentKnM = it.phiMn, axialKn = it.phiPn) }
                ColumnPmCurves(
                    aboutX = points, aboutY = points,
                    basis = "SBC 304: one curve for the section at the steel provided; this code's diagram does not split the axes"
                )
            }
            DesignCode.ACI -> {
                val points = ACIAdvancedColumn()
                    .generateInteractionDiagram(
                        columnType = ColumnType.Rectangular(widthMm, depthMm),
                        fcu = fcu, fy = fy, reinforcementArea = totalAs,
                        isSpiral = false, clearCover = coverMm
                    )
                    // ACI returns (phiPn, phiMn): axial first. The type fixes the order for the chart.
                    .map { PmCurvePoint(momentKnM = it.second, axialKn = it.first) }
                ColumnPmCurves(
                    aboutX = points, aboutY = points,
                    basis = "ACI 318: one curve for the section at the steel provided; this code's diagram does not split the axes"
                )
            }
            else -> ColumnPmCurves(basis = "no interaction diagram is built for this code")
        }
    }

    private fun ecp(
        fcu: Double,
        fy: Double,
        widthMm: Double,
        depthMm: Double,
        coverMm: Double,
        tieDiaMm: Double,
        barDiaMm: Double,
        barCount: Int
    ): ColumnPmCurves {
        val split = ColumnBarDistribution.of(widthMm, depthMm, coverMm, tieDiaMm, barDiaMm, barCount)
        val aboutX = split.aboutX
        val aboutY = split.aboutY
        if (!split.placed || aboutX == null || aboutY == null) {
            return ColumnPmCurves(
                basis = "the bars could not be placed on the section, so neither axis has a curve: " +
                    (split.reason ?: "no reason given")
            )
        }
        // The diagram is built from steel areas and axial load; it places no bars, so the cover does not reach this
        // engine. 40 mm is stated because the constructor requires a value, and the comment is the reason it cannot
        // change any number here.
        val engine = ECPColumn(coverMm = 40.0)
        // d' is left to the engine's own default rather than repeated here: the diagram the card draws is then the same
        // diagram the engine's capacity check reads, and a change to the inset moves both or neither.
        val x = engine.generateInteractionDiagram(
            fcu, fy, widthMm, depthMm, aboutX.twoLayerTotalMm2
        ).map { PmCurvePoint(momentKnM = it.first, axialKn = it.second) }
        val y = engine.generateInteractionDiagram(
            fcu, fy, depthMm, widthMm, aboutY.twoLayerTotalMm2
        ).map { PmCurvePoint(momentKnM = it.first, axialKn = it.second) }
        return ColumnPmCurves(
            aboutX = x, aboutY = y,
            basis = "ECP 203: each axis from the steel in its own extreme layers, at the section's own d'"
        )
    }
}
