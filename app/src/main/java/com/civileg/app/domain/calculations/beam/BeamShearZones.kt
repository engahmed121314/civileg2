package com.civileg.app.domain.calculations.beam

import com.civileg.app.domain.entities.DesignCode
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * The stirrup spacing as it changes along the span, computed from the shear diagram the case already has.
 *
 * The clause this is cut from, read on the printed ECP 203/2025 pages: figure 4-9 draws the shear demand falling
 * along the span and the required web reinforcement as a region near each support, and the end of clause
 * 4-2-2-1-4 says figure 4-9 shows the regions that require web reinforcement, with the minimum-ratio clause
 * 4-2-2-1-6 governing the other regions. Clause 4-2-2-1-3-1 designs a member on the concrete alone where the
 * demand does not exceed q_cu(uncracked) of Eq [4-29], and clause 4-2-2-1-6(w) caps the longitudinal spacing of
 * vertical stirrups at 200 mm along the axis.
 *
 * The demand: the beam page carries a uniform load and a prismatic member, so dV/dx is -wu for every case it can
 * form and the shear at a distance x from the face the design shear was taken at is vu - wu*x. The magnitude is
 * used, because a propped cantilever's diagram crosses zero inside the span and rises again to the other end: the
 * magnitude falls, crosses, and rises, and a rule written as "falling" would be wrong there.
 *
 * What this does not do: it does not take the reduced minimum of Eq [4-41]. That equation scales the minimum by
 * q_u/q_cu(uncracked) below the concrete-only level, and whether the floors of clause 4-2-2-1-6(a) still bind a
 * reduced value has not been read. The full minimum of Eq [4-40] with those floors is used instead, so the
 * concrete-only length gets at least the web steel the rest of the engine gives it.
 *
 * ACI 318M-14 and SBC 304-CR-18 return no zones: the region rule for those codes has not been read here, so the
 * one spacing the engine designs for the whole span stands rather than being divided on an assumption.
 */
object BeamShearZones {

    /** The engine's gamma_c on the concrete terms. */
    private const val GAMMA_C = 1.5

    /**
     * The ceiling on the longitudinal spacing of vertical stirrups: clause 4-2-2-1-6(w) puts it at 200 mm along the
     * member axis, and the beam engine carries the same number in ECPBeam.getMaxShearSpacing().
     *
     * It is a constant and not a function of the effective depth, which matters before reading a zone table: on an
     * ordinary beam the minimum web reinforcement and the designed spacing can both land on this same number, and
     * then the spacing alone cannot say which of the two a length carries. The lengths below carry whether the
     * concrete alone carries them rather than inferring it from the spacing, and [Situation.DESIGNED_EQUALS_MINIMUM]
     * is the case where the two coincide.
     */
    private const val MAX_SPACING_MM = 200.0

    /**
     * Which situation the computed zones are in. The unit test pins this, and the engine turns it into the words the
     * page prints, so the sentence on the page and the arithmetic it describes are decided in one place.
     */
    enum class Situation {
        /** No zones: the code's region rule has not been read here, or the case was entered by hand. */
        NONE,
        /** One spacing over the whole span, because the concrete alone carries every section. */
        MINIMUM_THROUGHOUT,
        /** A length inside the span at the minimum, the lengths outside it at the designed spacing. */
        MINIMUM_MIDDLE,
        /**
         * One spacing over the whole span because the designed spacing and the minimum web reinforcement are the same
         * number: the demand does cross the concrete-only level, but both spacings land on the ceiling above, so the
         * schedule cannot draw two regions. Distinct from [MINIMUM_THROUGHOUT], which says the concrete alone carries
         * every section, and from [ONE_SPACING], which says the demand never falls to that level.
         */
        DESIGNED_EQUALS_MINIMUM,
        /** One spacing over the whole span, because the demand stays above the concrete-only level everywhere. */
        ONE_SPACING
    }

    data class Input(
        val code: DesignCode,
        val fcu: Double,
        val fy: Double,
        val bMm: Double,
        val dMm: Double,
        val spanM: Double,
        /** The factored uniform load the case carries, kN/m: the shear changes by this much per metre. */
        val wuKnPerM: Double,
        /** The design shear at the face it was taken at, kN, signed as the diagram runs. */
        val vuKn: Double,
        val stirrupDiaMm: Double,
        val legs: Int,
        /** The spacing the engine adopted for the face demand, mm: the ceiling for every zone here. */
        val adoptedSpacingMm: Double
    )

    /**
     * One length of the span at one spacing. A plain value with no Android type in it, so the arithmetic can be
     * tested on its own; the engine maps these onto StirrupZone for the result.
     */
    data class Zone(
        val name: String,
        val startMm: Double,
        val endMm: Double,
        val spacingMm: Double,
        val numLegs: Int,
        val diameterMm: Int,
        /** True where the concrete alone carries this length, so the spacing is the minimum web reinforcement. */
        val isMinimum: Boolean,
        val description: String
    )

    data class Result(
        /** Ascending along the span from the face the design shear was taken at, in mm from that face. */
        val zones: List<Zone>,
        /** kN: the shear at which the concrete alone is enough, Eq [4-29]. */
        val concreteOnlyKn: Double,
        /** mm from that face where the demand magnitude falls to [concreteOnlyKn], ascending. */
        val boundariesMm: List<Double>,
        /** Which of the situations the note on the page reports. */
        val situation: Situation = Situation.NONE
    )

