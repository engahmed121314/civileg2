package com.civileg.app.domain.calculations.ecp

/**
 * ECP 203-2025 clause 6-3-1-3 «توزيع الأحمال على الكمرات» and Table (6-6).
 *
 * Item أ gives the rule: a slab's load reaches a beam as the areas bounded by 45 degree bisector lines drawn from the
 * corners or along any axis, so the beam carries a triangular or trapezoidal line load whose peak intensity is w times
 * the 45 degree dimension x. Item ب lets that load be replaced by an equivalent uniform load - alpha (w x) when the
 * beam's bending moment is wanted, beta (w x) when its shear and reactions are wanted - provided the real load peaks at
 * midspan with the original intensity and is symmetric about midspan. alpha and beta are this table, keyed to L/2x.
 *
 * The argument is the beam span over the 45 degree dimension, not a panel aspect ratio, and the coefficient multiplies
 * w x, not the panel load times a panel dimension. A coefficient built for another argument and another multiplicand is
 * a different number and is not interchangeable with these.
 *
 * Nothing calls this yet: the resolver that turns a secondary beam into a load on the frame is held behind a product
 * decision on whether the frames page models a transverse frame at all.
 */
object EcpSlabDistribution {

    /** One printed row of Table 6-6: the argument L/2x, then the coefficient for bending and the one for shear. */
    data class Row(val argument: Double, val alpha: Double, val beta: Double)

    /** The argument range the table covers. Outside it nothing is interpolated and nothing is extrapolated. */
    const val MIN_ARGUMENT = 1.0
    const val MAX_ARGUMENT = 2.0

    /**
     * Table 6-6 as printed, in the order printed.
     *
     * Two cells sit off the smooth progression of their own column: beta's increments run +0.054, +0.028, +0.033,
     * +0.027 ... and alpha's +0.058, +0.044, +0.034, +0.027, +0.023 ... Both cells were read again glyph by glyph and
     * print as carried here, so the printed column is the authority for them and nothing in this file derives them.
     * The test pins both, so a future correction has to be a visible change rather than a quiet one.
     */
    val table66: List<Row> = listOf(
        Row(1.0, 0.667, 0.500),
        Row(1.1, 0.725, 0.554),
        Row(1.2, 0.769, 0.582),
        Row(1.3, 0.803, 0.615),
        Row(1.4, 0.830, 0.642),
        Row(1.5, 0.853, 0.667),
        Row(1.6, 0.870, 0.688),
        Row(1.7, 0.885, 0.706),
        Row(1.8, 0.897, 0.722),
        Row(1.9, 0.908, 0.737),
        Row(2.0, 0.917, 0.750)
    )

    /** A coefficient, or the refusal and the range it was refused against. */
    sealed class Coefficient {
        /** Interpolated linearly between the two printed rows that bracket the argument. */
        data class Value(val value: Double, val lower: Row, val upper: Row) : Coefficient()

        /**
         * The argument is outside the table. The page prints [minArgument] to [maxArgument] beside the refusal, so a
         * reader sees the range the table covers instead of being handed a silent extrapolation.
         */
        data class Refused(val argument: Double, val minArgument: Double, val maxArgument: Double) : Coefficient()
    }

    /** The table's argument for a beam of [spanM] whose 45 degree dimension is [xM]: L/2x. Null if either is not positive. */
    fun argument(spanM: Double, xM: Double): Double? {
        if (!spanM.isFinite() || !xM.isFinite() || spanM <= 0.0 || xM <= 0.0) return null
        return spanM / (2.0 * xM)
    }

    /** alpha for bending: the equivalent uniform load is alpha (w x). */
    fun alpha(argument: Double): Coefficient = interpolate(argument) { it.alpha }

    /** beta for shear and reactions: the equivalent uniform load is beta (w x). */
    fun beta(argument: Double): Coefficient = interpolate(argument) { it.beta }

    private fun interpolate(argument: Double, pick: (Row) -> Double): Coefficient {
        if (!argument.isFinite() || argument < MIN_ARGUMENT || argument > MAX_ARGUMENT) {
            return Coefficient.Refused(argument, MIN_ARGUMENT, MAX_ARGUMENT)
        }
        val upperIndex = table66.indexOfFirst { it.argument >= argument }
        if (upperIndex <= 0) {
            val row = table66.first()
            return Coefficient.Value(pick(row), row, row)
        }
        val upper = table66[upperIndex]
        val lower = table66[upperIndex - 1]
        if (upper.argument == argument) return Coefficient.Value(pick(upper), lower, upper)
        val t = (argument - lower.argument) / (upper.argument - lower.argument)
        val value = pick(lower) + t * (pick(upper) - pick(lower))
        return Coefficient.Value(value, lower, upper)
    }

    // ── The load a secondary beam collects, with no coefficient needed ────────────────────────────────────────────
    //
    // Every function below returns a CHARACTERISTIC value. The reference pages print these expressions with the load
    // factor already inside them (1.40 on the beam's own weight, 1.60 on the slab load); this app applies its factors
    // per combination instead, so baking a factor in here would apply it twice. The page's factored form is these
    // functions' results times the combination's factor, once.

    /**
     * A concrete beam's own weight per metre: gamma_b b t, from millimetres to kN/m. The reference prints this term as
     * gamma_b t 1.40 with the load factor included; the factor is not included here, see above.
     */
    fun beamSelfWeightKNm(
        beamWidthMm: Double,
        beamDepthMm: Double,
        gammaConcreteKNm3: Double = 25.0
    ): Double {
        if (beamWidthMm <= 0.0 || beamDepthMm <= 0.0) return 0.0
        return gammaConcreteKNm3 * (beamWidthMm / 1000.0) * (beamDepthMm / 1000.0)
    }

    /**
     * What one secondary beam carries per metre of itself: its own weight plus the slab share the distribution gives it.
     * The two are added at the same stage because both are characteristic and both are multiplied by the same
     * combination factor afterwards.
     */
    fun secondaryBeamLoadKNm(ownWeightKNm: Double, slabShareKNm: Double): Double = ownWeightKNm + slabShareKNm

    /**
     * The one-way share on an edge secondary beam: wu ls / 2 per metre.
     *
     * This agrees with clause 6-3-1-3 item أ rather than being taken from the reference page alone: the 45 degree
     * bisectors from the four corners put half the panel width on each of the two long edges.
     */
    fun oneWayEdgeShareKNm(wuKNm2: Double, shortSpanM: Double): Double = wuKNm2 * shortSpanM / 2.0

    /** The one-way share on an interior secondary beam: the full panel width wu ls, half arriving from each side. */
    fun oneWayInteriorShareKNm(wuKNm2: Double, shortSpanM: Double): Double = wuKNm2 * shortSpanM

    /** What one secondary beam delivers to the frame it frames into: R = w x spacing. */
    fun reactionKN(wKNm: Double, spacingM: Double): Double = wKNm * spacingM

    /**
     * The frame member's own distributed load from the slab it carries directly: (area / span) wu, with [areaM2] the
     * slab area tributary to that member and [spanM] its span.
     */
    fun slabOnFrameKNm(areaM2: Double, spanM: Double, wuKNm2: Double): Double {
        if (spanM <= 0.0 || !spanM.isFinite()) return 0.0
        return areaM2 / spanM * wuKNm2
    }
}
