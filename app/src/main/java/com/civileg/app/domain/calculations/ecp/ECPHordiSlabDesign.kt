package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.Warn
import com.civileg.app.domain.calculations.warn

import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.entities.BarBondClass
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.calculations.base.HordiSlabDesign
import com.civileg.app.domain.calculations.base.HordiDeemedToSatisfy
import com.civileg.app.domain.calculations.base.SlabSupportCondition
import com.civileg.app.domain.calculations.base.DeflectionLoadingApplicability
import com.civileg.app.domain.entities.LoadCombination
import com.civileg.app.domain.entities.SlabDesignResult
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.PI
import kotlin.math.sqrt

/**
 * ECP 203-2025 Hordi/Ribbed/Joist slab rib estimate (supplied primary scan).
 *
 * Limit-state format with embedded material factors (γc, γs) — no ACI φ factors.
 *  - Flexure: §4-2-1-2-أ Eq. 4-1/4-2, equivalent block on the rectangular WEB
 *    (no T-flange credit in this estimate), lever-arm cap y ≤ 0.95d,
 *    ductility c/d ≤ Table 4-1 read from ECP2025FlexureLimits, the shared copy
 *    of the Table 4-1 rows and of the linear interpolation between them (the tank
 *    already reads it; ECPBeam still carries a private copy of the same rows and
 *    the same interpolation, so the rib and the beam agree on the same steel).
 *  - Minimum steel: §4-2-1-2-ح Eq. 4-9 via ECP2020JoistRules.
 *  - Shear: §4-2-2-1 concrete-only basis Eq. 4-29 through
 *    ECP2020JoistRules, gated by the shallow-rib exception §4-2-2-1-6-د-2.
 *    The exception only waives the link requirement when eligible;
 *    the code does not prohibit links. Shear reinforcement DESIGN is outside
 *    this engine's scope, so ribs outside the exception or beyond the
 *    concrete-only capacity cannot be qualified here.
 *
 * Geometry inputs (caller-supplied or interface defaults 25/8/12, not code
 * minima): cover to link outside, link diameter, main bar diameter.
 * Effective depth d = t − cover − link − bar/2.
 * Bond class is inferred from fy (≤240 mild) because the interface carries no
 * bar-type input; aggregate-dependent bar spacing is unchecked.
 * The per-case grounded review (ECP2020JoistCaseReview) owns declared
 * detailing; this estimate never authorizes an adopted schedule.
 */
class ECPHordiSlabDesign : HordiSlabDesign {

    companion object {
        private const val GAMMA_C = 1.5
        private const val GAMMA_S = 1.15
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
        // ── InputGuard (ADR-010) — ECP 203 ──
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)
        // ECP 203-2025 clause 2-2-5-1 lists the bar grades: plain bars at 240 N/mm2, ribbed bars at 350, 400,
        // 420, 500, 600 and 700; no grade lies between 240 and 350, and Table 2-13 permits no concrete grade
        // with fy above 700. A rib given a value outside those grades is refused here, before any limit is
        // computed, instead of being designed as if the section had a grade the code does not list.
        require(fy <= 240.0 || fy >= 350.0) {
            "ECP 203-2025 clause 2-2-5-1 lists no bar grade between 240 and 350 N/mm2 " +
                "(plain 240; ribbed 350, 400, 420, 500, 600, 700): fy = $fy N/mm2 is not a code grade / " +
                "البند 2-2-5-1: لا توجد درجة حديد بين 240 و350 N/mm2 (أملس 240؛ مشرشر 350، 400، 420، 500، 600، 700)، " +
                "والقيمة fy = $fy N/mm2 ليست درجة مدرجة"
        }
        require(fy <= 700.0) {
            "ECP 203-2025 Table 2-13 permits no concrete grade with fy above 700 N/mm2: fy = $fy N/mm2 is not a code grade / " +
                "جدول 2-13: لا توجد درجة خرسانة مسموحة مع حديد تتجاوز قيمته 700 N/mm2، والقيمة fy = $fy N/mm2 ليست درجة مدرجة"
        }
        InputGuard.positive("ribWidth", ribWidth)
        InputGuard.positive("ribSpacing", ribSpacing)
        InputGuard.positive("totalThickness", totalThickness)
        InputGuard.positive("toppingThickness", toppingThickness)
        InputGuard.nonNegative("designMoment", designMoment)
        InputGuard.nonNegative("designShear", designShear)
        InputGuard.require(toppingThickness < totalThickness, "Topping must be thinner than total slab thickness")
        InputGuard.positive("span", span)
        InputGuard.notNull("loadCombination", loadCombination)
        InputGuard.positive("coverMm", coverMm)
        InputGuard.positive("linkDiaMm", linkDiaMm)
        InputGuard.positive("mainBarDiaMm", mainBarDiaMm)

