package com.civileg.app.domain.calculations.base

import com.civileg.app.domain.RebarResult
import com.civileg.app.domain.calculations.beam.BeamBarLayout
import com.civileg.app.domain.entities.ShearReinforcementResult
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Rib of a waffle slab, one rib strip, same steps for ECP, SBC and ACI.
 *
 * Load: [wuKnM2] is the FACTORED area load in kN/m2 (the caller factors it once).
 * Rib line load w = wu * s (s = rib centre spacing in m), simple span L in m (the app's assumption: simply supported rib),
 * Mu = w L^2 / 8 (kN.m), Vu = w L / 2 (kN, no reduction at the support face).
 * Bars: the diameter, count, rows and effective depth come from [BeamBarLayout]; d = h - cover - link - dia/2, lowered to the
 * steel centroid when the bars need more than one row.
 * Flexure: [Flex] model per code (ECP: Eq 4-1/4-2; SBC/ACI: engine's block formula, unverified); a section that cannot carry Mu is reported unsafe.
 * Shear: only when [vcKn] gives a sourced concrete capacity (kN) for the effective depth; otherwise it is not computed
 * and the rib cannot be accepted.
 */
object WaffleRibCalc {

    /** Flexure model: steel area for a moment, capacity for a steel area (both kN.m / mm2 at depth d), optional ductility ceiling. */
    class Flex(
        val reqAs: (d: Double, muKnM: Double) -> Double,
        val capKnM: (d: Double, a: Double) -> Double,
        val maxKnM: ((Double) -> Double)?,
        val source: String,
        /**
         * The clause's own ductility limit for this section shape, when the code states one that does not assume a
         * rectangle: the neutral axis depth ratio at (d, As), the cap it may not exceed, and where the cap is printed.
         * Set instead of [maxKnM], never as well as it: a moment ceiling written for a rectangle is not a check a
         * T section can be held to.
         */
        val ductility: Ductility? = null
    )

    /** Neutral axis depth ratio c/d at (d, As) against its cap, both from the code's own table. */
    class Ductility(val cOverD: (d: Double, a: Double) -> Double, val limit: Double, val source: String)

    /** ECP 203-2025: Eq 4-1 and 4-2, z <= 0.95d, Mumax Eq 4-4 with Rmax of Table 4-1. No phi. */
    fun ecpFlex(fcu: Double, fy: Double, b: Double): Flex {
        val fyd = fy / 1.15
        val fcd = 0.67 * fcu / 1.5
        fun cap(d: Double, a: Double): Double {
            val x = a * fyd
            val z = minOf(d - x / (fcd * b) / 2.0, 0.95 * d)
            return x * z / 1e6
        }
        fun req(d: Double, mu: Double): Double {
            if (d <= 0.0) return Double.POSITIVE_INFINITY   // no depth, no requirement: never a negative area
            val disc = d * d - 2.0 * mu * 1e6 / (fcd * b)
            if (disc < 0.0) return Double.POSITIVE_INFINITY
            val x = fcd * b * (d - sqrt(disc))          // As*fy/gs from Mu = x (d - x/(2 fcd b))
            val z = d - x / (fcd * b) / 2.0
            return (if (z > 0.95 * d) mu * 1e6 / (0.95 * d) else x) / fyd
        }
        return Flex(::req, ::cap, { d -> com.civileg.app.domain.calculations.ecp.ECP2025Flexure.rMax(fy) * fcu * b * d * d / 1.5 / 1e6 },
            "ECP 203-2025 Eq 4-1/4-2 (fy/gs, 0.67fcu/gc, z<=0.95d), Mumax Eq 4-4, Table 4-1")
    }

    /**
     * ECP 203-2025: the same Eq 4-1/4-2 flexure as [ecpFlex], on the T section a ribbed slab actually has.
     *
     * In sagging the topping is the compression flange and the web carries the rest, so the compression block is
     * read against [flangeWidth] while it stays inside the topping and against the flange overhang plus the web once
     * it goes deeper. The steel requirement and the capacity therefore come from the section that resists the moment
     * instead of from the web alone.
     *
     * The Eq 4-4 ceiling stays on the WEB: it is a limit on the web's compression zone (Table 4-1 Rmax), not on the
     * flange, and a flange does not make a web ductile. Passing [webWidth] to [maxKnM] is what keeps the two apart.
     *
     * [flangeWidth] is the effective width, not the tributary width: the caller takes the lesser of the rib spacing
     * and the limit the code prints for a T section (6-3-1-8), so a flange wider than the code allows cannot be
     * counted as composite.
     */
    fun ecpT(fcu: Double, fy: Double, webWidth: Double, flangeWidth: Double, flangeThickness: Double): Flex {
        val fyd = fy / 1.15
        val fcd = 0.67 * fcu / 1.5
        val bf = max(flangeWidth, webWidth)
        val ts = max(flangeThickness, 0.0)
        /** Depth of the compression block at (d, As), mm: the one expression the capacity and c/d both read. */
        fun blockDepth(d: Double, a: Double): Double {
            if (a <= 0.0) return 0.0
            val force = a * fyd
            if (force <= fcd * bf * ts) return force / (fcd * bf)
            val overhang = fcd * (bf - webWidth) * ts
            return (force - overhang) / (fcd * webWidth)
        }
        fun capacity(d: Double, a: Double): Double {
            if (d <= 0.0 || a <= 0.0) return 0.0
            val t = a * fyd
            val x = blockDepth(d, a)
            val lever = if (t <= fcd * bf * ts) {
                // The block is inside the topping: the whole flange is in compression.
                d - x / 2.0
            } else {
                // The overhang is fully in compression; the rest of the block sits in the web.
                val overhang = fcd * (bf - webWidth) * ts
                val cWeb = fcd * webWidth * x
                val yBar = (overhang * ts / 2.0 + cWeb * x / 2.0) / (overhang + cWeb)
                d - yBar
            }
            return t * minOf(lever, 0.95 * d).coerceAtLeast(0.0) / 1e6
        }
        fun req(d: Double, mu: Double): Double {
            if (d <= 0.0 || mu <= 0.0) return if (mu <= 0.0) 0.0 else Double.POSITIVE_INFINITY
            // Bisection on the steel area, bounded by the steel that fills the section to its own depth: up to there
            // the capacity rises with As, so the root is unique and needs no closed form for a block that crosses from
            // the flange into the web. Past it the block is deeper than the section and the capacity falls again, so
            // an unbounded search would read "no root" for a moment the section carries.
            val asFillsSection = (fcd * bf * ts + fcd * webWidth * max(d - ts, 0.0)) / fyd
            var lo = 0.0
            var hi = asFillsSection
            if (capacity(d, hi) < mu) return Double.POSITIVE_INFINITY
            repeat(80) {
                val mid = (lo + hi) / 2.0
                if (capacity(d, mid) < mu) lo = mid else hi = mid
            }
            return (lo + hi) / 2.0
        }
        // The clause's ceiling is not a moment on a width: Eq 4-4 and Eq 4-5 are stated on rectangular sections
        // , and the only shape-independent quantity Table 4-1 gives is the neutral axis depth ratio
        // c_max/d (third column). On a T section whose block sits in the topping that ratio is far below
        // the cap, so a moment ceiling run on the web would fail a section the clause accepts.
        return Flex(::req, ::capacity, null,
            "ECP 203 Eq 4-1/4-2 on the T section (block in the flange while x <= ts, flange overhang plus web beyond), z <= 0.95d; ductility by the c_max/d of Table 4-1",
            Ductility(
                { d, a -> if (d <= 0.0) Double.POSITIVE_INFINITY else blockDepth(d, a) / d },
                com.civileg.app.domain.calculations.ecp.ECP2025Flexure.cMaxOverD(fy),
                "ECP 203 Table 4-1: c_max/d = %.2f for fy = %.0f MPa".format(
                    com.civileg.app.domain.calculations.ecp.ECP2025Flexure.cMaxOverD(fy), fy
                )
            )
        )
    }

    /**
     * Concrete shear capacity (kN) from (d mm, provided As mm2, Vu kN, Mu kN.m) at the checked section.
     * [atD]: check at distance d from the support face of the simple span (Vu = w(L/2 - d), Mu = w d (L - d)/2)
     * instead of at the support; ECP Eq 4-29 does not depend on Mu so it uses the support value (conservative).
     */
    class Shear(
        val capacityKn: (d: Double, asProv: Double, vuKn: Double, muKnM: Double) -> Double,
        val phi: Double,
        val source: String,
        val atD: Boolean = false,
        /** Set when the code forbids concrete-only shear design at this section: no capacity is computed and the rib cannot be accepted. */
        val inadmissible: String? = null
    )

    fun design(
        code: BeamBarLayout.Code,
        diameters: List<Int>,
        flex: Flex,
        ribWidth: Double, ribHeight: Double, ribSpacing: Double, clearSpan: Double,
        wuKnM2: Double,
        coverMm: Double, linkMm: Double,
        minAs: (d: Double, asCalc: Double) -> Double,
        shear: Shear?,
        shearNotComputedNote: String,
        warnings: MutableList<String>,
        codeNotes: MutableList<String>,
        /** Demand at the section, per rib, when a page enters it instead of deriving it from an area load. A page that
         *  takes an analysis moment and shear passes both; one that takes only an area load passes neither and the
         *  simple-span wL2/8 and wL/2 are used. */
        demandMuKnM: Double? = null,
        demandVuKn: Double? = null
    ): WaffleSlabDesign.RibDesignResult {
        val spanM = clearSpan / 1000.0
        val wLine = wuKnM2 * ribSpacing / 1000.0              // kN/m on one rib
        val mu = demandMuKnM ?: (wLine * spanM * spanM / 8.0)  // kN.m
        val vu = demandVuKn ?: (wLine * spanM / 2.0)           // kN
        if (demandMuKnM != null && demandVuKn != null) {
            codeNotes.add("Rib demand entered, not derived: Mu = ${f(mu)} kN.m and Vu = ${f(vu)} kN per rib at the section. The area load (w = ${f(wLine)} kN/m over L = ${f(spanM)} m) is not used to form them.")
        } else {
            codeNotes.add("Rib: w = wu*s = ${f(wuKnM2)} x ${f(ribSpacing / 1000.0)} = ${f(wLine)} kN/m, L = ${f(spanM)} m, Mu = wL2/8 = ${f(mu)} kN.m, Vu = wL/2 = ${f(vu)} kN")
        }

        fun reqAs(d: Double) = flex.reqAs(d, mu)
        fun cap(d: Double, a: Double) = flex.capKnM(d, a)

        // The deepest section this rib can have is one row of the smallest allowed bar. Its Eq 4-4 ceiling is the
        // largest the rib can offer, so a moment above that ceiling is past the limit for every arrangement.
        val smallestDia = diameters.minOrNull() ?: 12
        val dBest = ribHeight - coverMm - linkMm - smallestDia / 2.0
        val maxMAtBest = if (dBest > 0.0) flex.maxKnM?.invoke(dBest) else null

        // A candidate is a design only when its bars fit the web AND its capacity carries Mu. A steel requirement
        // that is not a number (a section past Eq 4-4) is not a candidate at all: the rib refuses below rather
        // than reporting a count it could not lay out.
        val cands = diameters.mapNotNull { dia ->
            val area = PI * dia * dia / 4.0
            val dI = ribHeight - coverMm - linkMm - dia / 2.0
            val calc = reqAs(dI)
            if (!calc.isFinite()) return@mapNotNull null
            val need = max(calc, minAs(dI, calc))
            BeamBarLayout.candidate(code, ribWidth, dia.toDouble(), minOf(need, 40 * area), dI, coverMm, linkMm, mu) { d, a -> cap(d, a) }
        }.filter { it.layout.ok && it.cap >= mu - 1e-9 }

        if (cands.isEmpty()) {
            val reason = if (maxMAtBest != null && mu > maxMAtBest + 1e-9)
                "Rib flexure FAILS: Mu ${f(mu)} kN.m is past the largest moment a ${f0(ribWidth)} mm rib carries in single reinforcement, ${f(maxMAtBest)} kN.m (ECP 203-2025 Eq 4-4 with Table 4-1, at d = ${f0(dBest)} mm). No bar layout is issued: enlarge the rib or its depth, or design compression steel, which is not done here"
            else
                "Rib flexure FAILS: no arrangement of the allowed bars carries Mu ${f(mu)} kN.m inside a ${f0(ribWidth)} mm web at ${f0(ribHeight)} mm depth. No bar layout is issued: widen the web or enlarge the rib"
            // Shear demand is statics (load, spacing, span), so a flexure refusal does not take it away. The shear capacity needs the
            // effective depth of a designed layout; none exists here, so it stays unstated.
            val demandWithoutLayout = if (shear != null && shear.inadmissible == null && !shear.atD) vu else Double.NaN
            return refused(reason, mu, maxMAtBest, ribSpacing, demandWithoutLayout, warnings, codeNotes)
        }
        val c = BeamBarLayout.choose(cands, mu)
        val dia = c.dia.toInt()
        val area = PI * dia * dia / 4.0
        val provided = c.n * area
        // The requirement belongs to the section that is designed: same effective depth as the layout and the capacity.
        // A layout that does not fit can push the steel centroid below the rib, so dUsed can come out zero or negative.
        // Nothing can be required of a section with no depth: the requirement is then reported as unmet, never as a
        // negative area. The matrix run read -362.58 mm2 at 14 kN/m2 before this guard.
        val sectionHasDepth = c.dUsed > 1e-6
        if (!sectionHasDepth) {
            warnings.add("Bars do not fit the rib: the steel centroid leaves no positive effective depth (d = ${f0(c.dUsed)} mm), so the rib cannot be designed at this load")
        }
        val calcAtD = if (sectionHasDepth) reqAs(c.dUsed) else Double.POSITIVE_INFINITY

        val maxM = flex.maxKnM?.invoke(c.dUsed)
        // The ductility limit the code prints for this section shape, when the model carries one: c/d at the
        // designed steel against the cap of the code's own table. Reported with both numbers, so a reader can see
        // how far the section is from the limit rather than only that it passed.
        val duct = flex.ductility
        val ductRatio = duct?.cOverD?.invoke(c.dUsed, provided)
        val ductOk = duct == null || (ductRatio != null && ductRatio <= duct.limit + 1e-9)
        if (duct != null && ductRatio != null) {
            codeNotes.add("Ductility: c/d = ${"%.3f".format(ductRatio)} against the ${"%.2f".format(duct.limit)} limit; ${duct.source}")
        }
        if (duct != null && !ductOk) {
            warnings.add("Rib ductility: c/d = ${"%.3f".format(ductRatio ?: Double.NaN)} is past the ${"%.2f".format(duct.limit)} limit of ECP 203 Table 4-1, so the section needs compression steel or a deeper rib, which this page does not design")
        }
        var flexOk = c.layout.ok && c.cap >= mu - 1e-9 && (maxM == null || mu <= maxM + 1e-9) && ductOk
        // The web alone is past Eq 4-4 here, but the topping flange is not in the engine's flexure model, so a layout
        // that carries Mu inside the web is still reported, with the limit stated. Only a rib with no layout at all
        // is refused above.
        if (maxM != null && mu > maxM + 1e-9) warnings.add("Mu ${f(mu)} kN.m is past Mumax = ${f(maxM)} kN.m (ECP 203-2025 Eq 4-4 with Table 4-1), a ceiling computed on the ${f0(ribWidth)} mm web alone: the topping flange is not counted, and compression steel is not designed on this page")
        if (!c.layout.ok) warnings.add(c.layout.problem ?: "Bars do not fit the rib")
        else {
            codeNotes.add("Rib bar layout: ${c.layout.sentence}")
            codeNotes.add("Effective depth ${f0(c.dUsed)} mm from the steel centroid; flexural resistance ${f(c.cap)} kN.m per rib (${flex.source}) against Mu ${f(mu)} kN.m")
            if (!flexOk) warnings.add("Rib resists ${f(c.cap)} kN.m < Mu ${f(mu)} kN.m with d = ${f0(c.dUsed)} mm; enlarge the rib or the depth")
        }

        val sh = if (shear != null && shear.inadmissible != null) {
            val reason = shear.inadmissible!!
            warnings.add(reason)
            codeNotes.add(reason)
            ShearReinforcementResult(
                concreteShearCapacity = Double.NaN,
                isSafe = false,
                utilizationRatio = Double.NaN,
                warnings = listOf(reason),
                codeNotes = listOf(reason)
            )
        } else if (shear != null) {
            val dM = c.dUsed / 1000.0
            val vuS = if (shear.atD) wLine * (spanM / 2.0 - dM) else vu
            val muS = if (shear.atD) wLine * dM * (spanM - dM) / 2.0 else mu
            val vc = shear.capacityKn(c.dUsed, provided, vuS, muS)
            val ok = vuS <= shear.phi * vc + 1e-9
            val util = if (shear.phi * vc > 0) vuS / (shear.phi * vc) else Double.POSITIVE_INFINITY
            val w = mutableListOf<String>()
            if (!ok) {
                w.add("Vu ${f(vuS)} kN > concrete shear capacity ${f(shear.phi * vc)} kN; shear reinforcement design in ribs is not computed here, enlarge the rib")
                warnings.add(w[0])
            }
            ShearReinforcementResult(concreteShearCapacity = vc, isSafe = ok, utilizationRatio = util, warnings = w, codeNotes = listOf("Concrete-only rib shear: ${shear.source}; Vc = ${f(vc)} kN, phi = ${shear.phi}, Vu = ${f(vuS)} kN${if (shear.atD) " at d from the support (Mu ${f(muS)} kN.m)" else ""}"))
        } else {
            warnings.add(shearNotComputedNote)
            ShearReinforcementResult(isSafe = false, utilizationRatio = 2.0, warnings = listOf(shearNotComputedNote))
        }

        val shearDemandKn = if (shear != null && shear.inadmissible == null) {
            if (shear.atD) wLine * (spanM / 2.0 - c.dUsed / 1000.0) else vu
        } else Double.NaN

        val flexUtil = if (c.cap > 0) mu / c.cap else Double.POSITIVE_INFINITY
        val safe = flexOk && sh.isSafe
        // The rib reports its real demand over resistance, never a ratio raised to mark failure: the check row and the status carry it.
        // Shear row absent: the clause row carries the failure, so the rib reports its flexure utilization only.
        val combinedUtil = if (sh.utilizationRatio.isNaN()) flexUtil else maxOf(flexUtil, sh.utilizationRatio)
        val flexure = RebarResult(
            bars = c.n, diameter = dia, spacing = ribSpacing.toInt(),
            providedArea = provided,
            requiredArea = if (calcAtD.isFinite() && calcAtD >= 0.0) calcAtD else Double.POSITIVE_INFINITY,
            ratio = if (sectionHasDepth) provided / (ribWidth * c.dUsed) else Double.NaN
        )
        return WaffleSlabDesign.RibDesignResult(
            flexure, sh, safe, combinedUtil, warnings.toList(), codeNotes.toList(), c.layout.rows, c.dUsed, shearDemandKn,
            utilizationIsFailureMarker = shear == null || !combinedUtil.isFinite(),
            utilizationMarkerCheck = when {
                shear == null -> "rib shear capacity (concrete shear) was not formed"
                !combinedUtil.isFinite() -> "the combined utilization is not a finite number"
                else -> null
            },
            flexureUtilization = flexUtil, flexureIsSafe = flexOk, momentKnM = mu, momentLimitKnM = maxM ?: Double.NaN
        )
    }

    /**
     * A rib the engine will not design: no bars, no effective depth, no shear capacity, and one reason. The reason
     * is the only thing reported, so a page cannot print a layout or a depth for a section that has none.
     */
    private fun refused(
        reason: String,
        muKnM: Double,
        maxMKnM: Double?,
        ribSpacing: Double,
        shearDemandKn: Double,
        warnings: MutableList<String>,
        codeNotes: MutableList<String>
    ): WaffleSlabDesign.RibDesignResult {
        warnings.add(reason)
        codeNotes.add(reason)
        return WaffleSlabDesign.RibDesignResult(
            RebarResult(bars = 0, diameter = 0, spacing = ribSpacing.toInt(), providedArea = 0.0,
                requiredArea = Double.POSITIVE_INFINITY, ratio = Double.NaN),
            ShearReinforcementResult(concreteShearCapacity = Double.NaN, isSafe = false,
                utilizationRatio = Double.NaN, warnings = listOf(reason), codeNotes = listOf(reason)),
            isSafe = false,
            utilizationRatio = Double.POSITIVE_INFINITY,
            warnings = warnings.toList(),
            codeNotes = codeNotes.toList(),
            rowsPerRow = emptyList(),
            ribEffectiveDepthMm = 0.0,
            shearDemandKn = shearDemandKn,
            utilizationIsFailureMarker = true,
            // The refusal's own sentence names the gate: it is the one thing this result reports.
            utilizationMarkerCheck = reason,
            flexureUtilization = Double.POSITIVE_INFINITY,
            flexureIsSafe = false,
            momentKnM = muKnM,
            momentLimitKnM = maxMKnM ?: Double.NaN
        )
    }

    private fun f(x: Double) = String.format("%.2f", x)
    private fun f0(x: Double) = String.format("%.0f", x)
}
