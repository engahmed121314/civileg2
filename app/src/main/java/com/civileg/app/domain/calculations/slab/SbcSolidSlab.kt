// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.slab

import com.civileg.app.domain.calculations.Warn
import com.civileg.app.domain.calculations.ecp.ECPSlab.Exemption
import com.civileg.app.domain.calculations.warn
import com.civileg.app.domain.calculations.warnFmt
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.SlabDesignResult
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Solid slab strength design for the SBC and ACI paths of the solid slab page.
 * Every rule below is from SBC 304-CR-2018 (clause numbers as printed). The ACI path uses the same text and carries the label "ACI 318-14 evaluated from SBC 304-CR-18 text".
 * Units: mm, N/mm2 (MPa), kN, per metre width (b = 1000 mm). f'c is the cylinder strength entered on the page (no cube conversion).
 */
object SbcSolidSlab {
    const val B = 1000.0
    /** SBC 304-CR-18 Table 20.6.1.3.1: slabs not exposed to weather or ground, bars Dia 36 and smaller: 20 mm. */
    const val COVER_NOT_EXPOSED = 20.0
    private const val ES = 200000.0            // 20.2.2.2
    private const val PHI_SHEAR = 0.75         // Table 21.2.1 (b)
    private const val EPS_T_MIN = 0.004        // 7.3.3.1
    private const val EPS_T_TENSION_CONTROLLED = 0.005 // Table 21.2.2

    /** Table 22.2.2.4.3. */
    fun beta1(fc: Double): Double = when {
        fc <= 28.0 -> 0.85
        fc < 55.0 -> 0.85 - 0.05 * (fc - 28.0) / 7.0
        else -> 0.65
    }

    /** Table 7.6.1.1 (one-way) and Table 8.6.1.1 (two-way) are identical: As,min as a ratio of Ag = b*h. */
    fun asMin(fy: Double, h: Double): Double {
        val ratio = if (fy < 420.0) 0.0020 else max(0.0018 * 420.0 / fy, 0.0014)
        return ratio * B * h
    }

    /** Table 7.3.1.1 simply supported l/20, multiplied by (0.4 + fy/700) for fy other than 420 MPa (7.3.1.1.1). */
    fun hMinOneWaySimple(spanMm: Double, fy: Double): Double = spanMm / 20.0 * (0.4 + fy / 700.0)

    /** 7.7.2.3: one-way slabs, lesser of 3h and 450 mm. */
    fun maxSpacingOneWay(h: Double): Double = min(3.0 * h, 450.0)

    /** 8.7.2.2: two-way solid slabs, lesser of 2h and 450 mm at critical sections. */
    fun maxSpacingTwoWay(h: Double): Double = min(2.0 * h, 450.0)

    /** Table 24.3.2 with fs = 2/3 fy (24.3.2.1), cc = clear cover: lesser of 380(280/fs) - 2.5cc and 300(280/fs). One-way slabs only. */
    fun crackSpacingLimit(fy: Double, coverMm: Double): Double {
        val fs = 2.0 / 3.0 * fy
        return min(380.0 * (280.0 / fs) - 2.5 * coverMm, 300.0 * (280.0 / fs))
    }

    /**
     * Deflection-check exemption. One-way: Table 7.3.1.1 minimum h (7.3.1.1), which applies only to slabs not supporting or attached to partitions or other construction likely to be damaged by large deflections:
     * the user must confirm that. Two-way: Table 8.3.1.2 needs the stiffness of the supporting beams and 8.3.2 needs a calculated deflection; neither is implemented, so the check stays not assessed.
     */
    fun deflectionExemption(oneWay: Boolean, spanMm: Double, h: Double, fy: Double, confirmed: Boolean): Exemption {
        val site = "SbcSolidSlab.deflectionExemption"
        if (!confirmed) return Exemption(com.civileg.app.domain.calculations.base.DeflectionNote.missingInput(DesignCode.SBC, !oneWay, "exemption conditions not confirmed (7.3.1.1: no partitions or other construction likely to be damaged by large deflections)", site))
        if (!oneWay) return Exemption(com.civileg.app.domain.calculations.base.DeflectionNote.notImplemented(DesignCode.SBC, true, "two-way slab: Table 8.3.1.2 needs the beam stiffness (alpha_fm) and 8.3.2 a calculated deflection; neither is implemented", site))
        val hMin = hMinOneWaySimple(spanMm, fy)
        // The one-way member clause is 7.3.2, which sends the numbers to 24.2 and the limits to Table 24.2.2;
        // below the Table 7.3.1.1 thickness the calculated deflection is required, which is not a failure.
        return Exemption(com.civileg.app.domain.calculations.base.DeflectionNote.thickness(
            DesignCode.SBC, false, h, hMin, "Table 7.3.1.1 simply supported l/20 x (0.4 + fy/700) (7.3.1.1.1)", site))
    }

    /** 22.5.6.1 with Nu = 0 (the 22.5.5.1 equation printed in SBC 304-CR-18 shows only the limit Vu <= phi(Vc + 0.66 sqrt(f'c) b d), lambda = 1 (normal weight), phi = 0.75 (Table 21.2.1 b), kN/m. */
    fun phiVc(fc: Double, d: Double): Double = PHI_SHEAR * 0.17 * sqrt(fc) * B * d / 1000.0

    /** [note] is the English text a sheet prints; [noteAr] is the same finding on the Arabic page. */
    data class Flexure(val asReq: Double, val d: Double, val epsT: Double, val phi: Double, val ok: Boolean, val note: String, val noteAr: String)

