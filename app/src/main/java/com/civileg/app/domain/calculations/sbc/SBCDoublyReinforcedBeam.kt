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
<<<<<<< HEAD
 * Not checked against a printed SBC 304 page by this engine: clause numbers are from recall, so they are NOT cited here.
 * App rule: the input is the cube strength fcu and f'c = 0.8 fcu (the same conversion as SBCBeam); the result's K is Mu / (fcu b d^2).
=======
 * Key equations:
 * - Mu_max_singly = Mu_balanced
 * - If Mu > Mu_max_singly -> need compression steel
 * - As' = (Mu - Mu_balanced) / (fy/γs × (d - d'))
 * - As = As1 (concrete balanced) + As' (compression steel couple)
 *
 * Key SBC 304 differences from ACI 318:
 * - Uses f'c = 0.8 x fcu (cylinder strength), ACI 318 format
 * - Material safety factors: γc = 1.5, γs = 1.15
 * - Strength reduction: φ_flexure = 0.9, φ_shear = 0.75
 * - Load factors: 1.4D + 1.7L (Table 5.3.1b, printed p.32)
 * - α = 0.85 (ECP factor for concrete stress block)
 *
 * References:
 *  - SBC 304 §4-2-2-1: Flexural design
 *  - SBC 304 §4-2-2-2: Doubly reinforced sections
 *  - SBC 304 §4-2-3: Ductility requirements
 *  - SBC 304 §3-2: Material safety factors (γc=1.5, γs=1.15)
 *  - SBC 304 §3-2: Load factors (1.4D + 1.7L, Table 5.3.1b)
>>>>>>> origin/master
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

<<<<<<< HEAD
    private val engine = ACIDoublyReinforcedBeam()

    /**
     * K at the tension-controlled limit (largest K of a singly reinforced section, phi included), in the same units as the result's K:
     * Mu / (fcu b d^2), with f'c = 0.8 fcu (app rule). About 0.164 at fcu 25 (hand check: phi 0.9 x 0.85 x 0.8 x a/d (1 - a/2d) with a/d = 0.85 x 0.375).
=======
    companion object {
        // SBC 304-CR-2018 follows the ACI 318 format: no gamma_c / gamma_s, f'c is the cylinder strength
        // (app input is the cube strength: f'c = 0.8 fcu), design steel stress fy, strength reduction phi.
        const val PHI_FLEXURE = 0.90   // Table 21.2.1 / 21.2.2 (printed p.169): tension-controlled, eps_t >= 0.005
        const val EPSILON_CU = 0.003  // 22.2.2.1
        const val EPSILON_T_LIMIT = 0.005  // tension-controlled limit, Table 21.2.2
        const val E_S = 200000.0  // Steel modulus of elasticity (MPa)
        private const val PI = 3.141592653589793

        /** Table 22.2.2.4.3: beta1 = 0.85 for f'c <= 28, minus 0.05 per 7 MPa above 28, not below 0.65. */
        fun beta1(fcPrime: Double): Double = if (fcPrime <= 28.0) 0.85 else (0.85 - 0.05 * (fcPrime - 28.0) / 7.0).coerceAtLeast(0.65)
    }

    /**
     * K_bal = phi x Mn,max / (f'c b d^2) at the tension-controlled limit c/d = 0.003/(0.003 + 0.005) = 0.375:
     * K_bal = phi x 0.85 x beta1 x (c/d) x (1 - beta1 (c/d) / 2), with f'c = 0.8 fcu.
>>>>>>> origin/master
     */
    fun calculateKBal(fcu: Double, fy: Double): Double {
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)
<<<<<<< HEAD
        return engine.calculateRMax(0.8 * fcu, fy) / fcu
=======
        val fcPrime = 0.8 * fcu
        val cOverD = EPSILON_CU / (EPSILON_CU + EPSILON_T_LIMIT)
        val aOverD = beta1(fcPrime) * cOverD
        return PHI_FLEXURE * 0.85 * aOverD * (1.0 - aOverD / 2.0)
>>>>>>> origin/master
    }

    /** R_bal = K_bal (1 - 0.5 K_bal), kept as before for callers. */
    fun calculateRBal(kBal: Double): Double = kBal * (1.0 - 0.5 * kBal)

    /**
     * @param mu applied ultimate moment (kN.m)
     * @param b beam width (mm), @param h total depth (mm)
     * @param fcu cube strength (MPa); f'c = 0.8 fcu (app rule)
     * @param fy steel yield (MPa)
     * @param cover cover to the bar surface (mm), @param tensionBarDia / compBarDia assumed bar diameters (mm)
     */
    fun design(
        mu: Double,
        b: Double,
        h: Double,
        fcu: Double,
        fy: Double,
        cover: Double = 50.0,
        tensionBarDia: Int = 20,
        compBarDia: Int = 16
    ): DoublyReinforcedBeamResult {
        InputGuard.positive("mu", mu)
        InputGuard.positive("b", b)
        InputGuard.positive("h", h)
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)
<<<<<<< HEAD
        val r = engine.design(mu, b, h, 0.8 * fcu, fy, cover, tensionBarDia, compBarDia)
        val kBal = calculateKBal(fcu, fy)
        val k = mu * 1e6 / (fcu * b * r.d * r.d)
