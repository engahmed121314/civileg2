package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.calculations.utils.WaffleFormwork
import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.calculations.base.*
import com.civileg.app.domain.entities.*
import com.civileg.app.domain.usecases.AnalyzeRebarInventory
import kotlin.math.*

/**
 * تصميم البلاطات المتقدم حسب الكود الأمريكي ACI 318
 * يغطي:
 * - بلاطة مسطحة بدون كمرات (Flat Plate) - ACI 8.10 Direct Design Method
 * - بلاطة مسطحة مع بلاطة منخفضة (Flat Slab with Drop Panels) - ACI 8.10 + 8.10.3
 * - بلاطة بلكات مجوفة / كمريتات (One-Way Ribbed/Hordi) - ACI 7.6
 * - بلاطة وافل اتجاهين (Two-Way Waffle) - ACI 8.10 + 7.6
 * - بلاطة كابولية (Cantilever Slab) - ACI 8.3.1.1
 *
 * المراجع:
 * - ACI 318 البند 7 (أبعاد البلاطات)
 * - ACI 318 البند 8 (البلاطات ذات الاتجاهين - طريقة التصميم المباشر)
 * - ACI 318 البند 22.5-22.6 (القص وقص الاختراق)
 * - ACI 318 البند 24 (الانحراف)
 * - ACI 318 البند 7.6.1.1 (الحد الأدنى للتسليح)
 * - ACI 318 البند 22.2.2.4.1 (معامل β₁ الديناميكي)
 *
 * ملاحظة: استخدام طريقة Rn-ρ حسب ACI 318 (وليس طريقة K الخاصة بـ ECP)
 */
private const val PHI_SHEAR_TOPPING = 0.75  // ACI 318 21.2.1, shear for nonprestressed members

