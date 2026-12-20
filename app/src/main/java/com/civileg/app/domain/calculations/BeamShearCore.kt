// NOTE: this object is referenced from BeamDesignEngine_Part2 (limits, legs, stirrupStress, requiredSpacing), and that
// part is reached only through BeamDesignEngine.designBeam, which has no caller in app/src/main - CalculatorEngine uses
// only BeamDesignEngine.calculateBeta1 from that file. The live beam path is CalculatorEngine.designBeam ->
// ECPBeam/ACIBeam/SBCBeam. The earlier note here said nothing in app/src/main referenced this object; that was wrong,
// and a note that is wrong about its own reachability is how a dead path gets maintained as if it were live.
package com.civileg.app.domain.calculations

import com.civileg.app.domain.entities.DesignCode
import kotlin.math.sqrt

/**
 * One shear core for the beam page, per code. All stresses in N/mm2 on b x d.
 *
 * ECP 203-2025 (values from ECPBeam.kt, scan-verified there): concrete only up to qcu = 0.16 sqrt(fcu/gc) (Eq 4-29);
 * with stirrups the concrete share is the cracked value 0.12 sqrt(fcu/gc) (Eq 4-30); qs = qu - qcu,cracked (Eq 4-33);
 * Av/s = qs b / (fy/gs) (Eq 4-34), fy of stirrups not above 420; section limit qu,max = 0.70 sqrt(fcu/gc), not above 4.4
 * (Eq 4-27, Table 4-3, as cited in ECPBeam.kt; the 2025 page is NOT re-verified here).
 *
 * ACI 318 / SBC 304-CR-2018: Vc = 0.17 sqrt(f'c) b d (22.5.5.1), phi = 0.75, Vs = (Vu - phi Vc)/phi, Av/s = Vs/(fy d),
 * Vs,max = 0.66 sqrt(f'c) b d (22.5.1.2), so qu <= phi (0.17 + 0.66) sqrt(f'c). f'c = 0.8 fcu is the repo's existing
 * assumption for the cube input; it is not from either code.
 */
object BeamShearCore {
    const val GAMMA_C_ECP = 1.5
    const val GAMMA_S_ECP = 1.15
    const val PHI_SHEAR_ACI = 0.75

    data class Limits(
        /** Stress up to which concrete alone is enough (minimum stirrups only): ECP qcu uncracked; ACI phi Vc. */
        val noStirrupLimit: Double,
        /** Concrete stress shown as qcu / Vc (the nominal capacity the card prints). */
        val concreteStress: Double,
        /** Section limit on the applied stress qu. */
        val quMax: Double,
        /** Design yield stress of stirrups used in the Av/s formula (gamma_s already included for ECP). */
        val fyd: Double,
        val phi: Double,
        val formulaText: String,
        val stirrupFormula: String,
        val reference: String
    )

    fun limits(code: DesignCode, fcu: Double, fy: Double): Limits =
        if (code == DesignCode.ECP) {
            val root = sqrt(fcu / GAMMA_C_ECP)
            val qcu = 0.16 * root
            Limits(
                noStirrupLimit = qcu, concreteStress = qcu,
                quMax = minOf(0.7 * root, 4.4), fyd = minOf(fy, 420.0) / GAMMA_S_ECP, phi = 1.0,
                formulaText = "qcu = 0.16 sqrt(fcu/gc) = 0.16 x sqrt(%.2f) = %.3f MPa (Eq 4-29); with stirrups the concrete share is 0.12 sqrt(fcu/gc) = %.3f MPa (Eq 4-30)"
                    .format(fcu / GAMMA_C_ECP, qcu, 0.12 * root),
                stirrupFormula = "Av/s = (qu - qcu,cracked) x b / (fy/gs), qcu,cracked = 0.12 sqrt(fcu/gc) (Eq 4-33, 4-34)",
                reference = "ECP 203-2025 4-2-2-1 (Eq 4-27, 4-29, 4-30, 4-33, 4-34)"
            )
        } else {
            val fc = fcu * 0.8
            val vc = 0.17 * sqrt(fc)
            Limits(
                noStirrupLimit = PHI_SHEAR_ACI * vc, concreteStress = vc,
                quMax = PHI_SHEAR_ACI * (0.17 + 0.66) * sqrt(fc), fyd = fy, phi = PHI_SHEAR_ACI,
                formulaText = "Vc = 0.17 sqrt(f'c) = 0.17 x sqrt(%.1f) = %.3f MPa (22.5.5.1); phi Vc = %.3f MPa".format(fc, vc, PHI_SHEAR_ACI * vc),
                stirrupFormula = "Av/s = (Vu - phi Vc) / (phi fy d)",
                reference = (if (code == DesignCode.SBC) "SBC 304-CR-2018 22.5" else "ACI 318-14 22.5") + " (Vc 22.5.5.1, Vs,max 22.5.1.2)"
            )
        }

    /** Stress carried by stirrups, MPa on b x d, per the formulas above. 0 when [qu] does not exceed the no-stirrup limit. */
    fun stirrupStress(code: DesignCode, qu: Double, fcu: Double): Double {
        if (qu <= 0.0) return 0.0
        val l = limits(code, fcu, 1.0)
        if (qu <= l.noStirrupLimit) return 0.0
        return if (code == DesignCode.ECP) qu - 0.12 * sqrt(fcu / GAMMA_C_ECP)
        else (qu - l.phi * l.concreteStress) / l.phi
    }

    /** Stirrup spacing in mm for legs x dia, from Av/s = stirrupStress x b / fyd. Not rounded or capped. */
    fun requiredSpacing(avMm2: Double, stirrupStress: Double, b: Double, fyd: Double): Double =
        if (stirrupStress <= 0.0) Double.POSITIVE_INFINITY else avMm2 * fyd / (stirrupStress * b)

    /** Stirrup legs: ECP 203 beams with b >= 400 mm take at least 4 legs, leg spacing <= 250 mm (as ECPBeam.kt); otherwise 2. */
    fun legs(code: DesignCode, b: Double): Int =
        if (code == DesignCode.ECP && b >= 400.0) maxOf(4, kotlin.math.ceil(b / 250.0).toInt() + 1) else 2
}