        val warnList = mutableListOf<Warn>()
        val missingInputWarnings = mutableListOf<String>()
        // The checks that failed, named as they fail, so the verdict never has to infer a reason from
        // warning text. Filled wherever a check can fail, and passed on with the result.
        val failedCheckReasons = mutableListOf<String>()
        val codeNotes = mutableListOf<String>()
        // Edition named by the clauses this engine implements (Eq 4-1/4-2, 4-9, 4-29, Tables 4-1 and 4-10 of ECP 203-2025), not the 2020 case-review constant.
        codeNotes.add("ECP 203-2025 limit-state rib estimate; γc=$GAMMA_C, γs=$GAMMA_S embedded, no φ factors")
        codeNotes.add("Geometry inputs: cover ${coverMm.toInt()} mm to link outside, ${linkDiaMm.toInt()} mm link, ${mainBarDiaMm.toInt()} mm main bars — caller inputs or interface defaults, not code minima")

        // Bar surface/bond classification is an explicit input. fy alone does
        // not establish it; UNKNOWN takes the conservative Eq. 4-9 plain-bar
        // floor and is reported as an ESTIMATE, never as acceptance.
        val deformed = when (barBondClass) {
            BarBondClass.DEFORMED -> true
            BarBondClass.PLAIN -> false
            BarBondClass.UNKNOWN -> false // conservative envelope
        }
        when (barBondClass) {
            BarBondClass.UNKNOWN -> codeNotes.add("ESTIMATE, not acceptance: bar surface/bond UNKNOWN — Eq. 4-9 applies the conservative plain-bar floor (0.25%) for fy = ${fy.toInt()} N/mm²; declare barBondClass to qualify")
            else -> codeNotes.add("Bar surface declared by caller: $barBondClass — Eq. 4-9 ${if (deformed) "deformed-bar" else "plain-bar"} floor applied")
        }

        // Effective depth to the main-bar centre inside the link.
        val d = totalThickness - coverMm - linkDiaMm - mainBarDiaMm / 2.0
        InputGuard.positive("effectiveDepth(t - cover - link - bar/2)", d)

        val fc = fcu / GAMMA_C
        val fyd = min(fy, 500.0) / GAMMA_S

        // ── Flexure — §4-2-1-2-أ, Eq. 4-1/4-2 (rectangular web, no flange credit) ──
        val Mu = designMoment * 1e6 // N.mm
        val blockK = 0.67 * fc * ribWidth // 0.67·(fcu/γc)·b  [N/mm]
        val disc = blockK * d * blockK * d - 2.0 * blockK * Mu
        var flexureSafe = true
        var flexureFailedCheck: String? = null // first failed flexure/layout check, named with its clause for the utilisation display
        val asCalc: Double
        if (disc < 0.0) {
            flexureSafe = false
            flexureFailedCheck = "flexure, applied moment exceeds the web resistance, ECP 203-2025 Eq. 4-1/4-2"
            asCalc = Double.POSITIVE_INFINITY
            warn(warnList,
                "الانحناء غير كافٍ: عزم التصميم Mu يتجاوز مقاومة الشبكة المسلحة أحادياً وفق المعادلتين 4-1/4-2 — كبّر الضلع",
                "Flexure inadequate: applied Mu exceeds the singly reinforced web resistance per Eq. 4-1/4-2 — enlarge rib")
        } else {
            var solved = (blockK * d - sqrt(disc)) / fyd
            // Lever-arm cap y ≤ 0.95d: shallow stress blocks use y = 0.95d.
            val aSolved = solved * fyd / blockK
            if (aSolved < 0.1 * d) solved = Mu / (fyd * 0.95 * d)
            asCalc = solved
        }