    fun alongSpan(input: Input): Result {
        val none = Result(emptyList(), 0.0, emptyList())
        if (input.code != DesignCode.ECP) return none
        if (input.bMm <= 0.0 || input.dMm <= 0.0 || input.spanM <= 0.0) return none
        if (input.wuKnPerM <= 0.0 || input.vuKn <= 0.0) return none
        if (input.stirrupDiaMm <= 0.0 || input.legs < 2) return none

        val spanMm = input.spanM * 1000.0
        val wuPerMm = input.wuKnPerM / 1000.0
        // Eq [4-29], q_cu(uncracked) = 0.16 sqrt(fcu/gamma_c), as the shear force it corresponds to.
        val concreteOnlyKn = 0.16 * sqrt(input.fcu / GAMMA_C) * input.bMm * input.dMm / 1000.0

        // The minimum web reinforcement: Eq [4-40] with the floors of clause 4-2-2-1-6(a), including 5D8/m.
        val stirrupArea = input.legs * PI * input.stirrupDiaMm * input.stirrupDiaMm / 4.0
        val muMin = maxOf(0.4 / input.fy, if (input.fy <= 280.0) 0.0015 else 0.0010)
        val fiveEightPerMetre = 5.0 * PI * 8.0 * 8.0 / 4.0
        val minSteelPerMetre = maxOf(muMin * input.bMm * 1000.0, fiveEightPerMetre)
        // No lower bound on either: the clause puts a ceiling on the spacing and no floor, and the 50 mm floor that
        // used to be here had no source. It was not neutral either - where the demand asks for a spacing below it, the
        // floor raised the spacing, which delivers less steel than the demand requires while printing a spacing that
        // reads as designed.
        val minimumSpacingMm = (stirrupArea * 1000.0 / minSteelPerMetre).coerceAtMost(MAX_SPACING_MM)
        val designSpacingMm = input.adoptedSpacingMm.coerceAtMost(MAX_SPACING_MM)

        // Where the demand magnitude reaches the concrete-only level. Two roots when the diagram crosses zero
        // inside the span; a root outside the span is not a boundary.
        val cuts = mutableListOf(0.0, spanMm)
        val roots = doubleArrayOf(
            (input.vuKn - concreteOnlyKn) / wuPerMm,
            (input.vuKn + concreteOnlyKn) / wuPerMm
        )
        roots.forEach { x -> if (x > 1e-6 && x < spanMm - 1e-6) cuts.add(x) }
        cuts.sort()

        // One spacing per length between the cuts: the designed one where the demand is above the concrete-only
        // level, the minimum where it is not. Whether the concrete alone carries the length is decided here, from the
        // demand, and carried with the length: it is not the same question as whether the two spacings coincide.
        data class Length(val fromMm: Double, val toMm: Double, val spacingMm: Double, val concreteAlone: Boolean)
        val lengths = cuts.zipWithNext().map { (from, to) ->
            val demand = abs(input.vuKn - wuPerMm * 0.5 * (from + to))
            val concreteAlone = demand <= concreteOnlyKn
            Length(from, to, if (concreteAlone) minimumSpacingMm else designSpacingMm, concreteAlone)
        }

        // Lengths that end up with the same spacing are one zone: a beam whose designed spacing is the minimum has
        // one zone, and so does a beam the concrete alone carries. A merged zone says the concrete alone carries it
        // only where every length inside it did, so a merge can lose the flag and never gain it.
        val merged = mutableListOf<Length>()
        lengths.forEach { length ->
            val last = merged.lastOrNull()
            if (last != null && abs(last.spacingMm - length.spacingMm) < 1e-9) {
                merged[merged.size - 1] =
                    Length(last.fromMm, length.toMm, last.spacingMm, last.concreteAlone && length.concreteAlone)
            } else {
                merged.add(length)
            }
        }

        val zones = merged.mapIndexed { index, length ->
            Zone(
                name = if (merged.size == 1) "Full span" else "Zone ${index + 1}",
                startMm = length.fromMm,
                endMm = length.toMm,
                spacingMm = length.spacingMm,
                numLegs = input.legs,
                diameterMm = input.stirrupDiaMm.toInt(),
                isMinimum = length.concreteAlone,
                description = "${input.legs}-leg ${input.stirrupDiaMm.toInt()} mm @ ${length.spacingMm} mm" +
                    (if (length.concreteAlone) " (minimum web reinforcement: the concrete alone carries this length)" else "")
            )
        }

        val boundaries = cuts.filter { it > 1e-6 && it < spanMm - 1e-6 }
        val situation = when {
            boundaries.isEmpty() ->
                if (input.vuKn <= concreteOnlyKn) Situation.MINIMUM_THROUGHOUT else Situation.ONE_SPACING
            // The demand does cross, but the two spacings are one number, so the schedule has one zone and no note may
            // describe two regions it does not draw.
            merged.size == 1 -> Situation.DESIGNED_EQUALS_MINIMUM
            else -> Situation.MINIMUM_MIDDLE
        }
        return Result(zones, concreteOnlyKn, boundaries, situation)
    }
}
