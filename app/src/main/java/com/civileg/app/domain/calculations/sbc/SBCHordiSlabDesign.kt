package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.entities.BarBondClass
import com.civileg.app.domain.calculations.base.HordiSlabDesign
import com.civileg.app.domain.calculations.base.HordiDeemedToSatisfy
import com.civileg.app.domain.calculations.base.SlabSupportCondition
import com.civileg.app.domain.calculations.base.DeflectionLoadingApplicability
import com.civileg.app.domain.entities.*
import kotlin.math.*

/**
 * تصميم البلاطة الهوردي حسب الكود السعودي SBC 304
 * SBC 304 Hordi (Ribbed/Joist) Slab Design — تطبيق مستقل وليس fallback لـ ACI
 *
 * الاختلافات الرئيسية عن ACI 318:
 * - SBC 304 يستخدم fcu مباشرة مع معاملات أمان جزئية: γc = 1.5, γs = 1.15
 * - أقل سماكة للـ topping: 50 مم (SBC) مقابل 38 مم (ACI) — للمناخ الحار
 * - أقل عرض للضلع: 100 مم (SBC) في المناطق الزلزالية
 * - تباعد أقصى للأسياخ مختلف: min(3d, 450mm) مع تعديل زلزالي min(2d, 250mm)
 * - نسبة تسليح أدنى: 0.002 قيمة محرك قديمة؛ لا يوجد في نص SBC 304 المرجعي قاعدة مناخية لها (انظر الجدول 7.6.1.1 لبلاطات اتجاه واحد)
 * - غطاء خرساني أكبر: 40 مم داخلي، 65 مم خارجي/ساحلي
 *
 * المراجع:
 * - SBC 304 البند 6.4 (البلاطات المصمتة والهوردي)
 * - SBC 304 البند 4.2 (الانحناء)
 * - SBC 304 البند 4.3 (القص)
 * - SBC 304 البند 21 (متطلبات الزلازل)
 * - SBC 304 البند 7.7 (الغطاء الخرساني)
 */
class SBCHordiSlabDesign : HordiSlabDesign {

