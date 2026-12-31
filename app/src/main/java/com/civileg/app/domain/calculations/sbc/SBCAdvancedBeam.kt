package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.entities.RebarSubsets

import com.civileg.app.domain.calculations.base.*
import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.calculations.beam.BeamBarLayout
import com.civileg.app.domain.calculations.beam.BeamDeepClassification
import com.civileg.app.domain.calculations.beam.BeamRowFit
import com.civileg.app.domain.calculations.CrackSpacing
import com.civileg.app.domain.entities.*
import com.civileg.app.domain.usecases.AnalyzeRebarInventory
import kotlin.math.*

/**
 * تصميم متقدم للكمرات بجميع أنواعها حسب الكود السعودي SBC 304
 *
 * SBC 304-CR-2018 مبني على ACI 318-14 مع تعديلات سعودية خاصة تتضمن:
 * - متطلبات المناطق الزلزالية (SBC 304 البند 18)
 * - متطلبات الغطاء للسطح المعرض للجو (غطاء 50 مم لأسياخ 18 إلى 50 مم)
 * - أقل عرض للكمرات في المناطق الزلزالية (250 مم)
 * - تباعد الكانات الزلزالية (d/4 أو 100 مم)
 * - نسب تسليح أدنى مختلفة للمناطق الزلزالية
 * - أطوال التثبيت المعدلة للأسياك المجلفنة
 * - معامل انحراف طويل المدى للمناخ الحار (λ ≈ 2.5)
 *
 * المراجع:
 * - SBC 304 البند 9 (الانحناء)
 * - SBC 304 البند 22.5 (القص)
 * - SBC 304 البند 25.4 (أطوال التثبيت)
 * - SBC 304 البند 18 (متطلبات الزلازل)
 * - SBC 304 البند 9.9 (الكمرات العميقة)
 * - SBC 304 البند 6.3.2.1 (الكمرات تي الشكل)
 */
class SBCAdvancedBeam {

    private val baseBeam = SBCBeam()

    companion object {
        // ثوابت الكود السعودي SBC 304
        private const val PHI_FLEXURE = 0.9        // معامل الاختزال للانحناء - SBC 304 §21.2
        private const val PHI_SHEAR = 0.75         // معامل الاختزال للقص - SBC 304 §21.2
        private const val LAMBDA = 1.0             // عامل الوزن للخرسانة العادية - SBC 304 §19.2.4
        private const val SBC_COVER_NORMAL = 40.0  // mm - الغطاء العادي - SBC 304 §20.6.1.3.1
        // SBC 304 20.6.1.3.1: the printed row is "exposed to weather, Dia 18 to Dia 50" = 50 mm.
        private const val SBC_COVER_EXPOSED_WEATHER_DIA18_TO_50 = 50.0 // mm
        private const val SBC_LONG_TERM_MULTIPLIER = 2.5  // معامل الانحراف طويل المدى للمناخ الحار
        private const val EPSILON_CU = 0.003       // إجهاد الخرسانة الأقصى - SBC 304 §22.2.2.1
        private const val EC_COEFFICIENT = 4700.0  // معامل مرونة الخرسانة - SBC 304 §19.2.2.1

        // أقطار الأسياخ المتاحة حسب SBC (النظام المتري المعتمد في السعودية)
        // Available bar sizes (app list), NOT a code value. Single place: edit here to set the sizes sold in the user market.
        private val SBC_BAR_DIAMETERS = RebarSubsets.SBC_ADVANCED_BEAM_BARS.diameters

        // معاملات عزم الانحناء للمقاطع الحرجة - SBC 304 §6.5 / ACI 318-6.5
        // للحمل الموزع على كمرات مستمرة متساوية الأبحر
        private const val MOMENT_COEFF_EXT_NEG = 1.0 / 16.0     // عزم سالب عند الدعامة الخارجية
        private const val MOMENT_COEFF_EXT_POS = 1.0 / 14.0     // عزم موجب في المنتصف للبحر الخارجي
        private const val MOMENT_COEFF_INT_NEG = 1.0 / 10.0     // عزم سالب عند الدعامة الداخلية
        private const val MOMENT_COEFF_INT_POS = 1.0 / 11.0     // عزم موجب في المنتصف للبحر الداخلي
        private const val MOMENT_COEFF_CANTILEVER = 1.0 / 2.0   // عزم الكابولي
    }

    // ========================================================================
    //  تصميم الكمرة الأساسي
    // ========================================================================

    /**
     * تصميم متقدم للكمرة حسب SBC 304
     *
     * @param beamType نوع الكمرة (بسيطة، ثابتة، كابولي، مستمرة، متعددة الدعامات، متغيرة المقطع، فيرينديل)
     * @param sectionType نوع المقطع (مستطيل، تي، إل، دائري، مركب)
     * @param fcu مقاومة الخرسانة للمكعب (MPa) - يتم تحويلها إلى مقاومة الأسطوانة fc' = 0.8 × fcu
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
        loadCombination: LoadCombination,
        isCorrosiveEnvironment: Boolean = false,
        supportC1Mm: Double? = null,  // supporting column dimension parallel to the beam (mm), null = beam width
        supportC2Mm: Double? = null   // supporting column dimension perpendicular to the beam (mm), null = beam width
    ): AdvancedBeamResult {
        // The engine designs one shape. Refusing the others by name is the point: echoing the
        // requested type into the result would stamp a T-Section on a rectangular design.
        require(sectionType == BeamSectionType.RECTANGULAR) {
            "The app does not design a ${sectionType.displayName} on this page: the advanced beam designs a rectangular section only / " +
                "لا يصمم التطبيق مقطع ${sectionType.displayName} في هذه الصفحة: تصميم الكمرة المتقدم لمقطع مستطيل فقط"
        }

        // ── InputGuard (ADR-010) — SBC 304 ──
        InputGuard.notNull("beamType", beamType)
        InputGuard.notNull("sectionType", sectionType)
        InputGuard.notNull("loadCombination", loadCombination)
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)
        InputGuard.nonNegative("deadLoad", deadLoad)
        InputGuard.nonNegative("liveLoad", liveLoad)
        InputGuard.positive("width", width)
        InputGuard.positive("depth", depth)
        supportC1Mm?.let { InputGuard.positive("supportC1Mm", it) }
        supportC2Mm?.let { InputGuard.positive("supportC2Mm", it) }

        val warnings = mutableListOf<String>()
        val codeNotes = mutableListOf<String>()

        // === التحويل من مقاومة المكعب إلى مقاومة الأسطوانة ===
        // SBC 304 يتبع ACI: fc' = 0.8 × fcu
        val fcPrime = 0.8 * fcu

        codeNotes.add("fc' = 0.8 × fcu = 0.8 × $fcu = ${"%.1f".format(fcPrime)} MPa (SBC 304 cube-to-cylinder)")
        codeNotes.add("Load Combination: ${loadCombination.description}")

        // === تحديد الغطاء الخرساني حسب البيئة ===
        // البيئة التآكلية (كما السواحل) معلمة مستقلة عن نوع مجموعة التحميل
        val cover = if (isCorrosiveEnvironment) SBC_COVER_EXPOSED_WEATHER_DIA18_TO_50 else SBC_COVER_NORMAL
        codeNotes.add("Concrete cover: ${cover.toInt()}mm ${if (isCorrosiveEnvironment) "(SBC 304 §20.6.1.3.1 - exposed to weather, Dia 18 to Dia 50)" else "(SBC 304 §20.6.1.3.1 - not exposed to weather)"}")

        // === حساب معاملات التحميل حسب SBC 304 (يتبع ACI 5.3) ===
        val totalFactor = loadCombination.getFactorForCode(DesignCode.SBC)
        val totalLoad = (deadLoad + liveLoad) * totalFactor  // kN/m

        // The note states the factor this page applies. It printed 1.2D + 1.6L over a load built as 1.55(D + L):
        // a pair the print allows only with an approved special inspection professional, and one this page never used.
        val factorText = "%.2f".format(totalFactor)
        codeNotes.add(
            "SBC 304 §5.3: Wu = ${factorText}(D + L) = ${factorText}×($deadLoad + $liveLoad) = " +
                "${"%.2f".format(totalLoad)} kN/m. $factorText is the average of the dead and live factors Table 5.3.1 " +
                "gives, 1.4 and 1.7: exact where dead equals live, over when dead dominates and short when live does."
        )

        // === حساب القوى القصوى بناءً على نوع الكمرة ===
        val maxMoment = beamType.getMaxMoment(totalLoad)  // kN.m
        val maxShear = beamType.getMaxShear(totalLoad)    // kN

        codeNotes.add("Max Moment: ${"%.2f".format(maxMoment)} kN.m")
        codeNotes.add("Max Shear: ${"%.2f".format(maxShear)} kN")

        // === فحص متطلبات المناطق الزلزالية ===
        val isSeismic = loadCombination == LoadCombination.DEAD_LIVE_EARTHQUAKE ||
                loadCombination == LoadCombination.DEAD_EARTHQUAKE
        if (isSeismic) {
            val seismicWarnings = checkSeismicRequirements(width, depth, fcu, fy, totalLoad)
            warnings.addAll(seismicWarnings.first)
            codeNotes.addAll(seismicWarnings.second)
            // 18.6.2.1 (a) and (c): gated on isSeismic, the page's special-moment-frame flag.
            // The span is entered in m as the clear span ln; the shortest span of a continuous beam governs (a).
            val governingSpanM = when (beamType) {
                is BeamType.SimplySupported -> beamType.span
                is BeamType.Fixed -> beamType.span
                is BeamType.Cantilever -> beamType.length
                is BeamType.Continuous -> beamType.spans.minOrNull() ?: 1.0
                is BeamType.MultiSupport -> beamType.totalLength
                is BeamType.Haunched -> beamType.span
                is BeamType.Vierendeel -> beamType.span
            }
            val dims = checkSpecialMomentFrameDimensions(
                widthMm = width,
                effectiveDepthMm = depth - cover - 10.0 - 12.0,
                spanMm = governingSpanM * 1000.0,
                supportC1Mm = supportC1Mm,
                supportC2Mm = supportC2Mm
            )
            warnings.addAll(dims.first)
            codeNotes.addAll(dims.second)
        }

        // === تحديد العمق الفعال ===
        val effectiveDepth = depth - cover - 10.0 - 12.0  // mm (خصم الغطاء + الكانة + نصف السيخ)

        // SBC 304 9.9.1.1(a) classifies on the clear span against four times the overall depth, not against the
        // effective depth, so the gate asks the classification for the code's own measure. This engine designs
        // ordinary beams only, so it refuses rather than design one as ordinary; the Deep Beam module does the
        // strut-and-tie design. The verdict carries the measure, the limit, the ratio and the band the page needs to
        // show the decision and to state an override.
        val deepVerdict = BeamDeepClassification.classify(DesignCode.SBC, beamType, depth, effectiveDepth)
        require(deepVerdict.hasDepth) { BeamDeepClassification.noDepth(deepVerdict) }
        require(!deepVerdict.isDeep) { BeamDeepClassification.refusal(deepVerdict) }

        // === تصميم الانحناء (Flexure Design) - SBC 304 البند 9 ===
        val flexureResult = baseBeam.calculateFlexureReinforcement(
            fcu, fy, width, effectiveDepth, depth, maxMoment, loadCombination
        )

        // === Shear design - SBC 304 22.5; Ag = width x depth for 22.5.6.1 ===
        val shearResult = baseBeam.calculateShearReinforcement(
            fcu, fy, width, effectiveDepth, maxShear, 0.0, loadCombination, grossAreaMm2 = width * depth,
            smallestFlexuralBarDiaMm = flexureResult.barDiameter
        )

        // في المناطق الزلزالية: تطبيق متطلبات الكانات الزلزالية
        val finalShearResult = if (isSeismic) {
            designSeismicStirrups(
                shearResult, fcu, fy, width, effectiveDepth, maxShear,
                smallestFlexuralBarDiaMm = flexureResult.barDiameter
            )
        } else {
            shearResult
        }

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

        // === تحميل الخدمة للتحقيقات ===
        val serviceLoad = deadLoad + liveLoad
        val serviceMoment = when (beamType) {
            is BeamType.SimplySupported -> serviceLoad * beamType.span * beamType.span / 8
            is BeamType.Fixed -> serviceLoad * beamType.span * beamType.span / 12
            is BeamType.Cantilever -> serviceLoad * beamType.length * beamType.length / 2
            is BeamType.Continuous -> serviceLoad * (beamType.spans.maxOrNull() ?: 1.0).pow(2) / 10
            is BeamType.MultiSupport -> serviceLoad * beamType.totalLength * beamType.totalLength / 10
            is BeamType.Haunched -> serviceLoad * beamType.span * beamType.span / 10
            is BeamType.Vierendeel -> serviceLoad * beamType.span * beamType.span / 8
        }

        // === التحقق من الانحراف (Deflection Check) - SBC 304 مع معامل المناخ الحار ===
        val deflectionCheck = checkDeflectionSBC(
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

        // === التحقق من عرض الشروخ (Crack Width) - SBC مع عامل المناخ الحار ===
        val crackWidth = checkCrackWidth(
            result = flexureResult,
            fcPrime = fcPrime,
            moment = serviceMoment,
            effectiveDepth = effectiveDepth,
            width = width,
            isExterior = isCorrosiveEnvironment,
            fy = fy
        )

        // === التحقق من طول التثبيت (Development Length) - SBC 304 البند 25.4 ===
        val devLength = checkDevelopmentLength(flexureResult, fcPrime, fy)

        // === تجميع مراجع الكود ===
        codeNotes.add(CodeReference.SBC.BEAM_FLEXURE)
        codeNotes.add(CodeReference.SBC.BEAM_SHEAR)
        codeNotes.add("SBC 304 §24.2: Deflection Control")
        codeNotes.add("SBC 304 24.3.2, Table 24.3.2: crack control by spacing of the bonded reinforcement closest to the tension face")
        codeNotes.add(CodeReference.SBC.BEAM_DEVELOPMENT_LENGTH)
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
            shearResult = finalShearResult,
            deflectionCheck = deflectionCheck,
            momentDiagram = generateMomentDiagram(beamType, totalLoad),
            shearDiagram = generateShearDiagram(beamType, totalLoad),
            inventoryAnalysis = inventoryAnalysis,
            crackWidthCheck = crackWidth,
            developmentLengthCheck = devLength,
            warnings = warnings + flexureResult.warnings + finalShearResult.warnings,
            // The flexure refusal is the one that carries an English twin today; the shear list has none yet.
            warningsEn = flexureResult.warningsEn,
            codeNotes = codeNotes + flexureResult.codeNotes + finalShearResult.codeNotes
        )
    }

    // ========================================================================
    //  تصميم كمرة تي الشكل (T-Beam) - SBC 304 البند 6.3.2.1
    // ========================================================================

    /**
     * تصميم كمرة تي الشكل حسب SBC 304 البند 6.3.2.1
     *
     * قواعد عرض الجناح الفعال حسب SBC 304 §6.3.2.1 (مطابق لـ ACI §6.3):
     *   bf ≤ bw + 16×hf (لكل جانب)
     *   bf ≤ bw + L/2 (لكل جانب)
     *   bf ≤ bw + سد البحر المجاور/2
     *   bf لا يتجاوز مسافة مركزية بين الكمرات
     *
     * @param flangeWidth عرض الجناح الكلي للبلاطة (mm)
     * @param flangeThickness سمك الجناح / البلاطة (mm)
     * @param webWidth عرض الكورسة / جسم الكمرة (mm)
     * @param webDepth عمق جسم الكمرة تحت الجناح (mm)
     * @param fcu مقاومة الخرسانة للمكعب (MPa)
     * @param fy إجهاد خضوع الحديد (MPa)
     * @param deadLoad الحمل الميت الموزع (kN/m)
     * @param liveLoad الحمل الحي الموزع (kN/m)
     * @param span البحر (m)
     * @param inventory مخزون حديد التسليح (اختياري)
     * @param loadCombination مجموعة التحميل
     * @return AdvancedBeamResult مع ملاحظات مقطع تي
     *
     * Unreachable from the app: [designBeam] refuses every section type but RECTANGULAR, and no page
     * collects a flange width or thickness, so the only caller is this function's own row-fit recursion.
     * Kept because it is complete and tested; wiring it needs inputs the page does not have, which is a
     * product decision rather than a repair.
     */
    fun designTBeam(
        flangeWidth: Double,
        flangeThickness: Double,
        webWidth: Double,
        webDepth: Double,
        fcu: Double,
        fy: Double,
        deadLoad: Double,
        liveLoad: Double,
        span: Double,
        inventory: RebarInventory?,
        loadCombination: LoadCombination,
        /** Steel-centroid shift from a multi-row layout (mm); set by the function itself when it runs again. */
        dShiftMm: Double = 0.0,
        fitPass: Int = 0
    ): AdvancedBeamResult {
        // ── InputGuard (ADR-010) — SBC 304 ──
        InputGuard.notNull("loadCombination", loadCombination)
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)
        InputGuard.nonNegative("deadLoad", deadLoad)
        InputGuard.nonNegative("liveLoad", liveLoad)
        InputGuard.positive("flangeWidth", flangeWidth)
        InputGuard.positive("flangeThickness", flangeThickness)
        InputGuard.positive("webWidth", webWidth)
        InputGuard.positive("webDepth", webDepth)

