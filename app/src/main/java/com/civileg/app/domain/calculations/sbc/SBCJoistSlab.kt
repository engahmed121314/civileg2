package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.calculations.Warn
import com.civileg.app.domain.calculations.warn
import com.civileg.app.domain.calculations.warnFmt
import com.civileg.app.domain.entities.BarBondClass
import com.civileg.app.domain.calculations.base.HordiSlabDesign
import com.civileg.app.domain.calculations.base.HordiDeemedToSatisfy
import com.civileg.app.domain.calculations.base.SlabSupportCondition
import com.civileg.app.domain.calculations.base.DeflectionLoadingApplicability
import com.civileg.app.domain.entities.*
import kotlin.math.*

/**
 * تصميم البلاطات الهوردي (Joist / Ribbed Slab) حسب الكود السعودي SBC 304
 *
 * تنفيذ كامل لـ SBC 304-CR-18 (تنسيق ACI 318-14) مع مراعاة الفروق الجوهرية عن ECP و ACI:
 *  - SBC 304 §9.8: Joist construction — rib >= 100 mm, rib depth <= 3.5*width,
 *    clear spacing <= 750 mm, topping >= max(clear/12, 40 mm), joist shear factor 1.1 (§9.8.1.5)
 *  - SBC 304 §22.2: Flexural design (Whitney block, phi format — NO gamma_c/gamma_s)
 *  - SBC 304 §22.5.6.1: Shear Vc = 0.17*sqrt(fc')*bw*d
 *  - SBC 304 Table 6.3.2.1: Effective flange width للـ T-section
 *  - SBC 304 Table 21.2.1(b): phi 0.75 shear; Table 21.2.2: phi 0.90 tension-controlled flexure
 *  - SBC 304 §9.6.1.2: Minimum rib reinforcement
 *
 * الفروق الرئيسية عن ECP 203:
 *  - تنسيق phi (fc' = 0.8*fcu، fy مباشرة) بدل معاملات الجزء γc/γs
 *  - معامل القص: 0.17*sqrt(fc') بدل 0.16*sqrt(fcu/γc)
 *  - حدود هندسية وتسليح أدنى بنصوص §9.8 / §9.6.1.2
 */
class SBCJoistSlab : HordiSlabDesign {