        // ── Minimum flexural steel — §4-2-1-2-ح, Eq. 4-9 ──
        val asMin = if (asCalc.isFinite()) {
            ECP2020JoistRules.minimumFlexuralSteelMm2(fcu, fy, ribWidth, totalThickness, d, asCalc, deformed)
        } else Double.POSITIVE_INFINITY
        val asRequired = max(asCalc, asMin)

        // ── Ductility / neutral-axis limit — Table 4-1 from the shared table ──
        // ECP2025FlexureLimits holds the Table 4-1 rows (240: 0.50, 350: 0.45, 400: 0.42, 420: 0.41,
        // 500: 0.39, 600: 0.36, 700: 0.33) and takes the next HIGHER grade for a fy between rows, which is
        // the lower and stricter limit: fy 360 reads 0.42 (the 400 row) and fy 280 reads 0.45 (the 350 row).
        // The beam and the tank read the same object, so every engine applies one copy of the printed column.
        val cMaxOverD = ECP2025FlexureLimits.cMaxOverD(fy)
        val cMaxText = String.format("%.3f", cMaxOverD)
        if (asRequired.isFinite()) {
            val cOverD = asRequired * fyd / blockK / (0.8 * d)
            if (cOverD > cMaxOverD) {
                flexureSafe = false
                flexureFailedCheck = "ductility c/d ${String.format("%.3f", cOverD)} > $cMaxText, ECP 203-2025 Table 4-1"
                warn(warnList,
                    "الضلع يتجاوز حد المطاوعة للمحور المتعادل: c/d = ${String.format("%.3f", cOverD)} > $cMaxText (ECP 203-2025 جدول 4-1) — كبّر الضلع",
                    "Rib exceeds the ductility neutral-axis limit: c/d = ${String.format("%.3f", cOverD)} > $cMaxText (ECP 203-2025 Table 4-1) — enlarge rib")
            }
        }

        // ── Discrete bar adoption — no silent count cap ──
        val barArea = PI * mainBarDiaMm * mainBarDiaMm / 4.0
        val nBars: Int
        val asProvided: Double
        if (asRequired.isFinite()) {
            // at least 2 bars: the design reference (a rib row holds >= 2 bars), the same rule BeamBarLayout enforces below
            nBars = ceil(asRequired / barArea).toInt().coerceAtLeast(com.civileg.app.domain.calculations.beam.BeamBarLayout.MIN_BARS_PER_ROW)
            asProvided = nBars * barArea
        } else {
            nBars = 0
            asProvided = 0.0
        }

        // ── Adopted-layout ductility — Table 4-1 re-evaluated on asProvided ──
        // Discrete bar rounding raises As above the required area; a required
        // area just under the c/d limit can round up across it (lead review).
        if (flexureSafe && asRequired.isFinite() && asProvided > 0.0) {
            val cOverDAdopted = asProvided * fyd / blockK / (0.8 * d)
            if (cOverDAdopted > cMaxOverD) {
                flexureSafe = false
                flexureFailedCheck = "adopted layout ductility c/d ${String.format("%.3f", cOverDAdopted)} > $cMaxText, ECP 203-2025 Table 4-1"
                warn(warnList,
                    "التسليح المعتمد $nBars × ${mainBarDiaMm.toInt()} مم يرفع c/d إلى ${String.format("%.3f", cOverDAdopted)} > $cMaxText (ECP 203-2025 جدول 4-1) رغم نجاح المساحة المطلوبة — كبّر الضلع؛ تسليح الضغط غير ممثل في هذا التقدير",
                    "Adopted layout $nBars × ${mainBarDiaMm.toInt()} mm raises c/d to ${String.format("%.3f", cOverDAdopted)} > $cMaxText (ECP 203-2025 Table 4-1) although the required area passed — enlarge rib; compression reinforcement not modelled")
            }
        }

