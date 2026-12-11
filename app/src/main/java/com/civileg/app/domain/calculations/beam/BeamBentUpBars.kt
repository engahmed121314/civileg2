package com.civileg.app.domain.calculations.beam

import android.os.Parcelable
import com.civileg.app.domain.entities.DesignCode
import kotlinx.parcelize.Parcelize
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan
import kotlin.math.ceil

/**
 * Bent-up (cranked) bars of a simply supported beam under a uniform ultimate load, placed by code rules only.
 *
 * What the codes fix:
 *  - Shear value of a bent bar. ECP 203-2025 4-2-2-1-5: one bent location Vb = Asb fyd sin(a) (Eq 4-38);
 *    several locations Asb/(b s) = q_sub / [fyd (sin a + cos a)] (Eq 4-35), so Vb = Asb fyd (sin a + cos a) d / s;
 *    q_sub <= 0.24 sqrt(fcu/gc) (Eq 4-39). ACI 318 / SBC 304-CR-2018 22.5.10.6: one bar or one group bent at the same
 *    distance Vs = Av fy sin(a) (22.5.10.6.2), several at different distances Vs = Av fy (sin a + cos a) d / s
 *    (22.5.10.6.3 with 22.5.10.5.4); a >= 30 degrees (22.5.10.6.1). The ACI / SBC value is multiplied by phi = 0.75.
 *  - Spacing of bent locations not above d (ECP 4-2-2-1-6).
 *  - ECP 4-2-2-1-5 item z: every 45-degree line from mid-depth to the support face must cross a shear bar within
 *    the effective 0.75 of its inclined length.
 *  - Flexure. A bar may leave the bottom layer only past the point where the bars left are enough for the moment,
 *    by the larger of d and (0.3 d + 10 db) (ECP bent-bar anchorage); at least one third of the bottom bars stay straight into a
 *    simple support (ECP bent-bar anchorage, item a; SBC 304-CR-2018 9.7.3.8.1).
 *  - Anchorage: the bent bar is developed beyond the point where it crosses mid-depth (ECP bent-bar anchorage, Eq 4-66).
 *
 * The moment diagram the bends are placed against is the case's own: [MomentDiagram] carries the moment and the shear at
 * the support the bends are measured from, and the flexural cut-off is the point where M(x) on that diagram equals the
 * moment capacity of the bars left. A simply supported span uses M(x) = wLx/2 - wx^2/2, a fixed-fixed span
 * -wL^2/12 + wLx/2 - wx^2/2, a propped cantilever -wL^2/8 + 5wLx/8 - wx^2/2, and a cantilever -wL^2/2 + wLx - wx^2/2.
 *
 * What the codes do NOT fix, so these are app choices (stated on the result and in the report):
 *  - How the shear the concrete does not carry is divided between the bent bars and the stirrups. The code requires shear
 *    reinforcement and gives the value of an inclined bar; it does not say which of the two carries what. This app places
 *    the bent bars first, for the web shear V - Vc (the part the concrete does not carry) up to the code ceiling of
 *    inclined bars, and the engine then designs the stirrups for the balance, so the two are designed together and agree.
 *    None are placed when the concrete alone carries the shear.
 *  - Which ends of the span carry a bend: both ends of a simply supported or a fixed-fixed span (the end shear is the same
 *    at both), the fixed end only of a propped cantilever (5wL/8 against 3wL/8), and none for a cantilever, whose whole
 *    span is in hogging and whose top bars carry the moment.
 *  - Which end of the allowed range a bend takes. The bends are placed as close to the support as the incline allows
 *    (greedy from the support), never farther than the flexural cut-off allows.
 *  - The rise of the incline: centre of the bottom bar to centre of the top bar, h - 2 (cover + stirrup) - db.
 *  - Angle 45 degrees (the code special case of Eq 4-37), changeable to any angle from 30 to 90.
 *  - At least two bottom bars stay straight (the stirrup corners need them).
 *  - Positions are measured from the support axis; no support width is input.
 *  - The stirrup design is the engine's, and it is the arrangement the beam actually uses: the engine designs it for the
 *    balance and reports that on the result (Result.stirrupsReduced). This module only says what the bars carry.
 * No hook or bend allowance is in any length here.
 */
object BeamBentUpBars {

    enum class Status { DESIGNED, NONE_POSSIBLE, NOT_APPLICABLE }

    /** The support case the span is analysed as: it fixes the moment diagram the bends are placed against. */
    enum class SupportCase { SIMPLY_SUPPORTED, FIXED_FIXED, FIXED_HINGED, CANTILEVER }

