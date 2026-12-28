package com.civileg.app.domain.calculations.column

import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

/**
 * The nominal axial-moment interaction of a circular section, by strain compatibility: one model, for every code that
 * asks the page for a circular column's capacity.
 *
 * Why this exists. The app has had a circular interaction diagram since the advanced page was written, and it is not a
 * circular section's diagram: the compression zone is a circular segment only while the block is shallower than the
 * radius, and past that it takes the whole circle, which overstates the concrete force for every neutral axis between
 * the radius and the diameter; the segment's centroid is not the segment's centroid; the moment is taken as an absolute
 * value; and the bar count is derived from the steel area rather than read from the bars that are actually placed. A
 * circle designed on that diagram is designed on a shape that is not a circle, which is the same defect the equal-area
 * square was, one level down.
 *
 * What this model is, and is not. It is the mechanics of the section and nothing else: the stress block over a circular
 * segment, the bars at the positions it is given, strain compatibility between them, and the resulting nominal P and M.
 * Every factor that belongs to a code is an input, because the codes disagree about them and none of them is this
 * object's to choose: the concrete stress the block is formed on (0.85 f'c on one code, 0.67 fcu / gamma_c on another),
 * the steel stress the bars may reach, the steel's modulus, the ultimate concrete strain, and beta1. A caller that has
 * not decided those has not decided its code's model, and this object will not decide it for them.
 *
 * Conventions. y is measured from the section's centre, positive towards the compression face, so the extreme
 * compression fibre is at +D/2 and a bar's distance from it is D/2 - y. [Point.axialKn] is compression positive.
 * [Point.momentKnM] carries the sign the equilibrium gives it; a circular section is symmetric about both axes, so the
 * magnitude is the capacity and the sign is only the direction the moment bends it.
 *
 * The compression zone. For a block of depth a on a circle of radius R, the segment's half-angle is
 * theta = acos(1 - a/R), its area is R^2 (theta - sin theta cos theta) and its centroid sits
 * (2/3) R^3 sin^3 theta / area above the centre. That single expression holds for every a from 0 to D, including past
 * the radius and up to the whole circle, which is why there is no second branch here: the branch is what was wrong.
 */
object CircularSectionPm {

    /** One longitudinal bar: its height above the section's centre, and its area. */
    data class Bar(val yMm: Double, val areaMm2: Double)

    /**
     * One point of the interaction diagram at a given neutral-axis depth, measured from the extreme compression fibre.
     */
    data class Point(
        val neutralAxisMm: Double,
        /** Nominal axial load, kN, compression positive. */
        val axialKn: Double,
        /** Nominal moment about the centroidal axis, kN.m. */
        val momentKnM: Double,
        /** The strain in the most stretched bar, positive tension. The caller's phi is a function of this. */
        val extremeTensionStrain: Double,
        /** The area of the compression zone at this depth, mm2. */
        val compressionAreaMm2: Double
    )

    /**
     * [barCount] bars evenly spaced on a ring at [coverToBarCentreMm] from the face, the first bar at [phaseRad] from the
     * horizontal axis. The ring's radius is D/2 less the cover to the bar's centre, so the caller passes the cover to
     * the centre of the bar, not the clear cover.
     */
    fun ringBars(
        diameterMm: Double,
        barCount: Int,
        coverToBarCentreMm: Double,
        barDiameterMm: Double,
        phaseRad: Double = 0.0
    ): List<Bar> {
        require(diameterMm > 0.0) { "a circular section needs a positive diameter, got " + diameterMm + " mm" }
        require(barCount > 0) { "a bar ring needs at least one bar, got " + barCount }
        val ringRadius = diameterMm / 2.0 - coverToBarCentreMm
        require(ringRadius > 0.0) {
            "a cover of " + coverToBarCentreMm + " mm to the bar centre leaves no room inside a " + diameterMm +
                " mm section for a bar ring"
        }
        val area = PI * barDiameterMm * barDiameterMm / 4.0
        return (0 until barCount).map { i ->
            Bar(yMm = ringRadius * sin(2.0 * PI * i / barCount + phaseRad), areaMm2 = area)
        }
    }

    /**
     * The ring's bar centres as (x, y) measured from the section's centre, in the order [ringBars] gives them, for the
     * callers that need the horizontal position too: a drawing places a bar at a point, not at a height.
     */
    fun ringCentres(
        diameterMm: Double,
        barCount: Int,
        coverToBarCentreMm: Double,
        phaseRad: Double = 0.0
    ): List<Pair<Double, Double>> {
        val radius = diameterMm / 2.0 - coverToBarCentreMm
        require(radius > 0.0) {
            "a cover of " + coverToBarCentreMm + " mm to the bar centre leaves no room inside a " + diameterMm +
                " mm section for a bar ring"
        }
        require(barCount > 0) { "a bar ring needs at least one bar, got " + barCount }
        return (0 until barCount).map { i ->
            val angle = 2.0 * PI * i / barCount + phaseRad
            (radius * cos(angle)) to (radius * sin(angle))
        }
    }