        val warnings = mutableListOf<String>()
        val codeNotes = mutableListOf<String>()

        // === التحقق من العرض الفعال للجناح - SBC 304 §6.3.2.1 ===
        val flangeCheck = checkTBeamFlange(
            flangeWidth = flangeWidth,
            flangeThickness = flangeThickness,
            webWidth = webWidth,
            span = span
        )
        val effectiveFlangeWidth = flangeCheck.first
        val flangeNotes = flangeCheck.second
        codeNotes.addAll(flangeNotes)

        // === حساب الأبعاد الإجمالية للمقطع تي ===
        val totalDepth = webDepth + flangeThickness  // mm
        val effectiveDepth = totalDepth - SBC_COVER_EXPOSED_WEATHER_DIA18_TO_50 - 10.0 - 12.0 - dShiftMm  // mm (dShiftMm: steel centroid shift when the bars need >1 row)

        // === تحويل مقاومة المكعب إلى أسطوانة ===
        val fcPrime = 0.8 * fcu
        codeNotes.add("fc' = 0.8 × fcu = ${"%.1f".format(fcPrime)} MPa (SBC 304 cube-to-cylinder)")
        codeNotes.add("T-Section: bf=${effectiveFlangeWidth.toInt()}mm, hf=${flangeThickness.toInt()}mm, bw=${webWidth.toInt()}mm, d=${totalDepth.toInt()}mm")

        // === حساب الأحمال ===
        val totalFactor = loadCombination.getFactorForCode(DesignCode.SBC)
        val totalLoad = (deadLoad + liveLoad) * totalFactor  // kN/m
        val maxMoment = totalLoad * span * span / 8.0  // kN.m (بسيطة الدعم)
        val maxShear = totalLoad * span / 2.0  // kN

        codeNotes.add("SBC 304 §5.3: Wu = ${"%.2f".format(totalLoad)} kN/m")
        codeNotes.add("Max Moment: ${"%.2f".format(maxMoment)} kN.m, Max Shear: ${"%.2f".format(maxShear)} kN")

        // === تصميم الانحناء لكمرة تي ===
        // نحسب أولاً عزم تشقق الجناح
        // a = As × fy / (0.85 × fc' × bf)
        // إذا كانت a ≤ hf: المحور المحايد داخل الجناح (تصميم كمرة مستطيلة بعرض bf)
        // إذا كانت a > hf: المحور المحايد في الكورسة (تصميم كمرة تي حقيقي)

        // حساب Rn للكمرة تي (على افتراض المحور المحايد داخل الجناح أولاً)
        val Mu = maxMoment * 1e6  // N.mm
        val denominator = PHI_FLEXURE * effectiveFlangeWidth * effectiveDepth * effectiveDepth
        val Rn = if (denominator > 0) Mu / denominator else 0.0

        val m = if (fcPrime > 0) fy / (0.85 * fcPrime) else 0.0
        val rho = if (m > 0 && (1 - 2 * m * Rn / fy) >= 0) {
            (1 - sqrt(1 - 2 * m * Rn / fy)) / m
        } else 0.0

        var astRequired = rho * effectiveFlangeWidth * effectiveDepth

        // التحقق من المحور المحايد
        val a = if (fcPrime > 0) astRequired * fy / (0.85 * fcPrime * effectiveFlangeWidth) else 0.0

        val flexureResult: ReinforcementResult
        if (a <= flangeThickness) {
            // المحور المحايد داخل الجناح - تصميم كمرة مستطيلة بعرض bf
            codeNotes.add("SBC 304 §6.3.2.1: Neutral axis within flange (a=${"%.1f".format(a)}mm ≤ hf=${flangeThickness}mm)")

            flexureResult = designTBeamAsRectangular(
                fcu = fcu,
                fy = fy,
                width = effectiveFlangeWidth,
                effectiveDepth = effectiveDepth,
                totalDepth = totalDepth,
                designMoment = maxMoment,
                loadCombination = loadCombination,
                astRequired = astRequired,
                layoutWidth = webWidth
            )
        } else {
            // المحور المحايد في الكورسة - تصميم كمرة تي حقيقي
            // As = (Mu/φ + 0.85×fc'×(bf-bw)×hf×(d-hf/2)) / (fy×(d-hf/2))
            codeNotes.add("SBC 304 §6.3.2.1: Neutral axis in web (a=${"%.1f".format(a)}mm > hf=${flangeThickness}mm) - T-beam analysis required")

            val flangeForce = 0.85 * fcPrime * (effectiveFlangeWidth - webWidth) * flangeThickness  // N
            val flangeMoment = flangeForce * (effectiveDepth - flangeThickness / 2.0)  // N.mm
            val remainingMoment = Mu / PHI_FLEXURE - flangeMoment  // N.mm

            val webRn = if (webWidth > 0 && effectiveDepth > 0) remainingMoment / (webWidth * effectiveDepth * effectiveDepth) else 0.0
            val webRho = if (m > 0 && (1 - 2 * m * webRn / fy) >= 0 && webRn > 0) {
                (1 - sqrt(1 - 2 * m * webRn / fy)) / m
            } else 0.0

            val webSteel = webRho * webWidth * effectiveDepth
            val flangeSteel = flangeForce / fy
            astRequired = webSteel + flangeSteel

            // التسليح الأدنى
            val minSteel1 = 0.25 * sqrt(fcPrime) / fy * webWidth * effectiveDepth
            val minSteel2 = 1.4 / fy * webWidth * effectiveDepth
            val minSteel = max(minSteel1, minSteel2)

            if (astRequired < minSteel) {
                astRequired = minSteel
                warnings.add("تم تطبيق نسبة التسليح الأدنى - SBC 304 §9.6.1")
            }

            flexureResult = designTBeamAsRectangular(
                fcu = fcu,
                fy = fy,
                width = webWidth,
                effectiveDepth = effectiveDepth,
                totalDepth = totalDepth,
                designMoment = maxMoment,
                loadCombination = loadCombination,
                astRequired = astRequired,
                isTrueTBeam = true,
                flangeWidth = effectiveFlangeWidth,
                flangeThickness = flangeThickness,
                flangeForce = flangeForce,
                layoutWidth = webWidth
            )
        }

        // Bars sit in the web, in rows (BeamBarLayout). More than one row moves the steel centroid: d is reduced by that
        // shift and the whole design is run again with it, until the shift stops changing.
        val fitLayout = BeamRowFit.layout(BeamBarLayout.Code.SBC_ACI, webWidth, flexureResult.barDiameter.toInt(), flexureResult.numberOfBars, SBC_COVER_EXPOSED_WEATHER_DIA18_TO_50 + 10.0)
        val rowShift = BeamRowFit.shiftMm(fitLayout)
        if (kotlin.math.abs(rowShift - dShiftMm) > 0.5 && fitPass < 5) {
            return designTBeam(flangeWidth, flangeThickness, webWidth, webDepth, fcu, fy, deadLoad, liveLoad, span, inventory, loadCombination, dShiftMm = rowShift, fitPass = fitPass + 1)
        }
        val fitConverged = kotlin.math.abs(rowShift - dShiftMm) <= 0.5
        if (!fitConverged) warnings.add("The bar rows and the effective depth do not settle: more steel needs more rows, which lowers d. The section is too small for this moment; the numbers shown are not a design.")
        if (dShiftMm > 0.5) codeNotes.add("Bars need ${fitLayout.rows.size} rows: d reduced by ${"%.0f".format(dShiftMm)} mm to the steel centroid and the design repeated with it")

        // === تصميم القص ===
        val shearResult = baseBeam.calculateShearReinforcement(
            fcu, fy, webWidth, effectiveDepth, maxShear, 0.0, loadCombination
        )

        // === تحميل الخدمة والتحقيقات ===
        val serviceLoad = deadLoad + liveLoad
        val serviceMoment = serviceLoad * span * span / 8.0

        val deflectionCheck = checkDeflectionSBC(
            span = span,
            depth = totalDepth,
            fcPrime = fcPrime,
            serviceLoad = serviceLoad,
            serviceMoment = serviceMoment,
            beamWidth = effectiveFlangeWidth,
            effectiveDepth = effectiveDepth,
            astProvided = flexureResult.astProvided,
            beamType = BeamType.SimplySupported(span)
        )

        val crackWidth = checkCrackWidth(
            result = flexureResult,
            fcPrime = fcPrime,
            moment = serviceMoment,
            effectiveDepth = effectiveDepth,
            width = effectiveFlangeWidth,
            isExterior = false,
            fy = fy
        )