    /**
     * Rectangular section, Mu in kN.m/m. Ties phi to the net tensile strain (Table 21.2.2, "other" transverse reinforcement column rows c and f), iterating to a fixed point.
     * Fails when the section cannot carry Mu or when strain at the steel used is below 0.004 (7.3.3.1). As is never below Table 7.6.1.1.
     */
    fun flexure(muKnm: Double, fc: Double, fy: Double, h: Double, cover: Double, db: Double): Flexure {
        val d = h - cover - db / 2.0
        val aMin = asMin(fy, h)
        if (muKnm <= 0.0) return Flexure(aMin, d, Double.POSITIVE_INFINITY, 0.9, true, "Mu = 0: As,min only", "Mu = 0: الحد الأدنى للتسليح فقط")
        val b1 = beta1(fc)
        val ety = fy / ES
        // phi depends on the net tensile strain, which depends on As, which depends on phi (Table 21.2.2). The fixed point is solved by bisection:
        // h(phi) = phiFromStrain(phi) - phi is >= 0 at 0.65 and <= 0 at 0.90 (phiFromStrain rises with phi), so it has a root in between. Plain substitution converges too slowly near the transition zone.
        fun at(phi: Double): DoubleArray? {
            val rn = muKnm * 1e6 / (phi * B * d * d)
            val disc = 1.0 - 2.0 * rn / (0.85 * fc)
            if (disc <= 0.0) return null
            val asCalc = 0.85 * fc / fy * (1.0 - sqrt(disc)) * B * d
            val c = max(asCalc, aMin) * fy / (0.85 * fc * B) / b1
            val eps = 0.003 * (d - c) / c
            val np = when {
                eps >= EPS_T_TENSION_CONTROLLED -> 0.9
                eps <= ety -> 0.65
                else -> 0.65 + 0.25 * (eps - ety) / (EPS_T_TENSION_CONTROLLED - ety)
            }
            return doubleArrayOf(asCalc, eps, np)
        }
        var lo = 0.65
        var hi = 0.9
        val top = at(hi)
        if (top != null && top[2] >= hi - 1e-12) return finish(top[0], aMin, d, top[1], hi)
        repeat(100) {
            val mid = (lo + hi) / 2.0
            val r = at(mid)
            if (r == null || r[2] - mid < 0.0) hi = mid else lo = mid
        }
        val phi = (lo + hi) / 2.0
        val r = at(phi) ?: return Flexure(Double.NaN, d, 0.0, phi, false, "section too small for Mu (Rn exceeds 0.85 f'c / 2)", "المقطع أصغر من أن يحمل Mu (Rn يتجاوز 0.85 f'c / 2)")
        return finish(r[0], aMin, d, r[1], phi)
    }

    private fun finish(asCalc: Double, aMin: Double, d: Double, epsT: Double, phi: Double): Flexure {
        val ok = epsT >= EPS_T_MIN
        return Flexure(
            max(asCalc, aMin), d, epsT, phi, ok,
            if (ok) "" else "net tensile strain ${"%.4f".format(java.util.Locale.US, epsT)} < 0.004 (7.3.3.1): increase thickness",
            if (ok) "" else "انفعال الشد الصافي ${"%.4f".format(java.util.Locale.US, epsT)} < 0.004 (7.3.3.1): زِد السمك"
        )
    }

    /**
     * One strip, per metre width. [bar] is the bar diameter used for d. Bar spacing is chosen by the caller, so providedReinforcement and barSpacing here are the placeholders
     * the caller replaces; the fields that matter are required steel, shear capacity (phi Vc), isSafe and minThickness.
     */
    fun strip(muKnm: Double, vuKn: Double, fc: Double, fy: Double, h: Double, spanMm: Double, cover: Double, bar: Double, label: String, labelAr: String): SlabDesignResult {
        val f = flexure(muKnm, fc, fy, h, cover, bar)
        val cap = phiVc(fc, f.d)
        val shearOk = vuKn <= cap + 1e-9
        val warnings = mutableListOf<Warn>()
        if (!f.ok) warn(warnings, "$labelAr: ${f.noteAr}", "$label: ${f.note}")
        if (!shearOk) warnFmt(warnings, "$labelAr: Vu %.1f kN/m يتجاوز phi Vc %.1f kN/m (22.5.6.1 مع Nu = 0، جدول 21.2.1)", "$label: Vu %.1f kN/m exceeds phi Vc %.1f kN/m (22.5.6.1 with Nu = 0, Table 21.2.1)", vuKn, cap)
        val req = if (f.asReq.isNaN()) 0.0 else f.asReq
        val notes = listOf(
            "$label: d = h - cover - db/2 = ${"%.1f".format(java.util.Locale.US, f.d)} mm (cover $cover mm, Table 20.6.1.3.1, slab not exposed to weather)",
            "$label: phi = ${"%.3f".format(java.util.Locale.US, f.phi)} (Table 21.2.2), net tensile strain ${"%.4f".format(java.util.Locale.US, f.epsT)}; As,min ${"%.0f".format(java.util.Locale.US, asMin(fy, h))} mm2/m (Table 7.6.1.1)"
        )
        return SlabDesignResult(
            requiredReinforcement = req,
            providedReinforcement = req,
            barDiameter = bar,
            barSpacing = if (req > 0.0) Math.PI * bar * bar / 4.0 * B / req else 0.0,
            minThickness = hMinOneWaySimple(spanMm, fy),
            shearCapacity = cap,
            isSafe = f.ok && shearOk,
            utilizationRatio = if (cap > 0.0) vuKn / cap else 0.0,
            warnings = warnings.map { it.display },
            warningsEn = warnings.map { it.en },
            codeNotes = notes
        )
    }
}
