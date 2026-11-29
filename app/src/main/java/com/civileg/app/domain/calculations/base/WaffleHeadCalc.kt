package com.civileg.app.domain.calculations.base

import com.civileg.app.domain.calculations.ecp.ECP2025ConcreteShear
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Punching shear at the solid head of a waffle slab (interior column).
 *
 * Effective depth: d = total depth - 20 mm cover - 1.5 x 16 mm bar (average of two layers, SBC 304-CR-18 22.6.2.1 p.177);
 * the 16 mm bar is the app's assumption because the head steel is not designed here.
 * Critical section d/2 from the column face: bo = 4 c + 4 d (ECP 203-2025 p.4-27; SBC 22.6.4.1 p.177). The section must lie inside
 * the solid head: head size >= c + d, otherwise the outer section in the ribbed zone would govern and is not computed (unsafe).
 * ECP: qcup = ECP2025ConcreteShear.punchingQcup (Eq 4-46, p.4-27/4-28), no phi.
 * SBC/ACI: vc = least of 0.33 sqrt(fc'), 0.17 (1 + 2/beta) sqrt(fc'), 0.083 (2 + as d/bo) sqrt(fc') (Table 22.6.5.2, p.183),
 * as = 40 interior (22.6.5.3 p.177), lambda = 1, phi 0.75 (Table 21.2.1b p.169), f'c = 0.8 fcu (app's rule).
 * Vu is the whole factored column load (the load inside the critical section is not deducted: conservative).
 */
object WaffleHeadCalc {
    enum class Code { ECP, SBC_ACI }

    /** Head flexure and waffle deflection have no sourced procedure, so the slab as a whole stays PRELIMINARY. */
    const val HEAD_FLEXURE_AND_DEFLECTION_COMPUTED = false

    const val COVER_MM = 20.0
    const val ASSUMED_BAR_MM = 16.0

    fun effectiveDepth(totalDepthMm: Double) = totalDepthMm - COVER_MM - 1.5 * ASSUMED_BAR_MM

    fun punching(code: Code, fcu: Double, headSizeMm: Double, columnMm: Double, totalDepthMm: Double, vuKn: Double): WaffleSlabDesign.PunchingShearCheck {
        val d = effectiveDepth(totalDepthMm)
        if (!(totalDepthMm > 0.0 && d > 0.0)) return WaffleSlabDesign.PunchingShearCheck(vuKn, 0.0, false, 2.0)
        val bo = 4.0 * columnMm + 4.0 * d
        val vc = if (code == Code.ECP) {
            ECP2025ConcreteShear.punchingQcup(fcu, d, bo, columnMm, columnMm) * bo * d / 1000.0
        } else {
            val fc = 0.8 * fcu
            val root = sqrt(fc)
            val beta = 1.0
            val v = min(min(0.33 * root, 0.17 * (1.0 + 2.0 / beta) * root), 0.083 * (2.0 + 40.0 * d / bo) * root)
            0.75 * v * bo * d / 1000.0
        }
        val inside = headSizeMm >= columnMm + d
        val ok = inside && vuKn <= vc + 1e-9
        val util = if (!inside) 2.0 else if (vc > 0) vuKn / vc else Double.POSITIVE_INFINITY
        return WaffleSlabDesign.PunchingShearCheck(vuKn, vc, ok, util)
    }
}
