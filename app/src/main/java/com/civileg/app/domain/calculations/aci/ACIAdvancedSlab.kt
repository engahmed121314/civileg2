package com.civileg.app.domain.calculations.aci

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
class ACIAdvancedSlab {

    private val baseSlab = ACISlab()

    companion object {
        // ACI 21.2.1: معاملات التخفيض
        const val PHI_FLEXURE = 0.90
        const val PHI_SHEAR = 0.75

        // ACI 7.6.1.1: الحد الأدنى للتسليح (للفولاذ ذي إجهاد خضوع ≤ 420 MPa)
        const val MIN_REIN_RATIO = 0.0018

        /** Bars in a rib row: the app's floor (BeamBarLayout MIN_BARS_PER_ROW), cited to no clause. */
        const val RIB_BARS_MIN = 2

        // أقطار السيخ المتاحة (مم) - قياس متري
        val BAR_DIAMETERS = listOf(10.0, 12.0, 14.0, 16.0, 18.0, 20.0, 22.0, 25.0)

        // الغطاء الخرساني حتى حديد الشد (مم). كل عمق فعال في هذا المحرك يتكون من هذا الغطاء والسيخ المختار.
        // Cover to the tension steel, mm. Every effective depth in this engine is formed from this cover and the
        // bar the design chose, so a depth and the bar reported beside it can never belong to different slabs.
        const val COVER_MM = 20.0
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

        // الحمل التصميمي: ACI 5.3.1 → U = 1.2D + 1.6L
        val totalLoad = (deadLoad + liveLoad) * loadCombination.getFactorForCode(DesignCode.ACI)
        codeNotes.add(String.format("wu = 1.2D + 1.6L = %.1f kN/m²", totalLoad))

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
        val punchingCheck = when (slabType) {
            // The page enters the panel in metres; checkPunchingShear works in millimetres throughout, so the
            // panel is converted here. Feeding metres made the net loaded area negative for any normal panel,
            // which turned the demand negative and the check into a silent pass.
            is SlabType.FlatPlate -> checkPunchingShear(
                slabType.thickness, slabType.columnSize, slabType.columnSize,
                slabType.panelLength * 1000.0, slabType.panelWidth * 1000.0, fcPrime, totalLoad,
                // The bar the flexure design chose: ACI 22.6.2.1 forms the punching depth from it, so a punching
                // check cannot run on a depth that belongs to a bar this slab does not have.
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

        // العمق الفعال: نصف السيخ المختار تحت الغطاء، وليس نصف سيخ لم يختره المحرك.
        // Half a CHOSEN bar: the depth to the centroid of the tension steel (flexure consideration, ACI 22.2), so
        // the depth and the bar the design reports are resolved together rather than fixed by a literal.
        val resolved = resolveFlexureDepth(h, { steel -> selectEconomicalBar(steel, h).first }) { depth ->
            computeRnRho(muMax, fcPrime, fy, depth).second
        }
        val d = resolved.d

        // حساب Rn و ρ بطريقة ACI Rn-ρ
        val (rho, asRequired, Rn) = computeRnRho(muMax, fcPrime, fy, d)

        codeNotes.add(String.format("Critical: M=%.2f kN.m/m → Rn=%.2f, ρ=%.5f", muMax, Rn, rho))
        codeNotes.add(String.format("As_req = %.1f mm²/m", asRequired))

        // اختيار القضبان - بديل اقتصادي وأكثر أماناً
        // The bar reported is the bar the depth belongs to, so the spacing and provided steel are formed from it.
        val ecoBar = resolved.barDiameter
        val (ecoSpacing, ecoAs) = layoutForBar(ecoBar, asRequired, h)
        val (safeBar, safeSpacing, safeAs) = selectSafestBar(asRequired, h)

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
     * ACI 318 البند 8.10.3 (متطلبات البلاطة المنخفضة)
     * - امتداد البلاطة المنخفضة ≥ L/6 من مركز العمود
     * - سماكة البلاطة المنخفضة ≥ h/4 تحت البلاطة الأصلية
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

        codeNotes.add("=== ACI 8.10: Flat Slab with Drop Panels ===")
        codeNotes.add(String.format("h_slab=%.0f, h_drop=%.0f, h_total=%.0f mm", h, hDrop, hTotal))

        // متطلبات البلاطة المنخفضة - ACI 8.10.3
        val dropExtensionReq = ln / 6.0  // امتداد مطلوب
        val dropThicknessReq = h / 4.0   // سماكة منخفضة مطلوبة

        if (dropSize < dropExtensionReq) {
            warnings.add(String.format("ACI 8.10.3: Drop size %.2fm < L/6=%.2fm", dropSize, dropExtensionReq))
        }
        if (hDrop < dropThicknessReq) {
            warnings.add(String.format("ACI 8.10.3: Drop thickness %.0fmm < h/4=%.0fmm", hDrop, dropThicknessReq))
        }
        codeNotes.add(String.format("ACI 8.10.3: Drop extends %.2fm (req ≥ L/6=%.2fm) ✓%s", 
            dropSize, dropExtensionReq, if (dropSize >= dropExtensionReq) "" else " ✗"))
        codeNotes.add(String.format("ACI 8.10.3: Drop thick=%.0fmm (req ≥ h/4=%.0fmm) ✓%s", 
            hDrop, dropThicknessReq, if (hDrop >= dropThicknessReq) "" else " ✗"))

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

        // العمق الفعال في كل منطقة: نصف السيخ المختار تحت الغطاء، وليس نصف سيخ لم يختره المحرك.
        // Both sections belong to the one bar this design chooses: the drop is deeper concrete, not a different
        // bar. Half a chosen bar in each region (flexure, ACI 22.2), resolved once on the governing steel.
        val muNegMax = max(muCsNeg, muMsNeg)
        val muPosMax = max(muCsPos, muMsPos)
        val resolved = resolveFlexureDepth(h, { steel -> selectEconomicalBar(steel, hTotal).first }) { dSlabDepth ->
            max(
                computeRnRho(muNegMax, fcPrime, fy, dSlabDepth + hDrop).second,
                computeRnRho(muPosMax, fcPrime, fy, dSlabDepth).second
            )
        }
        val dSlab = resolved.d
        val dDrop = depthToCentroid(hTotal, resolved.barDiameter)  // في منطقة الـ drop panel

        // تصميم العزم السالب (منطقة البلاطة المنخفضة - d أكبر)
        val (rhoNeg, asNeg, RnNeg) = computeRnRho(muNegMax, fcPrime, fy, dDrop)

        // تصميم العزم الموجب (منطقة البلاطة - d أصغر)
        val (rhoPos, asPos, RnPos) = computeRnRho(muPosMax, fcPrime, fy, dSlab)

        codeNotes.add(String.format("Mo=%.1f kN.m → M-=%.1f, M+=%.1f", Mo, Mneg, Mpos))
        // Locale.US so the printed Rn is the number the drop design test parses.
        codeNotes.add(String.format(java.util.Locale.US, "Neg (d=%.0f): Rn=%.2f, As=%.1f mm²/m", dDrop, RnNeg, asNeg))
        codeNotes.add(String.format("Pos (d=%.0f): Rn=%.2f, As=%.1f mm²/m", dSlab, RnPos, asPos))

        // أكبر تسليح مطلوب يحدد النتيجة
        val asRequired = max(asNeg, asPos)
        val dDesign = if (asNeg >= asPos) dDrop else dSlab

        val ecoBar = resolved.barDiameter
        val (ecoSpacing, ecoAs) = layoutForBar(ecoBar, asRequired, hTotal)
        val (safeBar, safeSpacing, safeAs) = selectSafestBar(asRequired, hTotal)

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
        // عمق الكمريتة: الغطاء + نصف السيخ المختار للكمريتة، ويتحل مع السيخ مرة واحدة لأن الاثنين يعتمدان
        // على بعضهما. Half a chosen rib bar (flexure, ACI 22.2), resolved with the bar it belongs to.
        val availableBars = listOf(10.0, 12.0, 14.0, 16.0, 18.0, 20.0)
        val resolved = resolveFlexureDepth(totalH, { steel -> chooseRibBar(steel, availableBars, bw, COVER_MM) }) { depth ->
            ribSteelAt(Mu, bw, totalH, fcPrime, fy, depth)
        }
        val d = resolved.d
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
        val asRequired = resolved.asRequired

        codeNotes.add(String.format("Mu/rib = %.1f kN.m, Rn=%.2f MPa", Mu, Rn))
        codeNotes.add(String.format("ρ=%.5f, ρ_min=%.5f, As_rib=%.1f mm²", rho, rhoMin, asRequired))

        // اختيار التسليح للكمريتة (عدد أسياخ): نفس السيخ الذي تكون منه العمق أعلاه
        val barDia = resolved.barDiameter
        val barArea = PI * barDia * barDia / 4.0
        // Two bars is the floor for the same reason the chooser uses it: a one-bar row is not a designable section
        // in this app (BeamBarLayout's app rule, cited to no clause), and the chooser sized the depth on two.
        val numBars = max(ceil(asRequired / barArea).toInt(), RIB_BARS_MIN)
        val asProvided = numBars * barArea

        // The arrangement that decided the bar, printed beside it. If no diameter fits the rib in one row, the
        // chooser fell back to the largest and the depth belongs to a section this rib cannot build: say so.
        val ribLayout = com.civileg.app.domain.calculations.beam.BeamBarLayout.layout(
            com.civileg.app.domain.calculations.beam.BeamBarLayout.Code.SBC_ACI, bw, barDia.toInt(), numBars, COVER_MM, 0.0)
        if (!ribLayout.ok) {
            warnings.add("ACI 25.2.1: " + (ribLayout.problem ?: "bars do not fit the rib"))
        } else if (ribLayout.rows.size > 1) {
            warnings.add(String.format("ACI 25.2.1: %dΦ%.0f need %d rows (%s) in a %.0f mm rib at %.0f mm clear, and this page measures d to one layer: widen the rib or step the diameter up",
                numBars, barDia, ribLayout.rows.size, ribLayout.rows.joinToString(" + "), bw, com.civileg.app.domain.calculations.beam.BeamBarLayout.clearSpacing(com.civileg.app.domain.calculations.beam.BeamBarLayout.Code.SBC_ACI, barDia.toInt())))
        }

        codeNotes.add(String.format("Rib steel: %dΦ%.0f → As=%.1f mm² (%s)", numBars, barDia, asProvided, ribLayout.sentence))

        // تصميم طبقة التغطية كبلاطة اتجاه واحد
        val toppingResult = designToppingSlab(toppingH, fcPrime, fy, wu, slab.ribSpacing)
        toppingResult.codeNotes.forEach { codeNotes.add(it) }
        toppingResult.warnings.forEach { warnings.add(it) }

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
            isSafe = discriminant > 0 && Vu <= phiVc,
            utilizationRatio = Rn / (0.85 * fcPrime * 0.375).coerceAtLeast(0.01),
            warnings = warnings,
            codeNotes = codeNotes
        )
    }

    /**
     * تصميم طبقة التغطية (Topping Slab) كبلاطة اتجاه واحد
     * الحمل ينتقل من طبقة التغطية إلى الكمريتات
     */
    private fun designToppingSlab(
        toppingThickness: Double,
        fcPrime: Double,
        fy: Double,
        wu: Double,
        ribSpacing: Double  // مم - المسافة بين الكمريتات (البحر الفعال)
    ): SlabDesignResult {
        val codeNotes = mutableListOf<String>()
        // نصف السيخ المختار لطبقة التغطية تحت الغطاء (انحناء، ACI 22.2)، ويتحل مع السيخ مرة واحدة.
        // Half a chosen topping bar (flexure), resolved with the bar it belongs to.
        val resolved = resolveFlexureDepth(toppingThickness, { steel -> selectEconomicalBar(steel, toppingThickness).first }) { depth ->
            computeRnRho(wu * (ribSpacing / 1000.0) * (ribSpacing / 1000.0) / 10.0, fcPrime, fy, depth).second
        }
        val d = resolved.d
        val b = 1000.0
        val span_m = ribSpacing / 1000.0

        // عزم التغطية: Mu = wu × L² / 10 (مستمرة)
        val Mu = wu * span_m * span_m / 10.0  // kN.m/m

        val (rho, asRequired, Rn) = computeRnRho(Mu, fcPrime, fy, d)
        val ecoBar = resolved.barDiameter
        val (ecoSpacing, ecoAs) = layoutForBar(ecoBar, asRequired, toppingThickness)

        codeNotes.add(String.format("Topping: h=%.0fmm, Mu=%.2f kN.m/m, As=%.1f mm²/m", 
            toppingThickness, Mu, asRequired))
        codeNotes.add(String.format("Topping steel: Φ%.0f @ %.0fmm (ACI 7.6.1.1)", ecoBar, ecoSpacing))

        return SlabDesignResult(
            requiredReinforcement = asRequired,
            providedReinforcement = ecoAs,
            barDiameter = ecoBar,
            barSpacing = ecoSpacing,
            minThickness = toppingThickness,
            shearCapacity = 0.17 * sqrt(fcPrime) * b * d / 1000.0,
            isSafe = true,
            utilizationRatio = 0.5,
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
     * - أحجام الـ drop panel حسب ACI 8.10.3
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
     *
     * d is the average of the two orthogonal effective depths, which for one bar in both directions is one full
     * chosen bar below the cover (ACI 318-14 22.6.2.1, the derivation is in depthTwoWayShear). The bar is passed in
     * by the flexure design, which has already chosen it, so the punching section and the flexural section can
     * never belong to different bars.
     */
    private fun checkPunchingShear(
        h: Double,           // mm - slab thickness
        colC1: Double,       // mm - column dimension 1
        colC2: Double,       // mm - column dimension 2
        panelL: Double,      // mm - panel length
        panelW: Double,      // mm - panel width
        fcPrime: Double,     // MPa
        wu: Double,          // kN/m2 - factored load
        barDiameter: Double  // mm - the bar the flexure design chose (ACI 22.6.2.1)
    ): PunchingShearCheckResult {
        val warnings = mutableListOf<String>()
        val codeNotes = mutableListOf<String>()

        // d = h - cover - db: the average of the two orthogonal effective depths when both directions carry this
        // bar (ACI 318-14 22.6.2.1). Half a bar is the flexure depth; this one is the average, not a shortcut.
        val d = depthTwoWayShear(h, barDiameter)
        codeNotes.add(
            String.format(
                java.util.Locale.US,
                "d = h - cover - db = %.0f - %.0f - %.0f = %.0f mm (22.6.2.1: the average of the two orthogonal effective depths, both taken as phi %.0f)",
                h, COVER_MM, barDiameter, d, barDiameter
            )
        )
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
        val vc1 = 0.17 * (1.0 + 2.0 / beta) * lambda * sqrt(fcPrime)  // ACI 22.6.5.2(a)
        val vc2 = 0.083 * (alphaS * d / bo + 2.0) * lambda * sqrt(fcPrime)  // ACI 22.6.5.2(b)
        val vc3 = 0.33 * lambda * sqrt(fcPrime)  // ACI 22.6.5.2(c)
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
            warnings = warnings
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
        barDiameter: Double  // mm - the bar the flexure design chose
    ): PunchingShearCheckResult {
        val hTotal = slab.thickness + slab.dropPanelThickness
        val dropSize = slab.dropPanelSize
        val colSize = slab.columnSize
        // One full chosen bar in each section (ACI 22.6.2.1): the same bar for both, because the difference
        // between the two sections is the depth of concrete, not a different bar.
        val dColumn = depthTwoWayShear(hTotal, barDiameter)
        val dSlab = depthTwoWayShear(slab.thickness, barDiameter)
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

        val atColumn = checkPunchingShear(hTotal, colSize, colSize, panelLmm, panelWmm, fcPrime, wu, barDiameter)
        val outsideDrop = checkPunchingShear(slab.thickness, dropSize, dropSize, panelLmm, panelWmm, fcPrime, wu, barDiameter)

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
     * العمق حتى مركز حديد الشد: h - الغطاء - نصف السيخ.
     *
     * Depth to the centroid of the tension steel, mm: h - cover - db/2. Half a bar is the consideration here,
     * because the d in Rn = Mu/(phi b d^2) is measured to the centroid of the tension layer, which sits half a
     * diameter above the steel's own face. This is the flexure depth and the one-way shear depth (ACI 22.5).
     */
    private fun depthToCentroid(h: Double, barDiameter: Double): Double = h - COVER_MM - barDiameter / 2.0

    /**
     * العمق الفعال لقص الاختراق: متوسط العمقين الفعالين في الاتجاهين المتعامدين.
     *
     * Effective depth for two-way (punching) shear, mm. ACI 318-14 22.6.2.1 forms d for two-way shear as the
     * average of the effective depths in the two orthogonal directions, and a slab carries those two directions
     * in two layers: the first at cover + db/2, the second at cover + db + db/2. So
     *   d1 = h - cover - db/2
     *   d2 = h - cover - 3db/2
     *   (d1 + d2)/2 = h - cover - db
     * The full bar here is that average. Flexure uses half a bar because it measures to one layer's centroid;
     * punching uses a full bar because it measures between two layers' centroids. The difference is not a
     * rounding: on a 12 mm bar it is 6 mm of depth and 24 mm of critical perimeter, and a deeper d with a longer
     * bo both overstate the punching capacity, so getting this one wrong reads safe on a section that is not.
     *
     * The average is h - cover - (db1 + db2)/2 in general. This engine designs one layer and reports one bar, so
     * it takes both directions as that bar: افتراض تطبيقي وليس اشتراطاً من الكود. Two directions with different
     * bars would have an average belonging to neither, and that case is not formed here.
     */
    private fun depthTwoWayShear(h: Double, barDiameter: Double): Double = h - COVER_MM - barDiameter

    /** A depth and the bar it belongs to, resolved together. */
    private data class ResolvedDepth(val d: Double, val barDiameter: Double, val asRequired: Double)

    /**
     * The depth to the centroid of the tension steel together with the bar that depth belongs to.
     *
     * Flexure is circular in the two: d gives As, As selects the bar, and the bar sets d again. The engine used to
     * break that circle with a literal (h - 20 - 6, half of a 12 mm bar), which designed every slab whose
     * economical bar is not 12 mm at a depth belonging to a different bar. This resolves the pair instead: it
     * starts from the smallest diameter, forms d from it, selects the bar that d actually needs, and repeats until
     * the bar stops changing. The chooser is monotone (a deeper demand never selects a smaller bar), so the walk
     * terminates on the smallest self-consistent bar within BAR_DIAMETERS.size steps.
     *
     * If no diameter provides the steel the deepest step asks for, the walk keeps the largest bar rather than
     * stepping back to the chooser's fallback: a depth formed from the largest bar is the conservative end, and
     * reporting a smaller bar than the depth was formed from is the defect this exists to remove.
     */
    private fun resolveFlexureDepth(
        thickness: Double,
        chooseBar: (asRequired: Double) -> Double,
        asForDepth: (d: Double) -> Double
    ): ResolvedDepth {
        var bar = BAR_DIAMETERS.first()
        repeat(BAR_DIAMETERS.size + 1) {
            val asRequired = asForDepth(depthToCentroid(thickness, bar))
            val chosen = chooseBar(asRequired)
            if (chosen == bar) return ResolvedDepth(depthToCentroid(thickness, bar), bar, asRequired)
            if (chosen < bar) {
                val largest = BAR_DIAMETERS.last()
                return ResolvedDepth(
                    depthToCentroid(thickness, largest), largest,
                    asForDepth(depthToCentroid(thickness, largest))
                )
            }
            bar = chosen
        }
        return ResolvedDepth(depthToCentroid(thickness, bar), bar, asForDepth(depthToCentroid(thickness, bar)))
    }

    /** Spacing and provided steel for one chosen diameter, so a depth and the bar printed beside it cannot disagree. */
    private fun layoutForBar(barDiameter: Double, asRequired: Double, thickness: Double): Pair<Double, Double> {
        val maxSpacing = min(3.0 * thickness, 450.0)
        val area = PI * barDiameter * barDiameter / 4.0
        val spacing = (area * 1000.0 / asRequired).coerceIn(100.0, maxSpacing)
        return spacing to area * 1000.0 / spacing
    }

    /** Steel one rib needs at a given effective depth, mm2 per rib: ACI 22.2 Rn-rho, floored by 7.6.1.1. */
    private fun ribSteelAt(
        muKnMPerRib: Double,
        bw: Double,
        totalH: Double,
        fcPrime: Double,
        fy: Double,
        d: Double
    ): Double {
        val Rn = muKnMPerRib * 1e6 / (PHI_FLEXURE * bw * d * d)
        val discriminant = 1.0 - 2.0 * Rn / (0.85 * fcPrime)
        val rho = if (discriminant > 0) (0.85 * fcPrime / fy) * (1.0 - sqrt(discriminant)) else 0.025
        val rhoMin = max(MIN_REIN_RATIO, 0.25 * sqrt(fcPrime) / fy)
        val asMinRib = max(rhoMin * bw * d, 0.0015 * bw * totalH)
        return max(rho * bw * d, asMinRib)
    }

    /**
     * The smallest available rib bar whose whole number of bars, laid out in ONE row across the rib width at
     * ACI 25.2.1 clear spacing, carries the steel asked for; the largest bar if none does.
     *
     * Why one row: this engine measures the rib's effective depth to a single layer's centroid (depthToCentroid),
     * so a section that needs a second row would be checked against a depth it does not have. Why the count is not
     * free: a 120 mm rib holds two bars of any diameter up to phi20 at 25.2.1 clear spacing, so a chooser that only
     * asks whether some number of bars adds up to As always answers phi10 and puts four of them in a rib that holds
     * two. The same rule, and the same clause, as the rib in SBCHordiSlabDesign; the two-per-row floor is the app's
     * (BeamBarLayout), not the code's.
     */
    private fun chooseRibBar(asRequired: Double, available: List<Double>, ribWidthMm: Double, coverMm: Double): Double =
        available.firstOrNull { dia ->
            val area = PI * dia * dia / 4.0
            val numBars = max(ceil(asRequired / area).toInt(), RIB_BARS_MIN)
            val l = com.civileg.app.domain.calculations.beam.BeamBarLayout.layout(
                com.civileg.app.domain.calculations.beam.BeamBarLayout.Code.SBC_ACI, ribWidthMm, dia.toInt(), numBars, coverMm, 0.0)
            l.ok && l.rows.size == 1
        } ?: available.last()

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

        // نصف السيخ المختار تحت الغطاء (انحناء، ACI 22.2)، ويتحل مع السيخ مرة واحدة.
        // Half a chosen bar (flexure consideration), resolved with the bar it belongs to.
        val resolved = resolveFlexureDepth(thickness, { steel -> selectEconomicalBar(steel, thickness).first }) { depth ->
            val RnAtDepth = Mu * 1e6 / (PHI_FLEXURE * 1000.0 * depth * depth)
            val discAtDepth = 1.0 - 2.0 * RnAtDepth / (0.85 * fcPrime)
            val rhoAtDepth = if (discAtDepth > 0) (0.85 * fcPrime / fy) * (1.0 - sqrt(discAtDepth)) else 0.025
            max(rhoAtDepth, max(MIN_REIN_RATIO, 0.25 * sqrt(fcPrime) / fy)) * 1000.0 * depth
        }
        val d = resolved.d
        val b = 1000.0
        val Mu_Nmm = Mu * 1e6

        // Rn calculation
        val Rn = Mu_Nmm / (PHI_FLEXURE * b * d * d)

        // β₁ - ACI 22.2.2.4.1
        val beta1 = computeBeta1(fcPrime)
        codeNotes.add(String.format("Rn = Mu/(φbd²) = %.2f MPa", Rn))
        codeNotes.add(String.format("β₁ = %.3f (ACI 22.2.2.4.1)", beta1))

        // ρ from Rn
        val discriminant = 1.0 - 2.0 * Rn / (0.85 * fcPrime)
        val rho = if (discriminant > 0) {
            (0.85 * fcPrime / fy) * (1.0 - sqrt(discriminant))
        } else {
            warnings.add("ACI 22.2: Compression failure - increase slab depth")
            0.025
        }

        // Min steel - ACI 7.6.1.1
        val rhoMin = max(MIN_REIN_RATIO, 0.25 * sqrt(fcPrime) / fy)
        val rhoFinal = max(rho, rhoMin).coerceAtMost(0.025)
        val asRequired = rhoFinal * b * d

        codeNotes.add(String.format("ρ=%.5f, ρ_min=%.5f, ρ_final=%.5f", rho, rhoMin, rhoFinal))

        // Bar selection - economical
        val ecoBar = resolved.barDiameter
        val (ecoSpacing, ecoAs) = layoutForBar(ecoBar, asRequired, thickness)
        // Bar selection - safest (next size up)
        val (safeBar, safeSpacing, safeAs) = selectSafestBar(asRequired, thickness)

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
            isSafe = discriminant > 0,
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
        val reason = "Post-tensioned slab is not implemented in the ACI engine: no tendon data (Aps, fpu), no service stresses (24.5), no losses, no secondary moments. Use the SBC page, which computes it per ACI 318-14 / SBC 304-CR-2018 / البلاطة مسبقة الإجهاد غير مطبقة في محرك ACI: استخدم صفحة SBC"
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
        val effectiveThickness = when (slab) {
            is SlabType.Solid -> slab.thickness
            is SlabType.OneWay -> slab.thickness
            is SlabType.TwoWay -> slab.thickness
            is SlabType.Waffle -> slab.totalThickness * 0.55
            is SlabType.FlatSlab -> slab.thickness + slab.dropPanelThickness * 0.15
            is SlabType.Precast -> slab.thickness + slab.toppingThickness
            else -> 200.0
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
            is SlabType.Waffle -> slab.shortSpan * slab.longSpan * 1.5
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
        is SlabType.PostTensioned -> "ACI 318-14: 8.6, 20.3.2.3, 24.5 (post-tensioned slab)"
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