    /**
     * The ring in the form the column drawing and the capacity read: [ColumnBarPlacement.Placement] points in the
     * section's own axes, x across the width from the left face and y across the depth from the bottom one, so a bar at
     * the top of the ring is at y = D and one at the left is at x = 0.
     *
     * This is the circular entry point of the one placement rule. Until ColumnBarPlacement carries it - that patch
     * depends on the column lane's, which is rewriting that file - the ring is computed here, and that patch will call
     * this function rather than derive a second ring.
     */
    fun ringPlacement(
        diameterMm: Double,
        barCount: Int,
        coverToBarCentreMm: Double,
        phaseRad: Double = 0.0
    ): ColumnBarPlacement.Placement {
        val half = diameterMm / 2.0
        val points = ringCentres(diameterMm, barCount, coverToBarCentreMm, phaseRad)
            .map { (x, y) -> (half + x) to (half + y) }
        return ColumnBarPlacement.Placement(points = points, reason = null)
    }

    /**
     * The interaction point at [neutralAxisMm] from the extreme compression fibre.
     *
     * The concrete's contribution is the stress block over the circular segment, and each bar's is its area times the
     * stress its own strain gives, capped at the steel stress the caller allows. Nothing is averaged between bars and
     * nothing is assumed about where they are: a bar near the compression face is in compression at its own strain and a
     * bar near the tension face is in tension at its own, which is the whole reason a circle's diagram differs from a
     * square's.
     */
    fun point(
        diameterMm: Double,
        bars: List<Bar>,
        concreteStressMpa: Double,
        steelStressMpa: Double,
        steelModulusMpa: Double,
        ultimateConcreteStrain: Double,
        beta1: Double,
        neutralAxisMm: Double
    ): Point {
        require(diameterMm > 0.0) { "a circular section needs a positive diameter, got " + diameterMm + " mm" }
        require(neutralAxisMm > 0.0) { "a neutral axis depth must be positive, got " + neutralAxisMm + " mm" }
        require(beta1 > 0.0) { "beta1 must be positive, got " + beta1 }
        require(concreteStressMpa >= 0.0) { "the concrete stress in the block cannot be negative, got " + concreteStressMpa }
        val radius = diameterMm / 2.0
        val blockDepth = minOf(beta1 * neutralAxisMm, diameterMm)
        val segment = segment(diameterMm, blockDepth)
        val concreteForce = concreteStressMpa * segment.areaMm2
        var axial = concreteForce
        var moment = concreteForce * segment.centroidAboveCentreMm
        var extremeTension = Double.MAX_VALUE
        for (bar in bars) {
            val distanceFromCompressionFace = radius - bar.yMm
            val strain = ultimateConcreteStrain * (neutralAxisMm - distanceFromCompressionFace) / neutralAxisMm
            if (strain < extremeTension) extremeTension = strain
            val stress = (steelModulusMpa * strain).coerceIn(-steelStressMpa, steelStressMpa)
            val force = bar.areaMm2 * stress
            axial += force
            moment += force * bar.yMm
        }
        return Point(
            neutralAxisMm = neutralAxisMm,
            axialKn = axial / 1000.0,
            momentKnM = moment / 1.0e6,
            extremeTensionStrain = if (extremeTension == Double.MAX_VALUE) 0.0 else extremeTension,
            compressionAreaMm2 = segment.areaMm2
        )
    }

    /**
     * The points of the diagram at each of [neutralAxisDepthsMm], in the order given. A depth of zero or less is
     * dropped rather than answered: there is no section at a neutral axis of nothing.
     */
    fun curve(
        diameterMm: Double,
        bars: List<Bar>,
        concreteStressMpa: Double,
        steelStressMpa: Double,
        steelModulusMpa: Double,
        ultimateConcreteStrain: Double,
        beta1: Double,
        neutralAxisDepthsMm: List<Double>
    ): List<Point> = neutralAxisDepthsMm.filter { it > 0.0 }.map {
        point(
            diameterMm, bars, concreteStressMpa, steelStressMpa, steelModulusMpa,
            ultimateConcreteStrain, beta1, it
        )
    }