    /** Which ends of the span carry a bent bar. */
    enum class BentEnds { BOTH, FIXED_ONLY, NONE }

    /**
     * The case's own moment diagram under the uniform load, measured from the support the bends are placed from:
     *
     *     M(x) = momentAtSupportKnM + shearAtSupportKn * x - wu * x^2 / 2      (kN.m, x in m from that support)
     *
     * sagging positive, so a hogging support moment is entered negative. [ends] says which ends of the span carry a bend.
     */
    data class MomentDiagram(
        val momentAtSupportKnM: Double,
        val shearAtSupportKn: Double,
        val ends: BentEnds
    ) {
        companion object {
            /**
             * The diagram of [case] from statics under the uniform ultimate load [wu] kN/m over [spanM] m, with the moment
             * and the shear at the support the bends are placed from (the fixed end, for a propped cantilever).
             */
            fun of(case: SupportCase, wu: Double, spanM: Double): MomentDiagram = when (case) {
                SupportCase.SIMPLY_SUPPORTED -> MomentDiagram(0.0, wu * spanM / 2.0, BentEnds.BOTH)
                SupportCase.FIXED_FIXED -> MomentDiagram(-wu * spanM * spanM / 12.0, wu * spanM / 2.0, BentEnds.BOTH)
                SupportCase.FIXED_HINGED -> MomentDiagram(-wu * spanM * spanM / 8.0, 5.0 * wu * spanM / 8.0, BentEnds.FIXED_ONLY)
                SupportCase.CANTILEVER -> MomentDiagram(-wu * spanM * spanM / 2.0, wu * spanM, BentEnds.NONE)
            }
        }
    }

    @Parcelize
    data class BentBar(
        /** 1 = nearest the support. */
        val index: Int,
        /** Distance of the start of the incline (leaves the bottom layer) from the support axis, mm. */
        val startMm: Double,
        /** Distance where the incline crosses mid-depth, mm. */
        val midDepthMm: Double,
        /** Distance where the incline reaches the top bar level, mm. */
        val endMm: Double,
        /** Farthest the bend may start from the support for the bars left to carry the moment, mm. */
        val latestStartForFlexureMm: Double
    ) : Parcelable

    @Parcelize
    data class Result(
        val status: Status = Status.NOT_APPLICABLE,
        /** Plain reason when no bent bar results; empty when designed. */
        val reason: String = "",
        val bentBars: List<BentBar> = emptyList(),
        val barDiaMm: Double = 0.0,
        val barAreaMm2: Double = 0.0,
        val angleDeg: Double = 45.0,
        val riseMm: Double = 0.0,
        val runMm: Double = 0.0,
        /** Spacing limit between bent locations used, mm. */
        val spacingLimitMm: Double = 0.0,
        /** Largest actual spacing between bent locations, 0 when there is one location. */
        val spacingUsedMm: Double = 0.0,
        /** Bars that stay straight into the support. */
        val straightBars: Int = 0,
        /** Shear carried by the bent bars at one support, kN (phi included for ACI / SBC). */
        val shearKn: Double = 0.0,
        val shearStressMpa: Double = 0.0,
        val shearCapKn: Double = 0.0,
        val capGoverned: Boolean = false,
        val formula: String = "",
        /** Development length of the bent bar, mm (Ld of the beam engine, top bar). */
        val anchorageRequiredMm: Double = 0.0,
        /** Length from the first mid-depth crossing back to the support axis, mm. */
        val anchorageToAxisMm: Double = 0.0,
        /** What must still be found past the support axis (bearing or a bend into the support), mm. */
        val anchorageBeyondAxisMm: Double = 0.0,
        /** Web shear the bars were placed for, kN: Vu - Vc, the part of the shear the concrete does not carry. Zero or less means the concrete alone carries it and the feature did not apply. */
        val shortfallKn: Double = 0.0,
        /** True when the engine designed the stirrups for less than the whole Vu because these bars carry part of it. */
        val stirrupsReduced: Boolean = false,
        /** Stirrup spacing the beam would use if the stirrups carried the whole Vu, mm; 0 when the engine passed none. */
        val stirrupSpacingFullDemandMm: Double = 0.0,
        /** Stirrup spacing the beam uses, mm; 0 when the engine passed none. */
        val stirrupSpacingUsedMm: Double = 0.0,
        /** Shear the stirrups carry at that section for the adopted spacing, kN, as the engine computed it. */
        val stirrupShearKn: Double = 0.0,
        /** Which ends of the span the bars are placed at. */
        val ends: BentEnds = BentEnds.BOTH,
        /** Moment at the support the bars are placed from on the case's diagram, kN.m, sagging positive. */
        val momentAtSupportKnM: Double = 0.0,
        /** Shear at that support, kN: what the bent bars are added against. */
        val shearAtSupportKn: Double = 0.0,
        val reference: String = ""
    ) : Parcelable