        // ── Bars by rib width — the design reference (n = (b - 25)/(dia + 25), at most 3 rows,
        //    at least 2 bars per row); more than one row moves the steel centroid up, so d is reduced and flexure re-checked ──
        if (asRequired.isFinite() && flexureSafe) {
            val lay = com.civileg.app.domain.calculations.beam.BeamBarLayout.layout(
                com.civileg.app.domain.calculations.beam.BeamBarLayout.Code.ECP, ribWidth, mainBarDiaMm.toInt(), nBars, coverMm, linkDiaMm)
            codeNotes.add("Rib bar layout: ${lay.sentence}")
            if (!lay.ok) {
                flexureSafe = false
                flexureFailedCheck = "bar layout, ${lay.problem ?: "bars do not fit the rib"}${if (lay.problem?.contains("the design reference") == true) "" else " (the design reference)"}"
                // The specific reason comes from BeamBarLayout, which generates English only: the Arabic line states the
                // finding and the reason itself stays in the English export and in the layout note above.
                warn(warnList,
                    "الأسياخ لا تتسع في هذا الضلع بالترتيب المطلوب؛ كبّر الضلع أو استخدم أسياخاً أكبر",
                    lay.problem ?: "Bars do not fit the rib")
            } else if (lay.rows.size > 1) {
                val dRows = d - (lay.centroidMm - lay.rowCentroidMm[0])
                val aBlock = asProvided * fyd / blockK
                val mCap = asProvided * fyd * (dRows - aBlock / 2.0)
                codeNotes.add("Effective depth reduced from ${String.format("%.0f", d)} to ${String.format("%.0f", dRows)} mm (${lay.rows.size} rows); flexural resistance with it ${String.format("%.1f", mCap / 1e6)} kN.m per rib against ${String.format("%.1f", designMoment)} kN.m")
                if (mCap < Mu - 1e-6) {
                    flexureSafe = false
                    flexureFailedCheck = "multi-row flexure, d falls to ${String.format("%.0f", dRows)} mm and the rib resists ${String.format("%.1f", mCap / 1e6)} kN.m < ${String.format("%.1f", designMoment)} kN.m (the design reference)"
                    warn(warnList,
                        "مع ${lay.rows.size} صفوف ينخفض d إلى ${String.format("%.0f", dRows)} مم ويقاوم الضلع ${String.format("%.1f", mCap / 1e6)} ك.ن.م < ${String.format("%.1f", designMoment)} ك.ن.م — كبّر الضلع أو استخدم أسياخاً أكبر",
                        "With ${lay.rows.size} rows d falls to ${String.format("%.0f", dRows)} mm and the rib resists ${String.format("%.1f", mCap / 1e6)} kN.m < ${String.format("%.1f", designMoment)} kN.m — enlarge the rib or use larger bars")
                }
            }
        }

