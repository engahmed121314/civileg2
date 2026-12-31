package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.entities.RebarSubsets

import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.calculations.beam.BeamBarLayout
import com.civileg.app.domain.calculations.beam.BeamRowFit
import com.civileg.app.domain.calculations.base.*
import com.civileg.app.domain.calculations.CrackSpacing
import com.civileg.app.domain.entities.*
import com.civileg.app.domain.usecases.AnalyzeRebarInventory
import kotlin.math.*

/**
 * تصميم متقدم للكمرات بجميع أنواعها حسب الكود الأمريكي ACI 318
 *
 * يغطي هذا الفصل:
 * - تصميم الانحناء (Flexure) حسب ACI 318 الفصل التاسع
 * - تصميم القص (Shear) حسب ACI 318 الفصل الثاني والعشرين
 * - التحقق من الانحراف (Deflection) حسب ACI 318 القسم 24.2
 * - تباعد حديد الشد حسب ACI 318-14 البند 24.3.2 وجدول 24.3.2
 * - حساب طول التثبيت (Development Length) حسب ACI 318 القسم 25.4.2
 * - مخططات عزم الانحناء والقص لجميع أنواع الكمرات
 * - تحليل المخزون (Inventory Analysis) مع البدائل الاقتصادية والآمنة
 */
class ACIAdvancedBeam {

    companion object {
        // ثوابت الكود الأمريكي ACI 318
        private const val PHI_FLEXURE = 0.9       // معامل الاختزال للانحناء - ACI 21.2.1
        private const val PHI_SHEAR = 0.75        // معامل الاختزال للقص - ACI 21.2.1
        private const val LAMBDA = 1.0            // عامل الوزن للخرسانة العادية - ACI 19.2.4
        private const val EPSILON_CU = 0.003      // إجهاد الخرسانة الأقصى عند التشقق - ACI 22.2.2.1
        private const val EPSILON_T_MIN = 0.005   // الحد الأدنى لإجهاد الشد للحالة المقبولة - ACI 21.2.2
        private const val EC = 4700.0             // معامل مرونة الخرسانة (مضروب في الجذر) - ACI 19.2.2.1

        // أقطار الأسياخ المتاحة حسب ACI (النظام الأمريكي: No.4 إلى No.10)
        // Available bar sizes (app list), NOT a code value; 12 kept as listed (ACI metric size would be 13, no source in the app). Single place to edit.
        private val ACI_BAR_DIAMETERS = RebarSubsets.ACI_ADVANCED_BEAM_BARS.diameters

        // الغطاء الخرساني الافتراضي - ACI 20.6.1
        private const val DEFAULT_COVER = 40.0  // mm
    }

    private val baseBeam = ACIBeam()

    /**
     * تصميم متقدم للكمرة حسب ACI 318
     *
     * @param beamType نوع الكمرة (بسيطة، ثابتة، كابولي، مستمرة، متعددة الدعامات، متغيرة المقطع، فيرينديل)
     * @param sectionType نوع المقطع (مستطيل، تي، إل، دائري، مركب)
     * @param fcu مقاومة الخرسانة للمكعب (MPa) - يتم تحويلها داخلياً إلى مقاومة الأسطوانة fc'
     * @param fy إجهاد خضوع الحديد (MPa)
     * @param deadLoad الحمل الميت الموزع (kN/m)
     * @param liveLoad الحمل الحي الموزع (kN/m)
     * @param width عرض الكمرة (mm)
     * @param depth عمق الكمرة الكلي (mm)
     * @param inventory مخزون حديد التسليح المتوفر (اختياري)
     * @param loadCombination مجموعة التحميل
     * @return AdvancedBeamResult نتيجة التصميم المتقدم
     */
    fun designBeam(
        beamType: BeamType,
        sectionType: BeamSectionType,
        fcu: Double,
        fy: Double,
        deadLoad: Double,     // kN/m
        liveLoad: Double,     // kN/m
        width: Double,        // mm
        depth: Double,        // mm
        inventory: RebarInventory?,
        loadCombination: LoadCombination
    ): AdvancedBeamResult {
        // The engine designs one shape. Refusing the others by name is the point: echoing the
        // requested type into the result would stamp a T-Section on a rectangular design.
        require(sectionType == BeamSectionType.RECTANGULAR) {
            "The app does not design a ${sectionType.displayName} on this page: the advanced beam designs a rectangular section only / " +
                "لا يصمم التطبيق مقطع ${sectionType.displayName} في هذه الصفحة: تصميم الكمرة المتقدم لمقطع مستطيل فقط"
        }

        // ── InputGuard: loud failures, no silent zeros (ADR-010) ──
        InputGuard.notNull("beamType", beamType)
        InputGuard.notNull("sectionType", sectionType)
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)
        InputGuard.nonNegative("deadLoad", deadLoad)
        InputGuard.nonNegative("liveLoad", liveLoad)
        InputGuard.positive("width", width)
        InputGuard.positive("depth", depth)
        InputGuard.notNull("loadCombination", loadCombination)

        val warnings = mutableListOf<String>()
        val codeNotes = mutableListOf<String>()

