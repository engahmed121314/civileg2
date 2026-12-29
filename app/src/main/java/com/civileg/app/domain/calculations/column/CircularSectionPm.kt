package com.civileg.app.domain.calculations.column

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The P-M interaction of a CIRCULAR column, from the section itself: the concrete as the circle it is, the bars on the
 * ring they actually sit on, and strain compatibility through the depth.
 *
 * Why this exists. Every other route in the app forms a circular column's capacity on a square stand-in - the square of
 * equal area (side D root(pi)/2), or worse a square of side D - and both overstate it. A square's bars sit at four
 * extreme corners with the full depth as their lever arm; a circle's sit on a ring, where the bars near the bending axis
 * contribute almost nothing and the average lever arm is shorter; and the circle's compression block is narrower than a
 * square's at the same depth. The error runs one way and grows as the steel matters more, which is the wrong way for an
 * error to run: on a 400 mm circle with 8 Dia 16 at fcu 30 and fy 420 the equal-area square reads 29 per cent above the
 * ring and a square of side D reads 49 per cent above it. A square that carries more moment than the circle at the same
 * steel does not fail safe.
 *
 * The mechanics are the ones the rectangular diagram in ECPColumn.generateInteractionDiagram already uses, so the two
 * shapes are answered by one set of them: a rectangular stress block of depth a = beta1 c at the design concrete stress,
 * steel strain from the same linear distribution with the same ultimate strain, steel stress capped at the design yield,
 * and the concrete stress deducted where a bar sits inside the block. Only the geometry differs: the block is integrated
 * across the circle's width, and the bars are placed on the ring.
 *
 * The numbers in CircularSectionPmTest come from a strain-compatibility model of exactly these mechanics validated
 * against the app's own rectangular diagram before it was applied to the circle (400 x 400, Ast 1600: 126.66 kN.m at
 * Pu 1838.47, 72.77 at 2266.36, 7.28 at 2658.40, 2717.63 kN at pure compression - all reproduced), so the test holds
 * this class to an independent answer rather than to its own output.
 */
object CircularSectionPm {

    /** One bar on the ring, in the section's own axes: x across, y up, both from the centre, mm. */
    data class Bar(val xMm: Double, val yMm: Double, val areaMm2: Double)

    /** One sampled point of the interaction curve. [axialKn] is compression positive, [momentKnM] is a magnitude. */
    data class Point(
        val momentKnM: Double,
        val axialKn: Double,
        val neutralAxisMm: Double,
        val extremeTensionStrain: Double
    )

    /**
     * The capacity at one axial load.
     *
     * [formed] is derived from [nominalMomentKnM] rather than passed: a caller that builds a not-formed result cannot
     * report a moment with it, and a formed one always has the nominal moment the design value was taken from.
     */
    data class AtAxial(
        val axialKn: Double,
        val designMomentKnM: Double,
        val nominalMomentKnM: Double?,
        val resistanceFactor: Double,
        val extremeTensionStrain: Double,
        val neutralAxisMm: Double,
        val reason: String = ""
    ) {
        val formed: Boolean get() = nominalMomentKnM != null
    }

    /**
     * The bars of a circular column, evenly spaced on the ring their cover puts them on.
     *
     * Refuses rather than places a ring that does not exist: a negative radius, or bars that do not fit on the ring
     * without touching, is a count that cannot be built, and a capacity formed on it would be a number for a section
     * nobody can detail.
     */
    fun ringBars(diameterMm: Double, barCount: Int, coverToBarCentreMm: Double, barDiameterMm: Double): List<Bar> {
        // The refusal is a value, not an exception: this function is called from the engine that turns a model outcome
        // into a page result, and a throw there escapes the design and leaves the page with nothing to say. It returns
        // no bars and the reason is read from [ringRefusal], which is the same sentence [ringPlacement] throws with.
        if (ringRefusal(diameterMm, barCount, coverToBarCentreMm, barDiameterMm) != null) return emptyList()
        val radiusMm = diameterMm / 2.0 - coverToBarCentreMm
        val areaMm2 = PI * barDiameterMm * barDiameterMm / 4.0
        return (0 until barCount).map { k ->
            val angle = 2.0 * PI * k / barCount
            Bar(radiusMm * cos(angle), radiusMm * sin(angle), areaMm2)
        }
    }