=======
        InputGuard.positive("cover", cover)
        InputGuard.positive("tensionBarDia", tensionBarDia)
        InputGuard.positive("compBarDia", compBarDia)

        val warnings = mutableListOf<String>()

        // ==================== Section Geometry ====================
        val d = h - cover - tensionBarDia / 2.0     // Effective depth to tension steel
        val dPrime = cover + compBarDia / 2.0        // Depth to compression steel centroid

        // ==================== Material Properties (SBC 304 = ACI format) ====================
        val fcPrime = 0.8 * fcu          // cylinder strength from the cube input
        val b1 = beta1(fcPrime)
        val Mu = mu * 1e6  // kN.m -> N.mm

        // K = Mu / (f'c b d^2); K_bal is the design-strength coefficient at c/d = 0.375 (eps_t = 0.005)
        val k = Mu / (fcPrime * b * d * d)
        val kBal = calculateKBal(fcu, fy)
        val rBal = calculateRBal(kBal)
        val cMax = EPSILON_CU / (EPSILON_CU + EPSILON_T_LIMIT) * d
        val aMax = b1 * cMax
        val mn1 = 0.85 * fcPrime * b * aMax * (d - aMax / 2.0)           // N.mm
        val muMaxSingle = PHI_FLEXURE * mn1 / 1e6                         // kN.m
        val needsCompSteel = mu > muMaxSingle + 1e-9

        var asTensionFromConcrete = 0.0
        var asTensionFromCompression = 0.0
        var asCompression = 0.0
        var asTotal = 0.0

        if (needsCompSteel) {
            // Compression steel stress by strain compatibility at c = cMax, and it displaces concrete
            val fsPrime = min(fy, EPSILON_CU * E_S * (cMax - dPrime) / cMax)
            val net = fsPrime - 0.85 * fcPrime
            val leverArmExcess = d - dPrime
            val muExcess = Mu - PHI_FLEXURE * mn1
            val asComp = if (leverArmExcess > 0 && net > 0) muExcess / (PHI_FLEXURE * net * leverArmExcess) else 0.0  // mm^2
            val asConcrete = 0.85 * fcPrime * b * aMax / fy                      // mm^2
            asCompression = asComp / 100.0
            asTensionFromConcrete = asConcrete / 100.0
            asTensionFromCompression = (asComp * net / fy) / 100.0
            asTotal = asTensionFromConcrete + asTensionFromCompression
            warnings.add("Mu > phi Mn,max: compression steel required, fs' = ${"%.0f".format(fsPrime)} MPa at c = 0.375 d")
        } else {
            // Singly reinforced: a = d - sqrt(d^2 - 2 Mu / (phi 0.85 f'c b)), As = 0.85 f'c b a / fy
            val inner = d * d - 2.0 * Mu / (PHI_FLEXURE * 0.85 * fcPrime * b)
            val a = d - sqrt(max(0.0, inner))
            asTotal = 0.85 * fcPrime * b * a / fy / 100.0  // cm^2
            asTensionFromConcrete = asTotal
        }

        // ==================== Min/Max Steel ====================
        // 9.6.1.2 (printed p.68): As,min = max(0.25 sqrt(f'c)/fy, 1.4/fy) bw d
        val asMin = max(0.25 * sqrt(fcPrime) / fy, 1.4 / fy) * b * d / 100.0  // cm^2
        val asMax = 0.04 * b * d / 100.0  // cm^2 (app limit, not a code value)

        if (asTotal < asMin) {
            asTotal = asMin
            warnings.add("As required less than As_min (9.6.1.2), increased to minimum")
        }
        if (asTotal > asMax) {
            warnings.add("As required exceeds the 4% app limit")
        }

        // ==================== Bar Selection ====================
        val tensionBarArea = PI * tensionBarDia * tensionBarDia / 4.0 / 100.0  // cm^2
        val compBarArea = PI * compBarDia * compBarDia / 4.0 / 100.0  // cm^2

        val nTension = ceil(asTotal / tensionBarArea).toInt().coerceIn(2, 8)
        val nComp = if (needsCompSteel) ceil(asCompression / compBarArea).toInt().coerceIn(2, 4) else 0

        val asProvidedTension = nTension * tensionBarArea
        val asProvidedComp = nComp * compBarArea

        val tensionBars = "${nTension}Ø${tensionBarDia}"
        val compressionBars = if (needsCompSteel) "${nComp}Ø${compBarDia}" else "None"

        // ==================== Neutral Axis (from the concrete stress block) ====================
        val fsPrimeProvided = min(fy, EPSILON_CU * E_S * (cMax - dPrime) / cMax)
        val compressionForce = if (needsCompSteel) asProvidedComp * 100.0 * (fsPrimeProvided - 0.85 * fcPrime) else 0.0
        val netTensionForce = asProvidedTension * 100.0 * fy - compressionForce
        val na = max(0.0, netTensionForce / (0.85 * fcPrime * b)) / b1

        // ==================== Safety Check ====================
        val utilizationRatio = if (kBal > 0) k / kBal else 2.0
        val isSafe = asTotal <= asMax

        if (!isSafe) {
            warnings.add("Section over-reinforced: K > K_bal")
        }

>>>>>>> origin/master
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

    /** Minimum reinforcement ratio, app value (0.15%); not checked against a printed SBC 304 page. */
    fun getMinReinforcementRatio(fy: Double): Double {
        return 0.15 / 100.0
    }
}