        // === التحويل من مقاومة المكعب إلى مقاومة الأسطوانة ===
        // ACI 318 لا يعتمد مقاومة المكعب مباشرة، لكن في الدول العربية
        // تُستخدم مقاومة المكعب fcu، لذا نحولها:
        // fc' = 0.8 × fcu (العلاقة التقريبية المعتمدة)
        val fcPrime = 0.8 * fcu

        codeNotes.add("fc' = 0.8 × fcu = 0.8 × $fcu = $fcPrime MPa (Cube to Cylinder conversion)")
        codeNotes.add("Load Combination: ${loadCombination.description}")

        // === حساب معاملات التحميل حسب ACI 318 القسم 5.3 ===
        val totalFactor = loadCombination.getFactorForCode(DesignCode.ACI)
        val totalLoad = (deadLoad + liveLoad) * totalFactor  // kN/m

        // The note states the factor this page applies, not the one the code's own pair would use. It printed
        // 1.2D + 1.6L over a load built as 1.4(D + L), so a reader doing the printed arithmetic got a different
        // number from the printed total.
        val factorText = String.format("%.2f", totalFactor)
        codeNotes.add(
            "ACI 318 §5.3: Wu = ${factorText}(D + L) = ${factorText}×($deadLoad + $liveLoad) = " +
                "${String.format("%.2f", totalLoad)} kN/m. $factorText is the average of the code's dead and live " +
                "factors, 1.2 and 1.6: exact where dead equals live, over when dead dominates and short when live does."
        )

        // === حساب القوى القصوى بناءً على نوع الكمرة ===
        val maxMoment = beamType.getMaxMoment(totalLoad)  // kN.m
        val maxShear = beamType.getMaxShear(totalLoad)    // kN

        codeNotes.add("Max Moment: ${String.format("%.2f", maxMoment)} kN.m")
        codeNotes.add("Max Shear: ${String.format("%.2f", maxShear)} kN")

        // === تحديد العمق الفعال ===
        // d = h - cover - stirrup_dia/2 - main_bar_dia/2 (تقريبي)
        // نستخدم قطر الكانة المقدر (10 مم) وقطر الحديد الرئيسي المقدر (16 مم) كافتراض أولي
        val estimatedStirrupDia = 10.0  // mm
        val estimatedMainBarDia = 16.0  // mm
        val effectiveDepth = depth - DEFAULT_COVER - estimatedStirrupDia - estimatedMainBarDia / 2.0  // mm

        // === تصميم الانحناء (Flexure Design) - ACI 318 الفصل التاسع ===
        val flexureResult = baseBeam.calculateFlexureReinforcement(
            fcu, fy, width, effectiveDepth, depth, maxMoment, loadCombination
        )

        // === تصميم القص (Shear Design) - ACI 318 الفصل الثاني والعشرين ===
        // h goes in with the shear call. Table 9.6.3.1 row 1 lifts Av,min for a section not deeper than 250 mm, and
        // the engine can only apply it if it is told h; dropping it here left the engine on its no-depth branch, which
        // gives the minimum, so a shallow beam was designed against a rule the table exempts it from.
        val shearResult = baseBeam.calculateShearReinforcement(
            fcu, fy, width, effectiveDepth, maxShear, 0.0, loadCombination, totalDepthMm = depth
        )

        // === تحديد طول البحر للتحقيقات ===
        val span = when (beamType) {
            is BeamType.SimplySupported -> beamType.span
            is BeamType.Fixed -> beamType.span
            is BeamType.Cantilever -> beamType.length
            is BeamType.Continuous -> beamType.spans.maxOrNull() ?: 1.0
            is BeamType.MultiSupport -> beamType.totalLength
            is BeamType.Haunched -> beamType.span
            is BeamType.Vierendeel -> beamType.span
        }

        // === التحقق من الانحراف (Deflection Check) - ACI 318 القسم 24.2 ===
        // تحميل الخدمة (Service Load) للتحقق من الانحراف
        val serviceLoad = deadLoad + liveLoad  // kN/m (بدون معاملات التحميل)
        val serviceMoment = when (beamType) {
            is BeamType.SimplySupported -> serviceLoad * beamType.span * beamType.span / 8
            is BeamType.Fixed -> serviceLoad * beamType.span * beamType.span / 12
            is BeamType.Cantilever -> serviceLoad * beamType.length * beamType.length / 2
            is BeamType.Continuous -> serviceLoad * (beamType.spans.maxOrNull() ?: 1.0).pow(2) / 10
            is BeamType.MultiSupport -> serviceLoad * beamType.totalLength * beamType.totalLength / 10
            is BeamType.Haunched -> serviceLoad * beamType.span * beamType.span / 10
            is BeamType.Vierendeel -> serviceLoad * beamType.span * beamType.span / 8
        }

        val deflectionCheck = checkDeflectionACI(
            span = span,
            depth = depth,
            fcPrime = fcPrime,
            serviceLoad = serviceLoad,
            serviceMoment = serviceMoment,
            beamWidth = width,
            effectiveDepth = effectiveDepth,
            astProvided = flexureResult.astProvided,
            beamType = beamType
        )

        // === تحليل المخزون (Inventory Analysis) ===
        val inventoryAnalysis = inventory?.let { inv ->
            analyzeBeamInventory(flexureResult, span, inv)
        }