    /**
     * The same ring without the areas, for a caller that only needs to know whether the bars fit. Throws with the reason
     * when they do not; a caller walking a bar count up uses that as the end of the walk. The bar diameter is optional
     * because a caller that has not chosen one yet still needs the ring's radius checked.
     */
    /**
     * Why this ring cannot be placed, or null when it can. The one reader of [ringPlacement]'s refusal for callers that
     * must not take an exception: the message is the same sentence, so there is one wording and no second one.
     */
    fun ringRefusal(diameterMm: Double, barCount: Int, coverToBarCentreMm: Double, barDiameterMm: Double): String? =
        try {
            ringPlacement(diameterMm, barCount, coverToBarCentreMm, barDiameterMm)
            null
        } catch (e: IllegalArgumentException) {
            e.message ?: "the bars do not fit on the ring this cover puts them on"
        }

    fun ringPlacement(
        diameterMm: Double,
        barCount: Int,
        coverToBarCentreMm: Double,
        barDiameterMm: Double? = null
    ): List<Pair<Double, Double>> {
        require(diameterMm > 0.0) { "a circular section needs a diameter, and $diameterMm mm is not one" }
        require(barCount >= 3) { "a ring needs at least three bars, and $barCount were asked for" }
        val radiusMm = diameterMm / 2.0 - coverToBarCentreMm
        require(radiusMm > 0.0) {
            "a cover of $coverToBarCentreMm mm to the bar centre leaves no ring inside a $diameterMm mm circle"
        }
        val chordMm = 2.0 * radiusMm * sin(PI / barCount)
        require(chordMm > 0.0) { "$barCount bars do not fit on a ring of radius $radiusMm mm" }
        if (barDiameterMm != null) {
            require(chordMm >= barDiameterMm) {
                "$barCount bars of Dia $barDiameterMm mm need %.1f mm of ring between centres and have %.1f mm"
                    .format(barDiameterMm, chordMm)
            }
        }
        return (0 until barCount).map { k ->
            val angle = 2.0 * PI * k / barCount
            radiusMm * cos(angle) to radiusMm * sin(angle)
        }
    }

    /**
     * The neutral-axis depths the curve is sampled at: from a shallow axis, where the section is nearly all in tension,
     * to twice the diameter, where the whole section is in compression.
     */
    fun depthLadder(diameterMm: Double): List<Double> {
        require(diameterMm > 0.0) { "a circular section needs a diameter, and $diameterMm mm is not one" }
        return (1..40).map { i -> diameterMm * 0.05 * i }
    }

    /**
     * One section at one neutral-axis depth: the compression block integrated across the circle's width, plus the bars
     * at their own strain. Null when the arithmetic produced a non-finite number.
     */
    fun pointAt(
        diameterMm: Double,
        bars: List<Bar>,
        concreteStressMpa: Double,
        steelStressMpa: Double,
        steelModulusMpa: Double,
        ultimateConcreteStrain: Double,
        beta1: Double,
        neutralAxisMm: Double,
        strips: Int = 200
    ): Point? {
        if (neutralAxisMm <= 0.0) return null
        val r = diameterMm / 2.0
        val a = minOf(beta1 * neutralAxisMm, diameterMm)
        val yTop = r
        val yBottom = r - a
        var concreteN = 0.0
        var concreteMomentNmm = 0.0
        val dy = (yTop - yBottom) / strips
        for (s in 0 until strips) {
            val y = yBottom + (s + 0.5) * dy
            if (abs(y) > r) continue
            val widthMm = 2.0 * sqrt(maxOf(0.0, r * r - y * y))
            val forceN = concreteStressMpa * widthMm * dy
            concreteN += forceN
            concreteMomentNmm += forceN * y
        }
        var steelN = 0.0
        var steelMomentNmm = 0.0
        var extremeTensionStrain = 0.0
        for (bar in bars) {
            val depthFromTopMm = r - bar.yMm
            val strain = ultimateConcreteStrain * (neutralAxisMm - depthFromTopMm) / neutralAxisMm
            extremeTensionStrain = minOf(extremeTensionStrain, strain)
            val stressMpa = if (strain >= 0.0) minOf(strain * steelModulusMpa, steelStressMpa)
            else maxOf(strain * steelModulusMpa, -steelStressMpa)
            // A bar inside the block displaces concrete the block has already been counted for.
            val displacedMpa = if (depthFromTopMm >= yBottom) concreteStressMpa else 0.0
            val forceN = bar.areaMm2 * (stressMpa - displacedMpa)
            steelN += forceN
            steelMomentNmm += forceN * bar.yMm
        }
        val axialKn = (concreteN + steelN) / 1000.0
        val momentKnM = abs(concreteMomentNmm + steelMomentNmm) / 1e6
        if (!axialKn.isFinite() || !momentKnM.isFinite()) return null
        return Point(momentKnM, axialKn, neutralAxisMm, extremeTensionStrain)
    }