    data class Input(
        val code: DesignCode,
        val fcu: Double, val fy: Double,
        val b: Double, val h: Double, val d: Double,
        val cover: Double, val stirrupDia: Double,
        val barDia: Double, val bottomBars: Int,
        /** Ultimate uniform load, kN/m. */
        val wu: Double,
        /** Span, m. */
        val spanM: Double,
        /** The case's own moment diagram: the moment and the shear at the support the bends are placed from, and the ends that take a bend. */
        val diagram: MomentDiagram,
        /** Development length of the bar in tension, mm, from the beam engine of the code. */
        val developmentLengthMm: Double,
        /** Factored shear at the support the bends are placed from, kN: the demand the stirrups and the bent bars answer together. */
        val vuKn: Double,
        /** Shear the concrete carries at that section, kN, as the beam engine computed it. Passed in, never recomputed here, so this cannot disagree with the sheet about what the concrete carries; the web shear the bars are placed for is Vu - Vc. */
        val vcKn: Double,
        val angleDeg: Double = 45.0
    )

    private const val GAMMA_C = 1.5
    private const val GAMMA_S = 1.15
    private const val PHI_ACI = 0.75

    private fun fyd(code: DesignCode, fy: Double) =
        if (code == DesignCode.ECP) minOf(fy, 420.0) / GAMMA_S else minOf(fy, 420.0)

    /** Moment of resistance of [bars] bars, kN.m: the engine's own rectangular-block capacity (see CalculatorEngine.capacityOf). */
    internal fun momentCapacityKnM(i: Input, bars: Int): Double {
        val ast = bars * PI / 4.0 * i.barDia * i.barDia
        return if (i.code == DesignCode.ECP) {
            val fs = i.fy / GAMMA_S
            val a = ast * fs / (0.67 * i.fcu / GAMMA_C * i.b)
            ast * fs * (i.d - a / 2.0).coerceAtLeast(0.1 * i.d) / 1e6
        } else {
            val a = ast * i.fy / (0.85 * 0.8 * i.fcu * i.b)
            0.9 * ast * i.fy * (i.d - a / 2.0).coerceAtLeast(0.1 * i.d) / 1e6
        }
    }

    /**
     * Distance from the support axis, m, at which M(x) on [diagram] reaches [mcap] kN.m; the bars that give [mcap] are
     * enough from this point to the support. At the point of maximum sagging moment, [MomentDiagram.shearAtSupportKn] / [wu],
     * when [mcap] covers that moment (L/2 for a simply supported or a fixed-fixed span, 5L/8 for a propped cantilever).
     */
    internal fun cutoffDistanceM(diagram: MomentDiagram, wu: Double, mcap: Double): Double {
        val disc = diagram.shearAtSupportKn * diagram.shearAtSupportKn - 2.0 * wu * (mcap - diagram.momentAtSupportKnM)
        return if (disc <= 0.0) diagram.shearAtSupportKn / wu else (diagram.shearAtSupportKn - sqrt(disc)) / wu
    }

    /** The simply supported cut-off, M(x) = R x - w x^2 / 2 with R = w L / 2. */
    internal fun cutoffDistanceM(wu: Double, spanM: Double, mcap: Double): Double =
        cutoffDistanceM(MomentDiagram.of(SupportCase.SIMPLY_SUPPORTED, wu, spanM), wu, mcap)

    fun notApplicable(reason: String) = Result(status = Status.NOT_APPLICABLE, reason = reason)

    /** The same refusal with the case's diagram on it, for a caller that refuses after the diagram was built. */
    fun notApplicable(reason: String, diagram: MomentDiagram) =
        Result(status = Status.NOT_APPLICABLE, reason = reason).carrying(diagram)

    /**
     * The same result with the diagram it was decided on: a refusal or a no-bar result is read by the drawing and by the
     * export, which take the moment and the shear off it, so it must not come back with a zero diagram.
     */
    private fun Result.carrying(d: MomentDiagram) = copy(
        ends = d.ends, momentAtSupportKnM = d.momentAtSupportKnM, shearAtSupportKn = d.shearAtSupportKn
    )

