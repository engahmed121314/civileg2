package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.entities.BarBondClass
import com.civileg.app.domain.calculations.base.HordiSlabDesign
import com.civileg.app.domain.calculations.base.HordiDeemedToSatisfy
import com.civileg.app.domain.calculations.base.SlabSupportCondition
import com.civileg.app.domain.calculations.base.DeflectionLoadingApplicability
import com.civileg.app.domain.entities.*
import kotlin.math.*

/**
 * تصميم البلاطات الهوردي (Joist Construction) حسب ACI 318 Section 9.8
 */
class ACIJoistSlab : HordiSlabDesign {

    override fun designHordiSlab(
        fcu: Double,
        fy: Double,
        ribWidth: Double,
        ribSpacing: Double,
        totalThickness: Double,
        toppingThickness: Double,
        span: Double,
        designMoment: Double,
        designShear: Double,
        loadCombination: LoadCombination,
        coverMm: Double,
        linkDiaMm: Double,
        mainBarDiaMm: Double,
        barBondClass: BarBondClass,
        supportCondition: SlabSupportCondition,
        loadingApplicability: DeflectionLoadingApplicability
    ): SlabDesignResult {
        // ── InputGuard: loud failures, no silent zeros (ADR-010) ──
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)
        InputGuard.positive("ribWidth", ribWidth)
        InputGuard.positive("ribSpacing", ribSpacing)
        InputGuard.positive("totalThickness", totalThickness)
        InputGuard.positive("toppingThickness", toppingThickness)
        InputGuard.positive("span", span)
        InputGuard.nonNegative("designMoment", designMoment)
        InputGuard.nonNegative("designShear", designShear)

        val fc = fcu * 0.8
        val b = ribSpacing
        val bw = ribWidth
        val h = totalThickness
        val hf = toppingThickness
        val d = h - coverMm - mainBarDiaMm / 2.0 // Effective depth from caller cover + bar radius

        // ACI 9.8.1.1 to 9.8.1.3 Limits
        val isGeometrySafe = bw >= 100.0 && 
                             (h - hf) <= 3.5 * bw &&
                             (ribSpacing - bw) <= 750.0 // ACI 318M-14 9.8.1.4: clear spacing <= 750 mm (was 762.0, imperial 30in)

        // Flexure Design
        val phi = 0.9
        val Rn = (designMoment * 1e6) / (phi * b * d * d)
        val m = fy / (0.85 * fc)
        val rho = if (m > 0) (1.0 / m) * (1 - sqrt(max(0.0, 1 - 2 * m * Rn / fy))) else 0.0
        val astRaw = rho * b * d
        // C-33: ACI 318M-14 9.6.1.2 (SBC 304-CR-2018 twin, printed p.67): As,min = greater of
        // 0.25*sqrt(fc')/fy and 1.4/fy, times bw*d of the rib web. The 4/3-relief of
        // 9.6.1.3 is not applied (conservative).
        val asMin = max(0.25 * sqrt(fc) / fy, 1.4 / fy) * bw * d
        val minGoverns = asMin > astRaw
        val astRequired = max(astRaw, asMin)

        // C-33: real bar selection - bars inside the rib web (1..3 bars),
        // clear spacing >= 25 mm, fitting bw with cover and links.
        val barDias = listOf(12.0, 14.0, 16.0, 18.0, 20.0, 22.0, 25.0)
        var chosenDia = 0.0
        var chosenCount = 0
        var asProvided = 0.0
        val fitWarnings = mutableListOf<String>()
        outer@ for (dia in barDias) {
            val areaBar = PI * dia * dia / 4
            for (n in 1..3) {
                val fits = 2 * coverMm + 2 * linkDiaMm + n * dia + (n - 1) * 25.0 <= bw + 1e-9
                if (fits && n * areaBar >= astRequired) {
                    chosenDia = dia; chosenCount = n; asProvided = n * areaBar
                    break@outer
                }
            }
        }
        if (chosenCount == 0) {
            fitWarnings.add("No bar arrangement up to 3 x phi25 fits rib width ${bw.toInt()} mm for As,req = ${astRequired.toInt()} mm2/rib - widen the rib or reduce spacing")
        }
        
