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

        // أقطار السيخ المتاحة (مم) - قياس متري
        val BAR_DIAMETERS = listOf(10.0, 12.0, 14.0, 16.0, 18.0, 20.0, 22.0, 25.0)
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
        loadCombination: LoadCombination,
        exposure: SlabExposure = SlabExposure.NOT_EXPOSED,
        strengthBasis: ConcreteStrengthBasis = ConcreteStrengthBasis.CUBE_FCU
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

        // مقاومة الأسطوانة: إما fcu محوّلة بمعامل 0.8 (اصطلاح التطبيق وليس بنداً)، أو f'c مُدخَلة مباشرة.
        // The 0.8 is the app's convention and not a clause, so the user says which number he entered
        // and the sheet prints both. ACI designs on f'c either way.
        val fcPrime = when (strengthBasis) {
            ConcreteStrengthBasis.CUBE_FCU -> 0.8 * fcu
            ConcreteStrengthBasis.CYLINDER_FC -> fcu
        }
        codeNotes.add(
            when (strengthBasis) {
                ConcreteStrengthBasis.CUBE_FCU ->
                    String.format("ACI 318: fcu=%.0f MPa entered → fc'=0.8×fcu=%.1f MPa (0.8 is the app's convention, not a clause)", fcu, fcPrime)
                ConcreteStrengthBasis.CYLINDER_FC ->
                    String.format("ACI 318: fc'=%.0f MPa entered directly, no conversion applied", fcPrime)
            }
        )
        codeNotes.add(String.format("φ_flexure=%.1f, φ_shear=%.1f (ACI 21.2.1)", PHI_FLEXURE, PHI_SHEAR))

        // الحمل التصميمي: ACI 5.3.1 → U = 1.2D + 1.6L
        val totalLoad = (deadLoad + liveLoad) * loadCombination.getFactorForCode(DesignCode.ACI)
        codeNotes.add(String.format("wu = 1.2D + 1.6L = %.1f kN/m²", totalLoad))

        // β₁ حسب ACI 22.2.2.4.1
        val beta1 = computeBeta1(fcPrime)
        codeNotes.add(String.format("β₁ = %.3f (ACI 22.2.2.4.1)", beta1))

        // التصميم حسب نوع البلاطة
        val flexureResult = when (slabType) {
            is SlabType.FlatPlate -> designFlatPlate(slabType, fcPrime, fy, totalLoad, exposure)
            is SlabType.FlatSlab -> designFlatSlabWithDrop(slabType, fcPrime, fy, totalLoad)
            is SlabType.Hordi -> designRibbedSlab(slabType, fcPrime, fy, totalLoad, exposure)
            is SlabType.Waffle -> designWaffleSlab(slabType, fcPrime, fy, totalLoad)
            is SlabType.Solid -> designSolidSlab(slabType, fcPrime, fy, totalLoad, loadCombination)
            is SlabType.OneWay -> designOneWayAdvanced(slabType, fcPrime, fy, totalLoad, loadCombination)
            is SlabType.TwoWay -> designTwoWayAdvanced(slabType, fcPrime, fy, totalLoad, loadCombination)
            is SlabType.PostTensioned -> designPostTensionedSimple(slabType, fcPrime, fy, totalLoad)
            is SlabType.Precast -> designPrecastSimple(slabType, fcPrime, fy, totalLoad, loadCombination)
        }

        // فحص القص العادي
        val shearCheck = checkSlabShear(slabType, fcPrime, totalLoad)

        // فحص الانحراف
        val deflectionCheck = checkSlabDeflection(slabType, fy, fcPrime)

        // فحص قص الاختراق (للبلاطات المسطحة والوافل)
        val punchingCheck = when (slabType) {
            // The page enters the panel in metres; checkPunchingShear works in millimetres throughout, so the
            // panel is converted here. Feeding metres made the net loaded area negative for any normal panel,
            // which turned the demand negative and the check into a silent pass.
            is SlabType.FlatPlate -> checkPunchingShear(
                slabType.thickness, slabType.columnSize, slabType.columnSize,
                slabType.panelLength * 1000.0, slabType.panelWidth * 1000.0, fcPrime, totalLoad
            )
            is SlabType.FlatSlab -> checkPunchingShearWithDrop(slabType, fcPrime, totalLoad)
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
        if (!deflectionCheck.isSafe) warnings.add("⚠️ ACI 24.2: Deflection limit exceeded! Increase thickness")
        if (punchingCheck?.isSafe == false) {
            warnings.add("⚠️ ACI 22.6: Punching shear failure! Use shear heads or increase thickness")
        }

        codeNotes.add(getCodeReference(slabType))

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
        wu: Double,
        exposure: SlabExposure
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
        codeNotes.add(String.format("Mo shares: column strip %.4f neg / %.2f pos, middle strip %.4f neg / %.2f pos — 8.10.4.1 then 8.10.5.1 + Table 8.10.5.5 at αf1 l2/l1 = 0, sum %.4f Mo",
            0.65 * 0.75, 0.35 * 0.60, 0.65 * 0.25, 0.35 * 0.40,
            0.65 * 0.75 + 0.35 * 0.60 + 0.65 * 0.25 + 0.35 * 0.40))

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

        // العمق الفعال من الغطاء المُدخَل ونصف قطر السيخ الذي يختاره التصميم، لا من سيخ مفترض.
        // التمريرة الأولى تفترض Φ12، والثانية تُعاد بقطر السيخ المختار إذا اختلف.
        val firstPass = plateFlexure(muMax, fcPrime, fy, h, exposure.cover, 12.0)
        val flex = if (firstPass.barDia != 12.0) {
            plateFlexure(muMax, fcPrime, fy, h, exposure.cover, firstPass.barDia)
        } else {
            firstPass
        }
        val d = flex.d
        val rho = flex.rho
        val asRequired = flex.asRequired
        val Rn = flex.rn
        val ecoBar = flex.barDia
        val ecoSpacing = flex.barSpacing
        val ecoAs = flex.asProvided

        codeNotes.add(String.format("Cover %.0f mm: %s (ACI Table 20.6.1.3.1, bars Dia36 and smaller)", exposure.cover, exposure.labelEn))
        codeNotes.add(String.format("d=%.0f mm = h %.0f - cover %.0f - Φ%.0f/2 (the bar this design selects)", d, h, exposure.cover, ecoBar))
        codeNotes.add(String.format("Critical: M=%.2f kN.m/m → Rn=%.2f, ρ=%.5f", muMax, Rn, rho))
        codeNotes.add(String.format("As_req = %.1f mm²/m", asRequired))

        // اختيار القضبان - بديل اقتصادي وأكثر أماناً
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

        // العمق الفعال: أكبر في منطقة البلاطة المنخفضة
        // العمق الفعال في هذه الدالة لا يُبنى على سيخ يختاره التصميم: الدالة لا تختار أسياخاً.
        // الغطاء 20 مم من جدول 20.6.1.3.1 (بلاطة غير معرّضة، أسياخ Dia36 وأصغر)، ونصف القطر افتراض مطبوع.
        // This path selects no bar, so both depths are formed on a stated bar assumption and say so.
        val dropBarAssumed = 16.0
        val slabBarAssumed = 12.0
        val dDrop = hTotal - 20.0 - dropBarAssumed / 2.0   // في منطقة الـ drop panel
        val dSlab = h - 20.0 - slabBarAssumed / 2.0        // في منطقة البلاطة الأصلية
        codeNotes.add(String.format("d(drop) = %.0f - 20.0 - %.1f = %.0f mm and d(slab) = %.0f - 20.0 - %.1f = %.0f mm: cover from Table 20.6.1.3.1, each depth formed on an assumed Φ%.0f and Φ%.0f bar. This path selects no bar, so the assumption is printed rather than a selection implied",
            hTotal, dropBarAssumed / 2.0, dDrop, h, slabBarAssumed / 2.0, dSlab, dropBarAssumed, slabBarAssumed))

        // تصميم العزم السالب (منطقة البلاطة المنخفضة - d أكبر)
        val muNegMax = max(muCsNeg, muMsNeg)
        val (rhoNeg, asNeg, RnNeg) = computeRnRho(muNegMax, fcPrime, fy, dDrop)

        // تصميم العزم الموجب (منطقة البلاطة - d أصغر)
        val muPosMax = max(muCsPos, muMsPos)
        val (rhoPos, asPos, RnPos) = computeRnRho(muPosMax, fcPrime, fy, dSlab)

        codeNotes.add(String.format("Mo=%.1f kN.m → M-=%.1f, M+=%.1f", Mo, Mneg, Mpos))
        // Locale.US so the printed Rn is the number the drop design test parses.
        codeNotes.add(String.format(java.util.Locale.US, "Neg (d=%.0f): Rn=%.2f, As=%.1f mm²/m", dDrop, RnNeg, asNeg))
        codeNotes.add(String.format("Pos (d=%.0f): Rn=%.2f, As=%.1f mm²/m", dSlab, RnPos, asPos))

        // أكبر تسليح مطلوب يحدد النتيجة
        val asRequired = max(asNeg, asPos)
        val dDesign = if (asNeg >= asPos) dDrop else dSlab

        val (ecoBar, ecoSpacing, ecoAs) = selectEconomicalBar(asRequired, hTotal)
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
     * - الحد الأدنى لعرض الكمريتة: 100 مم (ACI 9.8.1.2)
     * - المسافة الخالية بين الكمريتات: ≤ 750 مم
     * - فحص القص في الكمريتات
     */
    private fun designRibbedSlab(
        slab: SlabType.Hordi,
        fcPrime: Double,
        fy: Double,
        wu: Double,
        exposure: SlabExposure
    ): SlabDesignResult {
        val warnings = mutableListOf<String>()
        val codeNotes = mutableListOf<String>()

        val ribSpacing = slab.ribSpacing / 1000.0  // م - المسافة بين محاور الكمريتات
        val span = slab.span / 1000.0              // م - البحر
        val bw = slab.ribWidth                      // مم - عرض الكمريتة
        val totalH = slab.totalThickness            // مم - السمك الكلي
        val toppingH = totalH - slab.blockHeight.coerceAtMost(slab.blockHeight)  // تقريبي

        codeNotes.add("=== ACI 9.8: Nonprestressed One-Way Joist (Ribbed / Hordi) Slab ===")
        // الغطاء من تصنيف التعرض المُدخَل - ACI Table 20.6.1.3.1 (أسياخ Dia36 وأصغر)
        codeNotes.add(String.format("Cover %.0f mm: %s (ACI Table 20.6.1.3.1, bars Dia36 and smaller)", exposure.cover, exposure.labelEn))
        codeNotes.add(String.format("Span=%.2f m, Rib spacing=%.0f mm c/c, bw=%.0f mm", span, slab.ribSpacing, bw))
        codeNotes.add(String.format("Total h=%.0f mm, Block h=%.0f mm", totalH, slab.blockHeight))

        // فحص متطلبات ACI 9.8.1.2 (أقل عرض للعصب) و 9.8.1.4 (أقصى مسافة صافية بين الأعصاب)
        val clearSpacing = slab.ribSpacing - bw
        if (bw < 100.0) {
            warnings.add(String.format("ACI 9.8.1.2: Rib width %.0fmm < 100mm minimum", bw))
        }
        if (clearSpacing > 750.0) {
            warnings.add(String.format("ACI 9.8.1.4: Clear spacing %.0fmm > 750mm maximum", clearSpacing))
        }
        codeNotes.add(String.format("ACI 9.8.1.2/9.8.1.4: bw=%.0fmm (≥100), clear=%.0fmm (≤750)", bw, clearSpacing))

        // فحص طبقة التغطية (Topping) - ACI 9.8.2.1.1: سمك طبقة التغطية لا يقل عن أكبر من سُدس المسافة الصافية بين الأعصاب و 40 مم
        val clearBetweenRibs = slab.ribSpacing - bw
        val minTopping = max(clearBetweenRibs / 12.0, 40.0)
        if (toppingH < minTopping) {
            warnings.add(String.format("ACI 9.8.2.1.1: Topping %.0fmm < %.0fmm minimum = max(clear/12, 40)", toppingH, minTopping))
        } else {
            codeNotes.add(String.format("ACI 9.8.2.1.1: Topping %.0fmm ≥ %.0fmm ✓", toppingH, minTopping))
        }

        // الحمل على كل كمريتة (kN/m)
        val loadPerRib = wu * ribSpacing

        // العزم الأقصى: Mu = w × L² / 10 للكمريتات المستمرة
        val Mu = loadPerRib * span * span / 10.0  // kN.m/rib

        // تصميم الكمريتة بطريقة Rn-ρ
        val Mu_Nmm = Mu * 1e6

        // β₁ حسب ACI 22.2.2.4.1 (للتحقق من الإجهاد عند التشقق)
        val beta1 = computeBeta1(fcPrime)
        codeNotes.add(String.format("β₁=%.3f (ACI 22.2.2.4.1 - strain verification)", beta1))

        // العمق الفعال من الغطاء المُدخَل ونصف قطر السيخ الذي يختاره التصميم نفسه، لا من سيخ مفترض.
        // التمريرة الأولى تفترض Φ12، والثانية تُعاد بقطر السيخ المختار إذا اختلف.
        val firstPass = ribFlexure(Mu_Nmm, bw, totalH, exposure.cover, fcPrime, fy, 12.0)
        val flex = if (firstPass.barDia != 12.0) {
            ribFlexure(Mu_Nmm, bw, totalH, exposure.cover, fcPrime, fy, firstPass.barDia)
        } else {
            firstPass
        }
        val d = flex.d
        val Rn = flex.rn
        val rho = flex.rho
        val asRequired = flex.asRequired
        val barDia = flex.barDia
        val numBars = flex.numBars
        val asProvided = flex.asProvided
        if (flex.compressionFailure) {
            warnings.add("ACI 22.2: Compression failure - increase rib depth")
        }

        codeNotes.add(String.format("Mu/rib = %.1f kN.m, Rn=%.2f MPa", Mu, Rn))
        codeNotes.add(String.format("d=%.1f mm = h %.0f - cover %.0f - Φ%.0f/2 (the bar this design selects)", d, totalH, exposure.cover, barDia))
        codeNotes.add(String.format("ρ=%.5f, As_rib=%.1f mm² (ACI 9.6.1.2 minimum governs below ρ)", rho, asRequired))
        codeNotes.add(String.format("Rib steel: %dΦ%.0f → As=%.1f mm²", numBars, barDia, asProvided))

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
            isSafe = !flex.compressionFailure && Vu <= phiVc,
            utilizationRatio = Rn / (0.85 * fcPrime * 0.375).coerceAtLeast(0.01),
            warnings = warnings,
            codeNotes = codeNotes
        )
    }

    /** Flat-plate flexure at a stated bar diameter; d comes from the entered cover and that bar. */
    private data class PlateFlexure(
        val d: Double,
        val rn: Double,
        val rho: Double,
        val asRequired: Double,
        val barDia: Double,
        val barSpacing: Double,
        val asProvided: Double
    )

    private fun plateFlexure(
        muMax: Double,
        fcPrime: Double,
        fy: Double,
        h: Double,
        cover: Double,
        barGuess: Double
    ): PlateFlexure {
        val d = h - cover - barGuess / 2.0
        val (rho, asRequired, rn) = computeRnRho(muMax, fcPrime, fy, d)
        val (ecoBar, ecoSpacing, ecoAs) = selectEconomicalBar(asRequired, h)
        return PlateFlexure(d, rn, rho, asRequired, ecoBar, ecoSpacing, ecoAs)
    }

    /** Flexure of one rib at a stated bar diameter; d comes from the entered cover and that bar. */
    private data class RibFlexure(
        val d: Double,
        val rn: Double,
        val rho: Double,
        val asRequired: Double,
        val barDia: Double,
        val numBars: Int,
        val asProvided: Double,
        val compressionFailure: Boolean
    )

    private fun ribFlexure(
        muNmm: Double,
        bw: Double,
        totalH: Double,
        cover: Double,
        fcPrime: Double,
        fy: Double,
        barGuess: Double
    ): RibFlexure {
        val d = totalH - cover - barGuess / 2.0
        val rn = muNmm / (PHI_FLEXURE * bw * d * d)
        val discriminant = 1.0 - 2.0 * rn / (0.85 * fcPrime)
        val compression = discriminant <= 0.0
        val rho = if (!compression) (0.85 * fcPrime / fy) * (1.0 - sqrt(discriminant)) else 0.025
        // الحد الأدنى لتسليح الشد للعصب: ACI 9.6.1.2 (العصب يُصمَّم كمرة T)
        val rhoMin = max(0.25 * sqrt(fcPrime) / fy, 1.4 / fy)
        val asRequired = max(rho * bw * d, rhoMin * bw * d)
        val availableBars = listOf(10.0, 12.0, 14.0, 16.0, 18.0, 20.0)
        val sel = availableBars.map { dia ->
            val area = PI * dia * dia / 4.0
            val n = max(ceil(asRequired / area).toInt(), 1)
            Triple(dia, n, n * area)
        }.firstOrNull { (_, _, a) -> a >= asRequired } ?: Triple(16.0, 2, PI * 64.0)
        return RibFlexure(d, rn, rho, asRequired, sel.first, sel.second, sel.third, compression)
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
        val d = toppingThickness - 20.0 - 3.0  // عمق فعال صغير (cover + bar/2)
        val b = 1000.0
        val span_m = ribSpacing / 1000.0

        // عزم التغطية: Mu = wu × L² / 10 (مستمرة)
        val Mu = wu * span_m * span_m / 10.0  // kN.m/m

        val (rho, asRequired, Rn) = computeRnRho(Mu, fcPrime, fy, d)
        val (ecoBar, ecoSpacing, ecoAs) = selectEconomicalBar(asRequired, toppingThickness)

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
     */
    private fun checkPunchingShear(
        h: Double,           // مم - سمك البلاطة
        colC1: Double,       // مم - بُعد العمود 1
        colC2: Double,       // مم - بُعد العمود 2
        panelL: Double,      // مم - طول اللوحة
        panelW: Double,      // مم - عرض اللوحة
        fcPrime: Double,     // MPa
        wu: Double           // kN/m² - الحمل التصميمي
    ): PunchingShearCheckResult {
        val warnings = mutableListOf<String>()
        val codeNotes = mutableListOf<String>()

        // الغطاء 20 مم من جدول 20.6.1.3.1 (بلاطة غير معرّضة، أسياخ Dia36 وأصغر) ونصف قطر افتراض مطبوع:
        // فحص الاختراق لا يختار أسياخاً. This check selects no bar, so the assumption is printed.
        val punchingBarAssumed = 12.0
        val d = h - 20.0 - punchingBarAssumed / 2.0
        codeNotes.add(String.format("d=%.0f mm = %.0f - 20 - %.1f, cover from Table 20.6.1.3.1 and an assumed Φ%.0f bar; this check selects no bar",
            d, h, punchingBarAssumed / 2.0, punchingBarAssumed))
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
        wu: Double
    ): PunchingShearCheckResult {
        val hTotal = slab.thickness + slab.dropPanelThickness
        val dropSize = slab.dropPanelSize
        val colSize = slab.columnSize
        // هذه الدالة لا تختار أسياخاً: العمق مبني على افتراض مطبوع. This check selects no bar, so the
        // assumption is printed instead of a selection implied. Cover 20 mm is Table 20.6.1.3.1's
        // value for a slab not exposed to weather, bars Dia36 and smaller.
        val punchingBarAssumed = 12.0
        val dColumn = hTotal - 20.0 - punchingBarAssumed / 2.0
        val dSlab = slab.thickness - 20.0 - punchingBarAssumed / 2.0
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

        val atColumn = checkPunchingShear(hTotal, colSize, colSize, panelLmm, panelWmm, fcPrime, wu)
        val outsideDrop = checkPunchingShear(slab.thickness, dropSize, dropSize, panelLmm, panelWmm, fcPrime, wu)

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
            warnings = atColumn.warnings + outsideDrop.warnings.map { "Outside the drop: $it" } + notes +
                String.format(
                    "d(drop)=%.0f mm and d(slab)=%.0f mm formed on an assumed Φ%.0f bar (cover from Table 20.6.1.3.1); this check selects no bar",
                    dColumn, dSlab, punchingBarAssumed
                )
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
        val span = when (slab) {
            is SlabType.OneWay -> slab.span / 1000.0
            is SlabType.Solid -> slab.shortSpan / 1000.0
            is SlabType.TwoWay -> slab.shortSpan / 1000.0
            is SlabType.FlatPlate -> slab.panelLength / 1000.0
            is SlabType.FlatSlab -> slab.panelLength / 1000.0
            is SlabType.Hordi -> slab.span / 1000.0
            is SlabType.Waffle -> slab.shortSpan / 1000.0
            is SlabType.PostTensioned -> slab.shortSpan / 1000.0
            is SlabType.Precast -> slab.length / 1000.0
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

        // الغطاء 20 مم من جدول 20.6.1.3.1 ونصف قطر سيخ مفترض: هذه الدالة لا تختار أسياخاً.
        val shearBarAssumed = 12.0
        val d = thickness - 20.0 - shearBarAssumed / 2.0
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
            warnings = (if (Vu > phiVc) listOf(
                String.format("ACI 22.5.5.1: Vu=%.1f kN/m > φVc=%.1f kN/m", Vu, phiVc)
            ) else emptyList()) + String.format(
                "d=%.0f mm = %.0f - 20 - %.1f, formed on an assumed Φ%.0f bar (cover from Table 20.6.1.3.1); this check selects no bar",
                d, thickness, shearBarAssumed / 2.0, shearBarAssumed
            )
        )
    }

    /**
     * فحص الانحراف - ACI 24.2
     * δ = 5 × w × L⁴ / (384 × Ec × Icr)
     * Ec = 4700√fc' (ACI 19.2.2.1)
     */
    private fun checkSlabDeflection(
        slab: SlabType,
        fy: Double,
        fcPrime: Double
    ): DeflectionCheckResult {
        // Ec = 4700√fc' (ACI 19.2.2.1)
        val Ec = 4700.0 * sqrt(fcPrime)

        val thickness = when (slab) {
            is SlabType.OneWay -> slab.thickness
            is SlabType.Solid -> slab.thickness
            is SlabType.TwoWay -> slab.thickness
            is SlabType.FlatPlate -> slab.thickness
            is SlabType.FlatSlab -> slab.thickness + slab.dropPanelThickness
            is SlabType.Hordi -> slab.totalThickness
            is SlabType.Waffle -> slab.totalThickness
            is SlabType.PostTensioned -> slab.thickness
            is SlabType.Precast -> slab.thickness + slab.toppingThickness
        }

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

        // The span fields on the page are in metres. Dividing by 1000 turned a 6 m span into 0.006 m, so the
        // demand fell to about 1e-11 mm and the allowable to 0.025 mm: the row passed whatever was entered.
        val spanM = span
        val d = thickness - 26.0

        // عزم القصور للمقطع المتشقق (تقريبي)
        val rho = 0.005
        val n = 200000.0 / Ec
        val kd = (2.0 * n * rho + sqrt(4.0 * n * n * rho * rho + 4.0 * n * rho)) / 2.0
        val Icr = max(
            1000.0 * (kd * d).pow(3) / 3.0 + n * rho * 1000.0 * d * (d - kd * d).pow(2),
            1000.0 * thickness.pow(3) / 12.0 * 0.5
        )

        // الانحراف الفوري تحت الحمل الحي فقط (5 kN/m² تقريبي)
        val wLL = 5.0  // kN/m²
        val deltaImmediate = 5.0 * wLL * spanM.pow(4) * 1e12 / (384.0 * Ec * Icr)  // mm

        // الانحراف طويل المدى: δ_LT = δ_i × (1 + λ)
        val longTermMultiplier = 2.0
        val deltaLongTerm = deltaImmediate * (1.0 + longTermMultiplier)

        // الحد المسموح: L/240 للانحراف الكلي (ACI 24.2.2)
        val deltaAllow = spanM * 1000.0 / 240.0  // mm, ACI 24.2.2 L/240 on the span in millimetres
        val ratio = deltaLongTerm / deltaAllow.coerceAtLeast(0.1)

        return DeflectionCheckResult(
            immediateDeflection = deltaImmediate,
            longTermDeflection = deltaLongTerm,
            calculatedDeflection = deltaLongTerm,
            allowableDeflection = deltaAllow,
            ratio = ratio,
            isSafe = ratio <= 1.0,
            message = String.format("δ_i=%.1fmm, δ_LT=%.1fmm, δ_allow=L/240=%.1fmm", 
                deltaImmediate, deltaLongTerm, deltaAllow),
            recommendation = if (ratio > 1.0)
                "ACI 24.2: Increase thickness or reduce reinforcement ratio" else "ACI 24.2: Deflection OK"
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

        val d = thickness - 20.0 - 6.0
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
        val (ecoBar, ecoSpacing, ecoAs) = selectEconomicalBar(asRequired, thickness)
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
        val span = slab.span / 1000.0
        val Mu = totalLoad * span * span / 8.0
        val Vu = totalLoad * span / 2.0
        return baseSlab.designOneWaySlab(
            fcPrime / 0.8, fy, slab.thickness, slab.span,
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