    companion object {
        // SBC 304 material safety factors
        private const val GAMMA_C = 1.5
        private const val GAMMA_S = 1.15

        // SBC 304 strength reduction factors
        private const val PHI_FLEXURE = 0.9
        private const val PHI_SHEAR = 0.75

        // SBC 304 limits
        /** Keeps a number+unit run left-to-right inside an Arabic sentence (Unicode LTR isolate). */
        private fun ltr(s: String) = "\u2066" + s + "\u2069"

        private const val MIN_RIB_WIDTH = 100.0        // mm — SBC 304 §6.4
        private const val MIN_TOPPING = 50.0            // mm — SBC (أعلى من ACI بسبب المناخ الحار)
        private const val MAX_RIB_SPACING = 700.0       // mm
        private const val MIN_REIN_RATIO = 0.002        // legacy value, topping mesh only; rib min steel is 9.6.1.2 below
        private const val COVER_INTERIOR = 40.0         // mm — SBC 304 §7.7
        private const val COVER_CORROSIVE = 65.0        // mm — المناطق الساحلية
        private const val COVER_SEISMIC = 50.0          // mm — المناطق الزلزالية
        private const val EPSILON_CU = 0.003
        private const val ES = 200000.0                 // MPa
    }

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
        // ── InputGuard (ADR-010) — SBC 304-CR-2018 ──
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)
        InputGuard.positive("ribWidth", ribWidth)
        InputGuard.positive("ribSpacing", ribSpacing)
        InputGuard.positive("totalThickness", totalThickness)
        InputGuard.positive("toppingThickness", toppingThickness)
        InputGuard.positive("span", span)
        InputGuard.nonNegative("designMoment", designMoment)
        InputGuard.nonNegative("designShear", designShear)
        InputGuard.notNull("loadCombination", loadCombination)

        val warnings = mutableListOf<String>()
        val codeNotes = mutableListOf<String>()

        // ══════════════════════════════════════════════════════════════════
        // 1. SBC 304-specific checks
        // ══════════════════════════════════════════════════════════════════
        if (ribWidth < MIN_RIB_WIDTH) {
            warnings.add("SBC 304-6.4: عرض الضلع ${ltr("%.0f mm".format(ribWidth))} < ${ltr("%.0f mm".format(MIN_RIB_WIDTH))} (الحد الأدنى)")
        }
        if (toppingThickness < MIN_TOPPING) {
            warnings.add("SBC 304-6.4: سماكة الـ topping ${ltr("%.0f mm".format(toppingThickness))} < ${ltr("%.0f mm".format(MIN_TOPPING))} (الحد الأدنى للمناخ الحار)")
        }
        if (ribSpacing > MAX_RIB_SPACING) {
            warnings.add("SBC 304-6.4: تباعد الضلوع ${ltr("%.0f mm".format(ribSpacing))} > ${ltr("%.0f mm".format(MAX_RIB_SPACING))} (الحد الأقصى)")
        }
        // SBC 304-CR-2018 9.8.1.3: rib overall depth <= 3.5 x minimum rib width; 9.8.1.8 routes
        // construction outside 9.8.1.1-4 to slab-and-beam design, so this stays a warning and the
        // Table 9.3.1.1 deemed l/h check below still governs as beams.
        if (totalThickness - toppingThickness > 3.5 * ribWidth) {
            warnings.add("SBC 304 9.8.1.3: عمق الضلع (${ltr("%.0f mm".format(totalThickness - toppingThickness))}) > ${ltr("3.5 × %.0f mm".format(ribWidth))} (3.5 × عرض الضلع) — يُعامل كبلاطات وجسور وفق 9.8.1.8")
        }

        // ══════════════════════════════════════════════════════════════════
        // 2. Material Properties (SBC 304)
        // ══════════════════════════════════════════════════════════════════
        // SBC 304 follows ACI 318: f'c = 0.8 × fcu (cube-to-cylinder)
        val fc = 0.8 * fcu
        val fcDesign = fc / GAMMA_C
        val fsDesign = fy / GAMMA_S

        val codeCover = when (loadCombination) {
            LoadCombination.DEAD_LIVE_EARTHQUAKE, LoadCombination.DEAD_EARTHQUAKE -> COVER_SEISMIC
            else -> COVER_INTERIOR
        }
        // Input contract: the caller-supplied cover drives the geometry. The
        // §7.7 interior/seismic value is a reported minimum, not a substitute.
        if (coverMm < codeCover) {
            warnings.add("Supplied cover ${coverMm.toInt()} mm is below the SBC 304 §7.7 ${if (codeCover == COVER_SEISMIC) "seismic" else "interior"} minimum ${codeCover.toInt()} mm — geometry uses the supplied cover; increase cover")
        }

        // Effective depth from the caller-supplied cover and main-bar diameter
        val ribHeight = totalThickness - toppingThickness
        val d = ribHeight - coverMm - mainBarDiaMm / 2.0
        val b = ribWidth

        // ══════════════════════════════════════════════════════════════════
        // 3. Flexural Design — Rn-ρ method per SBC 304 §4.2
        // ══════════════════════════════════════════════════════════════════
        val Mu = designMoment * 1e6  // N.mm per rib
        val Rn = if (d > 0 && b > 0) Mu / (PHI_FLEXURE * b * d * d) else 0.0

        // β1 factor per SBC 304
        val beta1 = when {
            fc <= 28.0 -> 0.85
            fc >= 55.0 -> 0.65
            else -> 0.85 - 0.05 * (fc - 28.0) / 7.0
        }

        // Balanced reinforcement ratio
        val epsilonY = fy / ES
        val rhoBal = 0.85 * beta1 * (fc / fy) * (EPSILON_CU / (EPSILON_CU + epsilonY))
        val RnBal = rhoBal * fy * (1.0 - 0.5 * rhoBal * fy / (0.85 * fc))

        // Solve for ρ
        val discriminant = 1.0 - 2.0 * Rn / (0.85 * fc)
        val rho = if (discriminant > 0) {
            (0.85 * fc / fy) * (1.0 - sqrt(discriminant))
        } else {
            warnings.add("SBC 304: Compression failure — increase depth or width")
            rhoBal * 0.9  // fallback to near-balanced
        }

        // SBC 304-CR-2018 9.6.1.2 (printed p.68): As,min = the greater of (a) 0.25*sqrt(f'c)/fy
        // and (b) 1.4/fy, times bw*d. The rib is a nonprestressed beam (Chapter 9 limits apply;
        // 9.8.1 does not exempt joists), so the one-way-slab ratio of Table 7.6.1.1 is not the rib
        // rule; and once leg (b) is present the legacy 0.002 can never govern (1.4/fy < 0.002 would
        // need fy > 700 MPa, beyond any bar grade the app offers).
        val rhoMin = max(0.25 * sqrt(fc) / fy, 1.4 / fy)
        val rhoFinal = max(rho, rhoMin)
        val asRequired = rhoFinal * b * d

        // ══════════════════════════════════════════════════════════════════
        // 4. Bar Selection (Saudi market sizes: 12, 14, 16, 20, 25, 32)
        // ══════════════════════════════════════════════════════════════════
        val availableBars = listOf(12.0, 14.0, 16.0, 20.0, 25.0, 32.0)
        val barDiameter = availableBars.firstOrNull { dia ->
            val area = PI * dia * dia / 4.0
            val numBars = ceil(asRequired / area).toInt()
            val l = com.civileg.app.domain.calculations.beam.BeamBarLayout.layout(
                com.civileg.app.domain.calculations.beam.BeamBarLayout.Code.SBC_ACI, ribWidth, dia.toInt(), numBars.coerceAtLeast(2), coverMm, linkDiaMm)
            l.ok  // first diameter whose bars fit the rib width by SBC 304-CR 25.2.1/25.2.2 p.201
        } ?: 16.0

        val barArea = PI * barDiameter * barDiameter / 4.0
        val numBars = ceil(asRequired / barArea).toInt().coerceAtLeast(2)
        val asProvided = numBars * barArea

        // Bars by rib width: SBC 304-CR 2018 25.2.1 (clear spacing max(25, db, 4/3 dagg)) and 25.2.2 (25 mm between layers, p.201)
        val ribLayout = com.civileg.app.domain.calculations.beam.BeamBarLayout.layout(
            com.civileg.app.domain.calculations.beam.BeamBarLayout.Code.SBC_ACI, ribWidth, barDiameter.toInt(), numBars, coverMm, linkDiaMm)
        var ribLayoutOk = ribLayout.ok
        if (!ribLayout.ok) warnings.add(ribLayout.problem ?: "Bars do not fit the rib")

        // Max spacing per SBC 304 (seismic modification)
        val isSeismic = loadCombination == LoadCombination.DEAD_LIVE_EARTHQUAKE ||
                        loadCombination == LoadCombination.DEAD_EARTHQUAKE
        val maxSpacing = if (isSeismic) {
            min(2.0 * d, 250.0)  // SBC 304-21: stricter spacing in seismic zones
        } else {
            min(3.0 * d, 450.0)  // SBC 304 normal
        }

        // ══════════════════════════════════════════════════════════════════
        // 5. Shear Design per SBC 304 §4.3
        // ══════════════════════════════════════════════════════════════════
        // SHEAR NOT ASSESSED. The previous Vc = 0.24*sqrt(fcu)*b*d is the ECP-style form under an SBC label;
        // it is not sourced to SBC 304-CR-2018 text, and converting to the ACI form by analogy is also unsourced.
        // No shear capacity is reported until the SBC clause is read from the printed text.
        val Vc = Double.NaN
        val phiVc = Double.NaN
        val isShearSafe = true // not a pass: excluded from isSafe below and reported as a missing check
        warnings.add("Shear capacity NOT ASSESSED: SBC 304-CR-2018 shear strength formula not yet sourced to the printed text; design shear ${ltr(String.format("%.1f kN", designShear))} is unchecked")

        // Seismic shear check (SBC 304-21.5)
        if (isSeismic) {
            val seismicMaxSpacing = min(d / 4.0, 100.0)  // mm
            codeNotes.add("SBC 304-21: Seismic stirrup max spacing = ${seismicMaxSpacing.toInt()}mm")
        }

        // ══════════════════════════════════════════════════════════════════
        // 6. Topping Design (SBC 304-6.4.3)
        // ══════════════════════════════════════════════════════════════════
        val toppingD = toppingThickness - coverMm - 4.0  // caller cover + half of assumed 8 mm mesh bar
        val toppingMinAs = MIN_REIN_RATIO * 1000.0 * toppingD  // mm²/m
        val toppingBarDia = 8.0  // typical topping mesh
        val toppingBarArea = PI * toppingBarDia * toppingBarDia / 4.0
        val toppingBarsPerM = ceil(toppingMinAs / toppingBarArea).toInt().coerceIn(5, 12)
        val toppingSpacing = floor(1000.0 / toppingBarsPerM).coerceIn(100.0, 300.0)

        // ══════════════════════════════════════════════════════════════════
        // 7. Code Notes & Results
        // ══════════════════════════════════════════════════════════════════
        codeNotes.add(CodeReference.SBC.SLAB_ONE_WAY)
        codeNotes.add("SBC 304-CR-2018 §6.4: Hordi Slab Design (independent SBC implementation)")

        // ── Serviceability — Table 9.3.1.1 deemed-to-satisfy l/h (joist per §9.8.1) ──
        val serv = HordiDeemedToSatisfy.sbc(span, totalThickness, fy, supportCondition, loadingApplicability)
        if (!serv.evaluated) {
            warnings.add("Deflection not assessed: ${serv.summary}")
        } else if (!serv.safe) {
            warnings.add("Deflection deemed-to-satisfy FAILED: ${serv.summary} — increase depth or satisfy the calculated deflection limits of SBC 304 9.3.2")
        } else {
            codeNotes.add("Deflection deemed-to-satisfy PASS: ${serv.summary}")
        }
        codeNotes.add("f'c = 0.8 × fcu = ${String.format("%.1f", fc)} MPa (SBC 304/ACI conversion)")
        codeNotes.add("γc = $GAMMA_C, γs = $GAMMA_S, φ_flex = $PHI_FLEXURE, φ_shear = $PHI_SHEAR")
        codeNotes.add("Rib: ${ribWidth.toInt()}×${ribHeight.toInt()}mm, d=${String.format("%.0f", d)}mm")
        codeNotes.add("Rib bar layout: ${ribLayout.sentence}")
        codeNotes.add("Main: ${numBars}Ø${barDiameter.toInt()} (${String.format("%.0f", asProvided)} mm²)")
        codeNotes.add("Topping: Ø${toppingBarDia.toInt()} @ ${toppingSpacing.toInt()}mm mesh")
        codeNotes.add("ρ = ${String.format("%.4f", rhoFinal)}, ρ_min = ${String.format("%.4f", rhoMin)}, ρ_bal = ${String.format("%.4f", rhoBal)}")
        codeNotes.add("Shear: NOT ASSESSED (no sourced SBC 304-CR-2018 formula)")
        codeNotes.add("Format warning: this engine mixes partial factors (γc 1.5, γs 1.15 for fcd/fsd) with φ factors (0.9) in one flexure path; the SBC 304-CR-2018 strength-reduction (φ) format is not shown in the source for the γ values, so the flexure numbers are UNVERIFIED against SBC text")
        codeNotes.add("Cover = ${coverMm.toInt()}mm (caller input; SBC 304 §7.7 ${if (isSeismic) "seismic" else "interior"} minimum ${codeCover.toInt()}mm${if (coverMm < codeCover) " — BELOW MINIMUM" else " satisfied"})")

        if (isSeismic) {
            codeNotes.add("SBC 304-21: Seismic provisions applied")
        }

        return SlabDesignResult(
            requiredReinforcement = asRequired,
            providedReinforcement = asProvided,
            barDiameter = barDiameter,
            barSpacing = if (numBars > 1) ribWidth / (numBars - 1) else ribWidth,
            minThickness = totalThickness,
            shearCapacity = Vc,
            isSafe = false, // shear is not assessed, so no SBC hordi result is a pass
            utilizationRatio = if (RnBal > 0) Rn / RnBal else 2.0,
            warnings = warnings,
            codeNotes = codeNotes,
            bondClassAssessed = false, // bar surface/bond not assessed by this engine
            barBondClass = barBondClass, // caller selection carried for traceability, NOT assessed
            serviceabilityAssessed = serv.assessed, // Table 9.3.1.1 deemed-to-satisfy performed
            assessedFailure = !(ribLayoutOk && discriminant > 0 && isShearSafe && rhoFinal <= rhoBal * 1.5) || (serv.evaluated && !serv.safe)
        )
    }
}