        // ── Shear — §4-2-2-1 concrete-only basis, shallow-rib exception §4-2-2-1-6-د-2 ──
        val concreteOnlyEligible = ECP2020JoistRules.concreteOnlyGeometryEligible(totalThickness, toppingThickness, ribWidth)
        val vc = ECP2020JoistRules.concreteOnlyShearKn(fcu, ribWidth, d) // Eq. 4-29
        var shearSafe = true
        if (!concreteOnlyEligible) {
            shearSafe = false
            warn(warnList,
                "عمق الضلع ${totalThickness.toInt()} مم يتجاوز استثناء الخرسانة وحدها في البند 4-2-2-1-6-د-2 (الأقصى بين 250 و2.5×سماكة الطبانة وbw/2)؛ الاستثناء يعفي من الأذرع عند انطباقه فقط، والكود لا يمنعها، لكن تصميم تسليح القص خارج نطاق هذا المحرك، فلا يمكن تأهيل الضلع هنا",
                "Rib depth ${totalThickness.toInt()} mm exceeds the concrete-only exception of §4-2-2-1-6-d-2 (max(250, 2.5×topping, bw/2)); the exception only waives links when eligible — the code does not prohibit them, but shear reinforcement design is outside this engine's scope, so the rib cannot be qualified here")
        } else if (designShear > vc) {
            shearSafe = false
            warn(warnList,
                "قوة القص التصميمية ${String.format("%.1f", designShear)} ك.ن تتجاوز سعة الخرسانة وحدها ${String.format("%.1f", vc)} ك.ن (المعادلة 4-29)؛ البند 4-2-2-1-6-د-2 لا يمنع الأذرع، لكن تصميمها خارج نطاق هذا المحرك — كبّر الضلع",
                "Shear demand ${String.format("%.1f", designShear)} kN exceeds the concrete-only capacity ${String.format("%.1f", vc)} kN (Eq. 4-29); §4-2-2-1-6-d-2 does not prohibit links, but designing them is outside this engine's scope — enlarge rib")
        } else {
            codeNotes.add("Concrete-only shear basis (Eq. 4-29) under §4-2-2-1-6-d-2 shallow-rib exception")
        }

        val areaSufficient = com.civileg.app.domain.calculations.utils.HordiBarAdoption
            .areaIsSufficient(asRequired, asProvided)
        val shearUtilization = if (vc > 0) designShear / vc else Double.POSITIVE_INFINITY
        val areaUtilization = if (asProvided > 0) asRequired / asProvided else Double.POSITIVE_INFINITY
        val utilizationRatio = maxOf(shearUtilization, areaUtilization, if (flexureSafe) 0.0 else 2.0)
        // UNKNOWN bond class is an unassessed material input: it gates isSafe
        // (machine-readable), not just the notes — an estimate cannot be accepted.
        val bondAssessed = barBondClass != BarBondClass.UNKNOWN
        if (!bondAssessed) {
            val w = "Bar surface/bond class UNKNOWN — result is a conservative estimate and cannot be accepted; declare barBondClass to qualify"
            warn(warnList,
                "تصنيف سطح السيخ/التماسك غير محدد — النتيجة تقدير متحفظ ولا يمكن قبولها؛ حدد barBondClass للتأهيل",
                w)
            missingInputWarnings.add(w)
        }
        // ── Serviceability — Table 4-10 deemed-to-satisfy Ln/t (ribbed slabs) ──
        val serv = HordiDeemedToSatisfy.ecp(span, totalThickness, fy, supportCondition, loadingApplicability, ribWidth, ribSpacing)
        // One note per outcome, from the deflection family: the state decides which sentence is printed, and
        // the clause list decides what the reader can check. The former §4-4-9 citation is gone: that number
        // is not on the printed chapter-4 pages, so the sentence names the requirement and no number.
        val servSite = "ECPHordiSlabDesign.design"
        val servNote = when {
            !serv.assessed -> com.civileg.app.domain.calculations.base.DeflectionNote.missingInput(
                DesignCode.ECP, false,
                "enter the support condition and the loading applicability to run the deemed-to-satisfy check: ${serv.summary}",
                servSite,
                // The Arabic summary is empty on some of this engine's not-assessed paths, so the twin carries the
                // instruction alone rather than ending on a colon with nothing after it.
                ar = "أدخل حالة الاستناد وتطبيق الأحمال لتشغيل فحص جدول 4-10" +
                    if (serv.summaryAr.isNotBlank()) ": ${serv.summaryAr}" else "")
            !serv.safe -> com.civileg.app.domain.calculations.base.DeflectionNote.notImplemented(
                DesignCode.ECP, false,
                "${serv.summary}; the Table 4-10 ratio is not met, so a detailed deflection calculation is required and this page does not perform it",
                servSite,
                ar = "${serv.summaryAr}؛ نسبة جدول 4-10 غير محققة، فحساب الترخيم التفصيلي مطلوب وهذه الصفحة لا تجريه")
            else -> com.civileg.app.domain.calculations.base.DeflectionNote.exempt(DesignCode.ECP, false, serv.summary, serv.summaryAr, servSite)
        }
        if (!serv.assessed) {
            // Unknown exemption conditions can never be SAFE: INCOMPLETE until declared/computed. The warning carries
            // both languages: the note's Arabic twin is the display text, the English is what the report exports, so
            // a reader in either language gets the same sentence rather than an English one on an Arabic card.
            val neededEn = "Enter the inputs for the deflection check: " + servNote.text
            val neededAr = "أدخل مدخلات فحص الترخيم: " + servNote.textAr
            warn(warnList, neededAr, neededEn)
            missingInputWarnings.add(neededEn)
        } else if (!serv.safe) {
            val w = "Deflection deemed-to-satisfy FAILED: ${serv.summary} — increase depth or verify by detailed deflection calculation (§4-3-1-1)"
            warn(warnList,
                "الترخيم بشرط deemed-to-satisfy غير محقق: ${serv.summaryAr} — زد العمق أو تحقق بحساب ترخيم تفصيلي (البند 4-3-1-1)",
                w)
            failedCheckReasons.add(w)
        } else {
            codeNotes.add("Deflection deemed-to-satisfy PASS: ${serv.summary}")
        }