        val devLength = checkDevelopmentLength(flexureResult, fcPrime, fy)

        val inventoryAnalysis = inventory?.let { inv ->
            analyzeBeamInventory(flexureResult, span, inv)
        }

        codeNotes.add(CodeReference.SBC.BEAM_FLEXURE)
        codeNotes.add(CodeReference.SBC.BEAM_SHEAR)
        codeNotes.add("T-Beam Design: SBC 304 §6.3.2.1")

        return AdvancedBeamResult(
            beamType = BeamType.SimplySupported(span),
            sectionType = BeamSectionType.T_SECTION,
            flexureResult = flexureResult,
            shearResult = shearResult,
            deflectionCheck = deflectionCheck,
            momentDiagram = generateMomentDiagram(BeamType.SimplySupported(span), totalLoad),
            shearDiagram = generateShearDiagram(BeamType.SimplySupported(span), totalLoad),
            inventoryAnalysis = inventoryAnalysis,
            crackWidthCheck = crackWidth,
            developmentLengthCheck = devLength,
            warnings = warnings + flexureResult.warnings,
            warningsEn = flexureResult.warningsEn,
            codeNotes = codeNotes + flexureResult.codeNotes
        ).let { r -> if (fitConverged) r else r.copy(flexureResult = r.flexureResult.copy(isSafe = false)) }
    }

    /**
     * تصميم مقطع تي ككمرة مستطيلة (عندما يكون المحور المحايد داخل الجناح)
     * أو كمرة تي حقيقية (عندما يكون المحور المحايد في الكورسة)
     */
    private fun designTBeamAsRectangular(
        fcu: Double,
        fy: Double,
        width: Double,
        effectiveDepth: Double,
        totalDepth: Double,
        designMoment: Double,
        loadCombination: LoadCombination,
        astRequired: Double,
        isTrueTBeam: Boolean = false,
        flangeWidth: Double = 0.0,
        flangeThickness: Double = 0.0,
        flangeForce: Double = 0.0,
        /** Width the bars are laid out in: the web width (the bars sit in the web, not in the flange). */
        layoutWidth: Double = width
    ): ReinforcementResult {
        val warnings = mutableListOf<String>()
        val codeNotes = mutableListOf<String>()
        val fcPrime = 0.8 * fcu

        // Bars by the web width in rows: clear spacing and layer gap per SBC 304-CR 2018 25.2.1 and 25.2.2 (BeamBarLayout).
        // No count cap (the old coerceIn(2, 12) could provide less steel than required).
        val pick = BeamRowFit.select(BeamBarLayout.Code.SBC_ACI, layoutWidth, astRequired, SBC_COVER_EXPOSED_WEATHER_DIA18_TO_50 + 10.0, SBC_BAR_DIAMETERS.map { it.toInt() }, 8)
        val selectedBarDia = pick.dia.toDouble()
        val barArea = PI * selectedBarDia * selectedBarDia / 4
        val numberOfBars = pick.count
        val astProvided = numberOfBars * barArea
        pick.layout.problem?.let { warnings.add(it) } ?: codeNotes.add("Bar layout: ${pick.layout.sentence}")

        // حساب السعة الفعلية
        val aActual = if (fcPrime > 0 && (if (isTrueTBeam) width else flangeWidth) > 0) {
            astProvided * fy / (0.85 * fcPrime * (if (isTrueTBeam) width else flangeWidth))
        } else 0.0

        val Mn: Double
        if (isTrueTBeam && flangeThickness > 0) {
            // حساب العزم للكمرة تي الحقيقية
            val effectiveWidth = flangeWidth
            val aBlock = if (fcPrime > 0) astProvided * fy / (0.85 * fcPrime * effectiveWidth) else 0.0
            if (aBlock <= flangeThickness) {
                Mn = astProvided * fy * (effectiveDepth - aBlock / 2.0)
            } else {
                val fFlange = 0.85 * fcPrime * (effectiveWidth - width) * flangeThickness
                val mFlange = fFlange * (effectiveDepth - flangeThickness / 2.0)
                val asWeb = astProvided - fFlange / fy
                val aWeb = if (fcPrime > 0 && width > 0) asWeb * fy / (0.85 * fcPrime * width) else 0.0
                Mn = mFlange + asWeb * fy * (effectiveDepth - flangeThickness - aWeb / 2.0)
            }
        } else {
            Mn = astProvided * fy * (effectiveDepth - aActual / 2.0)
        }

        val capacity = PHI_FLEXURE * Mn / 1e6  // kN.m
        val utilizationRatio = if (capacity > 0) designMoment / capacity else 2.0

        // التحقق من النسبة القصوى
        val beta1 = calculateBeta1(fcPrime)
        val rhoProvided = astProvided / (width * effectiveDepth)
        val rhoMax = 0.85 * beta1 * (fcPrime / fy) * (EPSILON_CU / (EPSILON_CU + 0.005))

        if (rhoProvided > rhoMax) {
            warnings.add("نسبة التسليح تتجاوز الحد الأقصى المسموح - SBC 304 §21.2.2 / جدول 21.2.2")
        }

        codeNotes.add("T-section As_req=${"%.0f".format(astRequired)}mm², As_prov=${"%.0f".format(astProvided)}mm²")

        return ReinforcementResult(
            astRequired = astRequired,
            astProvided = astProvided,
            barDiameter = selectedBarDia,
            numberOfBars = numberOfBars,
            tiesDiameter = 0.0,
            tiesSpacing = 0.0,
            isSafe = utilizationRatio <= 1.0 && pick.layout.ok,
            // A layout that does not fit is a refused row, not a bar count with a warning beside it: barString prints
            // the reason in place of the count and the schedule skips the row. The counts and areas stay as computed
            // because the sibling checks are computed from this same object.
            placeable = pick.layout.ok,
            placementProblem = if (pick.layout.ok) null else (pick.layout.problem
                ?: "the bars do not fit the section: enlarge it"),
            utilizationRatio = utilizationRatio,
            warnings = warnings,
            codeNotes = codeNotes
        )
    }

    // ========================================================================
    //  تصميم الكمرات العميقة (Deep Beams) - SBC 304 البند 9.9
    // ========================================================================

    /**
     * تصميم الكمرات العميقة حسب SBC 304 البند 9.9
     *
     * تعريف الكمرة العميقة (SBC 304 9.9.1.1): البحر الصافي ln لا يزيد عن أربعة أمثال العمق الكلي h،
     * أو يوجد حمل مركز داخل مسافة 2h من وجه الركيزة.
     *
     * متطلبات التصميم:
     * - استخدام نموذج العارضة والشد (Strut-and-Tie Model)
     * - نسبة تسليح أدنى أفقي: 0.0025 × bw × s2 (SBC 304 9.9.3.1(b))
     * - نسبة تسليح أدنى رأسي: 0.0025 × bw × s (SBC 304 9.9.3.1(a))
     * - التسليح الأفقي والرأسي موزع على عمقين من كلتا الجهتين
     *
     * @param span البحر الصافي (m)
     * @param width عرض الكمرة (mm)
     * @param depth عمق الكمرة الكلي (mm)
     * @param fcu مقاومة الخرسانة للمكعب (MPa)
     * @param fy إجهاد خضوع الحديد (MPa)
     * @param deadLoad الحمل الميت الموزع (kN/m)
     * @param liveLoad الحمل الحي الموزع (kN/m)
     * @param loadCombination مجموعة التحميل
     * @return AdvancedBeamResult نتيجة تصميم الكمرة العميقة
     *
     * Unreachable from the app: [designBeam] refuses every section type but RECTANGULAR, and no page
     * collects a flange width or thickness, so the only caller is this function's own row-fit recursion.
     * Kept because it is complete and tested; wiring it needs inputs the page does not have, which is a
     * product decision rather than a repair.
     */
    fun designDeepBeam(
        span: Double,
        width: Double,
        depth: Double,
        fcu: Double,
        fy: Double,
        deadLoad: Double,
        liveLoad: Double,
        loadCombination: LoadCombination,
        /** Steel-centroid shift from a multi-row layout (mm); set by the function itself when it runs again. */
        dShiftMm: Double = 0.0,
        fitPass: Int = 0
    ): AdvancedBeamResult {
        // ── InputGuard (ADR-010) — SBC 304 ──
        InputGuard.notNull("loadCombination", loadCombination)
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)
        InputGuard.nonNegative("deadLoad", deadLoad)
        InputGuard.nonNegative("liveLoad", liveLoad)
        InputGuard.positive("span", span)
        InputGuard.positive("width", width)
        InputGuard.positive("depth", depth)

        val warnings = mutableListOf<String>()
        val codeNotes = mutableListOf<String>()

        val fcPrime = 0.8 * fcu
        val effectiveDepth = depth - SBC_COVER_EXPOSED_WEATHER_DIA18_TO_50 - 10.0 - 12.0 - dShiftMm   // dShiftMm: steel centroid shift when the bars need >1 row

        // === فحص معايير الكمرة العميقة - SBC 304 9.9.1.1 ===
        val deepBeamCheck = checkDeepBeamCriteria(span, depth, effectiveDepth)
        codeNotes.addAll(deepBeamCheck.second)

        val ln = span * 1000.0  // البحر الصافي بالمليمتر
        val lnhRatio = ln / depth

        if (!deepBeamCheck.first) {
            warnings.add("نسبة ln/h = ${"%.2f".format(lnhRatio)} > 4 - ليست كمرة عميقة، استخدم التصميم العادي")
        }

        // === حساب الأحمال ===
        val totalFactor = loadCombination.getFactorForCode(DesignCode.SBC)
        val totalLoad = (deadLoad + liveLoad) * totalFactor  // kN/m
        val Vu = totalLoad * span / 2.0  // kN - القوة القصية القصوى عند الدعامة (wL/2 لبسيطة الدعم)

        // === تصميم نموذج العارضة والشد (Strut-and-Tie Model) ===
        // SBC 304 9.9.1.2: التوزيع غير الخطي للانفعالات على العمق، ويعتبره 9.9.1.3 محققاً بنموذج
        // العارضة والشد الوارد في الباب 23

        // زاوية ميلان العارضة: θ = atan(2d/Ln)
        // θ لا تقل عن 25° ولا تزيد عن 65° حسب SBC 304
        val thetaRad = atan(2.0 * effectiveDepth / ln)
        val thetaDeg = thetaRad * 180.0 / PI
        val thetaDesign = thetaDeg.coerceIn(25.0, 65.0)
        val thetaDesignRad = thetaDesign * PI / 180.0

        codeNotes.add("SBC 304 §9.9.1.3: Strut angle θ = ${"%.1f".format(thetaDesign)}° (atan(2d/Ln))")

        // حساب قوة الشد في العارضة (Tie Force):
        // T = Vu / tan(θ)
        val tieForce = Vu * 1000.0 / tan(thetaDesignRad)  // N

        // مساحة التسليح المطلوبة للشد
        val astRequired = tieForce / fy  // mm²

        // === التسليح الأدنى للكمرات العميقة ===
        // SBC 304 9.9.3.1(b): تسليح أفقي أدنى
        // ρ_h = 0.0025 × bw × s2 (لكل وجه)
        val minHorizReinfPerFace = 0.0025 * width * 1000.0  // mm²/m لكل وجه
        val totalHorizMin = minHorizReinfPerFace * 2  // الوجهين

        // SBC 304 9.9.3.1(a): تسليح رأسي أدنى
        // ρ_v = 0.0025 × bw × s (لكل وجه)
        val minVertReinfPerFace = 0.0025 * width * 1000.0  // mm²/m لكل وجه
        val totalVertMin = minVertReinfPerFace * 2  // الوجهين

        codeNotes.add("SBC 304 9.9.3.1(b): Min horizontal reinf = ${"%.0f".format(minHorizReinfPerFace)} mm²/m per face")
        codeNotes.add("SBC 304 9.9.3.1(a): Min vertical reinf = ${"%.0f".format(minVertReinfPerFace)} mm²/m per face")

        // اختيار سيخ الشد الرئيسي
        // Bars by the beam width in rows (BeamBarLayout, SBC 304-CR 2018 25.2.1 and 25.2.2); no count cap
        // (the old coerceIn(2, 8) could provide less steel than required). More than one row moves the steel centroid:
        // d is reduced by that shift and the design is run again with it.
        val pick = BeamRowFit.select(BeamBarLayout.Code.SBC_ACI, width, astRequired, SBC_COVER_EXPOSED_WEATHER_DIA18_TO_50 + 10.0, SBC_BAR_DIAMETERS.map { it.toInt() }, 6)
        val rowShift = BeamRowFit.shiftMm(pick.layout)
        if (kotlin.math.abs(rowShift - dShiftMm) > 0.5 && fitPass < 5) {
            return designDeepBeam(span, width, depth, fcu, fy, deadLoad, liveLoad, loadCombination, dShiftMm = rowShift, fitPass = fitPass + 1)
        }
        val fitConverged = kotlin.math.abs(rowShift - dShiftMm) <= 0.5
        val layoutOk = fitConverged && pick.layout.ok
        pick.layout.problem?.let { warnings.add(it) } ?: codeNotes.add("Bar layout: ${pick.layout.sentence}")
        if (!fitConverged) warnings.add("The bar rows and the effective depth do not settle: more steel needs more rows, which lowers d. The section is too small for this moment; the numbers shown are not a design.")
        if (dShiftMm > 0.5) codeNotes.add("Bars need ${pick.layout.rows.size} rows: d reduced by ${"%.0f".format(dShiftMm)} mm to the steel centroid and the design repeated with it")
        val selectedDia = pick.dia.toDouble()
        val barArea = PI * selectedDia * selectedDia / 4
        val numberOfBars = pick.count
        val astProvided = numberOfBars * barArea

        // حساب السعة
        val capacity = PHI_FLEXURE * astProvided * fy * effectiveDepth / (tan(thetaDesignRad) * 1e6)  // kN
        val utilizationRatio = if (capacity > 0) Vu / capacity else 2.0

        // === حد أبعاد القص - SBC 304 9.9.2.1 ===
        // 9.9.2.1: "Deep beam dimensions shall be selected such that: Vu <= φ0.83√f'c bw d". It is the only
        // ceiling chapter 9 puts on a deep beam, and it is a limit on the factored demand, so it can refuse a
        // section but never qualify one.
        val shearCeilingKn = deepBeamShearCeilingKn(fcPrime, width, effectiveDepth)
        codeNotes.add("SBC 304 9.9.2.1: Vu = ${"%.1f".format(Vu)} kN against φ0.83√f'c bw d = ${"%.1f".format(shearCeilingKn)} kN")
        require(Vu <= shearCeilingKn) {
            "SBC 304 9.9.2.1: Vu = ${"%.1f".format(Vu)} kN exceeds φ0.83√f'c bw d = ${"%.1f".format(shearCeilingKn)} kN, so the section is inadequate and the depth must increase. / " +
                "البند 9.9.2.1: Vu = ${"%.1f".format(Vu)} ك.ن يزيد عن φ0.83√f'c bw d = ${"%.1f".format(shearCeilingKn)} ك.ن، فالقطاع غير كافٍ ويجب زيادة العمق."
        }

        // === تسليح القص للكمرة العميقة ===
        // Chapter 9 gives no Vc for a deep beam. 9.9.1.2 requires the design to account for the nonlinear
        // distribution of longitudinal strain over the depth, and 9.9.1.3 deems a strut-and-tie model in accordance
        // with Chapter 23 to satisfy it. This page does not implement that model, so it produces no shear strength:
        // the minima below are the 9.9.3.1 side-face steel, and the strength fields of the result stay empty.

        // اختيار كانات الكمرة العميقة
        val stirrupDia = 10.0  // mm
        val stirrupArea = 2 * PI * stirrupDia * stirrupDia / 4  // رجلين
        val stirrupSpacing = if (minVertReinfPerFace > 0) {
            (stirrupArea * 1000.0 / minVertReinfPerFace).coerceAtMost(150.0)
        } else 150.0

        // التسليح الأفقي (موزع على الوجهين)
        val horizBarDia = 10.0
        val horizBarArea = PI * horizBarDia * horizBarDia / 4
        val horizSpacing = if (minHorizReinfPerFace > 0) {
            (horizBarArea * 1000.0 / minHorizReinfPerFace).coerceAtMost(200.0)
        } else 200.0

        codeNotes.add("Deep beam main: ${numberOfBars}Ø${selectedDia.toInt()}")
        codeNotes.add("Vertical: Ø${stirrupDia.toInt()} @ ${stirrupSpacing.toInt()}mm c/c")
        codeNotes.add("Horizontal: Ø${horizBarDia.toInt()} @ ${horizSpacing.toInt()}mm c/c (both faces)")

        // === تحقق الانحراف المبسط ===
        val serviceLoad = deadLoad + liveLoad
        val allowableDeflection = span * 1000.0 / 240.0
        val Ec = EC_COEFFICIENT * sqrt(fcPrime.coerceAtLeast(1.0))
        val Ig = width * depth.pow(3) / 12.0
        val immediateDeflection = 5.0 * (serviceLoad / 1000.0) * (span * 1000.0).pow(4) / (384.0 * Ec * Ig)
        val longTermDeflection = immediateDeflection * (1.0 + SBC_LONG_TERM_MULTIPLIER)
        val deflectionRatio = longTermDeflection / allowableDeflection

        val deflectionCheck = DeflectionCheckResult(
            immediateDeflection = immediateDeflection,
            longTermDeflection = longTermDeflection,
            calculatedDeflection = longTermDeflection,
            allowableDeflection = allowableDeflection,
            ratio = deflectionRatio,
            isSafe = deflectionRatio <= 1.0,
            message = "SBC 304 §24.2 (Deep Beam): δi=%.1fmm, δLT=%.1fmm".format(immediateDeflection, longTermDeflection),
            recommendation = when {
                deflectionRatio > 1.0 -> "زِد عمق الكمرة العميقة أو قلل البحر"
                else -> "الانحراف مقبول للكمرة العميقة"
            }
        )

        val flexureResult = ReinforcementResult(
            astRequired = astRequired,
            astProvided = astProvided,
            barDiameter = selectedDia,
            numberOfBars = numberOfBars,
            tiesDiameter = stirrupDia,
            tiesSpacing = stirrupSpacing,
            isSafe = utilizationRatio <= 1.0 && layoutOk,
            placeable = layoutOk,
            placementProblem = if (layoutOk) null else (pick.layout.problem
                ?: "the bar rows and the effective depth do not settle: the section is too small for this moment"),
            utilizationRatio = utilizationRatio,
            warnings = warnings,
            codeNotes = codeNotes
        )

        val shearResult = ShearReinforcementResult(
            requiredArea = minVertReinfPerFace,
            providedArea = stirrupArea * 1000.0 / stirrupSpacing,
            requiredShearReinforcement = minVertReinfPerFace,
            providedShearReinforcement = stirrupArea * 1000.0 / stirrupSpacing,
            stirrupDiameter = stirrupDia,
            stirrupSpacing = stirrupSpacing,
            // No verdict and no strength: the shear design of a deep beam needs strut-and-tie.
            isSafe = false,
            utilizationRatio = 0.0,
            notComputed = ShearNotComputedReason.DEEP_BEAM_STRUT_AND_TIE,
            warnings = listOf(),
            codeNotes = listOf(
                "SBC 304 9.9.1.2: a deep beam is designed taking into account the nonlinear distribution of longitudinal strain over the depth",
                "SBC 304 9.9.1.3: a strut-and-tie model in accordance with Chapter 23 is deemed to satisfy 9.9.1.2",
                "SBC 304 9.9.2.1: the dimensional limit Vu <= φ0.83√f'c bw d is checked. The shear design itself needs strut-and-tie, which this page does not implement"
            )
        )

        return AdvancedBeamResult(
            beamType = BeamType.SimplySupported(span),
            sectionType = BeamSectionType.RECTANGULAR,
            flexureResult = flexureResult,
            shearResult = shearResult,
            deflectionCheck = deflectionCheck,
            momentDiagram = generateMomentDiagram(BeamType.SimplySupported(span), totalLoad),
            shearDiagram = generateShearDiagram(BeamType.SimplySupported(span), totalLoad),
            inventoryAnalysis = null,
            crackWidthCheck = CrackWidthCheckResult(
                notComputed = CrackWidthNotComputedReason.OUT_OF_SCOPE_FOR_SECTION,
                codeReference = "SBC 304 24.3.2, Table 24.3.2: the deep-beam path does not reach the spacing check",
                clause = CrackSpacing.SBC_24_3_2
            ),
            developmentLengthCheck = null,
            warnings = warnings,
            codeNotes = codeNotes + "SBC 304 §9.9 (Deep Beam Design)"
        )
    }

    // ========================================================================
    //  تصميم الكمرات المستمرة - SBC 304 البند 6.5 / ACI 318-6.5
    // ========================================================================

    /**
     * تصميم الكمرة المستمرة حسب SBC 304 البند 6.5
     *
     * يستخدم معاملات العزم التقريبية (ACI/SBC Moment Coefficients):
     * - عزم سالب عند الدعامة الخارجية: wL²/16
     * - عزم موجب في منتصف البحر الخارجي: wL²/14
     * - عزم سالب عند الدعامة الداخلية: wL²/10
     * - عزم موجب في منتصف البحر الداخلي: wL²/11
     *
     * كما يحسب:
     * - نقاط القطع (Cutoff Points)
     * - أطوال التثبيت عند المقاطع الحرجة
     * - توزيع الكانات
     *
     * @param spans أطوال الأبحر (m) - يجب أن تكون متساوية أو متقاربة
     * @param fcu مقاومة الخرسانة للمكعب (MPa)
     * @param fy إجهاد خضوع الحديد (MPa)
     * @param deadLoad الحمل الميت الموزع (kN/m)
     * @param liveLoad الحمل الحي الموزع (kN/m)
     * @param width عرض الكمرة (mm)
     * @param depth عمق الكمرة (mm)
     * @param inventory مخزون الحديد (اختياري)
     * @param loadCombination مجموعة التحميل
     * @return List<AdvancedBeamResult> نتيجة لكل مقطع حرج
     */
    fun designContinuousBeam(
        spans: List<Double>,
        fcu: Double,
        fy: Double,
        deadLoad: Double,
        liveLoad: Double,
        width: Double,
        depth: Double,
        inventory: RebarInventory?,
        loadCombination: LoadCombination
    ): List<AdvancedBeamResult> {
        // ── InputGuard (ADR-010) — SBC 304 ──
        InputGuard.notNull("loadCombination", loadCombination)
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)
        InputGuard.nonNegative("deadLoad", deadLoad)
        InputGuard.nonNegative("liveLoad", liveLoad)
        InputGuard.positive("width", width)
        InputGuard.positive("depth", depth)

        val allResults = mutableListOf<AdvancedBeamResult>()
        val globalCodeNotes = mutableListOf<String>()
        val globalWarnings = mutableListOf<String>()

        val fcPrime = 0.8 * fcu
        val effectiveDepth = depth - SBC_COVER_EXPOSED_WEATHER_DIA18_TO_50 - 10.0 - 12.0
        val totalFactor = loadCombination.getFactorForCode(DesignCode.SBC)
        val totalLoad = (deadLoad + liveLoad) * totalFactor  // kN/m

        globalCodeNotes.add("fc' = 0.8 × fcu = ${"%.1f".format(fcPrime)} MPa")
        globalCodeNotes.add("SBC 304 §6.5: Continuous Beam Moment Coefficients")
        globalCodeNotes.add("Wu = ${"%.2f".format(totalLoad)} kN/m")

        if (spans.isEmpty()) return allResults

        // === معاملات إعادة التوزيع (Moment Redistribution) ===
        // SBC 304 §6.6.4 / ACI 6.6.4: يمكن إعادة توزيع العزم السالب
        // بنسبة لا تتجاوز 1000×εt (%)
        // εt = 0.003 × (d/c - 1) حيث c = a/β1
        val redistributionRatio = 0.1  // 10% كحد أقصى آمن
        globalCodeNotes.add("SBC 304 §6.6.4: Moment redistribution ≤ ${"%.0f".format(redistributionRatio * 100)}% applied")

        // === فحص نسبة الأبحر المتجاورة ===
        // معاملات العزم التقريبية صالحة عندما لا يختلف البحر عن المتوسط بأكثر من 20%
        if (spans.size >= 2) {
            val avgSpan = spans.average()
            val maxDeviation = spans.maxOf { abs(it - avgSpan) / avgSpan }
            if (maxDeviation > 0.2) {
                globalWarnings.add("تباين الأبحر يتجاوز 20% - معاملات العزم التقريبية أقل دقة - SBC 304 §6.5")
                globalCodeNotes.add("⚠ SBC 304 §6.5: Span variation > 20%, approximate coefficients less accurate")
            }
        }

        // === حساب المقاطع الحرجة لكل بحر ===
        for (spanIndex in spans.indices) {
            val span = spans[spanIndex]
            val isFirst = spanIndex == 0
            val isLast = spanIndex == spans.size - 1

            // تحديد معاملات العزم حسب موقع البحر
            // الدعامة الخارجية اليسرى (للبحر الأول فقط)
            if (isFirst) {
                // مقطع عند الدعامة الخارجية
                val momentSupport = totalLoad * span * span * MOMENT_COEFF_EXT_NEG
                val shearAtSupport = totalLoad * span * 0.5

                val negFlexure = baseBeam.calculateFlexureReinforcement(
                    fcu, fy, width, effectiveDepth, depth, momentSupport, loadCombination
                )

                val negShear = baseBeam.calculateShearReinforcement(
                    fcu, fy, width, effectiveDepth, shearAtSupport, 0.0, loadCombination
                )

                // نقطة القطع للقضبان السفلية (bottom bars)
                // عند الدعامة: القضبان العلوية هي الأساسية
                // نقطة القطع = المسافة من الدعامة حيث العزم يقل عن سعة القضبان
                val cutoffPoint = calculateCutoffPoint(
                    load = totalLoad,
                    span = span,
                    momentAtSupport = momentSupport,
                    capacityOfCutBars = negFlexure.astProvided * 0.5 * fy * effectiveDepth / 1e6, // kN.m (نصف القضبان)
                    supportType = "exterior"
                )

                allResults.add(
                    AdvancedBeamResult(
                        beamType = BeamType.Continuous(spans, listOf(EndCondition.PINNED, EndCondition.FIXED)),
                        sectionType = BeamSectionType.RECTANGULAR,
                        flexureResult = negFlexure,
                        shearResult = negShear,
                        deflectionCheck = DeflectionCheckResult(isSafe = true),
                        momentDiagram = emptyList(),
                        shearDiagram = emptyList(),
                        inventoryAnalysis = null,
                        crackWidthCheck = null,
                        developmentLengthCheck = null,
                        warnings = globalWarnings + negFlexure.warnings,
                        codeNotes = globalCodeNotes + negFlexure.codeNotes +
                                "Span ${spanIndex + 1} - Exterior Support: M=${"%.1f".format(momentSupport)} kN.m" +
                                ", Cutoff point: ${"%.2f".format(cutoffPoint)}m from support"
                    )
                )
            }

            // مقطع المنتصف (عزم موجب)
            val momentCoeffMid = if (isFirst || isLast) MOMENT_COEFF_EXT_POS else MOMENT_COEFF_INT_POS
            val momentMidspan = totalLoad * span * span * momentCoeffMid

            val posFlexure = baseBeam.calculateFlexureReinforcement(
                fcu, fy, width, effectiveDepth, depth, momentMidspan, loadCombination
            )

            val shearMidspan = 0.0  // القص عند المنتصف ≈ 0
            val posShear = baseBeam.calculateShearReinforcement(
                fcu, fy, width, effectiveDepth, shearMidspan, 0.0, loadCombination
            )

            allResults.add(
                AdvancedBeamResult(
                    beamType = BeamType.Continuous(spans, listOf(EndCondition.FIXED, EndCondition.FIXED)),
                    sectionType = BeamSectionType.RECTANGULAR,
                    flexureResult = posFlexure,
                    shearResult = posShear,
                    deflectionCheck = DeflectionCheckResult(isSafe = true),
                    momentDiagram = emptyList(),
                    shearDiagram = emptyList(),
                    inventoryAnalysis = null,
                    crackWidthCheck = null,
                    developmentLengthCheck = null,
                    warnings = globalWarnings + posFlexure.warnings,
                    codeNotes = globalCodeNotes + posFlexure.codeNotes +
                            "Span ${spanIndex + 1} - Midspan (+M): M=${"%.1f".format(momentMidspan)} kN.m" +
                            " (coeff = 1/${(1.0 / momentCoeffMid).toInt()})"
                )
            )

            // مقطع عند الدعامة الداخلية (للبحور ما عدا الأخير - أو لجميع الدعامات الداخلية)
            if (!isLast) {
                val momentIntSupport = totalLoad * span * span * MOMENT_COEFF_INT_NEG
                val shearIntSupport = totalLoad * span * 0.6

                // تطبيق إعادة التوزيع: تقليل العزم السالب وزيادة الموجب
                val redistributedMoment = momentIntSupport * (1.0 - redistributionRatio)

                val intNegFlexure = baseBeam.calculateFlexureReinforcement(
                    fcu, fy, width, effectiveDepth, depth, redistributedMoment, loadCombination
                )

                val intNegShear = baseBeam.calculateShearReinforcement(
                    fcu, fy, width, effectiveDepth, shearIntSupport, 0.0, loadCombination
                )

                val cutoffPoint = calculateCutoffPoint(
                    load = totalLoad,
                    span = span,
                    momentAtSupport = redistributedMoment,
                    capacityOfCutBars = intNegFlexure.astProvided * 0.5 * fy * effectiveDepth / 1e6,
                    supportType = "interior"
                )

                allResults.add(
                    AdvancedBeamResult(
                        beamType = BeamType.Continuous(spans, listOf(EndCondition.FIXED, EndCondition.FIXED)),
                        sectionType = BeamSectionType.RECTANGULAR,
                        flexureResult = intNegFlexure,
                        shearResult = intNegShear,
                        deflectionCheck = DeflectionCheckResult(isSafe = true),
                        momentDiagram = emptyList(),
                        shearDiagram = emptyList(),
                        inventoryAnalysis = null,
                        crackWidthCheck = null,
                        developmentLengthCheck = null,
                        warnings = globalWarnings + intNegFlexure.warnings,
                        codeNotes = globalCodeNotes + intNegFlexure.codeNotes +
                                "Span ${spanIndex + 1}→${spanIndex + 2} Interior Support: M=${"%.1f".format(momentIntSupport)} kN.m" +
                                ", Redistributed: ${"%.1f".format(redistributedMoment)} kN.m (-${(redistributionRatio * 100).toInt()}%)" +
                                ", Cutoff: ${"%.2f".format(cutoffPoint)}m"
                    )
                )
            }

            // الدعامة الخارجية اليمنى (للبحر الأخير فقط)
            if (isLast && spans.size > 1) {
                val momentRightSupport = totalLoad * span * span * MOMENT_COEFF_EXT_NEG
                val rightFlexure = baseBeam.calculateFlexureReinforcement(
                    fcu, fy, width, effectiveDepth, depth, momentRightSupport, loadCombination
                )

                allResults.add(
                    AdvancedBeamResult(
                        beamType = BeamType.Continuous(spans, listOf(EndCondition.FIXED, EndCondition.PINNED)),
                        sectionType = BeamSectionType.RECTANGULAR,
                        flexureResult = rightFlexure,
                        shearResult = ShearReinforcementResult(),
                        deflectionCheck = DeflectionCheckResult(isSafe = true),
                        momentDiagram = emptyList(),
                        shearDiagram = emptyList(),
                        inventoryAnalysis = null,
                        crackWidthCheck = null,
                        developmentLengthCheck = null,
                        warnings = globalWarnings + rightFlexure.warnings,
                        codeNotes = globalCodeNotes + rightFlexure.codeNotes +
                                "Span ${spanIndex + 1} - Right Exterior Support: M=${"%.1f".format(momentRightSupport)} kN.m"
                    )
                )
            }
        }

        return allResults
    }

    /**
     * حساب نقطة القطع (Cutoff Point) للقضبان
     *
     * عند نقطة القطع، يجب أن يكون عزم المقطع ≥ سعة القضبان المتبقية
     * M(x) = R×x - w×x²/2 - M_support × (1 - x/L)
     *
     * @param load الحمل الموزع (kN/m)
     * @param span البحر (m)
     * @param momentAtSupport العزم عند الدعامة (kN.m)
     * @param capacityOfCutBars سعة القضبان المقطوعة (kN.m)
     * @param supportType نوع الدعامة (خارجية/داخلية)
     * @return المسافة من الدعامة لنقطة القطع (m)
     */
    private fun calculateCutoffPoint(
        load: Double,
        span: Double,
        momentAtSupport: Double,
        capacityOfCutBars: Double,
        supportType: String
    ): Double {
        // عزم القص عند المسافة x من الدعامة
        // M(x) = R×x - w×x²/2 - M_support (للبحر الخارجي: R = wL/2)
        // M(x) = R×x - w×x²/2 - M_support (للبحر الداخلي: R ≈ wL×0.6)
        val reaction = if (supportType == "exterior") load * span / 2.0 else load * span * 0.6

        // نبحث عن x حيث M(x) = capacityOfCutBars
        // R×x - w×x²/2 = M_support + capacityOfCutBars
        // -w/2 × x² + R × x - (M_support + capacityOfCutBars) = 0
        val totalMoment = momentAtSupport + capacityOfCutBars
        val a = -load / 2.0
        val b = reaction
        val c = -totalMoment

        val discriminant = b * b - 4 * a * c
        if (discriminant < 0) return span / 3.0  // قيمة افتراضية آمنة

        val x1 = (-b + sqrt(discriminant)) / (2 * a)
        val x2 = (-b - sqrt(discriminant)) / (2 * a)

        // نأخذ القيمة الموجبة الأقل
        val validSolutions = listOf(x1, x2).filter { it > 0 && it < span }
        return validSolutions.minOrNull()?.coerceAtLeast(span / 6.0) ?: span / 3.0
    }

    // ========================================================================
    //  دوال التصميم الزلزالي - SBC 304 البند 18
    // ========================================================================

    /**
     * فحص متطلبات المناطق الزلزالية حسب SBC 304 البند 18
     *
     * يشمل:
     * - عرض الكمرة الأدنى: الأقل من 0.3h و250 مم - SBC 304 18.6.2.1(b)
     * - نسبة التسليح الأدنى: الأكبر من 0.25√fc'/fy و1.4/fy - SBC 304 9.6.1.2، المطلوب بموجب 18.6.3.1
     * - نسبة التسليح القصوى (0.025) - SBC 304 18.6.3.1
     * - نسبة الضغط إلى الشد (As'/As ≥ 0.5 عند الدعامات)
     *
     * @param width عرض الكمرة (mm)
     * @param depth عمق الكمرة (mm)
     * @param fcu مقاومة الخرسانة للمكعب (MPa)
     * @param fy إجهاد خضوع الحديد (MPa)
     * @param totalLoad الحمل الكلي (kN/m)
     * @return زوج (تحذيرات، ملاحظات الكود)
     */
    fun checkSeismicRequirements(
        width: Double,
        depth: Double,
        fcu: Double,
        fy: Double,
        totalLoad: Double
    ): Pair<List<String>, List<String>> {
        val warnings = mutableListOf<String>()
        val codeNotes = mutableListOf<String>()

        codeNotes.add("SBC 304 18.6: seismic provisions for beams of special moment frames")

        // 18.6.2.1(b) and 18.6.3.1 are checked in SBCBeam.calculateFlexureReinforcement, which this page calls
        // with the same load combination. That is where the check belongs: it compares the ratio against the
        // steel actually provided, while this function runs before the flexure design and has no area to
        // compare. Their statements, and any warning they raise, reach this page through the flexure result.

        // App guidance, no code limit cited: the h/b line below is not a code requirement. What SBC 304
        // does state for beams of special moment frames is 18.6.2.1 (a) to (c), quoted in the note below.
        val depthWidthRatio = depth / width
        if (depthWidthRatio > 4.0) {
            warnings.add("h/b = ${"%.1f".format(depthWidthRatio)} > 4: app guidance, no code limit cited")
        }
        codeNotes.add("SBC 304 18.6.2.1: the dimensional limits for beams of special moment frames are (a) clear span ln at least 4d, (b) width bw at least the lesser of 0.3h and 250 mm, (c) projection of the beam width beyond the supporting column on each side not more than the lesser of c2 and 0.75c1. The h/b line above is app guidance, no code limit cited.")

        // SBC 304 18.6.3.2: مقاومة العزم الموجب عند وجه المفصل لا تقل عن نصف مقاومة العزم السالب
        codeNotes.add("SBC 304 18.6.3.1: Compression reinforcement required at plastic hinge zones")

        return warnings to codeNotes
    }

    /**
     * SBC 304 18.6.2.1 (a) and (c), for beams of special moment frames (18.6.1.1).
     * (a) clear span ln >= 4d, compared directly: the page's span field is the clear span ln, so there is no
     *     derivation between the input and the clause.
     * (c) projection of the beam width beyond the column width on each side, (bw - c2) / 2,
     *     not more than min(c2, 0.75 c1). c1 is the column dimension parallel to the beam, c2 the one
     *     perpendicular to it. The clause as read does not define the pairing; this is the one used.
     * A null c1 or c2 means the column is not entered: (c) is then reported as not run and contributes no pass.
     * (a) needs no column dimension, so it still runs. Substituting the beam width made the projection zero and
     * passed every beam.
     */
    fun checkSpecialMomentFrameDimensions(
        widthMm: Double,
        effectiveDepthMm: Double,
        spanMm: Double,
        supportC1Mm: Double?,
        supportC2Mm: Double?
    ): Pair<List<String>, List<String>> {
        val warnings = mutableListOf<String>()
        val notes = mutableListOf<String>()
        fun f(v: Double) = "%.1f".format(v)

        // (a) compares the clear span to 4d and takes no column dimension, so it runs first and on its own.
        val ln = spanMm
        val limitA = 4.0 * effectiveDepthMm
        val okA = ln >= limitA
        notes.add("SBC 304 18.6.2.1(a): ln = ${f(ln)} mm, 4d = ${f(limitA)} mm, " +
                if (okA) "ln >= 4d, satisfied" else "ln < 4d, not satisfied")
        if (!okA) warnings.add("SBC 304 18.6.2.1(a): ln = ${f(ln)} mm is less than 4d = ${f(limitA)} mm")

        // (c) is assessed against the column, and it is not assessed against a substituted dimension. Taking a
        // missing column as the beam width made the projection (bw - bw)/2 = 0 against a positive limit, so every
        // special moment frame beam passed 18.6.2.1(c) by construction - a pass that proved nothing about the
        // column the beam actually frames into. A missing dimension is reported as not run, with the reason, and
        // contributes no pass.
        val c1 = supportC1Mm
        val c2 = supportC2Mm
        if (c1 == null || c2 == null) {
            val which = listOfNotNull(
                if (c1 == null) "c1" else null,
                if (c2 == null) "c2" else null
            ).joinToString(" and ")
            notes.add("SBC 304 18.6.2.1: supporting column $which not entered - (c) not run for this beam")
            return warnings to notes
        }

        val projection = maxOf(0.0, (widthMm - c2) / 2.0)
        val limitC = minOf(c2, 0.75 * c1)
        val okC = projection <= limitC
        notes.add("SBC 304 18.6.2.1(c): projection (bw - c2) / 2 = (${f(widthMm)} - ${f(c2)}) / 2 = ${f(projection)} mm each side, " +
                "limit min(c2, 0.75 c1) = min(${f(c2)}, ${f(0.75 * c1)}) = ${f(limitC)} mm, " +
                if (okC) "satisfied" else "not satisfied")
        if (!okC) warnings.add("SBC 304 18.6.2.1(c): beam width projects ${f(projection)} mm each side beyond the column, limit min(c2, 0.75 c1) = ${f(limitC)} mm")
        return warnings to notes
    }

    /**
     * تصميم الكانات الزلزالية حسب SBC 304 18.6.4
     *
     * متطلبات مناطق الحصر الزلزالية (Confinement Zones):
     * - تباعد الكانات: الأقل من d/4 و6db لأصغر سيخ انحناء رئيسي و100 مم - SBC 304 §18.6.4.4
     * - كانات 135° مع امتداد 10×db - SBC 304 §25.7.3
     * - نسبة القص الأدنى: الأكبر من 0.062√fc'×bw/fy و0.35×bw/fy - SBC 304 9.6.3.3 والجدول 9.6.3.3
     * - طول منطقة الحصر: 2×h من وجه الدعامة
     *
     * @param shearResult نتيجة القص العادية
     * @param fcu مقاومة الخرسانة للمكعب (MPa)
     * @param fy إجهاد خضوع الحديد (MPa)
     * @param width عرض الكمرة (mm)
     * @param effectiveDepth العمق الفعال (mm)
     * @param designShear قوة القص التصميمية (kN)
     * @param smallestFlexuralBarDiaMm قطر أصغر سيخ انحناء رئيسي (mm) لحد 6db في 18.6.4.4(b)؛ صفر يعني غير معروف
     * @return ShearReinforcementResult مع متطلبات الحصر الزلزالي
     */
    fun designSeismicStirrups(
        shearResult: ShearReinforcementResult,
        fcu: Double,
        fy: Double,
        width: Double,
        effectiveDepth: Double,
        designShear: Double,
        smallestFlexuralBarDiaMm: Double = 0.0
    ): ShearReinforcementResult {
        val warnings = shearResult.warnings.toMutableList()
        val codeNotes = shearResult.codeNotes.toMutableList()
        val fcPrime = 0.8 * fcu

        codeNotes.add("SBC 304 18.6.4: Seismic Confinement Zone - Seismic Stirrup Design")

        // SBC 304 18.6.4.4: تباعد الكانات في منطقة الحصر هو الأقل من d/4 و6db لأصغر سيخ انحناء رئيسي
        // و150 mm، والتطبيق يستخدم 100 mm مكان الـ150. الحد في دالة واحدة تقرأها هذه الدالة ودالة القص
        // معاً، فلا يخرج رقم الصفحة عن رقم التصميم.
        val seismicSpacing = SBCBeam.hoopSpacingLimit(effectiveDepth, smallestFlexuralBarDiaMm)

        // SBC 304 9.6.3.3 مع الجدول 9.6.3.3: Av,min/s هو الأكبر من 0.062√fc'·bw/fy و0.35·bw/fy
        val Av_min_seismic = 0.062 * sqrt(fcPrime.coerceAtLeast(1.0)) * width / fy * 1000  // mm²/m

        // اختيار قطر الكانات الزلزالية (لا يقل عن 10 مم)
        val seismicStirrupDia = maxOf(shearResult.stirrupDiameter, 10.0)
        val seismicStirrupArea = 2 * PI * seismicStirrupDia * seismicStirrupDia / 4  // رجلين

        // التباعد الفعلي (آخر بين الحسابي والزلزالي)
        val requiredSpacing = if (shearResult.requiredShearReinforcement > 0) {
            seismicStirrupArea * 1000.0 / max(shearResult.requiredShearReinforcement, Av_min_seismic)
        } else {
            seismicSpacing
        }
        val finalSpacing = minOf(requiredSpacing, seismicSpacing).coerceAtLeast(50.0)

        // تحقق من طول منطقة الحصر
        // SBC 304 18.6.4.1(a): منطقة الحصر تمتد 2h من وجه الدعامة
        codeNotes.add("Confinement zone length: 2h = ${"%.0f".format(2 * (effectiveDepth + SBC_COVER_EXPOSED_WEATHER_DIA18_TO_50))}mm from support face")
        val barTermNote = if (smallestFlexuralBarDiaMm > 0.0) "6db=${"%.0f".format(6.0 * smallestFlexuralBarDiaMm)}" else "6db=n/a"
        codeNotes.add("Seismic stirrup: Ø${seismicStirrupDia.toInt()} @ ${finalSpacing.toInt()}mm c/c (limit ${"%.0f".format(seismicSpacing)}mm = least of d/4=${"%.0f".format(effectiveDepth / 4.0)} and $barTermNote; app cap 100 mm stands in for the 150 mm of 18.6.4.4(c))")
        // The code gives the hook as a 135° bend whose extension projects into the member interior. It states no
        // 10db extension, and the 21.5.3 this note used to cite is the strength-reduction chapter, which carries no
        // hook geometry. The requirement stays; the figure and the citation that were not the code's are gone.
        codeNotes.add("Hooks: 135° bend with the extension projecting into the member interior")

        if (finalSpacing < shearResult.stirrupSpacing) {
            codeNotes.add("Seismic spacing ${finalSpacing.toInt()}mm < normal spacing ${shearResult.stirrupSpacing.toInt()}mm (governed by seismic)")
        }

        val providedArea = seismicStirrupArea * 1000.0 / finalSpacing
        // The same silent floor as the beam engines: a spacing lifted to 50 mm can provide less steel than the design
        // requires, and this function returned the inner result's verdict without ever comparing the two. The floor stays;
        // the verdict now reads the shortfall and the warning says the section is too wide for the minimum spacing.
        val requiredAreaFinal = max(shearResult.requiredArea, Av_min_seismic)
        val spacingFloorBinds = requiredAreaFinal > 0.0 && providedArea < requiredAreaFinal - 1e-6
        if (spacingFloorBinds) {
            warnings.add(
                "Seismic stirrup spacing: the design needs ${String.format("%.0f", requiredAreaFinal)} mm2/m, closer than the " +
                    "50 mm minimum spacing allows with ${seismicStirrupDia.toInt()} mm two-legged stirrups. The adopted 50 mm " +
                    "provides ${String.format("%.0f", providedArea)} mm2/m, " +
                    "${String.format("%.0f", requiredAreaFinal - providedArea)} mm2/m short: use more legs, a larger stirrup or " +
                    "a wider web"
            )
        }
        return ShearReinforcementResult(
            concreteShearCapacity = shearResult.concreteShearCapacity,
            requiredArea = max(shearResult.requiredArea, Av_min_seismic),
            providedArea = providedArea,
            requiredShearReinforcement = max(shearResult.requiredShearReinforcement, Av_min_seismic),
            providedShearReinforcement = providedArea,
            stirrupDiameter = seismicStirrupDia,
            stirrupSpacing = finalSpacing,
            isSafe = shearResult.isSafe && !spacingFloorBinds,
            utilizationRatio = shearResult.utilizationRatio,
            warnings = warnings,
            codeNotes = codeNotes
        )
    }

    /**
     * فحص شرط العمود القوي والكمرة الضعيفة (Strong Column - Weak Beam)
     * حسب SBC 304 18.7.3.2 (المعادلة 18.7.3.2)
     *
     * ΣMnc ≥ (6/5) × ΣMnb
     * حيث:
     *   ΣMnc = مجموع عزوم الخضوع للأعمدة عند المفصل
     *   ΣMnb = مجموع عزوم الخضوع للكمرات عند المفصل
     *
     * @param columnSumMoment مجموع عزوم الخضوع للأعمدة (kN.m)
     * @param beamTopReinforcement مساحة تسليح الكمرة العلوية (mm²)
     * @param beamBottomReinforcement مساحة تسليح الكمرة السفلية (mm²)
     * @param effectiveDepth العمق الفعال للكمرة (mm)
     * @param fy إجهاد خضوع الحديد (MPa)
     * @return Triple(نسبة السلامة، هل آمن، ملاحظات)
     */
    fun checkStrongColumnWeakBeam(
        columnSumMoment: Double,
        beamTopReinforcement: Double,
        beamBottomReinforcement: Double,
        effectiveDepth: Double,
        fy: Double
    ): Triple<Double, Boolean, List<String>> {
        val notes = mutableListOf<String>()
        notes.add("SBC 304 18.7.3.2: Strong Column - Weak Beam Check")

        // حساب عزوم الخضوع للكمرات
        // Mnb = As × fy × (d - a/2) / φ
        // تقريبي: Mnb ≈ As × fy × 0.9 × d
        val MnTop = beamTopReinforcement * fy * 0.9 * effectiveDepth / 1e6  // kN.m
        val MnBottom = beamBottomReinforcement * fy * 0.9 * effectiveDepth / 1e6  // kN.m
        val sumMnb = MnTop + MnBottom  // kN.m

        // شرط SBC 304 18.7.3.2، المعادلة (18.7.3.2): ΣMnc ≥ (6/5) × ΣMnb
        val requiredColumnMoment = 1.2 * sumMnb  // (6/5) = 1.2
        val ratio = if (sumMnb > 0) columnSumMoment / requiredColumnMoment else 999.0
        val isSafe = ratio >= 1.0

        notes.add("ΣMnc = ${"%.1f".format(columnSumMoment)} kN.m")
        notes.add("ΣMnb = ${"%.1f".format(sumMnb)} kN.m (Top: ${"%.1f".format(MnTop)} + Bottom: ${"%.1f".format(MnBottom)})")
        notes.add("(6/5)×ΣMnb = ${"%.1f".format(requiredColumnMoment)} kN.m")
        notes.add("Ratio ΣMnc/[(6/5)×ΣMnb] = ${"%.2f".format(ratio)} ${if (isSafe) "≥ 1.0 ✓" else "< 1.0 ✗"}")

        // SBC 304 18.7.3.2: إضافة نسب التسليح عند المفصل
        val rhoSum = (beamTopReinforcement + beamBottomReinforcement) / (2 * 250.0 * effectiveDepth) // تقريبي
        notes.add("ρsum at joint face ≈ ${"%.4f".format(rhoSum)}")

        if (!isSafe) {
            notes.add("⚠ العمود لا يحقق شرط القوة - زِد مقطع العمود أو التسليح")
        }

        return Triple(ratio, isSafe, notes)
    }

    // ========================================================================
    //  فحص الانحراف المتقدم - SBC 304 مع معامل المناخ الحار
    // ========================================================================

    /**
     * فحص الانحراف المتقدم حسب SBC 304 مع تعديلات المناخ الحار
     *
     * الاختلاف الرئيسي عن ACI:
     * - معامل الانحراف طويل المدى ξ = 2.5 (للمناخ الحار الجاف)
     *   بدلاً من 2.0 (للرطوبة المتوسطة) حسب ACI 24.2.4.1
     *
     * يتبع نفس منهجية ACI 24.2.3.5 لحساب عزم القصور الفعال Ie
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
    private fun checkDeflectionSBC(
        span: Double,
        depth: Double,
        fcPrime: Double,
        serviceLoad: Double,
        serviceMoment: Double,
        beamWidth: Double,
        effectiveDepth: Double,
        astProvided: Double,
        beamType: BeamType
    ): DeflectionCheckResult {
        val deflectionWarnings = mutableListOf<String>()

        // معامل مرونة الخرسانة - SBC 304 §19.2.2.1 (= ACI 19.2.2.1)
        val Ec = EC_COEFFICIENT * sqrt(fcPrime.coerceAtLeast(1.0))  // MPa
        val Es = 200000.0  // MPa
        val n = Es / Ec

        // عزم القصور الذاتي للمقطع الكلي
        val Ig = beamWidth * depth.pow(3) / 12.0
        val yt = depth / 2.0

        // عزم التشقق - SBC 304 §19.2.3.1
        val fr = 0.62 * LAMBDA * sqrt(fcPrime.coerceAtLeast(1.0))  // MPa
        val Mcr = fr * Ig / yt  // N.mm
        val Ma = serviceMoment * 1e6  // N.mm

        // عزم القصور للمقطع المتشقق Icr
        val rho = if (effectiveDepth > 0 && beamWidth > 0) astProvided / (beamWidth * effectiveDepth) else 0.0
        val nRho = n * rho

        val xCr = if (nRho > 0) {
            effectiveDepth * (-nRho + sqrt(nRho * nRho + 2 * nRho))
        } else {
            effectiveDepth * 0.3
        }.coerceIn(0.1 * effectiveDepth, 0.6 * effectiveDepth)

        val Icr = beamWidth * xCr.pow(3) / 3.0 + n * astProvided * (effectiveDepth - xCr).pow(2)

        // عزم القصور الفعال Ie - SBC 304 (= ACI 24.2.3.5a)
        val mcRatio = if (Ma > 0) Mcr / Ma else 1.0
        val mcRatioCubed = mcRatio.pow(3).coerceAtMost(1.0)

        val Ie: Double = if (mcRatio >= 1.0) {
            Ig
        } else {
            minOf(mcRatioCubed * Ig + (1.0 - mcRatioCubed) * Icr, Ig)
        }

        // الانحراف الفوري
        val w = serviceLoad / 1000.0  // N/mm
        val L = span * 1000.0  // mm

        val alpha = when (beamType) {
            is BeamType.SimplySupported -> 5.0 / 384.0
            is BeamType.Fixed -> 1.0 / 384.0
            is BeamType.Cantilever -> 1.0 / 8.0
            is BeamType.Continuous -> 3.0 / 384.0
            is BeamType.MultiSupport -> 3.0 / 384.0
            is BeamType.Haunched -> 4.0 / 384.0
            is BeamType.Vierendeel -> 5.0 / 384.0
        }

        val immediateDeflection = alpha * w * L.pow(4) / (Ec * Ie)  // mm

        // === معامل الزيادة طويل المدى - SBC 304 (مع تعديل المناخ الحار) ===
        // ACI 24.2.4.1: λΔ = ξ / (1 + 50 × ρ')
        // SBC: ξ = 2.5 للمناخ الحار الجاف (المميز في المملكة العربية السعودية)
        // بدلاً من ξ = 2.0 للرطوبة المتوسطة
        val xi = SBC_LONG_TERM_MULTIPLIER  // 2.5 للمناخ الحار
        val rhoPrime = 0.0  // نسبة تسليح الضغط (محافظ)
        val longTermMultiplier = xi / (1.0 + 50.0 * rhoPrime)

        val longTermDeflection = immediateDeflection * (1.0 + longTermMultiplier)

        // حدود الانحراف - SBC 304 (= ACI 24.2.2)
        val allowableTotal = L / 240.0
        val ratio = longTermDeflection / allowableTotal

        val recommendation = when {
            ratio > 1.2 -> "زِد عمق الكمرة أو قلل نسبة التسليح - SBC 304 §24.2"
            ratio > 1.0 -> "الانحراف يتجاوز الحد المسموح - راجع SBC 304 §24.2"
            ratio > 0.8 -> "الانحراف قريب من الحد - SBC 304 §24.2"
            else -> "الانحراف مقبول حسب SBC 304 §24.2"
        }

        if (ratio > 1.0) {
            deflectionWarnings.add("⚠️ الانحراف يتجاوز حدود SBC 304 §24.2 (δ/δ_allow = ${"%.2f".format(ratio)})")
        }

        deflectionWarnings.add("SBC: معامل طويل المدى ξ = ${SBC_LONG_TERM_MULTIPLIER} (مناخ حار) بدلاً من 2.0 (ACI)")

        return DeflectionCheckResult(
            immediateDeflection = immediateDeflection,
            longTermDeflection = longTermDeflection,
            calculatedDeflection = longTermDeflection,
            allowableDeflection = allowableTotal,
            ratio = ratio,
            isSafe = ratio <= 1.0,
            message = "SBC 304 §24.2: δi=%.2fmm, δLT=%.2fmm (ξ=%.1f), δ_allow=%.2fmm".format(
                immediateDeflection, longTermDeflection, SBC_LONG_TERM_MULTIPLIER, allowableTotal
            ),
            recommendation = recommendation,
            warnings = deflectionWarnings
        )
    }

    // ========================================================================
    //  تباعد حديد الشد - SBC 304 البند 24.3.2 وجدول 24.3.2
    // ========================================================================

    /**
     * فحص تباعد حديد الشد حسب SBC 304 البند 24.3.2 وجدول 24.3.2.
     *
     * The code limits the spacing of the bonded reinforcement closest to the tension face, not a calculated crack
     * width: s <= the lesser of 380(280/fs) - 2.5cc and 300(280/fs), with fs from the unfactored moment (24.3.2.1)
     * or permitted as (2/3)fy, and cc the least distance from the surface of the reinforcement to that face, taken
     * here as the cover the section is drawn with.
     *
     * [isExterior] no longer selects a limit. Table 24.3.2 has one row for deformed bars, and the 0.25/0.30 mm
     * allowables and the 1.15/1.20 hot-climate multipliers this function used to apply are not in the document, so
     * they are gone rather than defaulted. The parameter stays because the callers name the environment.
     */
    fun checkCrackWidth(
        result: ReinforcementResult,
        fcPrime: Double,
        moment: Double,
        effectiveDepth: Double = 0.0,
        width: Double = 250.0,
        isExterior: Boolean = false,
        fy: Double = 0.0
    ): CrackWidthCheckResult {
        if (result.astProvided <= 0) {
            return CrackWidthCheckResult(
                notComputed = CrackWidthNotComputedReason.NO_PROVIDED_STEEL,
                codeReference = "SBC 304 24.3.2: no provided steel, so there is no bar spacing to limit",
                clause = CrackSpacing.SBC_24_3_2
            )
        }
        if (effectiveDepth <= 0.0) {
            return CrackWidthCheckResult(
                notComputed = CrackWidthNotComputedReason.NO_EFFECTIVE_DEPTH,
                codeReference = "SBC 304 24.3.2.1: no effective depth, so fs cannot be read from the moment",
                clause = CrackSpacing.SBC_24_3_2
            )
        }
        val fromMoment = moment > 0.0
        val fs = when {
            fromMoment -> CrackSpacing.fsFromServiceMomentMpa(moment, result.astProvided, effectiveDepth)
            fy > 0.0 -> CrackSpacing.fsPermittedTwoThirdsFyMpa(fy)
            else -> return CrackWidthCheckResult(
                notComputed = CrackWidthNotComputedReason.ZERO_SERVICE_MOMENT,
                codeReference = "SBC 304 24.3.2.1: no service moment and no fy, so fs cannot be read",
                clause = CrackSpacing.SBC_24_3_2
            )
        }
        val cover = SBC_COVER_EXPOSED_WEATHER_DIA18_TO_50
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
            clause = CrackSpacing.SBC_24_3_2,
            codeReference = "SBC 304 Table 24.3.2: s = ${"%.1f".format(provided)} mm against " +
                "${"%.1f".format(maxSpacing)} mm ($basis, cc = ${"%.0f".format(cover)} mm)"
        )
    }

    // ========================================================================
    //  فحص طول التثبيت - SBC 304 البند 25.4 (مع تعديلات الأسياك المجلفنة)
    // ========================================================================

    /**
     * فحص طول التثبيت حسب SBC 304 البند 25.4
     *
     * يتبع ACI 25.4.2 كما هو مطبق في SBCBeam.calculateDevelopmentLength:
     *
     * Ld = (fy × min(ψt × ψe, 1.7)) / (k × λ × √(fc')) × db
     *
     * The bars are uncoated, because this function has no coating input and both calls below pass
     * CoatingType.UNCOATED: psi_e = 1.0 and no coating factor is applied. The 1.1 that used to be multiplied in
     * here, and printed as "Galv: x1.1", was the galvanised factor applied to a bar the same function had just
     * declared uncoated. A coating selector is a separate row; until it exists there is nothing to apply.
     *
     * @param result نتيجة التسليح
     * @param fcPrime مقاومة الأسطوانة (MPa)
     * @param fy إجهاد الخضوع (MPa)
     * @return DevelopmentLengthCheckResult نتيجة فحص طول التثبيت
     */
    fun checkDevelopmentLength(
        result: ReinforcementResult,
        fcPrime: Double,
        fy: Double
    ): DevelopmentLengthCheckResult {
        // حساب طول التثبيت باستخدام SBCBeam (مستقل — يطبق SBC 304 §25.4 مع تحويل fcu→fc داخلياً)
        val ldBottom = baseBeam.calculateDevelopmentLength(
            barDiameter = result.barDiameter,
            fy = fy,
            fcu = fcPrime / 0.8,  // نمرر fcu لأن SBCBeam يحول داخلياً: fc = 0.8×fcu
            barLocation = BarLocation.BOTTOM,
            coating = CoatingType.UNCOATED
        )

        val ldTop = baseBeam.calculateDevelopmentLength(
            barDiameter = result.barDiameter,
            fy = fy,
            fcu = fcPrime / 0.8,  // SBCBeam يحول داخلياً — لا يفوض لـ ACIBeam
            barLocation = BarLocation.TOP,
            coating = CoatingType.UNCOATED
        )

        // Both bars are uncoated (see the KDoc): the longer of the two is the requirement, with no coating factor.
        val ldRequired = maxOf(ldBottom, ldTop)

        // 25.4.2 gives the required length. The comparison that makes it a check needs the embedment the bar actually
        // has at its support, and this page supplies no support width and no bar end position. Half the span stood in
        // for it; a span is not an embedment, and a supplied number that has nothing to do with where the bar ends is
        // the same lie as an invented one, only harder to see. So the row reports that it was not assessed.
        return DevelopmentLengthCheckResult(
            requiredLength = ldRequired,
            availableLength = 0.0,
            isSafe = false,
            codeReference = "SBC 304 25.4.2 (Ld_bot=${"%.0f".format(ldBottom)}mm, " +
                    "Ld_top=${"%.0f".format(ldTop)}mm, uncoated: no coating factor, " +
                    "Ld_req=${"%.0f".format(ldRequired)}mm): not assessed - this page supplies no available " +
                    "embedment at the support, so there is nothing to compare the required length with",
            assessed = false
        )
    }

    // ========================================================================
    //  حد أبعاد القص للكمرة العميقة - SBC 304 9.9.2.1
    // ========================================================================

    /**
     * SBC 304 9.9.2.1: "Deep beam dimensions shall be selected such that:
     * Vu <= φ0.83√f'c bw d". This is the right-hand side in kN, with φ the shear reduction factor of 21.2.
     */
    fun deepBeamShearCeilingKn(fcPrimeMpa: Double, widthMm: Double, effectiveDepthMm: Double): Double =
        PHI_SHEAR * 0.83 * sqrt(fcPrimeMpa.coerceAtLeast(1.0)) * widthMm * effectiveDepthMm / 1000.0

    // ========================================================================
    //  فحص عرض الجناح الفعال لكمرة تي - SBC 304 البند 6.3.2.1
    // ========================================================================

    /**
     * فحص العرض الفعال للجناح حسب SBC 304 البند 6.3.2.1
     *
     * bf لا يتجاوز:
     *   1. bw + 16 × hf (لكل جانب)
     *   2. bw + Ln/8 (لكل جانب)  -- وهنا يختلف عن بعض الأكواد الأخرى
     *   3. bw + سد البحر المجاور / 2
     *   4. المسافة المركزية بين الكمرات
     *
     * @param flangeWidth عرض الجناح الكلي (mm)
     * @param flangeThickness سمك الجناح (mm)
     * @param webWidth عرض الكورسة (mm)
     * @param span البحر (m)
     * @return زوج (العرض الفعال، ملاحظات الكود)
     */
    fun checkTBeamFlange(
        flangeWidth: Double,
        flangeThickness: Double,
        webWidth: Double,
        span: Double
    ): Pair<Double, List<String>> {
        val notes = mutableListOf<String>()
        notes.add("SBC 304 §6.3.2.1: Effective Flange Width Check")

        val Ln = span * 1000.0  // mm, clear span taken as the span

        // Table 6.3.2.1 gives the overhanging width each side of the web as the least of 8h, sw/2 and ln/8,
        // so the effective flange width is bw + 2 x that least - not bw plus one term. The old code took
        // bw + 16h and bw + ln/8 as if each were a whole width, and bw + ln/8 is half the table's ln/8 per side.
        val perSideEightH = 8.0 * flangeThickness
        val perSideLn = Ln / 8.0
        // sw is the clear distance to an adjacent web. This page designs one beam with one span and one set of
        // loads, so its model has no adjacent web and the sw/2 term has no value to apply - it is inapplicable
        // here, not skipped. It also cannot be recovered from the typed width: bf - bw reproduces bf exactly,
        // so the term could never bind. The two applicable terms of Table 6.3.2.1 are 8h and ln/8 per side.
        val perSide = minOf(perSideEightH, perSideLn)
        val bfTable = webWidth + 2.0 * perSide
        val effectiveBf = minOf(bfTable, flangeWidth)

        notes.add("Table 6.3.2.1 each side of web: least of 8h = ${perSideEightH.toInt()}mm and ln/8 = ${perSideLn.toInt()}mm = ${perSide.toInt()}mm")
        notes.add("Effective bf = bw + 2 x ${perSide.toInt()} = ${bfTable.toInt()}mm, against the available ${flangeWidth.toInt()}mm")
        notes.add("Effective bf = ${effectiveBf.toInt()}mm")

        if (effectiveBf < flangeWidth) {
            notes.add("⚠ Flange width ${flangeWidth.toInt()}mm clamped to the effective ${effectiveBf.toInt()}mm of Table 6.3.2.1")
        }

        // Table 6.3.2.1 has a one-side-of-web row as well, the least of 6h, sw/2 and ln/12, which applies to a beam
        // with the flange on one side only. This function is given a total flange width, a web width and a span and
        // nothing that says how many sides the flange is on, so it applies the each-side row and says so rather than
        // guessing which member the user is drawing.
        notes.add("Table 6.3.2.1 one side of web would be the least of 6h = ${(6.0 * flangeThickness).toInt()}mm, sw/2 and ln/12 = ${(Ln / 12.0).toInt()}mm; this page has no input for a flange on one side only, so the each-side row above is the one applied")

        // SBC 304 6.3.2.2: an isolated nonprestressed T-beam that uses its flange as compression area needs a
        // flange thickness of at least 0.5bw and an effective flange width of at most 4bw.
        notes.add("Flange thickness hf = ${flangeThickness.toInt()}mm against 0.5bw = ${(0.5 * webWidth).toInt()}mm of 6.3.2.2, effective bf = ${effectiveBf.toInt()}mm against 4bw = ${(4.0 * webWidth).toInt()}mm")

        return effectiveBf to notes
    }

    // ========================================================================
    //  فحص معايير الكمرة العميقة - SBC 304 البند 9.9.1.1
    // ========================================================================

    /**
     * فحص معايير الكمرة العميقة حسب SBC 304 9.9.1.1
     *
     * "الكمرات العميقة هي العناصر المحملة على وجه ومستندة على الوجه المقابل بحيث تنشأ عوارض ضغط، وتتحقق فيها (أ)
     * أو (ب): (أ) البحر الصافي لا يزيد عن أربعة أمثال العمق الكلي h، (ب) وجود أحمال مركزة داخل مسافة 2h من وجه
     * الركيزة". فالحد على العمق الكلي h وليس على العمق الفعال d، و"لا يزيد" تجعل القيمة 4.0 نفسها عميقة.
     * والشرط (ب) لا يمكن تقييمه هنا: الصفحة تأخذ أحمالاً موزعة فقط ولا مُدخل لموضع حمل مركز.
     *
     * @param span البحر الصافي (m)
     * @param totalDepth العمق الكلي (mm)
     * @param effectiveDepth العمق الفعال (mm) - ليس المقياس في 9.9.1.1، ويُطبع للتوضيح فقط
     * @return زوج (هل كمرة عميقة، ملاحظات الكود)
     */
    fun checkDeepBeamCriteria(
        span: Double,
        totalDepth: Double,
        effectiveDepth: Double
    ): Pair<Boolean, List<String>> {
        val notes = mutableListOf<String>()
        val Ln = span * 1000.0  // mm
        val limitH = 4.0 * totalDepth
        val ratioH = Ln / totalDepth

        notes.add("SBC 304 9.9.1.1(a): Deep beam when the clear span ln does not exceed four times the overall depth h")
        notes.add("Clear span Ln = ${"%.0f".format(Ln)}mm")
        notes.add("Total depth h = ${"%.0f".format(totalDepth)}mm, 4h = ${"%.0f".format(limitH)}mm")
        notes.add("Effective depth d = ${"%.0f".format(effectiveDepth)}mm - not the measure 9.9.1.1 uses; the limit compares the clear span to h")
        notes.add("Ln/h = ${"%.2f".format(ratioH)}")

        // "لا يزيد عن" - equality is on the deep side, so 4.0 exactly is a deep beam.
        val isDeepBeam = Ln <= limitH
        notes.add("Deep beam: Ln/h = ${"%.2f".format(ratioH)} ${if (isDeepBeam) "<= 4.0 ✓ (Deep Beam)" else "> 4.0 (Normal Beam)"}")
        notes.add("SBC 304 9.9.1.1(b): a concentrated load within 2h = ${"%.0f".format(2.0 * totalDepth)}mm of the support face also makes a beam deep. This page takes uniform loads only and has no concentrated-load position, so (b) is not run")

        if (isDeepBeam) {
            notes.add("SBC 304 9.9.1.3: strut-and-tie models in accordance with Chapter 23 are deemed to satisfy 9.9.1.2")
            notes.add("SBC 304 9.9.3.1(b): Min horizontal reinforcement = 0.0025 × bw × s2 (per face)")
            notes.add("SBC 304 9.9.3.1(a): Min vertical reinforcement = 0.0025 × bw × s (per face)")
        }

        return isDeepBeam to notes
    }

    // ========================================================================
    //  حساب معامل β1 - SBC 304 (= ACI 21.2.2.1)
    // ========================================================================

    /**
     * حساب معامل β1 حسب SBC 304 (= ACI 21.2.2.1)
     *
     * β1 = 0.85 لـ fc' ≤ 28 MPa
     * β1 ينخفض 0.05 لكل 7 MPa فوق 28 MPa
     * β1 لا يقل عن 0.65
     */
    fun calculateBeta1(fc: Double): Double {
        return when {
            fc <= 28.0 -> 0.85
            fc >= 55.0 -> 0.65
            else -> 0.85 - 0.05 * ((fc - 28.0) / 7.0)
        }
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
            designCode = DesignCode.SBC,
            elementLength = span,
            cover = SBC_COVER_EXPOSED_WEATHER_DIA18_TO_50
        )
    }

    // ========================================================================
    //  توليد بدائل التسليح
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

        for (dia in SBC_BAR_DIAMETERS) {
            if (dia == selectedDia) continue

            val area = PI * dia * dia / 4.0
            // Laid out by the width: SBC 304-CR 2018 25.2.1 and 25.2.2 (BeamBarLayout); no count cap.
            // More than one row moves the steel centroid, so d for this alternative is reduced by that shift.
            val numBars = ceil(astRequired / area - 1e-9).toInt().coerceAtLeast(2)
            val asProv = numBars * area
            val lay = BeamRowFit.layout(BeamBarLayout.Code.SBC_ACI, width, dia.toInt(), numBars, SBC_COVER_EXPOSED_WEATHER_DIA18_TO_50 + 10.0)
            if (!lay.ok) continue
            val dAlt = effectiveDepth - BeamRowFit.shiftMm(lay)

            // حساب السعة
            val aBlock = if (fcPrime > 0) asProv * fy / (0.85 * fcPrime * width) else 0.0
            val Mn = asProv * fy * (dAlt - aBlock / 2.0)
            val capacity = PHI_FLEXURE * Mn / 1e6  // kN.m
            val utilization = if (capacity > 0) designMoment / capacity else 2.0

            // التحقق من النسبة القصوى
            val beta1 = calculateBeta1(fcPrime)
            val rhoProv = asProv / (width * dAlt)
            val rhoMax = 0.85 * beta1 * (fcPrime / fy) * 0.375
            if (rhoProv > rhoMax) continue

            if (utilization in 0.5..1.0) {
                val utilizationPct = (utilization * 100).toInt()
                alternatives.add("${numBars}Ø${dia.toInt()} (${utilizationPct}%)")
            }
        }

        val notes = mutableListOf<String>()
        if (alternatives.size >= 1) {
            notes.add("SBC Economical: ${alternatives.first()}")
        }
        if (alternatives.size >= 2) {
            notes.add("SBC Safest: ${alternatives.last()}")
        }
        return notes
    }

    // ========================================================================
    //  توليد مخطط عزم الانحناء لجميع أنواع الكمرات
    // ========================================================================

    /**
     * توليد مخطط عزم الانحناء (Moment Diagram)
     *
     * @param beamType نوع الكمرة
     * @param load الحمل الكلي الموزع (kN/m)
     * @return قائمة أزواج (الموقع بالأمتار، العزم بـ kN.m)
     */
    fun generateMomentDiagram(beamType: BeamType, load: Double): List<Pair<Double, Double>> {
        val points = mutableListOf<Pair<Double, Double>>()
        val numPoints = 20

        when (beamType) {
            is BeamType.SimplySupported -> {
                val L = beamType.span
                for (i in 0..numPoints) {
                    val x = L * i / numPoints
                    val m = (load * L / 2.0) * x - (load * x * x / 2.0)
                    points.add(x to m)
                }
            }
            is BeamType.Fixed -> {
                val L = beamType.span
                for (i in 0..numPoints) {
                    val x = L * i / numPoints
                    val m = (load * L / 2.0) * x - (load * x * x / 2.0) - (load * L * L / 12.0)
                    points.add(x to m)
                }
            }
            is BeamType.Cantilever -> {
                val L = beamType.length
                for (i in 0..numPoints) {
                    val x = L * i / numPoints
                    val m = -load * (L - x) * (L - x) / 2.0
                    points.add(x to m)
                }
            }
            is BeamType.Continuous -> {
                val spans = beamType.spans
                if (spans.isNotEmpty()) {
                    val maxSpan = spans.maxOrNull() ?: 1.0
                    for (i in 0..numPoints) {
                        val x = maxSpan * i / numPoints
                        val m = if (x <= maxSpan / 2.0) {
                            (load * maxSpan / 2.0) * x - (load * x * x / 2.0) - load * maxSpan * maxSpan / 10.0 * (x / maxSpan)
                        } else {
                            (load * maxSpan / 2.0) * x - (load * x * x / 2.0) - load * maxSpan * maxSpan / 10.0 * ((maxSpan - x) / maxSpan)
                        }
                        points.add(x to m)
                    }
                }
            }
            is BeamType.MultiSupport -> {
                val totalLength = beamType.totalLength
                for (i in 0..numPoints) {
                    val x = totalLength * i / numPoints
                    val m = (load * totalLength / 2.0) * x - (load * x * x / 2.0) -
                        load * totalLength * totalLength / 10.0 * sin(PI * x / totalLength)
                    points.add(x to m)
                }
            }
            is BeamType.Haunched -> {
                val L = beamType.span
                for (i in 0..numPoints) {
                    val x = L * i / numPoints
                    val m = (load * L / 2.0) * x - (load * x * x / 2.0) - (load * L * L / 12.0)
                    points.add(x to m)
                }
            }
            is BeamType.Vierendeel -> {
                val L = beamType.span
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
     * @param beamType نوع الكمرة
     * @param load الحمل الكلي الموزع (kN/m)
     * @return قائمة أزواج (الموقع بالأمتار، القوة القصية بـ kN)
     */
    fun generateShearDiagram(beamType: BeamType, load: Double): List<Pair<Double, Double>> {
        val points = mutableListOf<Pair<Double, Double>>()
        val numPoints = 20

        when (beamType) {
            is BeamType.SimplySupported -> {
                val L = beamType.span
                for (i in 0..numPoints) {
                    val x = L * i / numPoints
                    val v = load * L / 2.0 - load * x
                    points.add(x to v)
                }
            }
            is BeamType.Fixed -> {
                val L = beamType.span
                for (i in 0..numPoints) {
                    val x = L * i / numPoints
                    val v = load * L / 2.0 - load * x
                    points.add(x to v)
                }
            }
            is BeamType.Cantilever -> {
                val L = beamType.length
                for (i in 0..numPoints) {
                    val x = L * i / numPoints
                    val v = load * (L - x)
                    points.add(x to v)
                }
            }
            is BeamType.Continuous -> {
                val spans = beamType.spans
                if (spans.isNotEmpty()) {
                    val maxSpan = spans.maxOrNull() ?: 1.0
                    for (i in 0..numPoints) {
                        val x = maxSpan * i / numPoints
                        val v = load * maxSpan * 0.6 - load * x
                        points.add(x to v)
                    }
                }
            }
            is BeamType.MultiSupport -> {
                val totalLength = beamType.totalLength
                for (i in 0..numPoints) {
                    val x = totalLength * i / numPoints
                    val v = load * totalLength * 0.6 - load * x
                    points.add(x to v)
                }
            }
            is BeamType.Haunched -> {
                val L = beamType.span
                for (i in 0..numPoints) {
                    val x = L * i / numPoints
                    val v = load * L / 2.0 - load * x
                    points.add(x to v)
                }
            }
            is BeamType.Vierendeel -> {
                val L = beamType.span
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