        // Shear Design
        // SHEAR NOT ASSESSED: the 0.17*sqrt(f'c) and 1.1 joist factor are not sourced to the SBC 304-CR-2018 text
        // supplied for this project, and no conversion by analogy is made.
        val phiVc = Double.NaN
        val shearWarning = "Shear capacity NOT ASSESSED: ACI-basis formula not sourced to the supplied SBC 304-CR-2018 text; design shear ${String.format("%.1f", designShear)} kN is unchecked"

        // ── Serviceability — ACI 318M-14 Table 9.3.1.1 deemed-to-satisfy l/h ──
        // (supplied bilingual ACI translation; TOC provenance
        // matched to the official ACI 318M-14 preview per independent recovery check)
        val serv = HordiDeemedToSatisfy.aci(span, h, fy, supportCondition, loadingApplicability)
        val servNotes = mutableListOf<String>()
        val servWarnings = mutableListOf<String>()
        if (!serv.evaluated) {
            servWarnings.add("Deflection not assessed: " + serv.summary)
        } else if (!serv.safe) {
            servWarnings.add("Deflection deemed-to-satisfy FAILED: " + serv.summary + " — increase depth or satisfy ACI 318M-14 9.3.2 calculated deflection limits")
        } else {
            servNotes.add("Deflection deemed-to-satisfy PASS: " + serv.summary)
        }

<<<<<<< HEAD
        val isSafe = false // shear not assessed, so never a pass
=======
        val isSafe = isGeometrySafe && designShear <= phiVc && chosenCount > 0 && (!serv.evaluated || serv.safe)

        val flexureUtil = if (asProvided > 0) astRequired / asProvided else 2.0
        val shearUtil = if (phiVc > 0) designShear / phiVc else 0.0
>>>>>>> origin/master

        return SlabDesignResult(
            requiredReinforcement = astRequired,
            providedReinforcement = asProvided,
            barDiameter = chosenDia,
            barSpacing = ribSpacing,
            minThickness = h,
            shearCapacity = phiVc,
            isSafe = isSafe,
<<<<<<< HEAD
            utilizationRatio = 0.0,
            warnings = servWarnings + shearWarning,
            codeNotes = listOf("Effective depth d = h - coverMm - mainBarDiaMm/2 = h - ${(coverMm + mainBarDiaMm / 2.0).toInt()} mm (caller inputs; previously fixed h - 25); linkDiaMm=${linkDiaMm.toInt()} accepted, not used in this effective-depth convention") + servNotes,
=======
            utilizationRatio = max(flexureUtil, shearUtil),
            warnings = fitWarnings + servWarnings,
            codeNotes = listOf(
                "Effective depth d = h - coverMm - mainBarDiaMm/2 = h - ${(coverMm + mainBarDiaMm / 2.0).toInt()} mm (caller inputs; previously fixed h - 25); linkDiaMm=${linkDiaMm.toInt()} accepted, not used in this effective-depth convention",
                "As,min (ACI 318M-14 9.6.1.2) = ${asMin.toInt()} mm2/rib ${if (minGoverns) "GOVERNS" else "(flexure governs)"}",
                if (chosenCount > 0) "Bars: $chosenCount x phi${chosenDia.toInt()} per rib = ${asProvided.toInt()} mm2 (req ${astRequired.toInt()})" else "Bars: none fit (see warnings)"
            ) + servNotes,
>>>>>>> origin/master
            bondClassAssessed = false, // bar surface/bond not assessed by this engine
            barBondClass = barBondClass, // caller selection carried for traceability, NOT assessed
            serviceabilityAssessed = serv.assessed, // ACI 318M-14 Table 9.3.1.1 deemed-to-satisfy when support+loading explicitly declared
            assessedFailure = !isGeometrySafe || (serv.evaluated && !serv.safe)
        )
    }
}
