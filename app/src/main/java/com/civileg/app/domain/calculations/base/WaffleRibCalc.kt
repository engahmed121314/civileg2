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
 * Flexure formulas are the engines' own (rectangular block, phi 0.9); a section that cannot carry Mu is reported unsafe.
 * Shear: only when [vcKn] gives a sourced concrete capacity (kN) for the effective depth; otherwise it is not computed
 * and the rib cannot be accepted.
 */
object WaffleRibCalc {

    class Shear(val capacityKn: (Double) -> Double, val phi: Double, val source: String)

    fun design(
        code: BeamBarLayout.Code,
        diameters: List<Int>,
        fy: Double, fc: Double,
        ribWidth: Double, ribHeight: Double, ribSpacing: Double, clearSpan: Double,
        wuKnM2: Double,
        coverMm: Double, linkMm: Double,
        phi: Double,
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

        val m = fy / (0.85 * fc)
        fun reqAs(d: Double): Double {
            val rn = mu * 1e6 / (phi * ribWidth * d * d)
            val disc = 1.0 - 2.0 * m * rn / fy
            return if (disc < 0.0) Double.POSITIVE_INFINITY else (1.0 - sqrt(disc)) / m * ribWidth * d
        }
        fun cap(d: Double, a: Double): Double = phi * a * fy * (d - a * fy / (0.85 * fc * ribWidth) / 2.0) / 1e6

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

        var flexOk = c.layout.ok && c.cap >= mu - 1e-9
        if (!c.layout.ok) warnings.add(c.layout.problem ?: "Bars do not fit the rib")
        else {
            codeNotes.add("Rib bar layout: ${c.layout.sentence}")
            codeNotes.add("Effective depth ${f0(c.dUsed)} mm from the steel centroid; flexural resistance ${f(c.cap)} kN.m per rib against Mu ${f(mu)} kN.m")
            if (!flexOk) warnings.add("Rib resists ${f(c.cap)} kN.m < Mu ${f(mu)} kN.m with d = ${f0(c.dUsed)} mm; enlarge the rib or the depth")
        }

        val sh = if (shear != null) {
            val vc = shear.capacityKn(c.dUsed)
            val ok = vu <= shear.phi * vc + 1e-9
            val util = if (shear.phi * vc > 0) vu / (shear.phi * vc) else Double.POSITIVE_INFINITY
            val w = mutableListOf<String>()
            if (!ok) {
                w.add("Vu ${f(vu)} kN > concrete shear capacity ${f(shear.phi * vc)} kN; shear reinforcement design in ribs is not computed here, enlarge the rib")
                warnings.add(w[0])
            }
            ShearReinforcementResult(concreteShearCapacity = vc, isSafe = ok, utilizationRatio = util, warnings = w, codeNotes = listOf("Concrete-only rib shear: ${shear.source}; Vc = ${f(vc)} kN, Vu = ${f(vu)} kN"))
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
