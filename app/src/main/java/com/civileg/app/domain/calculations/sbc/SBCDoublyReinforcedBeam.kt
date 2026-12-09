package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.calculations.aci.ACIDoublyReinforcedBeam

/**
 * Doubly reinforced beam, SBC 304 (ACI 318 based): strain compatibility with phi, no ECP gamma factors and no a = 0.9c.
 *
 * The calculation is the one in [ACIDoublyReinforcedBeam]: tension-controlled limit c = 0.375 d (eps_t = 0.005), beta1 and stress
 * block 0.85 f'c, compression steel stress fs' = min(fy, Es eps's) with the displaced concrete netted out, section capacity by
 * equilibrium solved for c, phi from the net tensile strain (0.65 to 0.9), bars laid out by width in rows (BeamBarLayout, SBC 304-CR 2018
 * 25.2.1 and 25.2.2 clear spacing; the 3-row cap is an app limit).
 *
 * Clauses read by the master calc-fix: 9.6.1.2 min steel, Table 21.2.1/21.2.2 phi (tension-controlled 0.9),
 * 22.2.2.1 eps_cu 0.003, Table 22.2.2.4.3 beta1. Other clause numbers in the engine are from recall and are not cited.
 * App rule: the input is the cube strength fcu and f'c = 0.8 fcu (the same conversion as SBCBeam); the result's K is Mu / (fcu b d^2).
 */
data class DoublyReinforcedBeamResult(
    val mu: Double,                        // Applied ultimate moment (kN.m)
    val muMaxSingle: Double,               // Max moment for singly reinforced (kN.m)
    val needsCompressionSteel: Boolean,
    val k: Double,                         // Design factor K = Mu / (f'c * b * d^2), f'c = 0.8 fcu
    val kBal: Double,                      // Balanced K
    val r: Double,                         // R = K
    val rBal: Double,                      // Balanced R
    val asRequired: Double,                // Total tension steel area (cm^2)
    val asCompression: Double,             // Compression steel area (cm^2)
    val asTensionFromConcrete: Double,     // Tension steel balanced with concrete (cm^2)
    val asTensionFromCompression: Double,  // Additional tension steel for compression steel (cm^2)
    val asMin: Double,                     // Minimum steel area (cm^2)
    val asMax: Double,                     // Maximum steel area (cm^2)
    val tensionBars: String,               // e.g. "5Ø20"
    val compressionBars: String,           // e.g. "3Ø16"
    val tensionBarCount: Int,
    val tensionBarDia: Int,
    val compressionBarCount: Int,
    val compressionBarDia: Int,
    val d: Double,                         // effective depth (mm)
    val dPrime: Double,                    // depth to compression steel (mm)
    val na: Double,                        // Neutral axis depth (mm)
    val isSafe: Boolean,
    val utilizationRatio: Double,
    val warnings: List<String>
)

class SBCDoublyReinforcedBeam {

    private val engine = ACIDoublyReinforcedBeam()

    /**
     * K at the tension-controlled limit (largest K of a singly reinforced section, phi included), in the same units as the result's K:
     * Mu / (fcu b d^2), with f'c = 0.8 fcu (app rule). About 0.164 at fcu 25 (hand check: phi 0.9 x 0.85 x 0.8 x a/d (1 - a/2d) with a/d = 0.85 x 0.375).
     */
    fun calculateKBal(fcu: Double, fy: Double): Double {
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)
        return engine.calculateRMax(0.8 * fcu, fy) / fcu
    }

    /** R_bal = K_bal (1 - 0.5 K_bal), kept as before for callers. */
    fun calculateRBal(kBal: Double): Double = kBal * (1.0 - 0.5 * kBal)

    /**
     * @param mu applied ultimate moment (kN.m)
     * @param b beam width (mm), @param h total depth (mm)
     * @param fcu cube strength (MPa); f'c = 0.8 fcu (app rule)
     * @param fy steel yield (MPa)
     * @param cover clear cover to the stirrup (mm), @param tensionBarDia / compBarDia assumed bar diameters (mm),
     *   @param stirrupDia stirrup diameter (mm). d and d' are formed from those three by the ACI engine.
     */
    fun design(
        mu: Double,
        b: Double,
        h: Double,
        fcu: Double,
        fy: Double,
        cover: Double = 50.0,
        tensionBarDia: Int = 20,
        compBarDia: Int = 16,
        stirrupDia: Double = 8.0
    ): DoublyReinforcedBeamResult {
        InputGuard.positive("mu", mu)
        InputGuard.positive("b", b)
        InputGuard.positive("h", h)
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)
        InputGuard.positive("stirrupDia", stirrupDia)
        val r = engine.design(mu, b, h, fPrimeFromFcu(fcu), fy, cover, tensionBarDia, compBarDia, stirrupDia)
        val kBal = calculateKBal(fcu, fy)
        val k = mu * 1e6 / (fcu * b * r.d * r.d)
        return DoublyReinforcedBeamResult(
            mu = r.mu, muMaxSingle = r.muMaxSingle, needsCompressionSteel = r.needsCompressionSteel,
            k = k, kBal = kBal, r = k, rBal = calculateRBal(kBal),
            asRequired = r.asRequired, asCompression = r.asCompression,
            asTensionFromConcrete = r.asTensionFromConcrete, asTensionFromCompression = r.asTensionFromCompression,
            asMin = r.asMin, asMax = r.asMax,
            tensionBars = r.tensionBars, compressionBars = r.compressionBars,
            tensionBarCount = r.tensionBarCount, tensionBarDia = r.tensionBarDia,
            compressionBarCount = r.compressionBarCount, compressionBarDia = r.compressionBarDia,
            d = r.d, dPrime = r.dPrime, na = r.na, isSafe = r.isSafe, utilizationRatio = r.utilizationRatio,
            warnings = r.warnings
        )
    }

    /**
     * The app's one conversion from the cube strength the page collects to the cylinder strength the ACI engine
     * takes: f'c = 0.8 fcu. It lives here so no caller of the engine can pass a cube strength where a cylinder
     * strength belongs - the same section and moment give a different As' on the two strengths, silently.
     */
    private fun fPrimeFromFcu(fcu: Double): Double = 0.8 * fcu

    /** Minimum reinforcement ratio, app value (0.15%); not checked against a printed SBC 304 page. */
    fun getMinReinforcementRatio(fy: Double): Double {
        return 0.15 / 100.0
    }
}