        // === تباعد حديد الشد - ACI 318-14 24.3.2, Table 24.3.2 ===
        val crackWidth = checkCrackWidthACI(
            result = flexureResult,
            fcPrime = fcPrime,
            moment = serviceMoment,
            effectiveDepth = effectiveDepth,
            width = width,
            isExterior = false,
            fy = fy
        )

        // === التحقق من طول التثبيت (Development Length) - ACI 318 القسم 25.4.2 ===
        val devLength = checkDevelopmentLengthACI(flexureResult, fcPrime, fy)

        // === تجميع مراجع الكود ===
        codeNotes.add(CodeReference.ACI.BEAM_FLEXURE)
        codeNotes.add(CodeReference.ACI.BEAM_SHEAR)
        codeNotes.add(CodeReference.ACI.SLAB_DEFLECTION)  // مرجع الانحراف
        codeNotes.add("ACI 318 24.3.2, Table 24.3.2: crack control by spacing of the bonded reinforcement closest to the tension face. The text is read through the SBC 304 reproduction; no ACI print is held")
        codeNotes.add(CodeReference.ACI.BEAM_DEVELOPMENT_LENGTH)
        codeNotes.add("Beam Type: ${beamType.displayName}")

        // === إضافة بدائل اقتصادية وآمنة ===
        val alternatives = generateBarAlternatives(
            astRequired = flexureResult.astRequired,
            width = width,
            effectiveDepth = effectiveDepth,
            fcPrime = fcPrime,
            fy = fy,
            designMoment = maxMoment,
            selectedDia = flexureResult.barDiameter
        )
        codeNotes.addAll(alternatives)

        // === إضافة تحذيرات من النتائج الفرعية ===
        warnings.addAll(deflectionCheck.warnings)