        val isSafe = flexureSafe && shearSafe && areaSufficient && bondAssessed && serv.assessed && serv.safe

        // The remaining failed checks, named from the same booleans that set assessedFailure. The
        // flexure name is the one this engine already builds for the utilisation display.
        if (!flexureSafe) failedCheckReasons.add(flexureFailedCheck ?: "Flexural check failed (ECP 203-2025 rib section)")
        if (!shearSafe) failedCheckReasons.add("Concrete-only shear check failed, ECP 203-2025 §4-2-2-1-6-d-2 / Eq. 4-29")
        if (!areaSufficient) failedCheckReasons.add("Adopted main bars provide less than the calculated required steel area")

        if (!areaSufficient) warn(warnList,
            "الأسياخ الرئيسية المعتمدة توفر أقل من مساحة التسليح المطلوبة المحسوبة",
            "Adopted main bars provide less than the calculated required steel area")
        codeNotes.add("Estimate scope: positive-moment rectangular-web rib section + concrete-only shear. Anchorage, T-flange credit, negative moment and adopted detailing are outside this estimate — see ECP2020JoistCaseReview for declared cases.")
        if (!serv.assessed) codeNotes.add(servNote.line())

        return SlabDesignResult(
            requiredReinforcement = if (asRequired.isFinite()) asRequired else Double.POSITIVE_INFINITY,
            providedReinforcement = asProvided,
            barDiameter = mainBarDiaMm,
            barSpacing = ribSpacing,
            minThickness = totalThickness,
            shearCapacity = vc,
            isSafe = isSafe,
            utilizationRatio = utilizationRatio,
            warnings = warnList.map { it.display }, warningsEn = warnList.map { it.en },
            missingInputWarnings = missingInputWarnings,
            codeNotes = codeNotes,
            bondClassAssessed = bondAssessed,
            barBondClass = barBondClass,
            serviceabilityAssessed = serv.evaluated, // the Ln/t ratio was computed
            serviceabilityCodeAcceptance = serv.assessed, // true here: ECP 203-2025 Table 4-10 has a ribbed-slab row
            assessedFailure = !(flexureSafe && shearSafe && areaSufficient) || (serv.assessed && !serv.safe),
            failedCheckReasons = failedCheckReasons,
            // the 2.0 at the utilizationRatio line is a marker only when it is the value actually chosen
            utilizationIsFailureMarker = !flexureSafe && maxOf(shearUtilization, areaUtilization) < 2.0,
            utilizationMarkerCheck = if (!flexureSafe && maxOf(shearUtilization, areaUtilization) < 2.0) flexureFailedCheck else null,
            utilizationMeasuredRatio = if (!flexureSafe && maxOf(shearUtilization, areaUtilization) < 2.0) maxOf(shearUtilization, areaUtilization) else null
        )
    }
}