    /** The whole curve, ordered by axial load so a consecutive pair is one bracket of any demand. */
    fun curve(
        diameterMm: Double,
        bars: List<Bar>,
        concreteStressMpa: Double,
        steelStressMpa: Double,
        steelModulusMpa: Double,
        ultimateConcreteStrain: Double,
        beta1: Double,
        neutralAxisDepthsMm: List<Double>
    ): List<Point> {
        val points = mutableListOf<Point>()
        val steelAreaMm2 = bars.sumOf { it.areaMm2 }
        points.add(Point(0.0, -steelAreaMm2 * steelStressMpa / 1000.0, 0.0, ultimateConcreteStrain))
        for (c in neutralAxisDepthsMm) {
            pointAt(diameterMm, bars, concreteStressMpa, steelStressMpa, steelModulusMpa,
                ultimateConcreteStrain, beta1, c)?.let { points.add(it) }
        }
        // The pure-compression end: the whole circle in the block, every bar at the design yield, no moment. Without it
        // the curve stops short of the section's own limit and a column loaded near it reads as having no capacity.
        val r = diameterMm / 2.0
        val areaMm2 = PI * r * r
        val pureCompressionKn = (concreteStressMpa * areaMm2 + steelAreaMm2 * (steelStressMpa - concreteStressMpa)) / 1000.0
        points.add(Point(0.0, pureCompressionKn, diameterMm / beta1, 0.0))
        return points.sortedBy { it.axialKn }
    }

    /**
     * The design moment capacity at [axialKn]: the curve is walked to the pair that brackets the load and the moment is
     * interpolated there. [resistanceFactor] is the code's phi at the load the caller asks for - the American codes'
     * diagrams are design diagrams, ECP's are not - and it is applied to the moment, never to the load the curve was
     * bracketed at.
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
        resistanceFactor: (Double) -> Double
    ): AtAxial {
        val points = curve(diameterMm, bars, concreteStressMpa, steelStressMpa, steelModulusMpa,
            ultimateConcreteStrain, beta1, depthLadder(diameterMm))
        if (points.isEmpty()) {
            return AtAxial(axialKn, 0.0, null, 0.0, 0.0, 0.0, "the curve has no points")
        }
        val top = points.last().axialKn
        if (axialKn > top + 1e-9) {
            return AtAxial(axialKn, 0.0, null, 0.0, 0.0, 0.0,
                "the axial load %.0f kN is above the section's pure compression %.0f kN".format(axialKn, top))
        }
        for (i in 0 until points.size - 1) {
            val low = points[i]
            val high = points[i + 1]
            if (axialKn >= low.axialKn - 1e-9 && axialKn <= high.axialKn + 1e-9) {
                val span = high.axialKn - low.axialKn
                val t = if (span <= 0.0) 0.0 else (axialKn - low.axialKn) / span
                val nominal = low.momentKnM + t * (high.momentKnM - low.momentKnM)
                val phi = resistanceFactor(axialKn)
                return AtAxial(
                    axialKn = axialKn,
                    designMomentKnM = phi * nominal,
                    nominalMomentKnM = nominal,
                    resistanceFactor = phi,
                    extremeTensionStrain = low.extremeTensionStrain + t * (high.extremeTensionStrain - low.extremeTensionStrain),
                    neutralAxisMm = low.neutralAxisMm + t * (high.neutralAxisMm - low.neutralAxisMm)
                )
            }
        }
        return AtAxial(axialKn, 0.0, null, 0.0, 0.0, 0.0, "the axial load is outside the curve")
    }
}