        return AdvancedBeamResult(
            beamType = beamType,
            sectionType = sectionType,
            flexureResult = flexureResult,
            shearResult = shearResult,
            deflectionCheck = deflectionCheck,
            momentDiagram = generateMomentDiagram(beamType, totalLoad),
            shearDiagram = generateShearDiagram(beamType, totalLoad),
            inventoryAnalysis = inventoryAnalysis,
            crackWidthCheck = crackWidth,
            developmentLengthCheck = devLength,
            warnings = warnings + flexureResult.warnings + shearResult.warnings,
            // The flexure refusal is the one that carries an English twin today; the shear list has none yet.
            warningsEn = flexureResult.warningsEn,
            codeNotes = codeNotes + flexureResult.codeNotes + shearResult.codeNotes
        )
    }

    // ========================================================================
    //  فحص الانحراف المتقدم حسب ACI 318 القسم 24.2
    // ========================================================================

    /**
     * فحص الانحراف المتقدم حسب ACI 318 القسم 24.2
     *
     * يستخدم عزم القصور الذاتي الفعال Ie (ACI المعادلة 24.2.3.5a):
     *   Ie = (Mcr/Ma)³ × Ig + [1 - (Mcr/Ma)³] × Icr  ≤  Ig
     *
     * حيث:
     *   Mcr = fr × Ig / yt  (عزم التشقق)
     *   fr = 0.62 × λ × √(fc')  (معامل تشقق الخرسانة - ACI 19.2.3.1)
     *   Icr = عزم القصور للمقطع المتشقق
     *
     * معامل الزيادة طويل المدى حسب ACI 24.2.4.1:
     *   λΔ = ξ / (1 + 50 × ρ')
     *   حيث ξ = 2.0 للرطوبة المتوسطة
     *
     * @param span البحر (m)
     * @param depth العمق الكلي (mm)
     * @param fcPrime مقاومة الأسطوانة (MPa)
     * @param serviceLoad حمل الخدمة الموزع (kN/m)
     * @param serviceMoment عزم الخدمة (kN.m)
     * @param beamWidth عرض الكمرة (mm)
     * @param effectiveDepth العمق الفعال (mm)
     * @param astProvided مساحة التسليح المقدمة (mm²)
     * @param beamType نوع الكمرة
     * @return DeflectionCheckResult نتيجة فحص الانحراف
     */
    private fun checkDeflectionACI(
        span: Double,
        depth: Double,
        fcPrime: Double,
        serviceLoad: Double,
        serviceMoment: Double,
        beamWidth: Double,
        effectiveDepth: Double,
        astProvided: Double,
        beamType: BeamType,
        xi: Double = 2.0,
        rhoPrime: Double = 0.0
    ): DeflectionCheckResult {
        val deflectionWarnings = mutableListOf<String>()

        // معامل مرونة الخرسانة - ACI 19.2.2.1
        // Ec = 4700 × √(fc')  (MPa = N/mm²)
        val Ec = EC * sqrt(fcPrime.coerceAtLeast(1.0))  // MPa
        val Es = 200000.0  // MPa - معامل مرونة الحديد

        // نسبة التعديل n = Es / Ec
        val n = Es / Ec

        // === حساب عزم القصور الذاتي للمقطع الكلي (Gross Moment of Inertia) ===
        // Ig = b × h³ / 12  (mm⁴)
        val Ig = beamWidth * depth.pow(3) / 12.0

        // المسافة من المحور المحايد إلى الطرف السفلي (للمقطع المستطيل: yt = h/2)
        val yt = depth / 2.0

        // === حساب عزم التشقق (Cracking Moment) - ACI 24.2.3.5 ===
        // Mcr = fr × Ig / yt
        // fr = معامل تشقق الخرسانة = 0.62 × λ × √(fc') - ACI 19.2.3.1
        val fr = 0.62 * LAMBDA * sqrt(fcPrime.coerceAtLeast(1.0))  // MPa
        val Mcr = fr * Ig / yt  // N.mm

        // عزم الخدمة الفعلي (Ma) بالمليمتر
        val Ma = serviceMoment * 1e6  // N.mm

        // === حساب عزم القصور للمقطع المتشقق Icr ===
        // ACI 24.2.3.5a - حساب مفصل للمقطع المتشقق
        // محور محايد المقطع المتشقق: b×x²/2 = n×As×(d-x)
        // x² + 2nρdx - 2nρd² = 0
        val rho = if (effectiveDepth > 0 && beamWidth > 0) astProvided / (beamWidth * effectiveDepth) else 0.0
        val nRho = n * rho

        // حل المعادلة التربيعية لموقع المحور المحايد
        // x = d × [-nρ + √(n²ρ² + 2nρ)]
        val xCr = if (nRho > 0) {
            effectiveDepth * (-nRho + sqrt(nRho * nRho + 2 * nRho))
        } else {
            effectiveDepth * 0.3  // قيمة افتراضية
        }.coerceIn(0.1 * effectiveDepth, 0.6 * effectiveDepth)

        // Icr = b×x³/3 + n×As×(d-x)²  (mm⁴) - ACI 24.2.3.5
        val Icr = beamWidth * xCr.pow(3) / 3.0 + n * astProvided * (effectiveDepth - xCr).pow(2)

        // === حساب عزم القصور الفعال Ie - ACI المعادلة 24.2.3.5a ===
        // Ie = (Mcr/Ma)³ × Ig + [1 - (Mcr/Ma)³] × Icr
        // بشرط أن لا يتجاوز Ig
        val mcRatio = if (Ma > 0) Mcr / Ma else 1.0
        val mcRatioCubed = mcRatio.pow(3).coerceAtMost(1.0)

        var Ie: Double
        if (mcRatio >= 1.0) {
            // المقطع لا يتشقق - نستخدم Ig
            Ie = Ig
        } else {
            // المقطع يتشقق - نستخدم المعادلة 24.2.3.5a
            Ie = mcRatioCubed * Ig + (1.0 - mcRatioCubed) * Icr
            Ie = minOf(Ie, Ig)  // لا يتجاوز عزم القصور الكلي
        }

        // === حساب الانحراف الفوري (Immediate Deflection) ===
        // δi = α × w × L⁴ / (E × Ie)
        // حيث α يعتمد على نوع الدعامات
        val w = serviceLoad / 1000.0  // kN/m → N/mm (1 kN/m = 1 N/mm)
        val L = span * 1000.0  // m → mm

        // معامل الشكل حسب نوع الكمرة
        val alpha = when (beamType) {
            is BeamType.SimplySupported -> 5.0 / 384.0    // حمل موزع - بسيطة الدعم
            is BeamType.Fixed -> 1.0 / 384.0              // حمل موزع - مثبتة الطرفين
            is BeamType.Cantilever -> 1.0 / 8.0           // حمل موزع - كابولي
            is BeamType.Continuous -> 3.0 / 384.0         // تقريبي للمستمر
            is BeamType.MultiSupport -> 3.0 / 384.0       // تقريبي
            is BeamType.Haunched -> 4.0 / 384.0           // تقريبي
            is BeamType.Vierendeel -> 5.0 / 384.0         // تقريبي
        }

        val immediateDeflection = alpha * w * L.pow(4) / (Ec * Ie)  // mm

        // === معامل الزيادة طويل المدى - ACI 24.2.4.1 ===
        // λΔ = ξ / (1 + 50 × ρ')
        // ξ = عامل الزمن حسب الرطوبة (معلمة بإفتراض 2.0 - ACI Table 24.2.4.1)
        // ρ' = نسبة التسليح المضغوط (معلمة بإفتراض 0.0)
        val longTermMultiplier = if (rhoPrime >= 0) {
            xi / (1.0 + 50.0 * rhoPrime)
        } else {
            xi
        }

        // الانحراف الكلي = الانحراف الفوري × (1 + معامل الزيادة طويل المدى)
        val longTermDeflection = immediateDeflection * (1.0 + longTermMultiplier)

        // === الحدود المسموحة للانحراف - ACI 24.2.2 ===
        // للأسقف والكمرات التي تدعمها: L/360 للانحراف الفوري بسبب الأحمال الحية
        // للانحراف الكلي (فوري + طويل المدى): L/240
        val allowableImmediate = L / 360.0  // mm - للانحراف الفوري
        val allowableTotal = L / 240.0      // mm - للانحراف الكلي

        // نستخدم الحد الأكثر تحفظاً
        val allowableDeflection = allowableTotal
        val ratio = longTermDeflection / allowableDeflection

        // === التوصيات ===
        val recommendation = when {
            ratio > 1.2 -> "زِد عمق الكمرة أو قلل نسبة التسليح - ACI 24.2.2"
            ratio > 1.0 -> "الانحراف يتجاوز الحد المسموح قليلاً - راجع ACI 24.2.2"
            ratio > 0.8 -> "الانحراف قريب من الحد - ACI 24.2.2"
            else -> "الانحراف مقبول حسب ACI 24.2.2"
        }

        if (ratio > 1.0) {
            deflectionWarnings.add("⚠️ Deflection exceeds ACI 24.2.2 limits (δ/δ_allow = ${String.format("%.2f", ratio)})")
        }

        return DeflectionCheckResult(
            immediateDeflection = immediateDeflection,
            longTermDeflection = longTermDeflection,
            calculatedDeflection = longTermDeflection,
            allowableDeflection = allowableDeflection,
            ratio = ratio,
            isSafe = ratio <= 1.0,
            message = String.format("ACI 24.2: δi=%.2fmm, δLT=%.2fmm, δ_allow=%.2fmm", 
                immediateDeflection, longTermDeflection, allowableDeflection
            ),
            recommendation = recommendation,
            warnings = deflectionWarnings
        )
    }

    // ========================================================================
    //  تباعد حديد الشد حسب ACI 318-14 البند 24.3.2 وجدول 24.3.2
    // ========================================================================

    /**
     * تباعد حديد الشد حسب ACI 318-14 البند 24.3.2 وجدول 24.3.2.
     *
     * The same table SBC 304-CR-18 reproduces: s <= the lesser of 380(280/fs) - 2.5cc and 300(280/fs), fs from the
     * unfactored moment or permitted as (2/3)fy (24.3.2.1). No ACI print is held here, so the text of 24.3.2 is read
     * through the SBC reproduction, and the result says so rather than presenting the reading as if the ACI page
     * had been read.
     *
     * [isExterior] no longer selects a limit: Table 24.3.2 has one row for deformed bars, and the 145/175 kip/in z
     * limits and the 0.33/0.41 mm allowables this function used to apply are not in 24.3 at all.
     */
    private fun checkCrackWidthACI(
        result: ReinforcementResult,
        fcPrime: Double,
        moment: Double,
        effectiveDepth: Double,
        width: Double,
        isExterior: Boolean,
        fy: Double
    ): CrackWidthCheckResult {
        if (result.astProvided <= 0) {
            return CrackWidthCheckResult(
                notComputed = CrackWidthNotComputedReason.NO_PROVIDED_STEEL,
                codeReference = "ACI 318 24.3.2: no provided steel, so there is no bar spacing to limit",
                clause = CrackSpacing.ACI_24_3_2
            )
        }
        if (effectiveDepth <= 0) {
            return CrackWidthCheckResult(
                notComputed = CrackWidthNotComputedReason.NO_EFFECTIVE_DEPTH,
                codeReference = "ACI 318 24.3.2.1: no effective depth, so fs cannot be read from the moment",
                clause = CrackSpacing.ACI_24_3_2
            )
        }
        val fromMoment = moment > 0.0
        val fs = when {
            fromMoment -> CrackSpacing.fsFromServiceMomentMpa(moment, result.astProvided, effectiveDepth)
            fy > 0.0 -> CrackSpacing.fsPermittedTwoThirdsFyMpa(fy)
            else -> return CrackWidthCheckResult(
                notComputed = CrackWidthNotComputedReason.ZERO_SERVICE_MOMENT,
                codeReference = "ACI 318 24.3.2.1: no service moment and no fy, so fs cannot be read",
                clause = CrackSpacing.ACI_24_3_2
            )
        }
        val cover = DEFAULT_COVER
        val clear = if (result.numberOfBars > 1) {
            (width - 2 * cover - result.numberOfBars * result.barDiameter) / (result.numberOfBars - 1)
        } else {
            width - 2 * cover
        }
        val provided = clear + result.barDiameter
        val maxSpacing = CrackSpacing.maxSpacingMm(fs, cover)
        val basis = if (fromMoment) {
            "fs = ${"%.0f".format(fs)} MPa from the unfactored moment"
        } else {
            "fs = ${"%.0f".format(fs)} MPa, the (2/3)fy that 24.3.2.1 permits, not a computed stress"
        }
        return CrackWidthCheckResult(
            spacingProvidedMm = provided,
            spacingMaxMm = maxSpacing,
            clause = CrackSpacing.ACI_24_3_2,
            codeReference = "ACI 318 Table 24.3.2: s = ${"%.1f".format(provided)} mm against " +
                "${"%.1f".format(maxSpacing)} mm ($basis, cc = ${"%.0f".format(cover)} mm). " +
                "The text of 24.3.2 is read through the SBC 304 reproduction, which carries the same table; " +
                "no ACI print is held"
        )
    }

    // ========================================================================
    //  فحص طول التثبيت حسب ACI 318 القسم 25.4.2
    // ========================================================================

    /**
     * فحص طول التثبيت حسب ACI 318 القسم 25.4.2
     *
     * طول التثبيت للقضبان المضغوطة والملساء:
     *   Ld = (fy × ψt × ψe × ψs) / (1.7 × λ × √(fc')) × db
     *
     * حيث:
     *   ψt = 1.3 للقضبان العلوية (أكثر من 300mm خرسانة تحتها)
     *   ψe = 1.2 للأسياخ المغلفة بالإيبوكسي
     *   ψs = 1.0 للقضبان ≤ No.6 (22mm), 0.8 للقضبان الأكبر
     *   λ = 1.0 للخرسانة العادية
     *   الحد الأدنى: Ld ≥ 300mm
     *
     * @param result نتيجة التسليح
     * @param fcPrime مقاومة الأسطوانة (MPa)
     * @param fy إجهاد الخضوع (MPa)
     * @return DevelopmentLengthCheckResult نتيجة فحص طول التثبيت
     */
    private fun checkDevelopmentLengthACI(
        result: ReinforcementResult,
        fcPrime: Double,
        fy: Double
    ): DevelopmentLengthCheckResult {
        // حساب طول التثبيت باستخدام ACIBeam
        val ldBottom = baseBeam.calculateDevelopmentLength(
            barDiameter = result.barDiameter,
            fy = fy,
            fcu = fcPrime / 0.8,  // نمرر fcu (لأن ACIBeam يحول داخلياً)
            barLocation = BarLocation.BOTTOM,
            coating = CoatingType.UNCOATED
        )

        val ldTop = baseBeam.calculateDevelopmentLength(
            barDiameter = result.barDiameter,
            fy = fy,
            fcu = fcPrime / 0.8,
            barLocation = BarLocation.TOP,
            coating = CoatingType.UNCOATED
        )

        // نستخدم القيمة الأكبر (السفلي عادةً)
        val ldRequired = maxOf(ldBottom, ldTop)

        // 25.4.2 gives the required length. Half the span stood in for the embedment the bar actually has at its
        // support, which this page does not collect - a span is not an embedment, and the comparison it produced could
        // only fail on a span shorter than twice the required length. The row reports that it was not assessed.
        return DevelopmentLengthCheckResult(
            requiredLength = ldRequired,
            availableLength = 0.0,
            isSafe = false,
            codeReference = "ACI 318 25.4.2 (Ld_bot=${String.format("%.0f", ldBottom)}mm, Ld_top=${String.format("%.0f", ldTop)}mm): " +
                "not assessed - this page supplies no available embedment at the support, so there is nothing to " +
                "compare the required length with",
            assessed = false
        )
    }

    // ========================================================================
    //  تحليل مخزون حديد التسليح
    // ========================================================================

    /**
     * تحليل المخزون المتوفر مقابل المتطلبات
     *
     * @param result نتيجة التسليح
     * @param span البحر (m)
     * @param inventory مخزون الحديد المتوفر
     * @return InventoryAnalysisResult نتيجة تحليل المخزون
     */
    private fun analyzeBeamInventory(
        result: ReinforcementResult,
        span: Double,
        inventory: RebarInventory
    ): InventoryAnalysisResult {
        val analyzer = AnalyzeRebarInventory()
        return analyzer.analyze(
            requiredArea = result.astRequired,
            requiredLength = result.numberOfBars * span,
            inventory = inventory,
            designCode = DesignCode.ACI,
            elementLength = span
        )
    }

    // ========================================================================
    //  توليد بدائل التسليح (اقتصادية وآمنة)
    // ========================================================================

    /**
     * توليد بدائل اختيار القضبان مع تصنيف اقتصادي وآمن
     *
     * @param astRequired المساحة المطلوبة (mm²)
     * @param width العرض (mm)
     * @param effectiveDepth العمق الفعال (mm)
     * @param fcPrime مقاومة الأسطوانة (MPa)
     * @param fy إجهاد الخضوع (MPa)
     * @param designMoment عزم التصميم (kN.m)
     * @param selectedDia القطر المختار (mm)
     * @return قائمة بملاحظات الكود للبدائل
     */
    private fun generateBarAlternatives(
        astRequired: Double,
        width: Double,
        effectiveDepth: Double,
        fcPrime: Double,
        fy: Double,
        designMoment: Double,
        selectedDia: Double
    ): List<String> {
        val alternatives = mutableListOf<String>()

        for (dia in ACI_BAR_DIAMETERS) {
            if (dia == selectedDia) continue

            val area = PI * dia * dia / 4.0
            // Bars laid out by the width: clear spacing and layer gap per SBC 304-CR 2018 25.2.1 and 25.2.2 (BeamBarLayout);
            // no count cap. More than one row moves the steel centroid, so d for this alternative is reduced by that shift.
            val numBars = ceil(astRequired / area - 1e-9).toInt().coerceAtLeast(2)
            val asProv = numBars * area
            val lay = BeamRowFit.layout(BeamBarLayout.Code.SBC_ACI, width, dia.toInt(), numBars, DEFAULT_COVER + 10.0)  // 10 = estimated stirrup, as in designBeam
            if (!lay.ok) continue
            val dAlt = effectiveDepth - BeamRowFit.shiftMm(lay)

            // حساب السعة
            val aBlock = if (fcPrime > 0) asProv * fy / (0.85 * fcPrime * width) else 0.0
            val Mn = asProv * fy * (dAlt - aBlock / 2.0)
            val capacity = PHI_FLEXURE * Mn / 1e6  // kN.m
            val utilization = if (capacity > 0) designMoment / capacity else 2.0

            // التحقق من نسبة التسليح القصوى - ACI 9.3.3.1
            val beta1 = calculateBeta1(fcPrime)
            val rhoProv = asProv / (width * dAlt)
            val rhoMax = 0.85 * beta1 * (fcPrime / fy) * 0.375

            if (rhoProv > rhoMax) continue  // يتجاوز الحد الأقصى

            if (utilization in 0.5..1.0) {
                val utilizationPct = (utilization * 100).toInt()
                alternatives.add("${numBars}Ø${dia.toInt()} (${utilizationPct}% utilized)")
            }
        }

        // ترتيب حسب نسبة الاستغلال (من الأقل للأعلى = اقتصادي إلى آمن)
        val notes = mutableListOf<String>()
        if (alternatives.size >= 1) {
            notes.add("Economical alt: ${alternatives.first()}")
        }
        if (alternatives.size >= 2) {
            notes.add("Safest alt: ${alternatives.last()}")
        }
        return notes
    }

    /**
     * حساب معامل β1 حسب ACI 21.2.2.1
     * β1 = 0.85 لـ fc' ≤ 28 MPa
     * β1 ينخفض 0.05 لكل 7 MPa فوق 28 MPa
     * β1 لا يقل عن 0.65
     */
    private fun calculateBeta1(fc: Double): Double {
        return when {
            fc <= 28.0 -> 0.85
            fc >= 55.0 -> 0.65
            else -> 0.85 - 0.05 * ((fc - 28.0) / 7.0)
        }
    }

    // ========================================================================
    //  توليد مخطط عزم الانحناء لجميع أنواع الكمرات
    // ========================================================================

    /**
     * توليد مخطط عزم الانحناء (Moment Diagram)
     *
     * يُنتج قائمة من النقاط (الموقع، العزم) لكل نوع كمرة
     *
     * @param beamType نوع الكمرة
     * @param load الحمل الكلي الموزع (kN/m)
     * @return قائمة أزواج (الموقع بالأمتار، العزم بـ kN.m)
     */
    private fun generateMomentDiagram(beamType: BeamType, load: Double): List<Pair<Double, Double>> {
        val points = mutableListOf<Pair<Double, Double>>()

        when (beamType) {
            is BeamType.SimplySupported -> {
                // عزم الانحناء لكمرة بسيطة الدعم:
                // M(x) = (w × L / 2) × x - (w × x² / 2)
                // M_max = w × L² / 8 (عند المنتصف)
                val L = beamType.span
                val numPoints = 20
                for (i in 0..numPoints) {
                    val x = L * i / numPoints
                    val m = (load * L / 2.0) * x - (load * x * x / 2.0)
                    points.add(x to m)
                }
            }

            is BeamType.Fixed -> {
                // عزم الانحناء لكمرة مثبتة الطرفين:
                // M(x) = wLx/2 - wx²/2 - wL²/12
                // M_support = -wL²/12 (سالب عند الدعامات)
                // M_mid = +wL²/24 (موجب عند المنتصف)
                val L = beamType.span
                val mSupport = -load * L * L / 12.0
                val numPoints = 20
                for (i in 0..numPoints) {
                    val x = L * i / numPoints
                    val m = (load * L / 2.0) * x - (load * x * x / 2.0) - (load * L * L / 12.0)
                    points.add(x to m)
                }
            }

            is BeamType.Cantilever -> {
                // عزم الانحناء لكمرة كابولي:
                // M(x) = -w × (L-x)² / 2
                // M_max = -w × L² / 2 (سالب عند الدعامة)
                val L = beamType.length
                val numPoints = 20
                for (i in 0..numPoints) {
                    val x = L * i / numPoints
                    val m = -load * (L - x) * (L - x) / 2.0
                    points.add(x to m)
                }
            }

            is BeamType.Continuous -> {
                // مخطط مبسط لكمرة مستمرة (بحرين متساويين)
                // البحر الخارجي: تقريباً بسيط عند الطرف الحر، مستمر عند الدعامة الوسطى
                // البحر الداخلي: مستمر من الجانبين
                val spans = beamType.spans
                if (spans.isNotEmpty()) {
                    val maxSpan = spans.maxOrNull() ?: 1.0
                    val numPoints = 20

                    for (i in 0..numPoints) {
                        val x = maxSpan * i / numPoints
                        // عزم تقريبي للكمرة المستمرة
                        val m = if (x <= maxSpan / 2.0) {
                            // النصف الأول: يشبه البسيط مع تصحيح
                            (load * maxSpan / 2.0) * x - (load * x * x / 2.0) - load * maxSpan * maxSpan / 10.0 * (x / maxSpan)
                        } else {
                            // النصف الثاني: معكوس
                            (load * maxSpan / 2.0) * x - (load * x * x / 2.0) - load * maxSpan * maxSpan / 10.0 * ((maxSpan - x) / maxSpan)
                        }
                        points.add(x to m)
                    }
                }
            }

            is BeamType.MultiSupport -> {
                // مخطط مبسط لكمرة متعددة الدعامات
                val totalLength = beamType.totalLength
                val numPoints = 30
                val supportPositions = beamType.supportPositions

                for (i in 0..numPoints) {
                    val x = totalLength * i / numPoints
                    // عزم تقريبي: نعتبر كمرة مستمرة
                    val m = (load * totalLength / 2.0) * x - (load * x * x / 2.0) -
                        load * totalLength * totalLength / 10.0 * sin(PI * x / totalLength)
                    points.add(x to m)
                }
            }

            is BeamType.Haunched -> {
                // مخطط لكمرة متغيرة المقطع
                // نستخدم عزم الكمرة المثبتة كتقريب
                val L = beamType.span
                val numPoints = 20
                for (i in 0..numPoints) {
                    val x = L * i / numPoints
                    val m = (load * L / 2.0) * x - (load * x * x / 2.0) - (load * L * L / 12.0)
                    points.add(x to m)
                }
            }

            is BeamType.Vierendeel -> {
                // مخطط لكمرة فيرينديل (بدون أقطار)
                // يعامل ككمرة بسيطة الدعم كتقريب أولي
                val L = beamType.span
                val numPoints = 20
                for (i in 0..numPoints) {
                    val x = L * i / numPoints
                    val m = (load * L / 2.0) * x - (load * x * x / 2.0)
                    points.add(x to m)
                }
            }
        }

        return points
    }

    // ========================================================================
    //  توليد مخطط القص لجميع أنواع الكمرات
    // ========================================================================

    /**
     * توليد مخطط القص (Shear Diagram)
     *
     * يُنتج قائمة من النقاط (الموقع، القوة القصية) لكل نوع كمرة
     *
     * @param beamType نوع الكمرة
     * @param load الحمل الكلي الموزع (kN/m)
     * @return قائمة أزواج (الموقع بالأمتار، القوة القصية بـ kN)
     */
    private fun generateShearDiagram(beamType: BeamType, load: Double): List<Pair<Double, Double>> {
        val points = mutableListOf<Pair<Double, Double>>()

        when (beamType) {
            is BeamType.SimplySupported -> {
                // قوة القص لكمرة بسيطة الدعم:
                // V(x) = w × L / 2 - w × x
                // V_max = +wL/2 (عند الدعامة اليسرى)
                // V = 0 (عند المنتصف)
                // V_min = -wL/2 (عند الدعامة اليمنى)
                val L = beamType.span
                val numPoints = 20
                for (i in 0..numPoints) {
                    val x = L * i / numPoints
                    val v = load * L / 2.0 - load * x
                    points.add(x to v)
                }
            }

            is BeamType.Fixed -> {
                // قوة القص لكمرة مثبتة الطرفين:
                // V(x) = w × L / 2 - w × x
                // رد الفعل = wL/2 من كل جهة
                val L = beamType.span
                val numPoints = 20
                for (i in 0..numPoints) {
                    val x = L * i / numPoints
                    val v = load * L / 2.0 - load * x
                    points.add(x to v)
                }
            }

            is BeamType.Cantilever -> {
                // قوة القص لكمرة كابولي:
                // V(x) = w × (L - x)
                // V_max = w × L (عند الدعامة)
                // V = 0 (عند الطرف الحر)
                val L = beamType.length
                val numPoints = 20
                for (i in 0..numPoints) {
                    val x = L * i / numPoints
                    val v = load * (L - x)
                    points.add(x to v)
                }
            }

            is BeamType.Continuous -> {
                // مخطط مبسط لكمرة مستمرة
                val spans = beamType.spans
                if (spans.isNotEmpty()) {
                    val maxSpan = spans.maxOrNull() ?: 1.0
                    val numPoints = 20
                    for (i in 0..numPoints) {
                        val x = maxSpan * i / numPoints
                        // قوى القص التقريبية للمستمر: رد الفعل أكبر بقليل من البسيط
                        val v = load * maxSpan * 0.6 - load * x
                        points.add(x to v)
                    }
                }
            }

            is BeamType.MultiSupport -> {
                // مخطط مبسط لكمرة متعددة الدعامات
                val totalLength = beamType.totalLength
                val numPoints = 30
                for (i in 0..numPoints) {
                    val x = totalLength * i / numPoints
                    // قوى القص التقريبية
                    val v = load * totalLength * 0.6 - load * x
                    points.add(x to v)
                }
            }

            is BeamType.Haunched -> {
                // مخطط القص لكمرة متغيرة المقطع (مثل المثبتة)
                val L = beamType.span
                val numPoints = 20
                for (i in 0..numPoints) {
                    val x = L * i / numPoints
                    val v = load * L / 2.0 - load * x
                    points.add(x to v)
                }
            }

            is BeamType.Vierendeel -> {
                // مخطط القص لكمرة فيرينديل (مثل البسيطة)
                val L = beamType.span
                val numPoints = 20
                for (i in 0..numPoints) {
                    val x = L * i / numPoints
                    val v = load * L / 2.0 - load * x
                    points.add(x to v)
                }
            }
        }

        return points
    }
}