package com.civileg.app.domain.calculations.ecp

import kotlin.math.sqrt

/**
 * ECP 203-2025 wall shear stresses.
 *  Eq 6-65: qumax = 0.9 ac sqrt(fcu/gc) + mu_st fy/gs <= 0.55 sqrt(fcu/gc)
 *   ac = 0.18 for hw/Lw <= 1.5; 0.133 for hw/Lw >= 2; linear between.
 *  6-8-3-5 item (ج): in a critical zone the concrete term is NEGLECTED when the maximum axial compression
 *   under the load case that includes the earthquake loads is LESS than 0.05 fcu Ac, the design shear then
 *   being carried by the reinforcement alone; from 0.05 fcu Ac upward the concrete term stands. Applied
 *   here to the whole wall, and the app's axial load is taken as that compression, which is the entered
 *   load rather than one derived here.
 *  Ordinary walls: Eq 4-30/4-31, cracked qcu = 0.12 sqrt(fcu/gc), dc = 1+0.07 Pu/Ac <= 1.5.
 */
object ECP2025WallShear {
    fun alphaC(hw: Double, lw: Double): Double {
        val r = hw / lw
        return when {
            r <= 1.5 -> 0.18
            r >= 2.0 -> 0.133
            else -> 0.18 + (0.133 - 0.18) * (r - 1.5) / 0.5
        }
    }

    fun maxShearStress(fcu: Double, gc: Double): Double = 0.55 * sqrt(fcu / gc)

    /** Concrete term of Eq 6-65, N/mm2. nuN in N (compression positive), acMm2 gross area.
     *  6-8-3-5 item (ج) neglects it in the critical regions when the maximum axial compression under the load
     *  case that includes the earthquake loads is LESS than 0.05 fcu Ac, and from that value upward the term
     *  stands. The threshold itself is on the credited side: the clause says less than, not not more than. */
    fun ductileConcreteStress(fcu: Double, hw: Double, lw: Double, nuN: Double, acMm2: Double, gc: Double): Double {
        if (nuN < 0.05 * fcu * acMm2) return 0.0
        return 0.9 * alphaC(hw, lw) * sqrt(fcu / gc)
    }

    /** Design shear stress of a ductile wall, N/mm2: qu = 1.25 Q / (bw d).
     *  1.25: 6-8-3-5 b, design shear = 1.25 x the shear computed from earthquake loads.
     *  qu = Q/(b d): Eq 4-24. qKn in kN, mm inputs. */
    fun ductileDesignStress(qKn: Double, bw: Double, d: Double): Double = 1.25 * qKn * 1000.0 / (bw * d)

    /** Shear steel ratio needed so that qumax of Eq 6-65 reaches qu: mu_st = (qu - concrete term)/(fyv/gs),
     *  Eq 6-65 solved for mu_st (mu_st as Eq 4-34). 0 when the concrete term alone is enough. */
    fun requiredShearSteelRatio(qu: Double, concreteTerm: Double, fyv: Double, gs: Double): Double =
        maxOf(0.0, (qu - concreteTerm) / (fyv / gs))

    /** Eq 6-65: qumax = concrete term + mu_st fyv/gs, not above 0.55 sqrt(fcu/gc). */
    fun wallQumax(concreteTerm: Double, muSt: Double, fyv: Double, gs: Double, fcu: Double, gc: Double): Double =
        minOf(concreteTerm + muSt * fyv / gs, maxShearStress(fcu, gc))

    fun ordinaryConcreteStress(fcu: Double, axialStressNmm2: Double, gc: Double): Double {
        val deltaC = minOf(1.5, 1.0 + 0.07 * axialStressNmm2.coerceAtLeast(0.0))
        return 0.12 * sqrt(fcu / gc) * deltaC
    }
}