class ACIAdvancedSlab(
    /**
     * The SBC 304 Table 20.6.1.3.1 row this design is covered by. Required: the engine picks no row
     * and holds no cover of its own, so a caller that names none is refused at construction rather than
     * designed against a number the code did not give. Same shape as SBCAdvancedSlab.designSlab.
     */
    private val coverRow: com.civileg.app.domain.calculations.sbc.SBCAdvancedSlab.SbcCoverRow? = null
) {

    /** The cover the caller named, or the refusal: this engine has no default cover. */
    private val coverMm: Double = (coverRow ?: noCoverRow()).coverMm

    private fun noCoverRow(): Nothing = throw IllegalArgumentException(
        "SBC 304 Table 20.6.1.3.1 gives the cover by exposure condition and bar size, so this design needs " +
            "the printed row that matches the member: pass coverRow. The engine has no default. / " +
            "\u062d\u062f\u062f \u0635\u0641 \u0627\u0644\u062a\u0639\u0631\u0636 \u0645\u0646 \u062c\u062f\u0648\u0644 20.6.1.3.1: \u0627\u0644\u063a\u0637\u0627\u0621 \u064a\u0639\u062a\u0645\u062f \u0639\u0644\u0649 \u062d\u0627\u0644\u0629 \u0627\u0644\u062a\u0639\u0631\u0636 \u0648\u0642\u0637\u0631 \u0627\u0644\u0633\u064a\u062e\u060c \u0648\u0644\u0627 \u064a\u062e\u062a\u0627\u0631 \u0627\u0644\u0645\u062d\u0631\u0643 \u0635\u0641\u0627\u064b \u0628\u062f\u0644\u0627\u064b \u0645\u0646\u0643."
    )

    /**
     * d = thickness - cover - half the bar. One place forms an effective depth on this page; every site below
     * reads it, and the cover it is given is the exposure row the caller named, never a literal.
     *
     * The bar is a parameter and it is the bar DIAMETER, not the radius - the helper halves it, because d is the depth
     * to the centroid of the tension steel. Every site passes a bar: the seed constant its own line has always assumed
     * ([SEED_BAR_SLAB_MM], [SEED_BAR_DROP_MM], [SEED_BAR_TOPPING_MM]) to form the first As, and then the diameter the
     * design chose, so the depth a result reports is the depth of the section that was designed. The punching sites
     * take the bar as an argument, because the bar is chosen in the flexure design and the punching check runs after it.
     */
    private fun effectiveDepth(thicknessMm: Double, coverMm: Double, barMm: Double): Double =
        thicknessMm - coverMm - barMm / 2.0

    private val baseSlab = ACISlab()

    companion object {
        // ACI 21.2.1: معاملات التخفيض
        const val PHI_FLEXURE = 0.90
        const val PHI_SHEAR = 0.75

        // ACI 7.6.1.1: الحد الأدنى للتسليح (للفولاذ ذي إجهاد خضوع ≤ 420 MPa)
        const val MIN_REIN_RATIO = 0.0018

        // أقطار السيخ المتاحة (مم) - قياس متري
        val BAR_DIAMETERS = listOf(10.0, 12.0, 14.0, 16.0, 18.0, 20.0, 22.0, 25.0)

        /**
         * The bar each site assumes BEFORE the design chooses one, in mm. They are the diameters the sites' own
         * lines have always carried - a Dia 12 slab bar, a Dia 16 drop bar, a Dia 6 topping bar - and they are a
         * SEED, not a design decision: every site forms its first As on its seed, chooses a bar, and then re-forms
         * its effective depth on the bar the design chose. Each site does that once and says in a comment that it
         * is one pass and not a fixed point.
         */
        const val SEED_BAR_SLAB_MM = 12.0
        const val SEED_BAR_DROP_MM = 16.0
        const val SEED_BAR_TOPPING_MM = 6.0
    }

    // ============================================================
    // نقطة الدخول الرئيسية - تصميم شامل حسب ACI 318
    // ============================================================

    /**
     * تصميم شامل للبلاطة حسب النوع والكود الأمريكي
     * @param slabType نوع البلاطة (FlatPlate, FlatSlab, Hordi, Waffle, etc.)
     * @param fcu مقاومة الخرسانة للمكعب (MPa)
     * @param fy إجهاد خضوع الفولاذ (MPa)
     * @param deadLoad الحمل الميت (kN/m²) - خدمي
     * @param liveLoad الحمل الحي (kN/m²) - خدمي
     * @param inventory مخزون الحديد (اختياري)
     * @param loadCombination حالة التحميل
     */
    fun designSlab(
        slabType: SlabType,
        fcu: Double,
        fy: Double,
        deadLoad: Double,
        liveLoad: Double,
        inventory: RebarInventory? = null,
        loadCombination: LoadCombination
    ): AdvancedSlabResult {
        // ── InputGuard: loud failures, no silent zeros (ADR-010) ──
        InputGuard.notNull("slabType", slabType)
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)
        InputGuard.nonNegative("deadLoad", deadLoad)
        InputGuard.nonNegative("liveLoad", liveLoad)
        InputGuard.notNull("loadCombination", loadCombination)

        if (slabType is SlabType.Waffle) return com.civileg.app.domain.calculations.base.SBCWaffleReview.advanced(slabType, fcu, fy, true)

        val warnings = mutableListOf<String>()
        val codeNotes = mutableListOf<String>()

        // تحويل مقاومة المكعب لمقاومة الأسطوانة: f'c = 0.8 × fcu
        val fcPrime = 0.8 * fcu
        codeNotes.add(String.format("ACI 318: fcu=%.0f MPa → fc'=0.8×fcu=%.0f MPa", fcu, fcPrime))
        codeNotes.add(String.format("φ_flexure=%.1f, φ_shear=%.1f (ACI 21.2.1)", PHI_FLEXURE, PHI_SHEAR))

        // ACI 318 5.3.1 prints the pair 1.2D + 1.6L, and it is applied here as a pair. The single 1.4 this
        // replaced was the average of the two factors, exact only where dead equalled live.
        val totalLoad = aciFactoredLoad(loadCombination, deadLoad, liveLoad)
        val (gammaDead, gammaLive) = loadCombination.getLoadFactors(DesignCode.ACI)
        codeNotes.add(
            String.format(
                java.util.Locale.US,
                "wu = %.2fD + %.2fL = %.2f×%.2f + %.2f×%.2f = %.2f kN/m² (ACI 318 5.3.1)",
                gammaDead, gammaLive, gammaDead, deadLoad, gammaLive, liveLoad, totalLoad
            )
        )

        // β₁ حسب ACI 22.2.2.4.1
        val beta1 = computeBeta1(fcPrime)
        codeNotes.add(String.format("β₁ = %.3f (ACI 22.2.2.4.1)", beta1))

        // التصميم حسب نوع البلاطة
        val flexureResult = when (slabType) {
            is SlabType.FlatPlate -> designFlatPlate(slabType, fcPrime, fy, totalLoad)
            is SlabType.FlatSlab -> designFlatSlabWithDrop(slabType, fcPrime, fy, totalLoad)
            is SlabType.Hordi -> designRibbedSlab(slabType, fcPrime, fy, totalLoad)
            is SlabType.Waffle -> designWaffleSlab(slabType, fcPrime, fy, totalLoad)
            is SlabType.Solid -> designSolidSlab(slabType, fcPrime, fy, totalLoad, loadCombination)
            is SlabType.OneWay -> designOneWayAdvanced(slabType, fcPrime, fy, totalLoad, loadCombination)
            is SlabType.TwoWay -> designTwoWayAdvanced(slabType, fcPrime, fy, totalLoad, loadCombination)
            is SlabType.PostTensioned -> designPostTensionedSimple(slabType, fcPrime, fy, totalLoad)
            is SlabType.Precast -> designPrecastSimple(slabType, fcPrime, fy, totalLoad, loadCombination)
        }

        // فحص القص العادي
        val shearCheck = checkSlabShear(slabType, fcPrime, totalLoad)

        // Deflection: no sourced calculation exists on this page, so the optional check reports no row and no
        // verdict. The scope is stated in the notes instead, naming the clauses and the quantities the page lacks.
        val deflectionCheck: DeflectionCheckResult? = null

        // فحص قص الاختراق (للبلاطات المسطحة والوافل)
        // The punching section passes through the steel the flexure design placed, so the check runs after that design
        // and takes its bar: d is formed on the bar the design chose, not on a bar this check assumed. Both paths below
        // always choose one (selectEconomicalBar returns a diameter), so the argument is a real number; a design that
        // somehow returned none would carry NaN into the comparison below, which reads not-safe rather than safe.
        val punchingCheck = when (slabType) {
            // The page enters the panel in metres; checkPunchingShear works in millimetres throughout, so the
            // panel is converted here. Feeding metres made the net loaded area negative for any normal panel,
            // which turned the demand negative and the check into a silent pass.
            is SlabType.FlatPlate -> checkPunchingShear(
                slabType.thickness, slabType.columnSize, slabType.columnSize,
                slabType.panelLength * 1000.0, slabType.panelWidth * 1000.0, fcPrime, totalLoad,
                flexureResult.barDiameter
            )
            is SlabType.FlatSlab -> checkPunchingShearWithDrop(slabType, fcPrime, totalLoad, flexureResult.barDiameter)
            is SlabType.Waffle -> null // early-returned sourced review has no punching assessment
            else -> null
        }

        // حساب الكميات
        val concreteVolume = calculateConcreteVolume(slabType)
        val formworkArea = calculateFormworkArea(slabType)

        // تحليل المخزون
        val inventoryAnalysis = inventory?.let { inv ->
            analyzeInventory(flexureResult, slabType, inv)
        }

        // جمع التحذيرات
        if (flexureResult.warnings.isNotEmpty()) warnings.addAll(flexureResult.warnings)
        if (!shearCheck.isSafe) warnings.add("⚠️ ACI 22.5: Shear capacity exceeded!")
        if (punchingCheck?.isSafe == false) {
            warnings.add("⚠️ ACI 22.6: Punching shear failure! Use shear heads or increase thickness")
        }

        codeNotes.add(getCodeReference(slabType))
        codeNotes.add(ACI_DEFLECTION_SCOPE_NOTE_EN)
        codeNotes.add(ACI_DEFLECTION_SCOPE_NOTE_AR)
        // The punching check's own working belongs on the page with every other check's notes: the notes card at the
        // foot of the results prints this list. It was built inside checkPunchingShear and returned to nobody.
        codeNotes.addAll(punchingCheck?.codeNotes.orEmpty())

        return AdvancedSlabResult(
            slabType = slabType,
            flexureResult = flexureResult,
            shearCheck = shearCheck,
            deflectionCheck = deflectionCheck,
            punchingShearCheck = punchingCheck,
            reinforcementLayout = createReinforcementLayout(flexureResult, slabType),
            concreteVolume = concreteVolume,
            formworkArea = formworkArea,
            perMetreOfWidth = slabType is SlabType.Hordi,
            inventoryAnalysis = inventoryAnalysis,
            postTensionCalculations = null,
            warnings = warnings,
            codeNotes = codeNotes
        )
    }

    // ============================================================
    // 1. FLAT PLATE DESIGN (ACI 8.10 Direct Design Method)
    // ============================================================

    /**
     * تصميم البلاطة المسطحة بدون بلاطة منخفضة
     * ACI 318 البند 8.10 (طريقة التصميم المباشر)
     * - توزيع العزم بين شريط العمود وشريط الوسط
     * - معاملات العزم من الجدول 8.10.2.2
     * - فحص قص الاختراق ACI 22.6
     */
    /** The shares of the total static moment the page designs with, and the basis it prints for them. */
    internal data class MomentShares(val negative: Double, val positive: Double, val basis: String)

    /**
     * ACI 8.10.4's distribution of the total static moment Mo, for a flat plate or a flat slab with drops.
     *
     * 8.10.4.1 gives an interior span 0.65 Mo to negative moment and 0.35 Mo to positive. 8.10.4.2 gives an end span
     * the shares of Table 8.10.4.2, and they turn on the edge restraint: for a slab without beams the negative share
     * is 0.70 in every row, while the positive share is 0.57 with the exterior edge unrestrained, 0.52 without an edge
     * beam, 0.50 with one, and 0.35 only when the exterior edge is fully restrained.
     *
     * The page states neither the span position nor the edge restraint, so no single row is the right one for it and
     * the interior-span pair is the one pair it cannot justify: applied to an end span it understates the positive
     * moment by 39% (0.35 against 0.57). It designs for the largest negative and the largest positive share any row of
     * that table gives, 0.70 and 0.57, and prints which shares it used and why.
     */
    internal fun flatPlateMomentShares(): MomentShares = MomentShares(
        negative = 0.70,
        positive = 0.57,
        basis = "ACI 8.10.4.2 Table 8.10.4.2: the span position and the edge restraint are not inputs on this page, " +
            "so the governing shares for a slab without beams are used, -0.70 and +0.57"
    )

    private fun designFlatPlate(
        slab: SlabType.FlatPlate,
        fcPrime: Double,
        fy: Double,
        wu: Double
    ): SlabDesignResult {
        val warnings = mutableListOf<String>()
        val codeNotes = mutableListOf<String>()

        // The page enters the panel in metres: AdvancedDesignScreen passes the span fields through as
        // entered, and the strip widths below are metres. Dividing by 1000 here read the panel as
        // millimetres, so a 6 m panel became 0.006 m and Mo came out nine orders small, while the
        // concrete volume built from the same object stayed right. Same correction as the punching
        // call at line 119.
        val ln = slab.panelLength           // م - البحر الصافي في اتجاه التصميم
        val l2 = slab.panelWidth            // م - البحر في الاتجاه العمودي
        val h = slab.thickness               // مم
        val c = slab.columnSize / 1000.0     // م - حجم العمود

        codeNotes.add("=== ACI 8.10: Flat Plate (Direct Design Method) ===")
        codeNotes.add(String.format("ln=%.2f m, l2=%.2f m, c=%.2f m, h=%.0f mm", ln, l2, c, h))

        // فحص الحد الأدنى للسمك - ACI Table 8.3.1.1
        // للبلاطة المسطحة (بدون حواف عمود): ln/30 للوحات داخلية
        val hMin = min(ln, l2) * 1000.0 / 30.0
        if (h < hMin) {
            warnings.add(String.format("ACI Table 8.3.1.1: h=%.0f < h_min=%.0f mm (ln/30)", h, hMin))
        } else {
            codeNotes.add(String.format("ACI Table 8.3.1.1: Min thickness OK (%.0f ≥ %.0f)", h, hMin))
        }

        // العزم الساكن الإجمالي: Mo = wu × l2 × ln² / 8 (ACI 8.10.1.2)
        val Mo = wu * l2 * ln * ln / 8.0
        // Locale.US so the printed number is the one the test parses, whatever the machine's default locale.
        codeNotes.add(String.format(java.util.Locale.US, "Mo = wu×l2×ln²/8 = %.1f kN.m", Mo))

        // توزيع العزم - ACI 8.10.4 (8.10.4.1 للبحر الداخلي، 8.10.4.2 وجدول 8.10.4.2 للبحر الطرفي)
        val shares = flatPlateMomentShares()
        val Mneg = shares.negative * Mo   // عزم سالب عند الدعامة
        val Mpos = shares.positive * Mo   // عزم موجب في المنتصف
        codeNotes.add(String.format(java.util.Locale.US, "M- = %.2f×Mo = %.1f kN.m, M+ = %.2f×Mo = %.1f kN.m (%s)",
            shares.negative, Mneg, shares.positive, Mpos, shares.basis))

        // عرض شريط العمود - ACI 8.4.1.5
        val columnStripWidth = min(ln / 2.0, l2 / 2.0)
        val middleStripWidth = (l2 - columnStripWidth) / 2.0
        codeNotes.add(String.format("Column strip: 2×%.2f=%.2f m, Middle strip: 2×%.2f=%.2f m", 
            columnStripWidth, columnStripWidth * 2, middleStripWidth, middleStripWidth * 2))

        // توزيع العزم بين شريط العمود وشريط الوسط - ACI 8.10.5.1 (السالب) و 8.10.5.5 (الموجب)
        // للبلاطة المسطحة (بدون كمرات، α₁=0): جدول 8.10.5.1 يعطي شريط العمود 0.75 من السالب عند αf1 l2/l1 = 0
        // شريط العمود: 75% من السالب، 60% من الموجب
        // شريط الوسط: 25% من السالب، 40% من الموجب
        val csNeg = 0.75 * Mneg  // عزم سالب في شريط العمود
        val msNeg = 0.25 * Mneg  // عزم سالب في شريط الوسط
        val csPos = 0.60 * Mpos  // عزم موجب في شريط العمود
        val msPos = 0.40 * Mpos  // عزم موجب في شريط الوسط

        // العزم لكل متر عرض - العزم kN.m مقسوم على العرض بالمتر.
        // A moment in kN.m over a width in millimetres gives kN.m/mm, a thousandth of the kN.m/m that
        // computeRnRho takes (it multiplies by 1e6), so rho never rose above the minimum whatever the
        // panel. Dividing by the width in metres is the whole of the second correction.
        val muCsNeg = csNeg / columnStripWidth
        val muCsPos = csPos / columnStripWidth
        val muMsNeg = msNeg / middleStripWidth
        val muMsPos = msPos / middleStripWidth

        codeNotes.add(String.format("CS: M-=%.2f, M+=%.2f kN.m/m", muCsNeg, muCsPos))
        codeNotes.add(String.format("MS: M-=%.2f, M+=%.2f kN.m/m", muMsNeg, muMsPos))

        // تصميم التسليح للحالة الحرجة (شريط العمود - سالب عادةً يتحكم)
        val muMax = maxOf(muCsNeg, muCsPos, muMsNeg, muMsPos)
        // Cover from the exposure row the caller named. The bar is chosen AFTER the depth is formed, so the depth is
        // formed twice: once on the Dia 12 seed to get an As to choose a bar from, and once on the bar this design
        // chose. ONE PASS, not a fixed point - the bar is not re-chosen at the second depth, so nothing here is
        // iterated to convergence, and the seed survives only as the depth the first As was computed at.
        val dSeed = effectiveDepth(h, coverMm, SEED_BAR_SLAB_MM)

        // حساب Rn و ρ بطريقة ACI Rn-ρ
        val (_, asSeed, _) = computeRnRho(muMax, fcPrime, fy, dSeed)

        // اختيار القضبان - بديل اقتصادي وأكثر أماناً
        val (ecoBar, ecoSpacing, ecoAs) = selectEconomicalBar(asSeed, h)
        val (safeBar, safeSpacing, safeAs) = selectSafestBar(asSeed, h)

        // The chosen bar forms the depth the numbers below are computed at.
        val d = effectiveDepth(h, coverMm, ecoBar)
        val (rho, asRequired, Rn) = computeRnRho(muMax, fcPrime, fy, d)

        codeNotes.add(String.format("Critical: M=%.2f kN.m/m → Rn=%.2f, ρ=%.5f", muMax, Rn, rho))
        codeNotes.add(String.format("As_req = %.1f mm²/m", asRequired))
        codeNotes.add(String.format(
            "Effective depth: d=%.0f mm on the chosen Φ%.0f bar (the Φ%.0f seed gave As=%.1f mm²/m before the bar was chosen)",
            d, ecoBar, SEED_BAR_SLAB_MM, asSeed))

        codeNotes.add(String.format("Economical: Φ%.0f @ %.0fmm → As=%.0f mm²/m", ecoBar, ecoSpacing, ecoAs))
        codeNotes.add(String.format("Safest:    Φ%.0f @ %.0fmm → As=%.0f mm²/m", safeBar, safeSpacing, safeAs))

        // قدرة القص الخرساني: Vc = 0.17λ√fc' × b × d (ACI 22.5.5.1), λ=1.0
        val Vc = 0.17 * sqrt(fcPrime) * 1000.0 * d / 1000.0  // kN/m

        return SlabDesignResult(
            requiredReinforcement = asRequired,
            providedReinforcement = ecoAs,
            barDiameter = ecoBar,
            barSpacing = ecoSpacing,
            minThickness = hMin,
            shearCapacity = Vc,
            isSafe = rho <= 0.025,
            utilizationRatio = Rn / (0.85 * fcPrime * 0.375).coerceAtLeast(0.01),
            warnings = warnings,
            codeNotes = codeNotes
        )
    }

    // ============================================================
    // 2. FLAT SLAB WITH DROP PANELS (ACI 8.10 + 8.10.3)
    // ============================================================

    /**
     * تصميم البلاطة المسطحة مع بلاطة منخفضة (Drop Panel)
     * ACI 318 8.2.4 (متطلبات البلاطة المنخفضة)
     * - يبرز السقوط أسفل البلاطة ≥ h/4 (البروز أسفل البلاطة، وليس السمك الكلي)
     * - يمتد من محور العمود في كل اتجاه ≥ L/6 من البحر المقاس بين المحاور، أي أن البعد الكلي ≥ L/3
     * - محيط قص الاختراق يتضمن حافة البلاطة المنخفضة
     */
    private fun designFlatSlabWithDrop(
        slab: SlabType.FlatSlab,
        fcPrime: Double,
        fy: Double,
        wu: Double
    ): SlabDesignResult {
        val warnings = mutableListOf<String>()
        val codeNotes = mutableListOf<String>()

        // The page enters the panel in metres, the same as the flat plate above, and the strip widths
        // below are metres. The drop size is millimetres in the type - the page converts its "Drop size
        // (m)" field on the way in - so it is divided here to compare with ln / 6, which is metres.
        val ln = slab.panelLength
        val l2 = slab.panelWidth
        val h = slab.thickness
        val hDrop = slab.dropPanelThickness
        val dropSize = slab.dropPanelSize / 1000.0  // م
        val hTotal = h + hDrop

        codeNotes.add("=== ACI 8.2.4: Flat Slab with Drop Panels ===")
        codeNotes.add(String.format("h_slab=%.0f, h_drop=%.0f, h_total=%.0f mm", h, hDrop, hTotal))

        // ACI 318-14 8.2.4. Both limits are measured from the column centre line: L/6 is a HALF-extent,
        // so the full drop dimension that meets it is L/3, and h/4 is the PROJECTION below the slab, not the total
        // thickness. Comparing the full drop size against L/6, as this page did, accepted a drop half the extent the
        // code requires, and comparing a total thickness against h/4 accepted a projection far thinner than the code
        // requires - both in the unsafe direction, because the drop is what earns the reductions below.
        //
        // Failing either limit does not make the panel something else and the code prints no warning for it: it
        // removes the benefit. The slab thickness of 8.3.1.1 and the negative moment steel of 8.5.2.2 must then be
        // checked as a slab with no qualifying drop, and that is what the page says.
        val dropHalfExtentReq = ln / 6.0                 // m, from the column centre line, each direction
        val dropExtensionReq = 2.0 * dropHalfExtentReq   // m, the full drop dimension that meets it
        val dropProjectionReq = h / 4.0                  // mm, projection below the slab
        val extentOk = dropSize >= dropExtensionReq - 1e-9
        val projectionOk = hDrop >= dropProjectionReq - 1e-9

        if (!extentOk) {
            warnings.add(String.format(
                "ACI 8.2.4: the drop extends %.2f m, less than the %.2f m that %.2f m each side of the column centre line requires (L/6 of the %.2f m span), so the drop does not qualify: the thickness of 8.3.1.1 and the negative steel of 8.5.2.2 are checked as a slab with no drop / البند 8.2.4: امتداد السقوط %.2f م أقل من %.2f م المطلوبة (L/6 = %.2f م من محور العمود في كل اتجاه من بحر %.2f م)، فلا يتحقق السقوط: تُفحص سماكة 8.3.1.1 وتسليح العزوم السالبة 8.5.2.2 كبلاطة بدون سقوط",
                dropSize, dropExtensionReq, dropHalfExtentReq, ln, dropSize, dropExtensionReq, dropHalfExtentReq, ln))
        }
        if (!projectionOk) {
            warnings.add(String.format(
                "ACI 8.2.4: the drop projects %.0f mm below the slab, less than h/4 = %.0f mm, so it does not qualify: the thickness of 8.3.1.1 and the negative steel of 8.5.2.2 are checked as a slab with no drop / البند 8.2.4: بروز السقوط أسفل البلاطة %.0f مم أقل من h/4 = %.0f مم، فلا يتحقق السقوط: تُفحص سماكة 8.3.1.1 وتسليح العزوم السالبة 8.5.2.2 كبلاطة بدون سقوط",
                hDrop, dropProjectionReq, hDrop, dropProjectionReq))
        }
        codeNotes.add(String.format("ACI 8.2.4: drop extends %.2f m in total, requirement %.2f m (L/6 = %.2f m each side of the column centre line on a %.2f m span) %s",
            dropSize, dropExtensionReq, dropHalfExtentReq, ln, if (extentOk) "✓" else "✗"))
        codeNotes.add(String.format("ACI 8.2.4: drop projects %.0f mm below the slab, requirement h/4 = %.0f mm %s",
            hDrop, dropProjectionReq, if (projectionOk) "✓" else "✗"))

        // الحد الأدنى للسمك - ACI Table 8.3.1.1 (مع drop panel: ln/33)
        val hMin = min(ln, l2) * 1000.0 / 33.0
        if (hTotal < hMin) {
            warnings.add(String.format("ACI Table 8.3.1.1: h_total=%.0f < h_min=%.0f mm", hTotal, hMin))
        }

        // العزم الساكن الإجمالي
        val Mo = wu * l2 * ln * ln / 8.0
        val shares = flatPlateMomentShares()
        val Mneg = shares.negative * Mo
        val Mpos = shares.positive * Mo
        codeNotes.add(String.format(java.util.Locale.US, "M- = %.2f×Mo = %.1f kN.m, M+ = %.2f×Mo = %.1f kN.m (%s)",
            shares.negative, Mneg, shares.positive, Mpos, shares.basis))

        // عرض شريط العمود
        val columnStripWidth = min(ln / 2.0, l2 / 2.0)
        val middleStripWidth = (l2 - columnStripWidth) / 2.0

        // العزم لكل متر عرض - العزم kN.m مقسوم على العرض بالمتر.
        // kN.m over millimetres is kN.m/mm, a thousandth of the kN.m/m that computeRnRho takes.
        val muCsNeg = 0.75 * Mneg / columnStripWidth
        val muCsPos = 0.60 * Mpos / columnStripWidth
        val muMsNeg = 0.25 * Mneg / middleStripWidth
        val muMsPos = 0.40 * Mpos / middleStripWidth

        // العمق الفعال: أكبر في منطقة البلاطة المنخفضة
        // Cover from the named exposure row. Both regions are seeded on the diameters their own lines have always
        // carried - a Dia 16 for the drop and a Dia 12 for the slab beside it - and both are then re-formed on the
        // bar this design chose. ONE PASS, not a fixed point: the bar is not re-chosen at the second depths.
        val dDropSeed = effectiveDepth(hTotal, coverMm, SEED_BAR_DROP_MM)
        val dSlabSeed = effectiveDepth(h, coverMm, SEED_BAR_SLAB_MM)

        // تصميم العزم السالب (منطقة البلاطة المنخفضة - d أكبر)
        val muNegMax = max(muCsNeg, muMsNeg)
        val (_, asNegSeed, _) = computeRnRho(muNegMax, fcPrime, fy, dDropSeed)

        // تصميم العزم الموجب (منطقة البلاطة - d أصغر)
        val muPosMax = max(muCsPos, muMsPos)
        val (_, asPosSeed, _) = computeRnRho(muPosMax, fcPrime, fy, dSlabSeed)

        // اختيار القضبان على أكبر تسليح مطلوب من الجولة الأولى
        val (ecoBar, ecoSpacing, ecoAs) = selectEconomicalBar(max(asNegSeed, asPosSeed), hTotal)
        val (safeBar, safeSpacing, safeAs) = selectSafestBar(max(asNegSeed, asPosSeed), hTotal)

        // The chosen bar forms both depths, and every number below is computed at them.
        val dDrop = effectiveDepth(hTotal, coverMm, ecoBar)
        val dSlab = effectiveDepth(h, coverMm, ecoBar)
        val (rhoNeg, asNeg, RnNeg) = computeRnRho(muNegMax, fcPrime, fy, dDrop)
        val (rhoPos, asPos, RnPos) = computeRnRho(muPosMax, fcPrime, fy, dSlab)

        codeNotes.add(String.format("Mo=%.1f kN.m → M-=%.1f, M+=%.1f", Mo, Mneg, Mpos))
        // Locale.US so the printed Rn is the number the drop design test parses.
        codeNotes.add(String.format(java.util.Locale.US, "Neg (d=%.0f): Rn=%.2f, As=%.1f mm²/m", dDrop, RnNeg, asNeg))
        codeNotes.add(String.format("Pos (d=%.0f): Rn=%.2f, As=%.1f mm²/m", dSlab, RnPos, asPos))
        codeNotes.add(String.format(
            "Effective depths on the chosen Φ%.0f bar: drop d=%.0f mm (Φ%.0f seed), slab d=%.0f mm (Φ%.0f seed)",
            ecoBar, dDrop, SEED_BAR_DROP_MM, dSlab, SEED_BAR_SLAB_MM))

        // أكبر تسليح مطلوب يحدد النتيجة
        val asRequired = max(asNeg, asPos)
        val dDesign = if (asNeg >= asPos) dDrop else dSlab

        codeNotes.add(String.format("Economical: Φ%.0f @ %.0fmm → As=%.0f mm²/m", ecoBar, ecoSpacing, ecoAs))
        codeNotes.add(String.format("Safest:    Φ%.0f @ %.0fmm → As=%.0f mm²/m", safeBar, safeSpacing, safeAs))

        val Vc = 0.17 * sqrt(fcPrime) * 1000.0 * dDesign / 1000.0

        return SlabDesignResult(
            requiredReinforcement = asRequired,
            providedReinforcement = ecoAs,
            barDiameter = ecoBar,
            barSpacing = ecoSpacing,
            minThickness = hMin,
            shearCapacity = Vc,
            isSafe = rhoNeg <= 0.025 && rhoPos <= 0.025,
            utilizationRatio = max(RnNeg, RnPos) / (0.85 * fcPrime * 0.375).coerceAtLeast(0.01),
            warnings = warnings,
            codeNotes = codeNotes
        )
    }

    // ============================================================
    // 3. ONE-WAY RIBBED / HORDI SLAB (ACI 7.6)
    // ============================================================

    /**
     * تصميم البلاطة المجوفة / الكمريتات ذات الاتجاه الواحد
     * ACI 318 البند 7.6 (أبعاد البلاطات المنفذة جزئياً)
     * - تصميم الكمريتات كعناصر انحناء بطريقة Rn-ρ
     * - تصميم طبقة التغطية (Topping) كبلاطة اتجاه واحد
     * - الحد الأدنى لعرض الكمريتة: 100 مم (ACI 7.6.5)
     * - المسافة الخالية بين الكمريتات: ≤ 750 مم
     * - فحص القص في الكمريتات
     */
    private fun designRibbedSlab(
        slab: SlabType.Hordi,
        fcPrime: Double,
        fy: Double,
        wu: Double
    ): SlabDesignResult {
        val warnings = mutableListOf<String>()
        val codeNotes = mutableListOf<String>()

        // The page asks for the edge condition on a hordi panel; this path has no condition in its signature and
        // forms one simply supported span moment, so the line below says so instead of letting the input imply an
        // effect it does not have. Wiring it needs the ACI deemed-to-satisfy row verified first, which is its own
        // patch; until then the disclosure is the honest answer.
        codeNotes.add(
            "The edge condition does not enter this design: the rib is designed for the simply supported span " +
                "moment, and no support negative moment is formed on this path."
        )
        val ribSpacing = slab.ribSpacing / 1000.0  // م - المسافة بين محاور الكمريتات
        val span = slab.span                       // م - البحر، كما يدخله المستخدم في حقل بالأمتار
        val bw = slab.ribWidth                      // مم - عرض الكمريتة
        val totalH = slab.totalThickness            // مم - السمك الكلي
        val toppingH = totalH - slab.blockHeight.coerceAtMost(slab.blockHeight)  // تقريبي

        codeNotes.add("=== ACI 7.6: One-Way Ribbed / Hordi Slab ===")
        codeNotes.add(String.format("Span=%.2f m, Rib spacing=%.0f mm c/c, bw=%.0f mm", span, slab.ribSpacing, bw))
        codeNotes.add(String.format("Total h=%.0f mm, Block h=%.0f mm", totalH, slab.blockHeight))

        // فحص متطلبات ACI 7.6.5
        val clearSpacing = slab.ribSpacing - bw
        if (bw < 100.0) {
            warnings.add(String.format("ACI 7.6.5: Rib width %.0fmm < 100mm minimum", bw))
        }
        if (clearSpacing > 750.0) {
            warnings.add(String.format("ACI 7.6.5: Clear spacing %.0fmm > 750mm maximum", clearSpacing))
        }
        codeNotes.add(String.format("ACI 7.6.5: bw=%.0fmm (≥100), clear=%.0fmm (≤750)", bw, clearSpacing))

        // فحص طبقة التغطية (Topping) - ACI 7.6.6: min 50mm
        val minTopping = 50.0
        if (toppingH < minTopping) {
            warnings.add(String.format("ACI 7.6.6: Topping %.0fmm < 50mm minimum", toppingH))
        } else {
            codeNotes.add(String.format("ACI 7.6.6: Topping %.0fmm ≥ 50mm ✓", toppingH))
        }

        // الحمل على كل كمريتة (kN/m)
        val loadPerRib = wu * ribSpacing

        // العزم الأقصى: Mu = w × L² / 10 للكمريتات المستمرة
        val Mu = loadPerRib * span * span / 10.0  // kN.m/rib

        // تصميم الكمريتة بطريقة Rn-ρ
        val d = totalH - 30.0  // عمق فعال تقريبي (cover + bar/2)
        val Mu_Nmm = Mu * 1e6
        val Rn = Mu_Nmm / (PHI_FLEXURE * bw * d * d)

        // β₁ حسب ACI 22.2.2.4.1 (للتحقق من الإجهاد عند التشقق)
        val beta1 = computeBeta1(fcPrime)
        codeNotes.add(String.format("β₁=%.3f (ACI 22.2.2.4.1 - strain verification)", beta1))

        // Rn-ρ method: β₁ not in discriminant (Whitney stress block derivation)
        val discriminant = 1.0 - 2.0 * Rn / (0.85 * fcPrime)
        val rho = if (discriminant > 0) {
            (0.85 * fcPrime / fy) * (1.0 - sqrt(discriminant))
        } else {
            warnings.add("ACI 22.2: Compression failure - increase rib depth")
            0.025
        }

        // الحد الأدنى للتسليح للكمريتات: ACI 7.6.1.1
        val rhoMin = max(MIN_REIN_RATIO, 0.25 * sqrt(fcPrime) / fy)
        val Ac = bw * totalH  // مساحة الخرسانة
        val asMinRib = max(rhoMin * bw * d, 0.0015 * Ac)  // أكبر الحدين
        val asRequired = max(rho * bw * d, asMinRib)

        codeNotes.add(String.format("Mu/rib = %.1f kN.m, Rn=%.2f MPa", Mu, Rn))
        codeNotes.add(String.format("ρ=%.5f, ρ_min=%.5f, As_rib=%.1f mm²", rho, rhoMin, asRequired))

        // اختيار التسليح للكمريتة (عدد أسياخ)
        val availableBars = listOf(10.0, 12.0, 14.0, 16.0, 18.0, 20.0)
        val barResult = availableBars.map { dia ->
            val area = PI * dia * dia / 4.0
            val numBars = max(ceil(asRequired / area).toInt(), 1)
            Triple(dia, numBars, numBars * area)
        }.firstOrNull { (_, _, asProv) -> asProv >= asRequired } ?: Triple(16.0, 2, PI * 64.0)

        val barDia = barResult.first
        val numBars = barResult.second
        val asProvided = barResult.third

        codeNotes.add(String.format("Rib steel: %dΦ%.0f → As=%.1f mm²", numBars, barDia, asProvided))

        // تصميم طبقة التغطية كبلاطة اتجاه واحد
        val toppingResult = designToppingSlab(toppingH, fcPrime, fy, wu, slab.ribSpacing)
        toppingResult.codeNotes.forEach { codeNotes.add(it) }
        toppingResult.warnings.forEach { warnings.add(it) }
        // The topping's own verdict used to be dropped here: only its notes and warnings were merged, so even a topping
        // that failed its thickness or its shear left the ribbed slab reading safe.
        val toppingSafe = toppingResult.isSafe

        // فحص القص في الكمريتات - ACI 22.5.5.1
        val Vu = loadPerRib * span / 2.0  // kN (عند الدعامة)
        val Vc = 0.17 * sqrt(fcPrime) * bw * d / 1000.0  // kN
        val phiVc = PHI_SHEAR * Vc
        if (Vu > phiVc) {
            warnings.add(String.format("ACI 22.5.5.1: Vu=%.1f > φVc=%.1f kN - increase rib width", Vu, phiVc))
        }
        codeNotes.add(String.format("Shear: Vu=%.1f kN, φVc=%.1f kN (bw=%.0f, d=%.0f)", Vu, phiVc, bw, d))

        return SlabDesignResult(
            requiredReinforcement = asRequired,
            providedReinforcement = asProvided,
            barDiameter = barDia,
            barSpacing = slab.ribSpacing,  // spacing = rib spacing for ribbed slabs
            minThickness = totalH,
            shearCapacity = Vc,
            isSafe = discriminant > 0 && Vu <= phiVc && toppingSafe,
            utilizationRatio = Rn / (0.85 * fcPrime * 0.375).coerceAtLeast(0.01),
            warnings = warnings,
            codeNotes = codeNotes
        )
    }

    /**
     * تصميم طبقة التغطية (Topping Slab) كبلاطة اتجاه واحد
     * الحمل ينتقل من طبقة التغطية إلى الكمريتات
     */
    internal fun designToppingSlab(
        toppingThickness: Double,
        fcPrime: Double,
        fy: Double,
        wu: Double,
        ribSpacing: Double  // مم - المسافة بين الكمريتات (البحر الفعال)
    ): SlabDesignResult {
        val codeNotes = mutableListOf<String>()
        val warnings = mutableListOf<String>()
        // The topping bar is chosen below, after this depth is formed, so the depth is formed twice: on the Dia 6 seed
        // this line has always carried, and then on the bar the topping design chose. ONE PASS, not a fixed point - the
        // bar is not re-chosen at the second depth. The seed is only the depth the first As was computed at.
        val dSeed = effectiveDepth(toppingThickness, coverMm, SEED_BAR_TOPPING_MM)
        val b = 1000.0
        val span_m = ribSpacing / 1000.0

        // ACI 318 Table 7.3.1.1: the topping spans between ribs and is designed as continuous over them, which is what
        // Mu = wu L²/10 assumes, so the continuous row (l/28) is the requirement the provided thickness is tested
        // against. The row used to carry the provided thickness back as its own requirement, which cannot fail.
        // One place applies the table's fy modifier: ACISlab.requiredMinThickness. Writing the modifier again here
        // would be the same defect as computing one rule twice, which is what this whole row is about.
        val requiredThickness = ACISlab().requiredMinThickness(ribSpacing, SupportCondition.CONTINUOUS, fy)
        val isThicknessSafe = toppingThickness >= requiredThickness - 1e-9
        if (!isThicknessSafe) {
            warnings.add(String.format(
                "ACI 318 Table 7.3.1.1: topping h=%.0f mm provided against %.0f mm required over a rib spacing of %.0f mm at fy=%.0f",
                toppingThickness, requiredThickness, ribSpacing, fy))
        }

        // A topping that leaves no effective depth cannot be detailed at all: there is no bar to select and no shear
        // capacity to form, and asking selectEconomicalBar for one is what produced an empty coerceIn range - its
        // maximum spacing is 3h and its minimum is 100 mm, and at h = 15 those cross. The clamp is right and the value
        // reaching it is wrong: this section does not exist, so it is refused before any bar is chosen rather than
        // clamped into looking like a design.
        if (dSeed <= 0.0) {
            warnings.add(String.format(
                "ACI 318 Table 7.3.1.1: a topping of %.0f mm leaves no effective depth (h - 20 mm cover - db/2), so no bar can be detailed and no shear capacity exists. %.0f mm is required here and nothing is designed",
                toppingThickness, requiredThickness))
            return SlabDesignResult(
                requiredReinforcement = Double.NaN,
                providedReinforcement = Double.NaN,
                barDiameter = Double.NaN,
                barSpacing = Double.NaN,
                minThickness = requiredThickness,
                shearCapacity = Double.NaN,
                isSafe = false,
                utilizationRatio = Double.NaN,
                warnings = warnings,
                codeNotes = codeNotes
            )
        }

        // عزم التغطية: Mu = wu × L² / 10 (مستمرة)
        val Mu = wu * span_m * span_m / 10.0  // kN.m/m

        val (_, asSeed, _) = computeRnRho(Mu, fcPrime, fy, dSeed)
        val (ecoBar, ecoSpacing, ecoAs) = selectEconomicalBar(asSeed, toppingThickness)

        // The chosen bar forms the depth every number below is computed at.
        val d = effectiveDepth(toppingThickness, coverMm, ecoBar)
        val (rho, asRequired, Rn) = computeRnRho(Mu, fcPrime, fy, d)
        codeNotes.add(String.format(
            "Topping effective depth: d=%.0f mm on the chosen Φ%.0f bar (the Φ%.0f seed gave As=%.1f mm²/m)",
            d, ecoBar, SEED_BAR_TOPPING_MM, asSeed))

        // ACI 318 22.5.5.1: the shear the topping carries into the rib, against the capacity it was given. Vu was
        // computed nowhere before, so the capacity had nothing to be compared with and the result said safe anyway.
        val shearCapacityKnPerM = if (d > 0.0) 0.17 * sqrt(fcPrime) * b * d / 1000.0 else 0.0
        val phiVc = PHI_SHEAR_TOPPING * shearCapacityKnPerM
        val vu = wu * span_m / 2.0  // kN/m at the rib, continuous strip
        val isShearSafe = d > 0.0 && vu <= phiVc
        if (!isShearSafe) {
            warnings.add(String.format(
                "ACI 318 22.5.5.1: topping Vu=%.1f kN/m against phiVc=%.1f kN/m (d=%.0f mm) - thicken the topping or reduce the rib spacing",
                vu, phiVc, d))
        }

        codeNotes.add(String.format("Topping: h=%.0fmm, Mu=%.2f kN.m/m, As=%.1f mm²/m",
            toppingThickness, Mu, asRequired))
        codeNotes.add(String.format("Topping steel: Φ%.0f @ %.0fmm (ACI 7.6.1.1)", ecoBar, ecoSpacing))
        codeNotes.add(String.format("Topping thickness: %.0f mm required by Table 7.3.1.1 (continuous, l/28), %.0f mm provided",
            requiredThickness, toppingThickness))

        return SlabDesignResult(
            requiredReinforcement = asRequired,
            providedReinforcement = ecoAs,
            barDiameter = ecoBar,
            barSpacing = ecoSpacing,
            minThickness = requiredThickness,
            shearCapacity = shearCapacityKnPerM,
            isSafe = isThicknessSafe && isShearSafe,
            utilizationRatio = maxOf(
                if (phiVc > 0.0) vu / phiVc else Double.POSITIVE_INFINITY,
                if (toppingThickness > 0.0) requiredThickness / toppingThickness else Double.POSITIVE_INFINITY
            ),
            warnings = warnings,
            codeNotes = codeNotes
        )
    }

    // ============================================================
    // 4. TWO-WAY WAFFLE SLAB (ACI 8.10 + 7.6)
    // ============================================================

    /**
     * تصميم بلاطة الوافل ذات الاتجاهين
     * ACI 318 البنود 8.10 + 7.6
     * - كمريتات الاتجاه القصير (تحمل العزم الأكبر)
     * - كمريتات الاتجاه الطويل
     * - رأس صلب عند الأعمدة لتحمل قص الاختراق
     * - أحجام الـ drop panel حسب ACI 8.2.4
     */
    private fun designWaffleSlab(
        slab: SlabType.Waffle,
        fcPrime: Double,
        fy: Double,
        wu: Double
    ): SlabDesignResult {
        // Kept as a fail-closed legacy branch. designSlab routes waffle before cube conversion.
        return com.civileg.app.domain.calculations.base.SBCWaffleReview.advanced(slab, fcPrime, fy, true).flexureResult
    }


    // ============================================================
    // PUNCHING SHEAR CHECKS (ACI 22.6)
    // ============================================================

    /**
     * فحص قص الاختراق - ACI 22.6
     * vc = min(3 terms):
     *   vc1 = 0.17 × (1 + 2/β) × λ × √fc'   (ACI 22.6.5.2a)
     *   vc2 = 0.083 × (αs×d/bo + 2) × λ × √fc'  (ACI 22.6.5.2b)
     *   vc3 = 0.33 × λ × √fc'                    (ACI 22.6.5.2c)
     */
    private fun checkPunchingShear(
        h: Double,           // مم - سمك البلاطة
        colC1: Double,       // مم - بُعد العمود 1
        colC2: Double,       // مم - بُعد العمود 2
        panelL: Double,      // مم - طول اللوحة
        panelW: Double,      // مم - عرض اللوحة
        fcPrime: Double,     // MPa
        wu: Double,          // kN/m² - الحمل التصميمي
        barMm: Double        // مم - قطر السيخ الذي اختاره تصميم الانحناء (نصفه يدخل في العمق الفعال)
    ): PunchingShearCheckResult {
        val warnings = mutableListOf<String>()
        val codeNotes = mutableListOf<String>()

        // Cover from the exposure row the caller named, and the bar the flexure design chose: the punching section
        // passes through the steel that is actually there, so its depth is formed on that bar and not on a guess.
        val d = effectiveDepth(h, coverMm, barMm)
        val lambda = 1.0  // ACI 22.6.5.2: λ=1 للخرسانة العادية

        // محيط الاختراق عند d/2 من وجه العمود - ACI 22.6.4
        // bo = 2 × (c1 + d) + 2 × (c2 + d) = 2(c1 + c2) + 4d
        val bo = 2.0 * (colC1 + d) + 2.0 * (colC2 + d)
        codeNotes.add("=== ACI 22.6: Punching Shear ===")
        codeNotes.add(String.format("bo = 2(c1+d)+2(c2+d) = 2(%.0f+%.0f)+2(%.0f+%.0f) = %.0f mm", 
            colC1, d, colC2, d, bo))

        // القوة القاطعة عند الاختراق
        val panelArea = panelL * panelW / 1e6  // م²
        val punchingArea = (colC1 + d) * (colC2 + d) / 1e6  // م²
        val netArea = panelArea - punchingArea
        val Vu = wu * netArea  // kN

        // إجهاد القص المطبق: vu = Vu / (bo × d)
        val vu = (Vu * 1000.0) / (bo * d)  // N/mm² = MPa

        // β = نسبة البُعد الطويل للعمود إلى القصير
        val beta = max(colC1, colC2) / min(colC1, colC2).coerceAtLeast(1.0)

        // αs = 40 للعمود الداخلي, 30 للعمود الحافي, 20 للعمود الزاوية
        val alphaS = 40.0

        // vc = min of 3 terms (ACI 22.6.5.2)
        val vc1 = 0.17 * (1.0 + 2.0 / beta) * lambda * sqrt(fcPrime)  // Table 22.6.5.2 row (b)
        val vc2 = 0.083 * (alphaS * d / bo + 2.0) * lambda * sqrt(fcPrime)  // Table 22.6.5.2 row (c)
        val vc3 = 0.33 * lambda * sqrt(fcPrime)  // Table 22.6.5.2 row (a)
        val vc = minOf(vc1, vc2, vc3)

        codeNotes.add(String.format("β=%.1f, αs=%.0f (interior column)", beta, alphaS))
        codeNotes.add(String.format("vc1=%.3f, vc2=%.3f, vc3=%.3f → vc=%.3f MPa", vc1, vc2, vc3, vc))
        codeNotes.add(String.format("vu=%.3f MPa, φ×vc=%.3f MPa", vu, PHI_SHEAR * vc))

        val isSafe = vu <= PHI_SHEAR * vc

        if (!isSafe) {
            warnings.add(String.format("ACI 22.6.5: vu=%.3f > φvc=%.3f MPa - punching failure!", vu, PHI_SHEAR * vc))
        }

        return PunchingShearCheckResult(
            appliedShear = Vu,
            shearCapacity = vc * bo * d / 1000.0,  // kN
            utilizationRatio = vu / (PHI_SHEAR * vc).coerceAtLeast(0.001),
            isSafe = isSafe,
            criticalPerimeter = bo,
            shearHeadsRequired = !isSafe,
            codeReference = "ACI 318: Section 22.6 (Punching Shear)",
            warnings = warnings,
            codeNotes = codeNotes
        )
    }

    /**
     * Punching shear for a flat slab with drop panels, ACI 22.6.
     *
     * Two sections are checked and both must pass:
     *  - the column section, at d/2 from the column face (22.6.4.1), built from the column's own size and the
     *    depth of the drop panel, because the section around the column passes through the drop;
     *  - the section outside the drop, at d/2 from the drop edge, built from the drop's plan size and the slab's
     *    own depth, because that section lies in the thin slab outside the drop.
     *
     * Neither section may borrow the other's dimensions. Using the drop's depth outside the drop overstates d in
     * both bo = 2(c1+d)+2(c2+d) and vu = Vu/(bo d), and using the drop's plan size at the column leaves the column
     * section unchecked altogether. Both errors make the check read more permissive than the clause.
     *
     * The headline numbers returned are those of the governing section (the larger utilization); the other
     * section's numbers are named in the notes, so a row can say which section it reports and at what d.
     */
    private fun checkPunchingShearWithDrop(
        slab: SlabType.FlatSlab,
        fcPrime: Double,
        wu: Double,
        barMm: Double
    ): PunchingShearCheckResult {
        val hTotal = slab.thickness + slab.dropPanelThickness
        val dropSize = slab.dropPanelSize
        val colSize = slab.columnSize
        // Cover from the named exposure row, the same row for both sections of the one slab, and the bar the flexure
        // design chose: both sections pass through the steel that design places.
        val dColumn = effectiveDepth(hTotal, coverMm, barMm)
        val dSlab = effectiveDepth(slab.thickness, coverMm, barMm)
        // The panel is entered in metres on the page and the punching arithmetic below works in millimetres.
        val panelLmm = slab.panelLength * 1000.0
        val panelWmm = slab.panelWidth * 1000.0

        // A section that does not fit inside the panel has no tributary load to subtract: refuse rather than
        // return a negative demand that reads as safe.
        val columnFits = colSize + dColumn < min(panelLmm, panelWmm)
        val dropFits = dropSize + dSlab < min(panelLmm, panelWmm)
        if (!columnFits || !dropFits) {
            val why = if (!columnFits)
                String.format("the column section (%.0f + %.0f mm) does not fit inside the panel", colSize, dColumn)
            else
                String.format("the drop-edge section (%.0f + %.0f mm) does not fit inside the panel", dropSize, dSlab)
            return PunchingShearCheckResult(
                appliedShear = 0.0,
                shearCapacity = 0.0,
                isSafe = false,
                utilizationRatio = 0.0,
                criticalPerimeter = 0.0,
                shearHeadsRequired = false,
                codeReference = "ACI 318: Section 22.6 (Punching, drop panel)",
                warnings = listOf("Punching NOT ASSESSED: $why, so no tributary load can be computed for the section")
            )
        }

        val atColumn = checkPunchingShear(hTotal, colSize, colSize, panelLmm, panelWmm, fcPrime, wu, barMm)
        val outsideDrop = checkPunchingShear(slab.thickness, dropSize, dropSize, panelLmm, panelWmm, fcPrime, wu, barMm)

        val columnGoverns = atColumn.utilizationRatio >= outsideDrop.utilizationRatio
        val headline = if (columnGoverns) atColumn else outsideDrop
        val safe = atColumn.isSafe && outsideDrop.isSafe

        val notes = mutableListOf(
            String.format("Section at the column, d/2 from its face (22.6.4.1): c = %.0f mm, d = %.0f mm (slab %.0f + drop %.0f), bo = %.0f mm, Vu = %.1f kN, phiVc = %.1f kN, utilization %.2f",
                colSize, dColumn, slab.thickness, slab.dropPanelThickness, atColumn.criticalPerimeter,
                atColumn.appliedShear, atColumn.shearCapacity, atColumn.utilizationRatio),
            String.format("Section outside the drop, d/2 from the drop edge: loaded area %.0f x %.0f mm, d = %.0f mm (the slab's own depth, not the drop's), bo = %.0f mm, Vu = %.1f kN, phiVc = %.1f kN, utilization %.2f",
                dropSize, dropSize, dSlab, outsideDrop.criticalPerimeter,
                outsideDrop.appliedShear, outsideDrop.shearCapacity, outsideDrop.utilizationRatio),
            String.format("Governing section: %s", if (columnGoverns) "at the column" else "outside the drop")
        )

        return headline.copy(
            isSafe = safe,
            utilizationRatio = max(atColumn.utilizationRatio, outsideDrop.utilizationRatio),
            shearHeadsRequired = !safe,
            codeReference = "ACI 318: Section 22.6 (Punching, column and drop-edge sections)",
            codeNotes = atColumn.codeNotes + outsideDrop.codeNotes.map { "Outside the drop: $it" },
            warnings = atColumn.warnings + outsideDrop.warnings.map { "Outside the drop: $it" } + notes
        )
    }

    // ============================================================
    // GENERAL SHEAR & DEFLECTION CHECKS
    // ============================================================

    /**
     * فحص القص العادي (One-Way Shear) - ACI 22.5.5.1
     * Vc = 0.17 × λ × √fc' × bw × d
     */
    private fun checkSlabShear(
        slab: SlabType,
        fcPrime: Double,
        totalLoad: Double
    ): ShearCheckResult {
        // Every span on this page is entered in metres, which is what the field label says and what the flexure
        // branches use. Dividing by a thousand here made the demand a thousand times low for every slab type, so
        // the shear row was a pass on a number no panel produces.
        val span = when (slab) {
            is SlabType.OneWay -> slab.span
            is SlabType.Solid -> slab.shortSpan
            is SlabType.TwoWay -> slab.shortSpan
            is SlabType.FlatPlate -> slab.panelLength
            is SlabType.FlatSlab -> slab.panelLength
            is SlabType.Hordi -> slab.span
            is SlabType.Waffle -> slab.shortSpan
            is SlabType.PostTensioned -> slab.shortSpan
            is SlabType.Precast -> slab.length
        }

        val thickness = when (slab) {
            is SlabType.Solid -> slab.thickness
            is SlabType.OneWay -> slab.thickness
            is SlabType.TwoWay -> slab.thickness
            is SlabType.FlatPlate -> slab.thickness
            is SlabType.FlatSlab -> slab.thickness + slab.dropPanelThickness
            is SlabType.Hordi -> slab.totalThickness
            is SlabType.Waffle -> slab.totalThickness
            is SlabType.PostTensioned -> slab.thickness
            is SlabType.Precast -> slab.thickness + slab.toppingThickness
        }

        val d = thickness - 26.0
        val Vu = totalLoad * span / 2.0  // kN/m
        val Vc = 0.17 * sqrt(fcPrime) * 1000.0 * d / 1000.0  // kN/m (ACI 22.5.5.1, λ=1)
        val phiVc = PHI_SHEAR * Vc

        return ShearCheckResult(
            appliedShear = Vu,
            shearCapacity = Vc,
            isSafe = Vu <= phiVc,
            utilizationRatio = Vu / phiVc.coerceAtLeast(0.1),
            criticalSection = d,
            criticalPerimeter = 0.0,
            warnings = if (Vu > phiVc) listOf(
                String.format("ACI 22.5.5.1: Vu=%.1f kN/m > φVc=%.1f kN/m", Vu, phiVc)
            ) else emptyList()
        )
    }

    // ============================================================
    // SHARED DESIGN HELPERS
    // ============================================================

    /**
     * حساب β₁ الديناميكي - ACI 22.2.2.4.1
     * β₁ = 0.85 for fc' ≤ 28 MPa
     * β₁ = 0.85 - 0.05(fc' - 28)/7, ≥ 0.65 for fc' > 28 MPa
     */
    private fun computeBeta1(fcPrime: Double): Double {
        return if (fcPrime <= 28.0) 0.85
        else max(0.65, 0.85 - 0.05 * (fcPrime - 28.0) / 7.0)
    }

    /**
     * حساب Rn و ρ وطريقة Rn-ρ (ACI 22.2.2.4) - NOT K-method
     * Rn = Mu / (φ × b × d²)
     * ρ = (0.85×fc'/fy) × [1 - √(1 - 2×Rn/(0.85×fc'×β₁))]
     * As = ρ × b × d
     */
    private fun computeRnRho(
        Mu: Double,        // kN.m/m
        fcPrime: Double,   // MPa
        fy: Double,        // MPa
        d: Double          // mm
    ): Triple<Double, Double, Double> {
        val b = 1000.0
        val Mu_Nmm = Mu * 1e6  // N.mm/m
        val Rn = Mu_Nmm / (PHI_FLEXURE * b * d * d)

        // Rn-ρ method: discriminant does NOT include β₁ (derived from Whitney stress block)
        val discriminant = 1.0 - 2.0 * Rn / (0.85 * fcPrime)

        val rho = if (discriminant > 0) {
            (0.85 * fcPrime / fy) * (1.0 - sqrt(discriminant))
        } else {
            0.025  // الحد الأقصى
        }

        // الحد الأدنى للتسليح - ACI 7.6.1.1
        val rhoMin = max(MIN_REIN_RATIO, 0.25 * sqrt(fcPrime) / fy)
        val rhoFinal = max(rho, rhoMin)
        val asRequired = rhoFinal * b * d

        return Triple(rhoFinal, asRequired, Rn)
    }

    /**
     * The Rn-rho numbers at one effective depth: Rn, the ratio before and after the minimum, the steel that ratio
     * asks for, and whether the section was past the point where the equation has a solution.
     */
    private data class RnRhoAt(
        val rn: Double,
        val rhoRaw: Double,
        val rhoMin: Double,
        val rhoFinal: Double,
        val asRequired: Double,
        val compressionFailure: Boolean
    )

    /**
     * [RnRhoAt] at a given depth. [designFlexureRnRho] calls it twice - once at the seed depth to choose a bar and
     * once at the depth the chosen bar gives - which is the one pass this row asked for, and not a fixed point.
     */
    private fun rnRhoAt(Mu: Double, fcPrime: Double, fy: Double, d: Double): RnRhoAt {
        val b = 1000.0
        val rn = Mu * 1e6 / (PHI_FLEXURE * b * d * d)
        val discriminant = 1.0 - 2.0 * rn / (0.85 * fcPrime)
        val rho = if (discriminant > 0) (0.85 * fcPrime / fy) * (1.0 - sqrt(discriminant)) else 0.025
        val rhoMin = max(MIN_REIN_RATIO, 0.25 * sqrt(fcPrime) / fy)
        val rhoFinal = max(rho, rhoMin).coerceAtMost(0.025)
        return RnRhoAt(rn, rho, rhoMin, rhoFinal, rhoFinal * b * d, discriminant <= 0)
    }

    /**
     * تصميم الانحناء بطريقة Rn-ρ مع تفاصيل كاملة
     */
    private fun designFlexureRnRho(
        Mu: Double,          // kN.m/m
        fcPrime: Double,
        fy: Double,
        thickness: Double,
        isTopSteel: Boolean = false
    ): SlabDesignResult {
        val warnings = mutableListOf<String>()
        val codeNotes = mutableListOf<String>()

        // Cover from the exposure row the caller named. The bar is chosen after the depth is formed, so the depth is
        // formed twice: once on the Dia 12 seed to get an As to choose a bar from, and once on the bar the design
        // chose. ONE PASS, not a fixed point - the bar is not re-chosen at the second depth.
        val b = 1000.0
        val seed = rnRhoAt(Mu, fcPrime, fy, effectiveDepth(thickness, coverMm, SEED_BAR_SLAB_MM))

        // Bar selection - economical
        val (ecoBar, ecoSpacing, ecoAs) = selectEconomicalBar(seed.asRequired, thickness)
        // Bar selection - safest (next size up)
        val (safeBar, safeSpacing, safeAs) = selectSafestBar(seed.asRequired, thickness)

        // The chosen bar forms the depth every number below is computed at.
        val d = effectiveDepth(thickness, coverMm, ecoBar)
        val at = rnRhoAt(Mu, fcPrime, fy, d)
        val Rn = at.rn
        val rho = at.rhoRaw
        val rhoMin = at.rhoMin
        val rhoFinal = at.rhoFinal
        val asRequired = at.asRequired
        if (at.compressionFailure) warnings.add("ACI 22.2: Compression failure - increase slab depth")

        // β₁ - ACI 22.2.2.4.1
        val beta1 = computeBeta1(fcPrime)
        codeNotes.add(String.format("Rn = Mu/(φbd²) = %.2f MPa", Rn))
        codeNotes.add(String.format("β₁ = %.3f (ACI 22.2.2.4.1)", beta1))
        codeNotes.add(String.format("ρ=%.5f, ρ_min=%.5f, ρ_final=%.5f", rho, rhoMin, rhoFinal))
        codeNotes.add(String.format(
            "Effective depth: d=%.0f mm on the chosen Φ%.0f bar (the Φ%.0f seed gave As=%.1f mm²/m)",
            d, ecoBar, SEED_BAR_SLAB_MM, seed.asRequired))

        codeNotes.add(String.format("As_req = %.1f mm²/m", asRequired))
        codeNotes.add(String.format("Economical: Φ%.0f @ %.0fmm → As=%.0f mm²/m", ecoBar, ecoSpacing, ecoAs))
        codeNotes.add(String.format("Safest:    Φ%.0f @ %.0fmm → As=%.0f mm²/m", safeBar, safeSpacing, safeAs))

        if (isTopSteel) {
            codeNotes.add("Top steel at support (negative moment zone)")
        }

        val Vc = 0.17 * sqrt(fcPrime) * b * d / 1000.0

        return SlabDesignResult(
            requiredReinforcement = asRequired,
            providedReinforcement = ecoAs,
            barDiameter = ecoBar,
            barSpacing = ecoSpacing,
            minThickness = 0.0,
            shearCapacity = Vc,
            isSafe = !at.compressionFailure,
            utilizationRatio = Rn / (0.85 * fcPrime * 0.375).coerceAtLeast(0.01),
            warnings = warnings,
            codeNotes = codeNotes
        )
    }

    /**
     * اختيار البديل الاقتصادي: أصغر قطر سيخ يعطي تسليح كافٍ
     * ACI 7.7.2.3: max spacing = min(3h, 450mm)
     */
    private fun selectEconomicalBar(
        asRequired: Double,  // mm²/m
        thickness: Double    // مم
    ): Triple<Double, Double, Double> {
        val maxSpacing = min(3.0 * thickness, 450.0)
        return BAR_DIAMETERS.map { dia ->
            val area = PI * dia * dia / 4.0
            val spacing = (area * 1000.0 / asRequired).coerceIn(100.0, maxSpacing)
            val asProvided = area * 1000.0 / spacing
            Triple(dia, spacing, asProvided)
        }.firstOrNull { (_, _, asProv) -> asProv >= asRequired }
            ?: Triple(12.0, 100.0, PI * 144.0 / 4.0 * 1000.0 / 100.0)
    }

    /**
     * اختيار البديل الأكثر أماناً: قطر أكبر بمستوى واحد
     * يعطي تسليح أعلى من المطلوب لهامش أمان إضافي
     */
    private fun selectSafestBar(
        asRequired: Double,
        thickness: Double
    ): Triple<Double, Double, Double> {
        val maxSpacing = min(3.0 * thickness, 450.0)
        // أوجد البديل الاقتصادي أولاً، ثم استخدم القطر التالي
        val ecoIdx = BAR_DIAMETERS.indexOfFirst { dia ->
            val area = PI * dia * dia / 4.0
            val spacing = (area * 1000.0 / asRequired).coerceIn(100.0, maxSpacing)
            area * 1000.0 / spacing >= asRequired
        }.coerceAtLeast(0)

        val safeIdx = min(ecoIdx + 1, BAR_DIAMETERS.size - 1)
        val dia = BAR_DIAMETERS[safeIdx]
        val area = PI * dia * dia / 4.0
        val spacing = (area * 1000.0 / asRequired).coerceIn(100.0, maxSpacing)
        val asProvided = area * 1000.0 / spacing

        return Triple(dia, spacing, asProvided)
    }

    // ============================================================
    // SIMPLE DELEGATION METHODS (for other slab types)
    // ============================================================

    private fun designSolidSlab(
        slab: SlabType.Solid,
        fcPrime: Double,
        fy: Double,
        totalLoad: Double,
        loadCombination: LoadCombination
    ): SlabDesignResult {
        val lx = slab.shortSpan
        val Mu = totalLoad * lx * lx / 8.0
        val Vu = totalLoad * lx / 2.0
        return baseSlab.designOneWaySlab(
            fcPrime / 0.8, fy, slab.thickness, slab.shortSpan * 1000.0,
            Mu, Vu, loadCombination
        )
    }

    private fun designOneWayAdvanced(
        slab: SlabType.OneWay,
        fcPrime: Double,
        fy: Double,
        totalLoad: Double,
        loadCombination: LoadCombination
    ): SlabDesignResult {
        // slab.span is metres, the unit the page enters and labels (Span (m)); the base engine takes millimetres.
        // The solid branch above does the same conversion for the same reason.
        val span = slab.span
        val Mu = totalLoad * span * span / 8.0
        val Vu = totalLoad * span / 2.0
        return baseSlab.designOneWaySlab(
            fcPrime / 0.8, fy, slab.thickness, slab.span * 1000.0,
            Mu, Vu, loadCombination
        )
    }

    private fun designTwoWayAdvanced(
        slab: SlabType.TwoWay,
        fcPrime: Double,
        fy: Double,
        totalLoad: Double,
        loadCombination: LoadCombination
    ): SlabDesignResult {
        val result = baseSlab.designTwoWaySlab(
            fcPrime / 0.8, fy, slab.thickness,
            slab.shortSpan, slab.longSpan,
            slab.supportConditions, totalLoad, loadCombination
        )
        return result.shortDirection
    }

    private fun designPostTensionedSimple(
        slab: SlabType.PostTensioned,
        fcPrime: Double,
        fy: Double,
        totalLoad: Double
    ): SlabDesignResult {
        // This engine cannot design a post-tensioned slab. It used to size mild steel from a net-load shortcut
        // (totalLoad - 0.1 * prestressForce) and report a verdict, which is not a post-tensioned design: it ignores
        // the tendon entirely (Aps, fpu, 20.3.2.3), the service stresses of 24.5, the losses and the secondary moments.
        // It refuses by name instead. Pe is kN per metre of width, as documented on SlabType.PostTensioned.
        val reason = "Post-tensioned slab is not implemented in the ACI engine: no tendon data (Aps, fpu), no service stresses (24.5), no losses, no secondary moments. Use the SBC page, which computes it per ACI 318 / SBC 304 / البلاطة مسبقة الإجهاد غير مطبقة في محرك ACI: استخدم صفحة SBC"
        return SlabDesignResult(
            requiredReinforcement = 0.0,
            providedReinforcement = 0.0,
            barDiameter = 0.0,
            barSpacing = 0.0,
            minThickness = slab.thickness,
            shearCapacity = 0.0,
            isSafe = false,
            utilizationRatio = 0.0,
            warnings = listOf(reason),
            codeNotes = listOf("ACI post-tensioned slab: NOT ASSESSED, see the warnings for the reason. Pe is kN per metre of width"),
            assessedFailure = false,
            missingInputWarnings = listOf(reason),
            failedCheckReasons = emptyList()
        )
    }

    private fun designPrecastSimple(
        slab: SlabType.Precast,
        fcPrime: Double,
        fy: Double,
        totalLoad: Double,
        loadCombination: LoadCombination
    ): SlabDesignResult {
        val L = slab.length / 1000.0
        val W = slab.width / 1000.0
        val totalH = slab.thickness + slab.toppingThickness
        val loadPerMeter = totalLoad * W
        val Mu = loadPerMeter * L * L / 8.0
        return designFlexureRnRho(Mu, fcPrime, fy, totalH)
    }

    // ============================================================
    // QUANTITY CALCULATIONS
    // ============================================================

    private fun calculateConcreteVolume(slab: SlabType): Double {
        // A waffle is the one kind whose concrete is not area x a thickness: the topping covers the plan and the ribs
        // stand below it in both directions. SlabTakeOff holds that geometry once, for both codes.
        if (slab is SlabType.Waffle) return SlabTakeOff.waffleVolumeM3(slab)
        if (slab is SlabType.Hordi) {
            // Per metre of width, from the section the page collects: topping (t - blockHeight) plus the rib web
            // fraction blockHeight x ribWidth / ribSpacing. Replaces the invented 10 m width (span * 10.0) and the
            // t - blockHeight / 2 effective thickness, which had no derivation.
            val ribFraction = if (slab.ribSpacing > 0.0) slab.blockHeight * slab.ribWidth / slab.ribSpacing else 0.0
            val equivalentThicknessMm = (slab.totalThickness - slab.blockHeight) + ribFraction
            return slab.span * equivalentThicknessMm / 1000.0
        }
        val area = when (slab) {
            is SlabType.Solid -> slab.shortSpan * slab.longSpan
            is SlabType.OneWay -> slab.span * slab.width
            is SlabType.TwoWay -> slab.shortSpan * slab.longSpan
            is SlabType.Hordi -> throw IllegalStateException("Hordi is returned before this when")
            is SlabType.Waffle -> slab.shortSpan * slab.longSpan
            is SlabType.PostTensioned -> slab.shortSpan * slab.longSpan
            is SlabType.Precast -> slab.length * slab.width
            is SlabType.FlatPlate -> slab.panelLength * slab.panelWidth
            is SlabType.FlatSlab -> slab.panelLength * slab.panelWidth
        }
        // A printed volume is the geometry the page collects. The fallback this replaces was 200 mm for every kind
        // the when did not name, so a 400 mm flat plate printed half its concrete on the quantities card.
        val effectiveThickness = when (slab) {
            is SlabType.Solid -> slab.thickness
            is SlabType.OneWay -> slab.thickness
            is SlabType.TwoWay -> slab.thickness
            is SlabType.Waffle -> throw IllegalStateException("Waffle is returned before this when")
            is SlabType.FlatSlab -> slab.thickness + SlabTakeOff.dropShareThicknessMm(slab)
            is SlabType.Precast -> slab.thickness + slab.toppingThickness
            is SlabType.FlatPlate -> slab.thickness
            is SlabType.PostTensioned -> slab.thickness
            is SlabType.Hordi -> throw IllegalStateException("Hordi is returned before this when")
        }
        // The page enters plan dimensions in metres and thickness in mm: m² x mm / 1000 = m³.
        return area * effectiveThickness / 1000.0  // m³
    }

    private fun calculateFormworkArea(slab: SlabType): Double {
        // Plan dimensions are entered in metres, so the product is already m2.
        return when (slab) {
            is SlabType.Solid -> slab.shortSpan * slab.longSpan
            is SlabType.OneWay -> slab.span * slab.width
            is SlabType.TwoWay -> slab.shortSpan * slab.longSpan
            is SlabType.Hordi -> slab.span                            // soffit per metre of width
            // Soffit plus the two faces of every rib. The bare 1.5 that stood here stated no basis and could not be
            // checked by hand; this is the same call the ECP page and the SBC review make.
            is SlabType.Waffle -> WaffleFormwork.areaM2(slab.shortSpan, slab.longSpan, slab.ribDepth, slab.ribSpacing)
            is SlabType.PostTensioned -> slab.shortSpan * slab.longSpan
            is SlabType.Precast -> slab.length * slab.width
            is SlabType.FlatPlate -> slab.panelLength * slab.panelWidth
            is SlabType.FlatSlab -> slab.panelLength * slab.panelWidth
        }
    }

    // ============================================================
    // LAYOUT & INVENTORY
    // ============================================================

    private fun createReinforcementLayout(
        result: SlabDesignResult,
        slab: SlabType
    ): ReinforcementLayout {
        val span = when (slab) {
            is SlabType.OneWay -> slab.span / 1000.0
            is SlabType.Solid -> slab.shortSpan / 1000.0
            is SlabType.FlatPlate -> slab.panelLength / 1000.0
            is SlabType.FlatSlab -> slab.panelLength / 1000.0
            is SlabType.Hordi -> slab.span / 1000.0
            is SlabType.Waffle -> slab.shortSpan / 1000.0
            is SlabType.TwoWay -> slab.shortSpan / 1000.0
            is SlabType.PostTensioned -> slab.shortSpan / 1000.0
            is SlabType.Precast -> slab.length / 1000.0
        }
        val numBars = max(1, (span * 1000.0 / result.barSpacing).toInt())

        return ReinforcementLayout(
            topBars = BarLayout(result.barDiameter, result.barSpacing,
                BarDirection.BOTH, span, numBars),
            bottomBars = BarLayout(result.barDiameter, result.barSpacing,
                BarDirection.BOTH, span, numBars),
            distributionBars = BarLayout(
                max(result.barDiameter - 2.0, 8.0), 200.0,
                BarDirection.BOTH, span, max(1, numBars / 2)
            ),
            additionalBars = emptyList()
        )
    }

    private fun analyzeInventory(
        result: SlabDesignResult,
        slab: SlabType,
        inventory: RebarInventory
    ): InventoryAnalysisResult {
        val analyzer = AnalyzeRebarInventory()
        val span = when (slab) {
            is SlabType.OneWay -> slab.span
            is SlabType.Solid -> slab.shortSpan
            is SlabType.FlatPlate -> slab.panelLength
            is SlabType.FlatSlab -> slab.panelLength
            is SlabType.Hordi -> slab.span
            is SlabType.Waffle -> slab.shortSpan
            else -> 5000.0
        }
        return analyzer.analyze(
            requiredArea = result.requiredReinforcement,
            requiredLength = span,
            inventory = inventory,
            designCode = DesignCode.ACI,
            elementLength = span
        )
    }

    private fun getCodeReference(slab: SlabType): String = when (slab) {
        is SlabType.FlatPlate -> "ACI 318: Chapter 8 (Flat Plate - Direct Design Method)"
        is SlabType.FlatSlab -> "ACI 318: Chapter 8 + Section 8.10.3 (Flat Slab with Drop Panels)"
        is SlabType.Hordi -> "ACI 318: Section 7.6 (One-Way Ribbed Slab)"
        is SlabType.Waffle -> "ACI 318: Chapter 8 + Section 7.6 (Two-Way Waffle Slab)"
        is SlabType.Solid -> CodeReference.ACI.SLAB_TWO_WAY
        is SlabType.OneWay -> CodeReference.ACI.SLAB_ONE_WAY
        is SlabType.TwoWay -> CodeReference.ACI.SLAB_TWO_WAY
        is SlabType.PostTensioned -> "ACI 318: 8.6, 20.3.2.3, 24.5 (post-tensioned slab)"
        is SlabType.Precast -> "ACI 318: Chapter 16 (Precast Concrete)"
    }
}

// The ACI page has no sourced deflection calculation. These two notes say what the check needs and that the page
// does not have it, so the absence of a number is a stated scope rather than a silent gap.
private const val ACI_DEFLECTION_SCOPE_NOTE_EN =
    "ACI 24.2 deflection requires the effective inertia Ie from Mcr and Ma and the long-term multiplier from " +
        "sustained load and compression steel; this page computes neither, so no deflection is reported."
private const val ACI_DEFLECTION_SCOPE_NOTE_AR =
    "ترخيم ACI 24.2 يحتاج القصور الذاتي الفعال Ie من Mcr و Ma ومعامل الأجل الطويل من الحمل المستمر وحديد الضغط، " +
        "وهذه الصفحة لا تحسب أيا منهما، لذلك لا يُعرض ترخيم."

/** ACI 318 5.3.1: U = 1.2D + 1.6L for the gravity case, read from LoadCombination as the pair the code prints. */
internal fun aciFactoredLoad(loadCombination: LoadCombination, deadLoad: Double, liveLoad: Double): Double {
    val (gammaDead, gammaLive) = loadCombination.getLoadFactors(DesignCode.ACI)
    return gammaDead * deadLoad + gammaLive * liveLoad
}