    /**
     * The design moment capacity at a given axial load: where the diagram crosses [axialKn], the moment there, and the
     * resistance factor the caller's code gives at that point's strain.
     *
     * The diagram is not single-valued in the other direction - a circle reaches the same axial load on its way up and
     * on its way down - so every crossing is evaluated and the largest design moment is the capacity, which is the upper
     * branch. [resistanceFactor] is the caller's: this object does not know whether its code factors a circle's moment
     * by a phi that depends on the extreme tension strain (the American codes) or by gamma factors folded into the
     * concrete and steel stresses (the Egyptian one), so the caller passes the function its own clause gives.
     *
     * Where the section cannot reach [axialKn] at all, the moment is null and [AtAxial.reason] says what the largest
     * axial load the model reached was: a capacity of nothing is not a capacity of zero, and a row that printed 0.00
     * would read as a section that carries no moment at that load rather than as a load the section never sees.
     */
    fun momentAtAxial(
        diameterMm: Double,
        bars: List<Bar>,
        concreteStressMpa: Double,
        steelStressMpa: Double,
        steelModulusMpa: Double,
        ultimateConcreteStrain: Double,
        beta1: Double,
        axialKn: Double,
        resistanceFactor: (Double) -> Double,
        neutralAxisDepthsMm: List<Double> = depthLadder(diameterMm)
    ): AtAxial {
        val points = curve(
            diameterMm, bars, concreteStressMpa, steelStressMpa, steelModulusMpa,
            ultimateConcreteStrain, beta1, neutralAxisDepthsMm
        )
        var best: AtAxial? = null
        for (i in 0 until points.size - 1) {
            val first = points[i]
            val second = points[i + 1]
            if (first.axialKn == second.axialKn) continue
            val low = minOf(first.axialKn, second.axialKn)
            val high = maxOf(first.axialKn, second.axialKn)
            if (axialKn < low || axialKn > high) continue
            val t = (axialKn - first.axialKn) / (second.axialKn - first.axialKn)
            val moment = first.momentKnM + t * (second.momentKnM - first.momentKnM)
            val strain = first.extremeTensionStrain + t * (second.extremeTensionStrain - first.extremeTensionStrain)
            val phi = resistanceFactor(strain)
            val design = phi * kotlin.math.abs(moment)
            val carried = best
            if (carried == null || design > carried.designMomentKnM) {
                best = AtAxial(
                    axialKn = axialKn,
                    designMomentKnM = design,
                    nominalMomentKnM = moment,
                    resistanceFactor = phi,
                    extremeTensionStrain = strain,
                    neutralAxisMm = first.neutralAxisMm + t * (second.neutralAxisMm - first.neutralAxisMm),
                    reason = null
                )
            }
        }
        val reached = points.maxOfOrNull { it.axialKn } ?: 0.0
        return best ?: AtAxial(
            axialKn = axialKn,
            designMomentKnM = 0.0,
            nominalMomentKnM = null,
            resistanceFactor = 0.0,
            extremeTensionStrain = 0.0,
            neutralAxisMm = 0.0,
            reason = "the section does not reach " + "%.1f".format(axialKn) + " kN in this model: the largest axial " +
                "load it reaches is " + "%.1f".format(reached) + " kN, so there is no moment to report at this load"
        )
    }

    /** The result of [momentAtAxial]: a moment, or the reason there is none. */
    data class AtAxial(
        val axialKn: Double,
        /** The design moment, kN.m: the nominal moment times the resistance factor. Zero when [nominalMomentKnM] is null. */
        val designMomentKnM: Double,
        /** The nominal moment at that load, or null when the load is not reachable. */
        val nominalMomentKnM: Double?,
        val resistanceFactor: Double,
        val extremeTensionStrain: Double,
        val neutralAxisMm: Double,
        /** Null when a moment was formed; the sentence that says why when one was not. */
        val reason: String?
    ) {
        val formed: Boolean get() = nominalMomentKnM != null
    }

    /**
     * The neutral-axis depths a diagram is sampled at, for a circle of [diameterMm]: forty depths from two per cent of
     * the diameter to three times it, spaced geometrically so the shallow depths where the moment changes fastest are
     * sampled as closely as the deep ones. The same ladder for every caller, so two places that ask this model for a
     * capacity cannot sample it differently and report two numbers for one section.
     */
    fun depthLadder(diameterMm: Double, steps: Int = 40): List<Double> {
        require(diameterMm > 0.0) { "a circular section needs a positive diameter, got " + diameterMm + " mm" }
        require(steps >= 2) { "a depth ladder needs at least two depths, got " + steps }
        val first = 0.02 * diameterMm
        val last = 3.0 * diameterMm
        val ratio = Math.pow(last / first, 1.0 / (steps - 1))
        return (0 until steps).map { first * Math.pow(ratio, it.toDouble()) }
    }

    /** A circular segment: its area, and how far its centroid sits above the centre of the circle. */
    private data class Segment(val areaMm2: Double, val centroidAboveCentreMm: Double)

    /**
     * The segment cut off by a chord [depthMm] below the top of the circle. One expression for every depth: at a depth
     * of nothing the area and the centroid are both zero, at half the diameter the centroid is 4R/3pi above the centre,
     * and at the full diameter the area is the whole circle and the centroid is back at the centre.
     */
    private fun segment(diameterMm: Double, depthMm: Double): Segment {
        if (depthMm <= 1e-9) return Segment(0.0, 0.0)
        val radius = diameterMm / 2.0
        val halfAngle = acos((1.0 - depthMm / radius).coerceIn(-1.0, 1.0))
        val area = radius * radius * (halfAngle - sin(halfAngle) * cos(halfAngle))
        if (area <= 1e-9) return Segment(0.0, 0.0)
        val centroid = (2.0 / 3.0) * radius.pow(3) * sin(halfAngle).pow(3) / area
        return Segment(area, centroid)
    }
}