    companion object {
        // SBC 304-CR-18 is ACI 318-14 format: phi factors only, no gamma_c/gamma_s
        private const val PHI_FLEXURE = 0.9  // Table 21.2.2, tension-controlled ("other" transverse reinforcement)
        private const val PHI_SHEAR = 0.75   // Table 21.2.1, shear

        // SBC 304 §9.8.1.2: rib width >= 100 mm
        private const val MIN_RIB_WIDTH = 100.0

        // SBC 304 §9.8.1.3: rib depth <= 3.5 x min width
        private const val MAX_RIB_DEPTH_RATIO = 3.5

        // SBC 304 §9.8.1.4: clear spacing between ribs <= 750 mm
        private const val MAX_CLEAR_SPACING = 750.0

        // Cover to reinforcement (mm) — SBC 304-4.4.1
        private const val MIN_COVER = 20.0

        // Assumed half-bar-diameter for effective depth (mm)
        private const val HALF_BAR_DIA = 10.0

        // SBC 304 §9.8.2.1.1: topping over permanent fillers >= max(clear spacing/12, 40 mm)
        private const val MIN_TOPPING_ABSOLUTE = 40.0

        // SBC 304 §22.5.6.1: Vc = 0.17*lambda*sqrt(fc')*bw*d at Nu=0
        private const val SBC_SHEAR_COEFF = 0.17

        // Practical ceiling on rib reinforcement ratio (no numbered SBC clause for a flat 4% cap)
        private const val MAX_REIN_RATIO = 0.04  // practical ceiling on gross steel; no numbered SBC clause states 4%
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

        val warnings = mutableListOf<Warn>()
        val missingInputWarnings = mutableListOf<String>()
        val codeNotes = mutableListOf<String>()

        // SBC 304 = ACI 318-14 format: cylinder strength fc' = 0.8*fcu, fy direct (no gamma_c/gamma_s)
        val fc = 0.8 * fcu
        val fsd = fy
        val d = totalThickness - MIN_COVER - HALF_BAR_DIA  // effective depth
        codeNotes.add("Effective-depth convention fixed: d = t − ${MIN_COVER.toInt()} (cover) − ${HALF_BAR_DIA.toInt()} (half bar); caller coverMm=${coverMm.toInt()}/linkDiaMm=${linkDiaMm.toInt()}/mainBarDiaMm=${mainBarDiaMm.toInt()} accepted, not threaded. NOTE: this engine is NOT the live factory SBC path — CalculationFactory returns SBCHordiSlabDesign")
        val hf = toppingThickness       // flange (topping) thickness

        // ── SBC 304 Table 6.3.2.1: effective flange width of T-beams ──
        // beff = min(ribSpacing, span/4 + ribWidth)  (overhang <= ln/8 each side + sw/2)
        val beff = min(ribSpacing, span * 1000.0 / 4.0 + ribWidth)

        // ── SBC 304-8.4 geometry checks ──
        val minTopping = max((ribSpacing - ribWidth) / 12.0, MIN_TOPPING_ABSOLUTE)
        // 9.8.1.3 limits the OVERALL depth of the rib, the full depth h, not the stem below the topping.
        val isGeometrySafe = ribWidth >= MIN_RIB_WIDTH &&
                             totalThickness <= MAX_RIB_DEPTH_RATIO * ribWidth &&
                             (ribSpacing - ribWidth) <= MAX_CLEAR_SPACING &&
                             toppingThickness >= minTopping

        if (ribWidth < MIN_RIB_WIDTH) {
            warnFmt(warnings,
                "SBC 304 §9.8.1.2: عرض الضلع %.0f مم أقل من الحد الأدنى %.0f مم",
                "SBC 304 §9.8.1.2: Rib width %.0f mm < minimum %.0f mm",
                ribWidth, MIN_RIB_WIDTH)
        }
        if (totalThickness > MAX_RIB_DEPTH_RATIO * ribWidth) {
            warnFmt(warnings,
                "SBC 304 §9.8.1.3: العمق الكلي للضلع %.0f مم يتجاوز %.1f × عرض الضلع = %.0f مم — البند 9.8.1.8 يوجب التصميم كبلاطات وجسور",
                "SBC 304 §9.8.1.3: Overall rib depth %.0f mm > %.1f x rib width = %.0f mm — 9.8.1.8 requires slab-and-beam design",
                totalThickness, MAX_RIB_DEPTH_RATIO, MAX_RIB_DEPTH_RATIO * ribWidth)
        }
        if ((ribSpacing - ribWidth) > MAX_CLEAR_SPACING) {
            warnFmt(warnings,
                "SBC 304 §9.8.1.4: صافي التباعد بين الضلوع %.0f مم يتجاوز الحد الأقصى %.0f مم",
                "SBC 304 §9.8.1.4: Clear spacing between ribs %.0f mm > maximum %.0f mm",
                ribSpacing - ribWidth, MAX_CLEAR_SPACING)
        }

        // SBC 304 §9.8.2.1.1: topping >= max(clear/12, 40 mm) over permanent fillers
        if (toppingThickness < minTopping) {
            warnFmt(warnings,
                "SBC 304 §9.8.2.1.1: سماكة الطبقة العلوية %.0f مم أقل من الحد الأدنى %.0f مم",
                "SBC 304 §9.8.2.1.1: Topping thickness %.0f mm < minimum %.0f mm",
                toppingThickness, minTopping)
        }

        // ── Flexure Design (SBC 304-4.2) with T-section logic ──
        val bw = ribWidth    // rib (web) width
        val Mu = designMoment * 1e6  // convert kN·m → N·mm

        // Check if neutral axis is in flange (rectangular section behavior)
        // Mu_flange = φ × 0.85 × fc × beff × hf × (d - hf/2)
        val MuFlange = PHI_FLEXURE * 0.85 * fc * beff * hf * (d - hf / 2.0)
        val isNeutralAxisInFlange = Mu <= MuFlange

        val AsReq: Double
        val rho: Double

        if (isNeutralAxisInFlange) {
            // ── Case 1: Neutral axis in flange → design as rectangular section with beff ──
            codeNotes.add("SBC 304 §22.2 (Whitney block): neutral axis in flange — rectangular with beff")

            val Rn = Mu / (PHI_FLEXURE * beff * d * d)
            val m = fsd / (0.85 * fc)
            val discriminant = 1.0 - 2.0 * m * Rn / fsd

            if (discriminant > 0) {
                rho = (1.0 - sqrt(discriminant)) / m
                AsReq = rho * beff * d
            } else {
                warn(warnings,
                    "SBC 304: فشل الانضغاط — زِد العمق أو مقاومة الخرسانة fc",
                    "SBC 304: Compression failure — increase depth or fc")
                rho = 0.025
                AsReq = rho * beff * d
            }
        } else {
            // ── Case 2: Neutral axis in web → T-section design (SBC 304 §22.2) ──
            codeNotes.add("SBC 304 §22.2 (Whitney block): neutral axis in web — T-section design")

            // Moment capacity of flange: M_flange = 0.85 × fc × (beff - bw) × hf × (d - hf/2)
            val Mflange = 0.85 * fc * (beff - bw) * hf * (d - hf / 2.0)
            // Remaining moment on web: M_web = Mu/φ - M_flange
            val MuWeb = Mu / PHI_FLEXURE - Mflange

            if (MuWeb > 0) {
                // Design web as rectangular section for remaining moment
                val RnWeb = MuWeb / (bw * d * d)
                val m = fsd / (0.85 * fc)
                val discriminant = 1.0 - 2.0 * m * RnWeb / fsd

                if (discriminant > 0) {
                    val rhoWeb = (1.0 - sqrt(discriminant)) / m
                    val AsWeb = rhoWeb * bw * d

                    // Steel for flange: As_flange = 0.85 × fc × (beff - bw) × hf / fsd
                    val AsFlange = 0.85 * fc * (beff - bw) * hf / fsd

                    AsReq = AsWeb + AsFlange
                    rho = AsReq / (bw * d)
                } else {
                    warn(warnings,
                        "SBC 304 §22.2: فشل انضغاط القصبة — زِد عرض الضلع أو عمقه",
                        "SBC 304 §22.2: Web compression failure — increase rib width or depth")
                    AsReq = 0.025 * bw * d + 0.85 * fc * (beff - bw) * hf / fsd
                    rho = AsReq / (bw * d)
                }
            } else {
                // Flange alone can carry the moment (unusual but possible)
                val Rn = Mu / (PHI_FLEXURE * beff * d * d)
                val m = fsd / (0.85 * fc)
                val discriminant = 1.0 - 2.0 * m * Rn / fsd
                rho = if (discriminant > 0) (1.0 - sqrt(discriminant)) / m else 0.025
                AsReq = rho * beff * d
            }
        }

        // Reinforcement ceiling used by this legacy engine: 0.375*beta1*fc'/fsd is the balanced-ratio
        // fraction of the pre-2014 codes and carries NO clause number in SBC 304-CR-2018, whose
        // classification is by net tensile strain (21.2.2 with Table 21.2.2; the live SBC path,
        // SBCHordiSlabDesign, applies that rule). The 0.04 gross-area bound is likewise a practical
        // ceiling, not a numbered clause.
        val rhoMax = min(MAX_REIN_RATIO, 0.375 * calculateBeta1(fcu) * fc / fsd)
        if (rho > rhoMax) {
            warnFmt(warnings,
                "سقف نسبة التسليح القديم (0.375 β1 fc'/fsd، بلا بند مرقّم في SBC): ρ=%.4f > ρ_max=%.4f — قد يكون المقطع زائد التسليح",
                "Legacy rho ceiling (0.375 beta1 fc'/fsd, no numbered SBC clause): ρ=%.4f > ρ_max=%.4f — section may be over-reinforced",
                rho, rhoMax)
        }

        // ── Minimum reinforcement — SBC 304 §9.6.1.2: greater of
        // (a) 0.25*sqrt(fc')/fy * bw*d and (b) 1.4/fy * bw*d (rib = T-beam web).
        // The old max(0.15%bd, 1.3%AsReq) misused 9.6.1.3 (the 1.3 rule PERMITS dropping
        // As,min when 4/3 x required is provided; it is not a minimum itself).
        val minAs = max(0.25 * sqrt(fc) / fsd, 1.4 / fsd) * bw * d
        val AsDesign = maxOf(AsReq, minAs)

        // ── Bar selection ──
        val barDia = 12.0  // default bar diameter (mm)
        val barArea = PI * barDia * barDia / 4.0
        val nBars = ceil(AsDesign / barArea).toInt().coerceIn(1, 4)
        val AsProvided = nBars * barArea
        val isAdequatelyProvided = AsProvided >= AsDesign
        if (!isAdequatelyProvided) {
            warnFmt(warnings,
                "SBC 304: التسليح المتاح (%dΦ%.0f = %.0f مم²) أقل من المطلوب %.0f مم² — الترتيب محدود بأربعة أسياخ لكل ضلع؛ وسّع الضلع أو قلّل التباعد",
                "SBC 304: provided reinforcement (%dΦ%.0f = %.0f mm²) < required %.0f mm² — arrangement capped at 4 bars per rib; widen the rib or reduce spacing",
                nBars, barDia, AsProvided, AsDesign)
        }

        // ── Shear Design (SBC 304 §22.5) ──
        // Vc = 0.17*sqrt(fc')*bw*d (22.5.6.1) x phi 0.75 (Table 21.2.1)
        // SBC 304 §9.8.1.5: for joist construction Vc may be 1.1x the 22.5 value (flat,
        // not the engine's invented spacing-gated interpolation, which had no code basis)
        val joistShearFactor = 1.1

        val Vc = SBC_SHEAR_COEFF * sqrt(fc) * bw * d / 1000.0 * PHI_SHEAR * joistShearFactor

        val isShearSafe = designShear <= Vc
        if (!isShearSafe) {
            warnFmt(warnings,
                "SBC 304 §22.5.6.1: قوة القص التصميمية %.1f kN تتجاوز القدرة %.1f kN",
                "SBC 304 §22.5.6.1: Design shear %.1f kN exceeds capacity %.1f kN",
                designShear, Vc)
        }

        // ── Serviceability — Table 9.3.1.1 deemed-to-satisfy l/h (joist per §9.8.1) ──
        // NB: this engine's span arrives in METERS (see beff line below) — convert to mm.
        val serv = HordiDeemedToSatisfy.sbc(span * 1000.0, totalThickness, fy, supportCondition, loadingApplicability)
        if (!serv.evaluated) {
            val w = "Deflection check needs the support condition and loading: ${serv.summary}"
            warn(warnings,
                "فحص الترخيم يحتاج حالة الاستناد ونوع التحميل: ${serv.summary}",
                w)
            missingInputWarnings.add(w)
        } else if (!serv.safe) {
            warn(warnings,
                "الترخيم: فشل شرط الجدول المبسّط: ${serv.summary} — زِد العمق أو حقّق حدود الترخيم المحسوبة وفق SBC 304 9.3.2",
                "Deflection deemed-to-satisfy FAILED: ${serv.summary} — increase depth or satisfy the calculated deflection limits of SBC 304 9.3.2")
        } else {
            codeNotes.add("Deflection deemed-to-satisfy PASS: ${serv.summary}")
        }
        val isSafe = isGeometrySafe && isShearSafe && isAdequatelyProvided && rho <= rhoMax && serv.evaluated && serv.safe
        val utilizationRatio = if (Vc > 0) designShear / Vc else 2.0

        // Named failures, from the same booleans that set assessedFailure below.
        val failedCheckReasons = buildList {
            if (!isGeometrySafe) add("Joist geometry outside the SBC 304 §9.8.1 limits (rib width, overall depth against 3.5 x width, clear spacing, slab over ribs)")
            if (!isShearSafe) add("Design shear exceeds the concrete capacity, SBC 304 §22.5.6.1 with the §9.8.1.5 joist factor")
            if (!isAdequatelyProvided) add("Provided reinforcement is below the required area, capped at 4 bars per rib")
            if (rho > rhoMax) add("Reinforcement ratio above the engine's ceiling (0.375 β1 f'c/fsd, which carries no numbered SBC clause)")
            if (serv.evaluated && !serv.safe) add("Deflection deemed-to-satisfy check failed, SBC 304 Table 9.3.1.1")
        }

        // ── Code notes ──
        codeNotes.add(CodeReference.SBC.SLAB_ONE_WAY)
        codeNotes.add("SBC 304 §9.8: Joist construction (Hordi/ribbed slab)")
        codeNotes.add("phi per SBC 304 Table 21.2.1(b) shear 0.75 and Table 21.2.2 tension-controlled flexure 0.90; fc' = 0.8*fcu, fy direct")
        codeNotes.add(String.format("fcu=%.0f MPa → fcd=%.1f MPa, fsd=%.1f MPa", fcu, fc, fsd))
        codeNotes.add(String.format("beff=%.0f mm (SBC 304 Table 6.3.2.1), bw=%.0f mm", beff, bw))
        codeNotes.add(String.format("d=%.0f mm, As_req=%.1f mm², As_prov=%.1f mm² (%dΦ%.0f)", d, AsReq, AsProvided, nBars, barDia))
        codeNotes.add(String.format("Shear Vc per SBC 304 §22.5.6.1, joist factor=%.2f (§9.8.1.5)", joistShearFactor))

        return SlabDesignResult(
            requiredReinforcement = AsReq,
            providedReinforcement = AsProvided,
            barDiameter = barDia,
            barSpacing = ribSpacing,
            minThickness = totalThickness,
            shearCapacity = Vc,
            isSafe = isSafe,
            utilizationRatio = utilizationRatio,
            warnings = warnings.map { it.display },
            warningsEn = warnings.map { it.en },
            missingInputWarnings = missingInputWarnings,
            codeNotes = codeNotes,
            bondClassAssessed = false, // bar surface/bond not assessed by this engine
            barBondClass = barBondClass, // caller selection carried for traceability, NOT assessed
            serviceabilityAssessed = serv.assessed, // Table 9.3.1.1 deemed-to-satisfy performed
            assessedFailure = !(isGeometrySafe && isShearSafe && isAdequatelyProvided && rho <= rhoMax) || (serv.evaluated && !serv.safe),
            failedCheckReasons = failedCheckReasons,
            utilizationIsFailureMarker = !(Vc > 0), // the 2.0 fallback, no measured ratio
            utilizationMarkerCheck = if (!(Vc > 0)) "concrete shear capacity is zero at the entered strength, so no ratio exists" else null
        )
    }

    /**
     * β₁ factor per SBC 304 / ACI 318-19 §22.2.2.4.1
     * β₁ = 0.85 for fc' ≤ 28 MPa, reduces by 0.05 per 7 MPa above 28, min 0.65
     */
    private fun calculateBeta1(fcu: Double): Double {
        val fcPrime = 0.8 * fcu  // cylinder strength approximation
        return if (fcPrime <= 28.0) 0.85
        else (0.85 - 0.05 * (fcPrime - 28.0) / 7.0).coerceAtLeast(0.65)
    }
}
