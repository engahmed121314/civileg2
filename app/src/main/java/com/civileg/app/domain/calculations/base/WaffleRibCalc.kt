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
        val source: String
    )

    /** ECP 203-2025: Eq 4-1 and 4-2 (p.4-4, p.4-5), z <= 0.95d (p.4-5), Mumax Eq 4-4 p.4-5 with Rmax of Table 4-1 p.4-6. No phi. */
    fun ecpFlex(fcu: Double, fy: Double, b: Double): Flex {
        val fyd = fy / 1.15
        val fcd = 0.67 * fcu / 1.5
        fun cap(d: Double, a: Double): Double {
            val x = a * fyd
            val z = minOf(d - x / (fcd * b) / 2.0, 0.95 * d)
            return x * z / 1e6
        }
        fun req(d: Double, mu: Double): Double {
            val disc = d * d - 2.0 * mu * 1e6 / (fcd * b)
            if (disc < 0.0) return Double.POSITIVE_INFINITY
            val x = fcd * b * (d - sqrt(disc))          // As*fy/gs from Mu = x (d - x/(2 fcd b))
            val z = d - x / (fcd * b) / 2.0
            return (if (z > 0.95 * d) mu * 1e6 / (0.95 * d) else x) / fyd
        }
        return Flex(::req, ::cap, { d -> com.civileg.app.domain.calculations.ecp.ECP2025Flexure.rMax(fy) * fcu * b * d * d / 1.5 / 1e6 },
            "ECP 203-2025 Eq 4-1/4-2 p.4-4/4-5 (fy/gs, 0.67fcu/gc, z<=0.95d), Mumax Eq 4-4 p.4-5, Table 4-1 p.4-6")
    }

    /**
     * SBC 304-CR-18 Table 22.5.5.1 p.182 (ACI 318-14 text): Vc = least of (0.16 L sqrt(f'c) + 17 rho_w Vu d/Mu) bw d,
     * (0.16 L sqrt(f'c) + 17 rho_w) bw d and 0.29 L sqrt(f'c) bw d; phi 0.75 from Table 21.2.1(b) p.169; L = 1 (normal weight, app's assumption).
     */
    fun sbcShear(fc: Double, b: Double): Shear = Shear({ d, asProv, vu, mu ->
        val rho = asProv / (b * d)
        val vud = if (mu > 0) vu * (d / 1000.0) / mu else Double.POSITIVE_INFINITY
        val base = 0.16 * sqrt(fc)
        val a = base + 17 * rho * vud
        minOf(a, base + 17 * rho, 0.29 * sqrt(fc)) * b * d / 1000.0
    }, 0.75, "SBC 304-CR-18 Table 22.5.5.1 p.182 (least of a, b, c), phi 0.75 Table 21.2.1(b) p.169", atD = true)

    /** SBC 304 / ACI style rectangular block with phi, the engines' original formulas (unverified against the supplied SBC copy). */
    fun phiFlex(fc: Double, fy: Double, b: Double, phi: Double): Flex {
        val m = fy / (0.85 * fc)
        fun req(d: Double, mu: Double): Double {
            val rn = mu * 1e6 / (phi * b * d * d)
            val disc = 1.0 - 2.0 * m * rn / fy
            return if (disc < 0.0) Double.POSITIVE_INFINITY else (1.0 - sqrt(disc)) / m * b * d
        }
        fun cap(d: Double, a: Double): Double = phi * a * fy * (d - a * fy / (0.85 * fc * b) / 2.0) / 1e6
        return Flex(::req, ::cap, null, "rectangular block with phi $phi (engine formula, source not verified)")
    }

    /**
     * Concrete shear capacity (kN) from (d mm, provided As mm2, Vu kN, Mu kN.m) at the checked section.
     * [atD]: check at distance d from the support face of the simple span (Vu = w(L/2 - d), Mu = w d (L - d)/2)
     * instead of at the support; ECP Eq 4-29 does not depend on Mu so it uses the support value (conservative).
     */
    class Shear(val capacityKn: (d: Double, asProv: Double, vuKn: Double, muKnM: Double) -> Double, val phi: Double, val source: String, val atD: Boolean = false)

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
        codeNotes: MutableList<String>
    ): WaffleSlabDesign.RibDesignResult {
        val spanM = clearSpan / 1000.0
        val wLine = wuKnM2 * ribSpacing / 1000.0              // kN/m on one rib
        val mu = wLine * spanM * spanM / 8.0                   // kN.m
        val vu = wLine * spanM / 2.0                           // kN
        codeNotes.add("Rib: w = wu*s = ${f(wuKnM2)} x ${f(ribSpacing / 1000.0)} = ${f(wLine)} kN/m, L = ${f(spanM)} m, Mu = wL2/8 = ${f(mu)} kN.m, Vu = wL/2 = ${f(vu)} kN")

        fun reqAs(d: Double) = flex.reqAs(d, mu)
        fun cap(d: Double, a: Double) = flex.capKnM(d, a)

        val cands = diameters.map { dia ->
            val area = PI * dia * dia / 4.0
            val dI = ribHeight - coverMm - linkMm - dia / 2.0
            val calc = reqAs(dI)
            val need = if (calc.isFinite()) max(calc, minAs(dI, calc)) else 40 * area
            BeamBarLayout.candidate(code, ribWidth, dia.toDouble(), minOf(need, 40 * area), dI, coverMm, linkMm, mu) { d, a -> cap(d, a) }
        }
        val c = BeamBarLayout.choose(cands, mu)
        val dia = c.dia.toInt()
        val area = PI * dia * dia / 4.0
        val provided = c.n * area
        val calcAtD = reqAs(ribHeight - coverMm - linkMm - dia / 2.0)

        val maxM = flex.maxKnM?.invoke(c.dUsed)
        var flexOk = c.layout.ok && c.cap >= mu - 1e-9 && (maxM == null || mu <= maxM + 1e-9)
        if (maxM != null && mu > maxM + 1e-9) warnings.add("Mu ${f(mu)} kN.m exceeds the single-reinforcement limit ${f(maxM)} kN.m (ECP 203-2025 Eq 4-4 p.4-5); compression steel is not designed here, enlarge the rib")
        if (!c.layout.ok) warnings.add(c.layout.problem ?: "Bars do not fit the rib")
        else {
            codeNotes.add("Rib bar layout: ${c.layout.sentence}")
            codeNotes.add("Effective depth ${f0(c.dUsed)} mm from the steel centroid; flexural resistance ${f(c.cap)} kN.m per rib (${flex.source}) against Mu ${f(mu)} kN.m")
            if (!flexOk) warnings.add("Rib resists ${f(c.cap)} kN.m < Mu ${f(mu)} kN.m with d = ${f0(c.dUsed)} mm; enlarge the rib or the depth")
        }

        val sh = if (shear != null) {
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

        val flexUtil = if (c.cap > 0) mu / c.cap else Double.POSITIVE_INFINITY
        val safe = flexOk && sh.isSafe
        val flexure = RebarResult(
            bars = c.n, diameter = dia, spacing = ribSpacing.toInt(),
            providedArea = provided, requiredArea = if (calcAtD.isFinite()) calcAtD else Double.POSITIVE_INFINITY,
            ratio = provided / (ribWidth * c.dUsed)
        )
        return WaffleSlabDesign.RibDesignResult(flexure, sh, safe, if (safe) maxOf(flexUtil, sh.utilizationRatio) else maxOf(flexUtil, sh.utilizationRatio, 1.0001), warnings.toList(), codeNotes.toList())
    }

    private fun f(x: Double) = String.format("%.2f", x)
    private fun f0(x: Double) = String.format("%.0f", x)
}