    fun design(i: Input): Result {
        val ref = if (i.code == DesignCode.ECP)
            "ECP 203-2025 4-2-2-1-4-1, 4-2-2-1-5 (Eq 4-35 to 4-39), 4-2-2-1-6, bent-bar anchorage"
        else
            (if (i.code == DesignCode.SBC) "SBC 304-CR-2018" else "ACI 318") + " 22.5.10.6, 9.7.6.2, 9.7.3.8.1"
        // The case decides before anything else does: a cantilever is in hogging over its whole length, so no bottom bar
        // is ever released from a sagging moment and the top bars carry the moment. There is nothing here to bend up
        // against, whatever the bar count or the load.
        if (i.diagram.ends == BentEnds.NONE) return notApplicable(
            "Cantilever: the span is in hogging over its whole length, so no bottom bar is released from a sagging moment; the top bars carry the cantilever moment."
        ).carrying(i.diagram)
        if (i.angleDeg < 30.0 || i.angleDeg > 90.0) return notApplicable("Bend angle must be 30 to 90 degrees.").carrying(i.diagram)
        if (i.bottomBars < 3) return Result(Status.NONE_POSSIBLE, "Fewer than 3 bottom bars: at least 2 stay straight and one third stay into the support, so no bar is free to bend.", reference = ref).carrying(i.diagram)
        if (i.wu <= 0.0 || i.spanM <= 0.0) return notApplicable("No uniform load to place the bends against.").carrying(i.diagram)
        // The split: the concrete carries Vc, and the web shear Vu - Vc is what the stirrups and the bent bars answer
        // together. The bars are placed first, up to the code ceiling for inclined bars, and the engine then designs the
        // stirrups for the balance. Designing the stirrups for the whole Vu first makes their shortfall zero by
        // construction, so no bent bar could ever be placed; the two are one design here.
        val webShearKn = i.vuKn - i.vcKn
        if (webShearKn <= 0.0) return Result(
            Status.NOT_APPLICABLE,
            "The concrete alone carries the shear at the support (Vu %.1f kN against Vc %.1f kN), so no bent bar is added.".format(i.vuKn, i.vcKn),
            shortfallKn = webShearKn, reference = ref
        ).carrying(i.diagram)

        val n = i.bottomBars
        val straightMin = max(ceil(n / 3.0).toInt(), 2)
        val maxBent = n - straightMin
        if (maxBent < 1) return Result(Status.NONE_POSSIBLE, "No bottom bar is free to bend.", straightBars = n, reference = ref).carrying(i.diagram)

        val alpha = Math.toRadians(i.angleDeg)
        val rise = i.h - 2.0 * (i.cover + i.stirrupDia) - i.barDia
        if (rise <= 0.0) return Result(Status.NONE_POSSIBLE, "Section too shallow for an inclined bar.", reference = ref).carrying(i.diagram)
        val run = rise / tan(alpha)
        val ext = max(i.d, 0.3 * i.d + 10.0 * i.barDia)
        // Spacing between bent locations: d; at 45 degrees also the effective-length test of item z (0.75 of the incline, i.e. 0.75 rise along the axis).
        val gap = if (i.angleDeg == 45.0) min(i.d, 0.75 * rise) else i.d
        val firstLimit = i.d
        // The zone this support's bends belong to ends at the point of maximum sagging moment on the case's diagram:
        // L/2 for a simply supported or a fixed-fixed span, 5L/8 for a propped cantilever.
        val zoneEndMm = i.diagram.shearAtSupportKn / i.wu * 1000.0

        // Farthest crossing of mid-depth allowed by flexure for the bar whose removal leaves [left] bars, on the case's own diagram.
        fun latestMid(left: Int): Double =
            cutoffDistanceM(i.diagram, i.wu, momentCapacityKnM(i, left)) * 1000.0 - ext - run / 2.0

        fun place(count: Int): List<Double>? {
            val mids = ArrayList<Double>()
            for (j in 1..count) {
                val left = n - count + j - 1
                val x = min(if (j == 1) firstLimit else mids.last() + gap, latestMid(left))
                if (j == 1 && x < run / 2.0) return null
                if (j > 1 && (x - mids.last() > gap + 1e-9 || x < mids.last())) return null
                if (x > zoneEndMm) return null
                mids.add(x)
            }
            return mids
        }
        val area0 = PI / 4.0 * i.barDia * i.barDia
        val fyd0 = fyd(i.code, i.fy)
        val phi0 = if (i.code == DesignCode.ECP) 1.0 else PHI_ACI
        fun rawKn(mids: List<Double>): Double {
            val sa = sin(alpha)
            if (mids.size == 1) return phi0 * area0 * fyd0 * sa / 1000.0
            val sp = mids.zipWithNext { p, q -> q - p }.maxOrNull() ?: return 0.0
            return if (sp <= 0.0) 0.0 else phi0 * area0 * fyd0 * (sa + cos(alpha)) * i.d / sp / 1000.0
        }
        // Bend only as many bars as the web shear needs, and never more than the code ceiling of inclined bars allows:
        // the fewest that cover Vu - Vc, and the loop stops at the count that reaches the ceiling, because another bar
        // at the same spacing adds no shear once the ceiling governs.
        val targetKn = webShearKn
        var chosenMids: List<Double>? = null
        var carriedKn = -1.0
        for (count in 1..maxBent) {
            val m = place(count) ?: continue
            val kn = rawKn(m)
            if (carriedKn >= 0.0 && kn <= carriedKn + 1e-9) break
            chosenMids = m
            carriedKn = kn
            if (kn >= targetKn) break
        }
        val chosen: List<BentBar> = chosenMids?.let { mids ->
            val count = mids.size
            mids.mapIndexed { idx, x ->
                val left = n - count + (idx + 1) - 1
                BentBar(idx + 1, x + run / 2.0, x, x - run / 2.0, latestMid(left) + run / 2.0)
            }
        } ?: emptyList()
        val area = PI / 4.0 * i.barDia * i.barDia
        if (chosen.isEmpty()) {
            return Result(
                Status.NONE_POSSIBLE,
                "No bar can be bent: the bars left would not carry the moment where the incline would have to start, or the incline would pass the support axis.",
                barDiaMm = i.barDia, barAreaMm2 = area, angleDeg = i.angleDeg, riseMm = rise, runMm = run,
                spacingLimitMm = gap, straightBars = n, reference = ref, shortfallKn = webShearKn
            ).carrying(i.diagram)
        }

        val fyd = fyd(i.code, i.fy)
        val sinA = sin(alpha)
        val cosA = cos(alpha)
        val spacings = chosen.zipWithNext { a, c -> c.midDepthMm - a.midDepthMm }
        val sUsed = spacings.maxOrNull() ?: 0.0
        val phi = if (i.code == DesignCode.ECP) 1.0 else PHI_ACI
        val vSingle = area * fyd * sinA / 1000.0
        val vMulti = if (sUsed > 0.0) area * fyd * (sinA + cosA) * i.d / sUsed / 1000.0 else 0.0
        val vRaw = phi * (if (chosen.size == 1) vSingle else vMulti)
        val capStress = if (i.code == DesignCode.ECP) 0.24 * sqrt(i.fcu / GAMMA_C) else phi * 0.25 * sqrt(0.8 * i.fcu)
        val capKn = capStress * i.b * i.d / 1000.0
        val v = min(vRaw, capKn)
        val formula = if (i.code == DesignCode.ECP) {
            if (chosen.size == 1) "Vb = Asb fyd sin a (Eq 4-38), Asb = %.0f mm2, fyd = %.1f MPa, a = %.0f deg".format(area, fyd, i.angleDeg)
            else "Vb = Asb fyd (sin a + cos a) d / s (Eq 4-35), s = %.0f mm; q_sub <= 0.24 sqrt(fcu/gc) (Eq 4-39)".format(sUsed)
        } else {
            if (chosen.size == 1) "phi Vs = phi Av fy sin a (22.5.10.6.2), Av = %.0f mm2, a = %.0f deg".format(area, i.angleDeg)
            else "phi Vs = phi Av fy (sin a + cos a) d / s (22.5.10.6.3), s = %.0f mm".format(sUsed)
        }
        val anchToAxis = chosen.first().midDepthMm
        return Result(
            status = Status.DESIGNED, bentBars = chosen,
            barDiaMm = i.barDia, barAreaMm2 = area, angleDeg = i.angleDeg, riseMm = rise, runMm = run,
            spacingLimitMm = gap, spacingUsedMm = sUsed, straightBars = n - chosen.size,
            shearKn = v, shearStressMpa = v * 1000.0 / (i.b * i.d), shearCapKn = capKn, capGoverned = vRaw > capKn,
            formula = formula,
            anchorageRequiredMm = i.developmentLengthMm, anchorageToAxisMm = anchToAxis,
            anchorageBeyondAxisMm = max(0.0, i.developmentLengthMm - anchToAxis),
            shortfallKn = webShearKn,
            ends = i.diagram.ends, momentAtSupportKnM = i.diagram.momentAtSupportKnM, shearAtSupportKn = i.diagram.shearAtSupportKn,
            reference = ref
        )
    }
}
