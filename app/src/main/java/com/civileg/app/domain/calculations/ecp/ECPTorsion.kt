// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Torsion design per ECP 203-2025 chapter 4, section 4-2-3, read on the page images of the
 * supplied edition (printed pages 4-18, 4-19, 4-43 to 4-47):
 *
 *  Eq 4-27   qu,max = 0.70 sqrt(fcu/gc) <= 4.4 N/mm2 (Table 4-3)            p.4-18
 *  Eq 4-28   qtu neglected when qtu <= 0.06 sqrt(fcu/gc)                    p.4-18, Table 4-4 p.4-19
 *  Eq 4-57   qtu = Mtu / (2 Ao te), Ao = 0.85 Aoh, te = Aoh / Ph            p.4-43
 *  Eq 4-58   solid section: sqrt(qu^2 + qtu^2) <= qu,max                    p.4-44
 *  Eq 4-60   Astr = Mtu s / (2 Ao fy,st / gs), fy,st <= 420 N/mm2          p.4-45
 *  Eq 4-62   2 Astr + Ast >= 0.4 s b / fy,st                                p.4-46
 *  s <= min(Ph/8, 200 mm)                                                   p.4-46
 *  Eq 4-63-a Asl = (Astr Ph / s)(fy,st / fy)                                p.4-46
 *  Eq 4-63-b Asl,min = 0.4 sqrt(fcu/gc) Acp / (fy/gs) - (Astr/s) Ph (fy,st/fy), Astr/s >= b / (6 fy,st)   p.4-47
 */
object ECPTorsion {
    const val GAMMA_C = 1.5
    const val GAMMA_S = 1.15
    const val FY_STIRRUP_MAX = 420.0

    data class Geometry(val aoh: Double, val ao: Double, val ph: Double, val te: Double)

    data class Result(
        val geometry: Geometry,
        val qtu: Double,
        val qtuNeglectLimit: Double,
        val torsionNeglected: Boolean,
        val qumax: Double,
        val combinedStress: Double,
        val combinedOk: Boolean,
        /** Eq 4-60 requirement for one leg, mm2 per mm of beam length. */
        val astrOverSRequired: Double,
        /** Governing Astr/s after Eq 4-62 and the b/(6 fy,st) floor. */
        val astrOverS: Double,
        val stirrupDia: Double,
        val stirrupSpacing: Double,
        val asl: Double,
        val aslMin: Double,
        val aslDesign: Double,
        val longBars: Int,
        val longDia: Double,
        val maxSpacing: Double,
        val warnings: List<String>
    )

    fun qtuNeglectLimit(fcu: Double) = 0.06 * sqrt(fcu / GAMMA_C)
    fun qumax(fcu: Double) = min(0.70 * sqrt(fcu / GAMMA_C), 4.4)

    /** Area and perimeter inside the stirrup centre line; cover is the distance to that centre line. */
    fun geometry(b: Double, h: Double, coverToStirrupCentre: Double): Geometry {
        val aoh = (b - 2 * coverToStirrupCentre) * (h - 2 * coverToStirrupCentre)
        val ph = 2.0 * ((b - 2 * coverToStirrupCentre) + (h - 2 * coverToStirrupCentre))
        return Geometry(aoh, 0.85 * aoh, ph, aoh / ph)
    }

    /**
     * @param tuKnm design torque, kN.m
     * @param quStress design shear stress qu (Eq 4-24) in N/mm2, 0 when not supplied
     * @param astShearPerS shear stirrup area (all legs) per mm of beam length counted in Eq 4-62, 0 when not supplied
     */
    fun design(
        tuKnm: Double, quStress: Double, b: Double, h: Double, coverToStirrupCentre: Double,
        fcu: Double, fy: Double, astShearPerS: Double = 0.0
    ): Result {
        require(b > 0 && h > 0 && fcu > 0 && fy > 0 && tuKnm >= 0) { "invalid torsion input" }
        val g = geometry(b, h, coverToStirrupCentre)
        require(g.aoh > 0) { "section too small for the stirrup centre line" }
        val warnings = mutableListOf<String>()
        val tu = tuKnm * 1e6
        val qtu = tu / (2.0 * g.ao * g.te)
        val limit = qtuNeglectLimit(fcu)
        val qmax = qumax(fcu)
        val combined = sqrt(quStress * quStress + qtu * qtu)
        val fyst = min(fy, FY_STIRRUP_MAX)
        val maxS = min(g.ph / 8.0, 200.0)
        if (qtu <= limit) {
            return Result(g, qtu, limit, true, qmax, combined, combined <= qmax, 0.0, 0.0, 0.0, maxS, 0.0, 0.0, 0.0, 0, 0.0, maxS, warnings)
        }
        if (combined > qmax) warnings.add("sqrt(qu^2 + qtu^2) = ${"%.2f".format(combined)} N/mm2 exceeds qu,max = ${"%.2f".format(qmax)} N/mm2 (Eq 4-58): increase the section")
        val req = tu / (2.0 * g.ao * fyst / GAMMA_S)
        val minEq462 = (0.4 * b / fyst - astShearPerS) / 2.0
        val floorB6 = b / (6.0 * fyst)
        val astrOverS = max(req, max(minEq462, floorB6))
        val dias = listOf(8.0, 10.0, 12.0, 14.0, 16.0)
        var dia = dias.last()
        for (d in dias) {
            val s = Math.PI * d * d / 4.0 / astrOverS
            if (s >= 75.0) { dia = d; break }
        }
        val area = Math.PI * dia * dia / 4.0
        var s = floor(min(area / astrOverS, maxS) / 25.0) * 25.0
        if (s < 75.0) { s = 75.0; warnings.add("stirrup spacing below 75 mm needed: increase the section or the stirrup diameter") }
        val asl = astrOverS * g.ph * (fyst / fy)
        val aslMin = max(0.0, 0.4 * sqrt(fcu / GAMMA_C) * (b * h) / (fy / GAMMA_S) - astrOverS * g.ph * (fyst / fy))
        val aslDesign = max(asl, aslMin)
        val minDia = max(s / 15.0, 12.0)
        val perimeterBars = max(4, ceil(g.ph / 300.0).toInt())
        val longDias = listOf(12.0, 14.0, 16.0, 18.0, 20.0, 22.0, 25.0, 28.0, 32.0)
        var ld = longDias.last()
        for (d in longDias) {
            if (d < minDia) continue
            if (ceil(aslDesign / (Math.PI * d * d / 4.0)) <= perimeterBars) { ld = d; break }
        }
        val bars = max(perimeterBars, ceil(aslDesign / (Math.PI * ld * ld / 4.0)).toInt())
        return Result(g, qtu, limit, false, qmax, combined, combined <= qmax, req, astrOverS, dia, s, asl, aslMin, aslDesign, bars, ld, maxS, warnings)
    }
}
