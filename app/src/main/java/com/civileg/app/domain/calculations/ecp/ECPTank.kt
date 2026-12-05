package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.Warn
import com.civileg.app.domain.calculations.warnEn

import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.calculations.base.TankDesign
import com.civileg.app.domain.calculations.base.TankResult
import com.civileg.app.domain.calculations.base.TankSafetyCheck
import com.civileg.app.domain.calculations.base.TankType
import com.civileg.app.domain.entities.CodeReference
import com.civileg.app.domain.entities.ReinforcementResult
import kotlin.math.*
import kotlin.collections.mutableListOf

/**
 * تصميم خزانات المياه حسب الكود المصري ECP 203
 * يغطي الخزانات المستطيلة والدائرية (أرضية، مرتفعة، تحت الأرض)
 */
class ECPTank : TankDesign {

    companion object {
        private const val GAMMA_C = 1.5       // معامل أمان الخرسانة
        private const val GAMMA_S = 1.15      // معامل أمان الحديد
        private const val GAMMA_W = 9.81      // وزن وحدة الحجم للماء kN/m³
        private const val CONCRETE_DENSITY = 25.0 // كثافة الخرسانة kN/m³
        private const val MIN_COVER = 50.0    // غطاء أدنى للمنشآت المائية mm
        private const val MIN_WALL_THICKNESS = 250.0 // the tank design notes: tw not less than 250 mm (rectangular)
        private const val MIN_BASE_THICKNESS = 250.0 // سمك أدنى للقاعدة mm
        // Rectangular tanks: ECP 203-2025 Eq 3-3: lateral liquid pressure in tanks, 1.60E is replaced by 1.40E.
        // (the tank design notes use 1.5; the 2025 code governs.)
        private const val LOAD_FACTOR_RECT = 1.4
        private const val MAX_CANTILEVER_WALL_H = 3.0 // m, the tank design notes
        // ECP 203-2025 6-5-2-2-1 (printed 6-61): the total vertical ratio is not less than 0.50% of the design section
        // Ac_req and not more than 4% of the actual section; vertical bars not less than 10 mm; vertical spacing not
        // more than 250 mm. Percentage floors in this file are taken on the gross concrete area b*t (the convention of
        // "apply the percentage floors to the actual concrete section Ac, not b x d").
        private const val MIN_TOTAL_VERTICAL_RATIO = 0.0050
        private const val MAX_TOTAL_VERTICAL_RATIO = 0.0400
        private const val MAX_VERTICAL_SPACING = 250.0
        // ECP 203-2025 Tables 4-14/4-15 (printed 4-74): service steel stress at which the crack limit state is met,
        // column for sections 3 and 4 (a water tank is section 3: Table 4-11, printed 4-68, item ج).
        // Each pair is [maximum bar diameter mm, service stress N/mm2]. The tables are steps on the MAXIMUM diameter:
        // a bar takes the highest stress whose maximum diameter still covers it. Nothing is printed between rows.
        // Table 4-15: ribbed steel, grades 350 and 420 share the stress column (only beta_cr differs).
        private val CRACK_STRESS_HG = arrayOf(
            doubleArrayOf(10.0, 220.0), doubleArrayOf(12.0, 200.0), doubleArrayOf(18.0, 180.0),
            doubleArrayOf(22.0, 160.0), doubleArrayOf(25.0, 140.0), doubleArrayOf(32.0, 120.0)
        )
        // Table 4-14: mild steel, grade 240 only.
        private val CRACK_STRESS_MILD = arrayOf(
            doubleArrayOf(16.0, 140.0), doubleArrayOf(20.0, 120.0), doubleArrayOf(32.0, 100.0)
        )

        /**
         * Allowable service steel stress, ECP 203-2025 Tables 4-14/4-15 (printed 4-74), sections 3 and 4.
         * 240 takes Table 4-14; 350 and 420 take Table 4-15. Any other grade, or a bar larger than the largest
         * printed step (32 mm), has no printed value: null, never a fallback row and never an interpolation.
         */
        internal fun allowableServiceStress(barDiameter: Double, fy: Double): Double? {
            val table = when (fy) {
                240.0 -> CRACK_STRESS_MILD
                350.0, 420.0 -> CRACK_STRESS_HG
                else -> return null
            }
            return table.firstOrNull { barDiameter <= it[0] }?.get(1)
        }

        private const val GAMMA_Q_WATER = 1.4 // ECP 203-2025 §3-2-1-1 Eq 3-3 note (printed 3-3): للسوائل المحصورة داخل عناصر محددة الأبعاد مثل الخزانات تُستبدل 1.60E بالقيمة 1.40E

        /** الحد الأدنى لتسليح قطاعات الشد — ECP 203-2025 printed 6-61: 0.80% صلب طري / 0.40% عالي المقاومة */
        internal fun minRhoTension(fy: Double): Double = if (fy <= 300.0) 0.008 else 0.004
    }

    override fun calculateTank(
        length: Double, width: Double, height: Double, waterDepth: Double,
        fcu: Double, fy: Double, type: TankType
    ): TankResult = calculateTank(length, width, height, waterDepth, fcu, fy, type, floorSupportConfirmed = false)

    /**
     * [floorSupportConfirmed]: the designer confirms the floor is a slab carried on all four wall lines (the tank design notes model).
     * The app has no input for it yet, so the interface entry point passes false and the base stays NOT ASSESSED.
     */
    fun calculateTank(
        length: Double,     // mm
        width: Double,      // mm
        height: Double,     // mm
        waterDepth: Double, // mm
        fcu: Double,
        fy: Double,
        type: TankType,
        floorSupportConfirmed: Boolean
    ): TankResult {
        InputGuard.positive("length", length)
        InputGuard.positive("width", width)
        InputGuard.positive("height", height)
        InputGuard.positive("waterDepth", waterDepth)
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)

        val warnList = mutableListOf<Warn>()
        val recommendations = mutableListOf<String>()
        val safetyChecks = mutableListOf<TankSafetyCheck>()
        val codeNotes = mutableListOf<String>()

        // تحويل إلى متر للنمذجة الإنشائية
        val L = length / 1000.0   // m
        val B = width / 1000.0    // m
        val H = height / 1000.0   // m
        val hW = waterDepth / 1000.0 // m

        // 1. حساب السعة
        val capacityM3 = L * B * hW

        // 2. Thickness
        val isCircular = type == TankType.CIRCULAR || type == TankType.CIRCULAR_GROUND ||
                type == TankType.CIRCULAR_ELEVATED || type == TankType.CIRCULAR_UNDERGROUND
        val wallThickness: Double
        val baseThickness: Double
        if (isCircular) {
            // circular: unchanged app rule (the design reference cover rectangular tanks only)
            wallThickness = max(H / 12.0 * 1000, 200.0).let { ceil(it / 25.0) * 25.0 }
            baseThickness = max(B / 10.0 * 1000, MIN_BASE_THICKNESS).let { ceil(it / 25.0) * 25.0 }
        } else {
            // the tank design notes, printed: cantilever wall tw = H/10, not less than 250 mm (h <= 3.0 m);
            // printed: floor slab tf = Ls/16, not less than 250 mm (Ls = shorter span).
            wallThickness = max(H / 10.0 * 1000, MIN_WALL_THICKNESS).let { ceil(it / 25.0) * 25.0 }
            baseThickness = max(min(L, B) / 16.0 * 1000, MIN_BASE_THICKNESS).let { ceil(it / 25.0) * 25.0 }
        }

        // 3. حساب الإجهادات الهيدروستاتيكية
        val maxPressure = GAMMA_W * hW // kN/m² عند القاعدة

        // 4. تصميم الجدران حسب النوع
        val isUnderground = type == TankType.RECTANGULAR_UNDERGROUND || type == TankType.CIRCULAR_UNDERGROUND

        if (!isCircular) {
            val hMax = max(H, hW)
            val inHeight = hMax <= MAX_CANTILEVER_WALL_H + 1e-9
            safetyChecks.add(TankSafetyCheck(
                "Cantilever Wall Scope (h <= 3.0 m)", hMax, MAX_CANTILEVER_WALL_H, "m", inHeight,
                "The app computes the open-top cantilever wall up to 3.0 m only. Above 3.0 m it does not compute a wall with a top support (no roof or top beam model is implemented), so the wall rows are not a code design",
                notAssessed = !inHeight
            ))
            val fyTabulated = betaCrTabulated(fy)
            safetyChecks.add(TankSafetyCheck(
                "Crack-Control Table Grade (fy 240/350/420)", fy, 420.0, "N/mm2", fyTabulated,
                "The app implements the crack-control tables (ECP 203-2025 Tables 4-14/4-15) for fy = 240, 350, 420 only and does not interpolate between grades; Section 3 needs fy <= 420. For other grades crack control is not computed",
                notAssessed = !fyTabulated
            ))
            val elevated = type == TankType.RECTANGULAR_ELEVATED
            safetyChecks.add(TankSafetyCheck(
                "Floor Model (floor on wall supports)", if (elevated) 1.0 else 0.0, 1.0, "-", elevated,
                "The app computes the floor only as a slab on wall supports. A floor on soil is not computed",
                notAssessed = !elevated
            ))
            if (elevated) safetyChecks.add(TankSafetyCheck(
                "Floor Support Confirmation", if (floorSupportConfirmed) 1.0 else 0.0, 1.0, "-", floorSupportConfirmed,
                "Floor design is not computed until the designer confirms on the tank page that the floor is a slab carried on all four wall lines with equal fixity both ways (square plan: alpha = beta = 0.5)",
                notAssessed = !floorSupportConfirmed
            ))
            codeNotes.add("Exposure: water-retaining tank = Section 3 (ECP 203-2025 Table 4-11 item ج); seawater/aggressive exposure (Section 4) is not modelled")
        } else {
            safetyChecks.add(TankSafetyCheck(
                "Circular Tank Method", 0.0, 1.0, "-", false,
                "NOT ASSESSED: circular wall/base model (hoop M = γh³/15, H/12 thickness) has no printed source; factor 1.40 (Eq 3-3) and min steel (printed 6-61) are applied",
                notAssessed = true
            ))
        }
        val wallDesignResult = if (isCircular) {
            designCircularWall(L, B, H, hW, fcu, fy, wallThickness, warnList, codeNotes)
        } else {
            designRectangularWall(L, B, H, hW, fcu, fy, wallThickness, warnList, codeNotes, safetyChecks)
        }

        // 5. تصميم القاعدة
        val baseDesignResult = designBase(
            L, B, H, hW, fcu, fy, baseThickness, wallThickness,
            isCircular, isUnderground, type != TankType.RECTANGULAR_ELEVATED,
            warnList, codeNotes, safetyChecks
        )

        // 6. حساب الكميات
        val wallThicknessM = wallThickness / 1000.0
        val baseThicknessM = baseThickness / 1000.0
        val wallArea = if (isCircular) {
            val radius = min(L, B) / 2.0
            2 * PI * radius * H * wallThicknessM
        } else {
            2 * (L + B) * H * wallThicknessM
        }
        val baseArea = L * B * baseThicknessM
        val concreteVolume = wallArea + baseArea // m³
        val steelWeightKgPerM3 = 120.0 // app estimate (kg/m³)
        val steelWeight = concreteVolume * steelWeightKgPerM3 // kg
        val cost = 0.0  // not priced: no verified unit rates; a cost exists only from user-entered prices

        // 7. فحص السلامة (computed after the uplift check below): isSafe = no supported check failed; scope gaps are notAssessed checks

        // 8. التحقق من الرفع للخزانات تحت الأرض
        var upliftFS = 0.0
        if (isUnderground) {
            val tankWeight = concreteVolume * CONCRETE_DENSITY
            val upliftForce = L * B * H * GAMMA_W
            upliftFS = tankWeight / upliftForce
            // Computed forces stay informational: the 1.25 acceptance limit has no printed source, so no pass/fail is claimed.
            safetyChecks.add(TankSafetyCheck(
                "Uplift Safety Factor (informational)", upliftFS, 1.25, "-",
                false, "NOT ASSESSED: weight/buoyancy ratio is computed (groundwater at the surface assumed); the 1.25 acceptance limit is an app value, not a code value",
                notAssessed = true
            ))
        }

        val isSafe = safetyChecks.none { !it.isSafe && !it.notAssessed }

        // 9. التوصيات
        recommendations.add("استخدام SBR أو Water-stop في المفاصل الإنشائية")
        if (isCircular) recommendations.add("الغطاء المستخدم 50mm (قيمة التطبيق للخزانات الدائرية، غير مرجعية)")
        else recommendations.add("الغطاء الأدنى ${coverSection3(fcu).toInt()}mm (ECP 203-2025 جدول 4-13، القسم 3)")
        recommendations.add("معالجة بمياه نظيفة لمدة 7 أيام على الأقل")
        recommendations.add("اختبار التسريب قبل الردم (للخزانات تحت الأرض)")
        if (isUnderground) recommendations.add("توفير طبقة ردم نظيفة حول الخزان")
        if (wallThickness > 350) recommendations.add("اعتبار استخدام سائل إضافي بلاستيكي (Superplasticizer) للقذف")

        return TankResult(
            wallThickness = wallThickness,
            baseThickness = baseThickness,
            wallReinforcement = wallDesignResult,
            baseReinforcement = baseDesignResult,
            capacityM3 = capacityM3,
            concreteVolume = concreteVolume,
            steelWeight = steelWeight,
            cost = cost,
            isSafe = isSafe,
            pressure = maxPressure,
            maxMomentWall = if (isCircular) GAMMA_W * hW * hW * hW / 15.0 else GAMMA_W * hW * hW * hW / 6.0,
            maxMomentBase = if (!isCircular) {
                val ls = min(L, B); val rr = max(L, B) / ls
                val al = if (rr >= 2.0) 1.0 else rr.pow(4) / (1.0 + rr.pow(4))
                val sup = GAMMA_W * hW * hW * hW / 6.0
                max(sup, al * (baseThickness / 1000.0 * CONCRETE_DENSITY + GAMMA_W * hW) * ls * ls / 8.0 - sup)
            } else { val baseSelfWeight = baseThickness / 1000.0 * CONCRETE_DENSITY; val waterPressureOnBase = GAMMA_W * hW; val totalPressure = waterPressureOnBase + baseSelfWeight; val projection = if (isCircular) min(L, B) / 2.0 else min(L, B) / 2.0 - wallThickness / 2000.0; totalPressure * projection * projection / 2.0 },
            maxShearWall = GAMMA_W * hW * hW / 2.0,
            factorOfSafetyUplift = upliftFS,
            structuralSystem = when(type) {
                TankType.RECTANGULAR_GROUND -> "Ground Rectangular - Cantilever Wall Analysis"
                TankType.CIRCULAR_GROUND -> "Ground Circular - Hoop Tension Analysis"
                TankType.RECTANGULAR_ELEVATED -> "Elevated Rectangular - Cantilever Wall"
                TankType.CIRCULAR_ELEVATED -> "Elevated Circular - Hoop Tension"
                TankType.RECTANGULAR_UNDERGROUND -> "Underground Rectangular - Soil + Hydrostatic"
                TankType.CIRCULAR_UNDERGROUND -> "Underground Circular - Soil + Hydrostatic"
                TankType.RECTANGULAR -> "Rectangular Tank - Cantilever Method"
                TankType.CIRCULAR -> "Circular Tank - Hoop Tension Method"
            },
            recommendations = recommendations,
            safetyChecks = safetyChecks,
            warnings = warnList.map { it.display }, warningsEn = warnList.map { it.en },
            coverMm = if (isCircular) MIN_COVER else coverSection3(fcu)
        )
    }

    /**
     * Rectangular wall: cantilever strip fixed at the base, triangular water load (the tank design notes, printed,
     * h <= 3.0 m; the open-top tank has no roof beam, so the notes' two-way / one-way-vertical walls (which need a top support)
     * are not modelled and a warning is raised above 3.0 m).
     * Working M = gamma_w*h^3/6, shear V = gamma_w*h^2/2, Mu = 1.4 M (ECP 203-2025 Eq 3-3).
     * Steel: As = Mu/(betaCr*fy/gamma_s*z) (notes; betaCr = ECP 203-2025 Tables 4-14/4-15), min rho per ECP 203-2025.
     * Horizontal steel: the same minimum, each face (ECP 203-2025, per face and per direction).
     */
    private fun designRectangularWall(
        L: Double, B: Double, H: Double, hW: Double,
        fcu: Double, fy: Double, wallThickness: Double,
        warnList: MutableList<Warn>, codeNotes: MutableList<String>,
        safetyChecks: MutableList<TankSafetyCheck>
    ): ReinforcementResult {
        val b = 1000.0
        val cover = coverSection3(fcu)
        val maxMoment = GAMMA_W * hW * hW * hW / 6.0      // kN.m/m working
        val maxShear = GAMMA_W * hW * hW / 2.0            // kN/m working
        val Mu = maxMoment * LOAD_FACTOR_RECT
        val verticalMin = governingVerticalRatio(fy, fcu, wallThickness)
        if (rhoMinTable614(fy, fcu) == null) codeNotes.add(
            "ECP 203-2025 Table 6-14 (printed 6-62) has no column for fy = ${fy.toInt()} (240, or >= 350 only): the tension-side ratio is not taken from the table and nothing is interpolated between columns"
        )
        val des = designWaterFlexure(Mu * 1e6, fcu, fy, wallThickness, cover, verticalMin, MAX_VERTICAL_SPACING)
        val d = des.d
        val K_bal = ECP2025FlexureLimits.kMax(fy)   // ECP 203-2025 Table 4-1
        if (des.K > K_bal) warnList += Warn("المقطع مفرط التسليح - يُنصح بزيادة سمك الجدار", "Section is over-reinforced - increase wall thickness")
        if (!betaCrTabulated(fy)) warnList += Warn("fy = ${fy.toInt()} ليس في جداول βcr (240/350/420): التسليح استرشادي (بدون ضبط الشروخ) ولا يُعتمد", "fy = ${fy.toInt()} is not in the beta_cr tables (240/350/420): reinforcement is indicative (no crack control) and not for approval")
        codeNotes.add(minSteelNote("الحد الأدنى للتسليح الرأسي للجدار", verticalMin) +
            if (des.minGoverned) " — governs the design (the other floor is 5Φ12/m, the tank design notes)" else " — flexure governs the design")

        val barDiameter = des.dia
        val spacing = des.spacing
        val asRequired = des.asRequired
        val asProvided = des.asProvided
        val barsPerMeter = ceil(1000.0 / spacing).toInt()

        // Horizontal steel, each face. Two printed rules bear on it and the greater governs:
        //  - ECP 203-2025 6-5-2-2-2 (printed 6-62): the TOTAL horizontal ratio, 0.30% for fy = 240 and 0.25% for
        //    fy >= 350, of the concrete area, so each of the two faces carries half;
        //  - ECP 203-2025 4-3-2-7 item هـ-١ (printed 4-75): the thickness band, per face and per direction.
        // 6-5-2-2-2 also prints the bar diameter (not less than 0.25 of the vertical bar, not less than 8 mm) and the
        // spacing (not more than min(15 x the vertical bar, 200 mm)); selectHorizontalBars applies both.
        // 6-5-2-2-2 prints a ratio for fy = 240 and for fy >= 350 only, so a grade between them takes the band alone.
        val horizontalTotalRatio = when {
            fy == 240.0 -> 0.0030
            fy >= 350.0 -> 0.0025
            else -> null
        }
        val horizontalRules = mutableListOf(
            MinSteelRule(rhoMinSection3(wallThickness), "ECP 203-2025 4-3-2-7 هـ-١ (printed 4-75), per face and per direction")
        )
        horizontalTotalRatio?.let {
            horizontalRules += MinSteelRule(it / 2.0, "ECP 203-2025 6-5-2-2-2 total ${"%.2f".format(it * 100)}% (printed 6-62), half per face")
        }
        val horizontalRule = horizontalRules.maxByOrNull { it.ratio }!!
        val asHorizontal = max(horizontalRule.ratio * b * wallThickness, 5.0 * PI * 10.0 * 10.0 / 4.0)  // >= 5Φ10/m secondary steel (the tank design notes)
        val hSelection = selectHorizontalBars(asHorizontal, barDiameter)
        val hBarDia = hSelection.dia
        val hSpacing = hSelection.spacing
        val hBarsPerMeter = ceil(1000.0 / hSpacing).toInt()
        codeNotes.add("التسليح الأفقي (لكل وجه): ρ = ${"%.3f".format(horizontalRule.ratio * 100)}%·b·t — ${horizontalRule.source} governs" +
            horizontalRules.filter { it.ratio < horizontalRule.ratio - 1e-12 }
                .joinToString("") { "; ${"%.3f".format(it.ratio * 100)}% (${it.source})" })

        val qcu = 0.16 * sqrt(fcu / GAMMA_C)  // ECP 203-2025 Eq 4-29 (printed 4-19)
        val vuWall = maxShear * LOAD_FACTOR_RECT
        val concreteShearCapacity = qcu * b * d / 1000.0
        val shearCheck = vuWall <= concreteShearCapacity
        safetyChecks.add(TankSafetyCheck(
            "Wall Shear Capacity", vuWall, concreteShearCapacity, "kN/m",
            shearCheck, "ECP 203-2025 Eq 4-29 (printed 4-19): Vu = 1.4·γw·h²/2 vs Vc = 0.16·√(fcu/γc)·b·d"
        ))

        // Crack control by service steel stress limit, ECP 203-2025 Tables 4-14/4-15 (printed 4-74), unfactored moment
        val fsService = maxMoment * 1e6 / (asProvided * des.lever)
        val fsAllowable = allowableServiceStress(barDiameter, fy)
        // Assessed only inside the stack's sourced scope: tabulated grade (fy 240/350/420) and wall height <= 3.0 m;
        // outside it the row is shown but NOT ASSESSED (not a strength failure).
        val crackAssessed = fsAllowable != null && betaCrTabulated(fy) && max(H, hW) <= MAX_CANTILEVER_WALL_H + 1e-9
        val crackSafe = (fsAllowable != null && fsService <= fsAllowable) || !crackAssessed
        if (crackAssessed) {
            safetyChecks.add(TankSafetyCheck(
                "Service Steel Stress (Crack)", fsService, fsAllowable!!, "MPa",
                fsService <= fsAllowable, "ECP 203-2025 Tables 4-14 (grade 240) and 4-15 (grades 350, 420), printed 4-74: service stress limit by maximum bar diameter, sections 3 and 4 (water tank: Table 4-11, printed 4-68)"
            ))
        } else {
            // No number pair without a verdict: the row carries no fs/limit pair (NaN, which the PDF table prints as a dash) and the
            // computed fs and limit go to the calculation notes with the reason the comparison is not a code verdict.
            val why = if (fsAllowable == null && betaCrTabulated(fy)) {
                "a ${barDiameter.toInt()} mm bar is larger than the largest step printed in Tables 4-14/4-15 (printed 4-74), 32 mm"
            } else if (!betaCrTabulated(fy)) {
                "fy = ${fy.toInt()} is not a grade ECP 203-2025 Tables 4-14/4-15 (printed 4-74) give crack-control values for (240, 350, 420 only), so the bars were sized with beta_cr = 1.0 (approximation)"
            } else {
                "the wall is above 3.0 m, the height the cantilever wall model is implemented for"
            }
            safetyChecks.add(TankSafetyCheck(
                "Service Steel Stress (Crack)", Double.NaN, Double.NaN, "MPa", false,
                "Crack control is not computed: $why. The service steel stress is given in the calculation notes, not as a comparison",
                notAssessed = true
            ))
            codeNotes.add(String.format("Service steel stress (indicative, not compared with a limit): fs = %.2f MPa; %s", fsService, why))
        }

        val rho = asProvided / (b * wallThickness)
        safetyChecks.add(TankSafetyCheck(
            "Wall Reinforcement Ratio", rho * 100.0, des.rhoMin * 100.0, "%",
            rho >= des.rhoMin - 1e-9,
            "ECP 203-2025: ρmin = ${"%.3f".format(des.rhoMin * 100)}% of b·t per face — ${verticalMin.source} governs; the other printed rules are 4-3-2-7 هـ-١ (printed 4-75) and Table 6-14 (printed 6-62)"
        ))
        val totalRatioProvided = 2.0 * asProvided / (b * wallThickness)
        if (totalRatioProvided > MAX_TOTAL_VERTICAL_RATIO + 1e-12) {
            warnList += Warn(
                "نسبة التسليح الرأسي الكلية ${"%.2f".format(totalRatioProvided * 100)}% تتجاوز الحد الأقصى 4% (ECP 203-2025 6-5-2-2-1، صفحة 6-61)",
                "Total vertical ratio ${"%.2f".format(totalRatioProvided * 100)}% exceeds the 4% cap of ECP 203-2025 6-5-2-2-1 (printed 6-61)"
            )
        }

        codeNotes.add(CodeReference.ECP.TANK_HYDROSTATIC)
        codeNotes.add("Wall: cantilever, M = γw·h³/6, Mu = 1.4·M (the tank design notes; factor ECP 203-2025 Eq 3-3)")
        codeNotes.add("As = Mu/(βcr·fy/γs·z), βcr = ${"%.2f".format(des.beta)} (ECP 203-2025 Table 4-14/4-15); cover ${cover.toInt()} mm (Table 4-13)")
        codeNotes.add("Vertical (tension face; bars not less than 10 mm and spacing not more than 250 mm, ECP 203-2025 6-5-2-2-1 printed 6-61): ${barsPerMeter}Ø${barDiameter.toInt()} @ ${spacing.toInt()}mm")
        codeNotes.add("Horizontal (each face, ρ·b·t): ${hBarsPerMeter}Ø${hBarDia.toInt()} @ ${hSpacing.toInt()}mm")

        return ReinforcementResult(
            astRequired = asRequired,
            astProvided = asProvided,
            barDiameter = barDiameter,
            numberOfBars = barsPerMeter,
            tiesDiameter = hBarDia,
            tiesSpacing = hSpacing,
            isSafe = shearCheck && crackSafe && rho >= des.rhoMin - 1e-9,
            utilizationRatio = asRequired / asProvided,
            spacing = spacing,
            warnings = warnList.map { it.display },
            codeNotes = codeNotes,
            description = "V: ${barsPerMeter}Ø${barDiameter.toInt()}@${spacing.toInt()}mm, H: ${hBarsPerMeter}Ø${hBarDia.toInt()}@${hSpacing.toInt()}mm"
        )
    }

    /**
     * تصميم جدار دائري بطريقة شد الحلقة (Hoop Tension)
     * T = γw × h × R عند كل ارتفاع h
     * أقصى شد عند القاعدة: T_max = γw × H × R
     */
    private fun designCircularWall(
        L: Double, B: Double, H: Double, hW: Double,
        fcu: Double, fy: Double, wallThickness: Double,
        warnList: MutableList<Warn>, codeNotes: MutableList<String>
    ): ReinforcementResult {
        val radius = min(L, B) / 2.0
        val d = wallThickness - MIN_COVER - 8.0
        val b = 1000.0 // 1m strip

        // أقصى إجهاد شد حلقي عند القاعدة
        // T = γw × H × R (kN/m)
        val maxHoopTension = GAMMA_W * hW * radius

        // أقصى عزم انحناء رأسي للجدار الدائري المثبت من أسفله
        // M = γw·h³/15: literature coefficient for fixed-base cylindrical walls (Timoshenko shell solution), not a code value
        val maxMoment = GAMMA_W * hW * hW * hW / 15.0

        // تصميم التسليح الحلقي
        val fs = fy / GAMMA_S
        // شد حلقي تصميمي: T × γQ = 1.40 (ECP 203-2025 Eq 3-3 note, printed 3-3 — سوائل محصورة/خزانات)
        var asHoopRequired = maxHoopTension * GAMMA_Q_WATER * 1000.0 / fs // mm²/m

        // تصميم التسليح العمودي (للانحناء) - K-method حسب ECP 203
        val Mu_Nmm = maxMoment * GAMMA_Q_WATER * 1e6
        // K-method حسب ECP 203
        val K = Mu_Nmm / (fcu * b * d * d)
        val leverArm = if (0.25 - K / 0.893 > 0) {
            d * (0.5 + sqrt(0.25 - K / 0.893))
        } else {
            d * 0.7
        }
        var asVerticalRequired = Mu_Nmm / (fs * leverArm)

        // الحد الأدنى
        val rhoMin = minRhoTension(fy)
        val asMin = rhoMin * b * wallThickness
        asHoopRequired = max(asHoopRequired, asMin)
        asVerticalRequired = max(asVerticalRequired, asMin * 0.6)

        // اختيار الأسياخ الحلقية
        val (hoopBarDia, hoopSpacing) = selectBarsSafeECP(asHoopRequired)
        val hoopBarArea = PI * hoopBarDia * hoopBarDia / 4
        val hoopBarsPerMeter = ceil(1000.0 / hoopSpacing).toInt()
        val asHoopProvided = (1000.0 / hoopSpacing) * hoopBarArea

        // اختيار الأسياخ العمودية
        val (vertBarDia, vertSpacing) = selectBarsSafeECP(asVerticalRequired)
        val vertBarArea = PI * vertBarDia * vertBarDia / 4
        val vertBarsPerMeter = ceil(1000.0 / vertSpacing).toInt()

        // إجهاد تشغيل الحديد الحلقي (شد خدمة غير مضروب في معاملات) — التحكم في التشرخ Table 4-15 (printed 4-74)
        val steelStress = maxHoopTension * 1000.0 / asHoopProvided // (kN/m -> N/m) / (mm²/m) = MPa
        val fsAllowable = allowableServiceStress(hoopBarDia, fy)
        // No printed limit (grade other than 240/350/420, or a bar above 32 mm): no verdict is claimed, so isSafe stays false
        // and the stress is reported in the notes without a comparison.
        val isCrackSafe = fsAllowable != null && steelStress <= fsAllowable
        if (fsAllowable == null) codeNotes.add(String.format("Hoop service steel stress = %.2f MPa (not compared with a limit: ECP 203-2025 Tables 4-14/4-15, printed 4-74, give limits for fy = 240, 350, 420 only and bars up to 32 mm; fy = %d, hoop bar %d mm)", steelStress, fy.toInt(), hoopBarDia.toInt()))

        codeNotes.add(CodeReference.ECP.TANK_HYDROSTATIC)
        codeNotes.add("ECP 203-2025: hoop tension, loads per §3-2-1-1 Eq 3-3 note (printed 3-3); min steel printed 6-61; crack per Table 4-15 (printed 4-74)")
        codeNotes.add("Max Hoop Tension T = γw×H×R = ${String.format("%.1f", maxHoopTension)} kN/m")
        codeNotes.add("Hoop: ${hoopBarsPerMeter}Ø${hoopBarDia.toInt()} @ ${hoopSpacing.toInt()}mm")
        codeNotes.add("Vertical: ${vertBarsPerMeter}Ø${vertBarDia.toInt()} @ ${vertSpacing.toInt()}mm")

        if (!isCrackSafe) {
            warnList += Warn("التسليح الحلقي الموجود أقل من المطلوب - راجع الاختيار", "Provided hoop reinforcement is less than required - review the selection")
        }

        return ReinforcementResult(
            astRequired = asHoopRequired,
            astProvided = asHoopProvided,
            barDiameter = hoopBarDia,
            numberOfBars = hoopBarsPerMeter,
            tiesDiameter = vertBarDia,
            tiesSpacing = vertSpacing,
            isSafe = isCrackSafe,
            utilizationRatio = asHoopRequired / asHoopProvided,
            spacing = hoopSpacing,
            warnings = warnList.map { it.display },
            codeNotes = codeNotes,
            description = "Hoop: ${hoopBarsPerMeter}Ø${hoopBarDia.toInt()}@${hoopSpacing.toInt()}mm, Vert: ${vertBarsPerMeter}Ø${vertBarDia.toInt()}@${vertSpacing.toInt()}mm"
        )
    }

    /**
     * تصميم قاعدة الخزان
     * للقواعد المستطيلة: تصميم كبلاطة باتجاه واحد (ناتئ من الوجه الداخلي للجدار)
     * للقواعد الدائرية: تصميم كبلاطة دائرية
     */
    private fun designBase(
        L: Double, B: Double, H: Double, hW: Double,
        fcu: Double, fy: Double, baseThickness: Double, wallThickness: Double,
        isCircular: Boolean, isUnderground: Boolean, slabOnGround: Boolean,
        warnList: MutableList<Warn>, codeNotes: MutableList<String>,
        safetyChecks: MutableList<TankSafetyCheck>
    ): ReinforcementResult {
        val b = 1000.0
        if (!isCircular) return designRectBase(L, B, hW, fcu, fy, baseThickness, wallThickness, slabOnGround, warnList, codeNotes)
        val d = baseThickness - MIN_COVER - 8.0

        // حمولة القاعدة: وزن الماء + الوزن الذاتي، كناتئ من وجه الجدار (نموذج محافظ؛ قاعدة الخزان الأرضي على التربة
        // لا تتعرض فعليًا لعزم بهذا الحجم). ملاحظة: حمولة التربة والمياه الجوفية للخزانات تحت الأرض غير مضافة (isUnderground
        // لا يغيّر حمولة القاعدة في هذا النموذج).
        val baseSelfWeight = baseThickness / 1000.0 * CONCRETE_DENSITY
        val waterPressureOnBase = GAMMA_W * hW
        val totalPressure = waterPressureOnBase + baseSelfWeight

        // العزم التصميمي: ناتئ من الوجه الداخلي للجدار
        //projection length (from wall face to center of base)
        val projection = if (isCircular) {
            min(L, B) / 2.0
        } else {
            min(L, B) / 2.0 - wallThickness / 2000.0
        }
        val maxMomentBase = totalPressure * projection * projection / 2.0

        // تصميم الانحناء بطريقة K حسب ECP 203 البند 4-2-2-1
        val fs = fy / GAMMA_S
        val Mu_Nmm = maxMomentBase * GAMMA_Q_WATER * 1e6 // ECP 203-2025 Eq 3-3 note (printed 3-3): 1.40 for tanks

        // K-method حسب ECP 203 البند 4-2-2-1
        val K = Mu_Nmm / (fcu * b * d * d)
        val leverArm = if (0.25 - K / 0.893 > 0) {
            d * (0.5 + sqrt(0.25 - K / 0.893))
        } else {
            d * 0.7
        }

        var asRequired = Mu_Nmm / (fs * leverArm)
        val asMin = minRhoTension(fy) * b * baseThickness  // ECP 203-2025 printed 6-61, gross area (same rule as the wall)
        if (asRequired < asMin) {
            asRequired = asMin
            codeNotes.add("تم تطبيق التسليح الأدنى للقاعدة (ECP 203-2025 printed 6-61)")
        }

        // اختيار التسليح
        val (barDiameter, spacing) = selectBarsSafeECP(asRequired)
        val barArea = PI * barDiameter * barDiameter / 4
        val barsPerMeter = ceil(1000.0 / spacing).toInt()
        val asProvided = (1000.0 / spacing) * barArea

        // فحص القص في اتجاه واحد للقاعدة عند مسافة d من وجه الحائط —
        // نفس معادلة قص البلاطات بالكود (Eq 4-29, printed 4-19): qsu = 0.16*sqrt(fcu/gamma_c)
        val shearArm = (projection - d / 1000.0).coerceAtLeast(0.0)
        val baseVu = totalPressure * shearArm  // kN/m
        val qsu = 0.16 * sqrt(fcu / GAMMA_C)   // MPa
        val baseVc = qsu * 1000.0 * d / 1000.0 // kN/m (b = 1000 mm)
        val baseShearSafe = baseVu <= baseVc
        safetyChecks.add(TankSafetyCheck(
            "Base One-Way Shear", baseVu, baseVc, "kN/m",
            baseShearSafe, "ECP 203-2025 Eq 4-29 (printed 4-19): qsu = 0.16*sqrt(fcu/gamma_c) at d from wall face"
        ))
        if (!baseShearSafe) warnEn(warnList, "ECP 203: Base one-way shear FAILED — increase base thickness")

        codeNotes.add("Base: ${barsPerMeter}Ø${barDiameter.toInt()} @ ${spacing.toInt()}mm (each way)")

        return ReinforcementResult(
            astRequired = asRequired,
            astProvided = asProvided,
            barDiameter = barDiameter,
            numberOfBars = barsPerMeter,
            tiesDiameter = barDiameter, // same both ways
            tiesSpacing = spacing,
            isSafe = asProvided >= asRequired - 1e-6 && baseShearSafe,
            utilizationRatio = asRequired / asProvided,
            spacing = spacing,
            warnings = warnList.map { it.display },
            codeNotes = codeNotes,
            description = "${barsPerMeter}Ø${barDiameter.toInt()} @ ${spacing.toInt()}mm (each way)"
        )
    }


    /** ECP 203-2025 Table 4-13: min cover, Section 3 walls/slabs: 30 mm (fcu <= 25), 25 mm (fcu > 25). */
    internal fun coverSection3(fcu: Double): Double = if (fcu <= 25.0) 30.0 else 25.0

    /** A minimum-steel ratio together with the printed rule that produced it. */
    internal class MinSteelRule(val ratio: Double, val source: String)

    /** The governing minimum-steel ratio, the rule that produced it, and every printed rule that bore on it. */
    internal class MinSteelDecision(val ratio: Double, val source: String, val candidates: List<MinSteelRule>)

    /**
     * ECP 203-2025 clause 4-3-2-7 item هـ-١ (printed 4-75), concrete walls and suspended slabs of sections 3 and 4:
     * 0.15% at t < 200 mm rising linearly to 0.30% at t >= 600 mm, per face and per direction.
     * The scan prints the clause number as 7-2-3-4 because the digit run reverses; the rule itself is on 4-75.
     */
    internal fun rhoMinSection3(t: Double): Double = when {
        t < 200.0 -> 0.0015
        t >= 600.0 -> 0.0030
        else -> 0.0015 + 0.0015 * (t - 200.0) / 400.0
    }

    /**
     * ECP 203-2025 Table 6-14 (printed 6-62), bending row, tension-side reinforcement, as a ratio of b*t: 0.25% for
     * fy = 240; for fy >= 350, 0.15% at fcu <= 30 rising to 0.18% at fcu >= 40 (the linear relation is printed in
     * 6-5-2-2-1 on page 6-61). The table has no column for 240 < fy < 350, and no column is interpolated: null is
     * returned, that candidate drops out, and the other printed rules decide the ratio.
     */
    internal fun rhoMinTable614(fy: Double, fcu: Double): Double? = when {
        fy == 240.0 -> 0.0025
        fy >= 350.0 -> when {
            fcu <= 30.0 -> 0.0015
            fcu >= 40.0 -> 0.0018
            else -> 0.0015 + 0.0003 * (fcu - 30.0) / 10.0
        }
        else -> null
    }

    /**
     * Vertical minimum steel for a wall face. Every printed rule that bears on it is listed and the greatest governs:
     *  - 4-3-2-7 item هـ-١ (printed 4-75): the thickness band, per face and per direction;
     *  - Table 6-14 bending row (printed 6-62): the tension-side ratio, when the grade has a column;
     *  - 6-5-2-2-1 (printed 6-61): the total vertical ratio is not less than 0.50% of Ac_req, so half of it per face
     *    when both faces carry the same bars.
     */
    internal fun governingVerticalRatio(fy: Double, fcu: Double, t: Double): MinSteelDecision {
        val candidates = mutableListOf(
            MinSteelRule(rhoMinSection3(t), "ECP 203-2025 4-3-2-7 هـ-١ (printed 4-75)"),
            MinSteelRule(MIN_TOTAL_VERTICAL_RATIO / 2.0, "ECP 203-2025 6-5-2-2-1 total 0.50% of Ac_req (printed 6-61), half per face")
        )
        rhoMinTable614(fy, fcu)?.let { candidates += MinSteelRule(it, "ECP 203-2025 Table 6-14 bending row (printed 6-62)") }
        val governing = candidates.maxByOrNull { it.ratio }!!
        return MinSteelDecision(governing.ratio, governing.source, candidates)
    }

    /**
     * Names the rule that produced a minimum-steel ratio and the value every other printed rule gave, so a later change
     * cannot delete the loser of the comparison on the grounds that the winner already covers it.
     */
    private fun minSteelNote(label: String, d: MinSteelDecision): String {
        val head = "$label: ρmin = ${"%.3f".format(d.ratio * 100)}%·b·t per face — ${d.source} governs"
        val others = d.candidates.filter { it.ratio < d.ratio - 1e-12 }
            .joinToString("; ") { "${"%.3f".format(it.ratio * 100)}% (${it.source})" }
        return if (others.isEmpty()) head else "$head; other printed rules: $others"
    }

    /**
     * ECP 203-2025 Tables 4-14 / 4-15, Section 3 and 4 bar-diameter columns.
     * Table 4-14 (mild 240): 16->1.00, 20->0.84, 32->0.69.
     * Table 4-15 (fy 350 / fy 420): 10->1.00/0.92, 12->0.93/0.83, 18->0.85/0.75, 22->0.75/0.67, 25->0.65/0.58, 32->0.56/0.50.
     * A diameter between two tabulated ones takes the next larger tabulated value (lower beta, conservative). No fy interpolation or bucketing.
     */
    internal fun betaCrTabulated(fy: Double): Boolean = fy == 240.0 || fy == 350.0 || fy == 420.0

    /** betaCr for a tabulated fy only. Any other fy returns 1.0 (no crack-control reduction, indicative: the fy applicability check fails). */
    internal fun betaCr(dia: Double, fy: Double): Double {
        val rows: List<Pair<Double, Double>> = when (fy) {
            240.0 -> listOf(16.0 to 1.00, 20.0 to 0.84, 32.0 to 0.69)
            350.0 -> listOf(10.0 to 1.00, 12.0 to 0.93, 18.0 to 0.85, 22.0 to 0.75, 25.0 to 0.65, 32.0 to 0.56)
            420.0 -> listOf(10.0 to 0.92, 12.0 to 0.83, 18.0 to 0.75, 22.0 to 0.67, 25.0 to 0.58, 32.0 to 0.50)
            else -> return 1.0
        }
        return (rows.firstOrNull { it.first >= dia } ?: rows.last()).second
    }

    internal class FlexureDesign(
        val asRequired: Double, val dia: Double, val spacing: Double, val asProvided: Double,
        val d: Double, val beta: Double, val lever: Double, val K: Double, val rhoMin: Double, val minGoverned: Boolean
    )

    /**
     * Flexural steel for a water-retaining 1 m strip: As = Mu / (betaCr * fy/gamma_s * z) (the tank design notes printed with
     * betaCr from ECP 203-2025 Tables 4-14/4-15), not less than rho_min * b * t (ECP 203-2025).
     * The bar diameter is chosen first because betaCr and d depend on it.
     */
    internal fun designWaterFlexure(
        muNmm: Double, fcu: Double, fy: Double, t: Double, cover: Double,
        minRule: MinSteelDecision, maxSpacing: Double = 300.0
    ): FlexureDesign {
        val b = 1000.0
        val fs = fy / GAMMA_S
        val rhoMin = minRule.ratio
        // the tank design notes: tank slabs/walls, 5-10 bars per metre, minimum main steel 5Φ12/m on the tension side
        val asMin = max(rhoMin * b * t, 5.0 * PI * 12.0 * 12.0 / 4.0)
        var last: FlexureDesign? = null
        for (dia in listOf(12.0, 14.0, 16.0, 18.0, 20.0, 22.0, 25.0)) {
            val d = t - cover - dia / 2.0
            val K = muNmm / (fcu * b * d * d)
            val z = if (0.25 - K / 0.893 > 0) d * (0.5 + sqrt(0.25 - K / 0.893)) else d * 0.7
            val beta = betaCr(dia, fy)
            val asFlex = muNmm / (beta * fs * z)
            val asReq = max(asFlex, asMin)
            val area = PI * dia * dia / 4.0
            val n = max(5, ceil(asReq / area).toInt())
            val sp = (1000.0 / n).let { floor(it / 10.0) * 10.0 }
            val des = FlexureDesign(asReq, dia, min(sp.coerceAtLeast(50.0), maxSpacing), (1000.0 / min(sp.coerceAtLeast(50.0), maxSpacing)) * area, d, beta, z, K, rhoMin, asMin >= asFlex)
            last = des
            if (sp >= 100.0) return des
        }
        return last!!
    }


    /**
     * Rectangular ELEVATED tank floor (the tank design notes, printed and Example 1): wf = tf*gamma_c + gamma_w*h,
     * strip load alpha*wf over the short span Ls (alpha = r^4/(1+r^4), r = L/Ls, one-way alpha = 1 for r >= 2; both ends taken as simple, m = 1).
     * Support moment = wall base moment (gamma_w h^3/6); span moment = alpha*wf*Ls^2/8 - support moment. Mu = 1.4 M (ECP 203-2025 Eq 3-3),
     * governing of the two moments designed (one bar set used both ways), betaCr route, cover Table 4-13, rho_min.
     * Floors on soil have no sourced model: the "Base Model Applicability" check fails and the steel below is indicative only.
     */
    private fun designRectBase(
        L: Double, B: Double, hW: Double, fcu: Double, fy: Double, baseThickness: Double, wallThickness: Double,
        slabOnGround: Boolean, warnList: MutableList<Warn>, codeNotes: MutableList<String>
    ): ReinforcementResult {
        val cover = coverSection3(fcu)
        val ls = min(L, B)
        val r = max(L, B) / ls
        val alpha = if (r >= 2.0) 1.0 else r.pow(4) / (1.0 + r.pow(4))
        val wf = baseThickness / 1000.0 * CONCRETE_DENSITY + GAMMA_W * hW
        val supportM = GAMMA_W * hW * hW * hW / 6.0
        val spanM = alpha * wf * ls * ls / 8.0 - supportM
        val m = max(supportM, spanM)
        // The base slab's own printed minimum. Table 6-14 is a wall table, so it is not used here.
        //  - suspended slab: 4-3-2-7 item هـ-١ (printed 4-75), per face;
        //  - slab on ground: 4-3-2-7 item هـ-٢ (printed 4-76), top face as هـ-١ and bottom face 0.15% in all
        //    directions, so the greater of the two governs the one bar set this engine reports.
        val baseMinCandidates = mutableListOf(
            MinSteelRule(rhoMinSection3(baseThickness), "ECP 203-2025 4-3-2-7 هـ-١ top face (printed 4-75)")
        )
        if (slabOnGround) baseMinCandidates += MinSteelRule(0.0015, "ECP 203-2025 4-3-2-7 هـ-٢ bottom face 0.15% (printed 4-76)")
        val baseMinRule = baseMinCandidates.maxByOrNull { it.ratio }!!
        val baseMin = MinSteelDecision(baseMinRule.ratio, baseMinRule.source, baseMinCandidates)
        val des = designWaterFlexure(m * LOAD_FACTOR_RECT * 1e6, fcu, fy, baseThickness, cover, baseMin)
        val barsPerMeter = ceil(1000.0 / des.spacing).toInt()
        codeNotes.add(minSteelNote("الحد الأدنى لتسليح القاعدة", baseMin) +
            if (des.minGoverned) " — governs the design" else " — flexure governs the design")
        if (slabOnGround) codeNotes.add("قاعدة على التربة (ECP 203-2025 4-3-2-7 هـ-٢، صفحة 4-76): الوجه العلوي كما في هـ-١، والوجه السفلي 0.15% في جميع الاتجاهات")
        codeNotes.add("Base floor: wf = ${"%.2f".format(wf)} kN/m², α = ${"%.2f".format(alpha)}, M_span = ${"%.2f".format(spanM)}, M_support = ${"%.2f".format(supportM)} kN.m/m (the tank design notes)")
        codeNotes.add("Base: ${barsPerMeter}Ø${des.dia.toInt()} @ ${des.spacing.toInt()}mm (each way), βcr = ${"%.2f".format(des.beta)}")
        return ReinforcementResult(
            astRequired = des.asRequired,
            astProvided = des.asProvided,
            barDiameter = des.dia,
            numberOfBars = barsPerMeter,
            tiesDiameter = des.dia,
            tiesSpacing = des.spacing,
            isSafe = des.asProvided >= des.asRequired - 1e-6,
            utilizationRatio = des.asRequired / des.asProvided,
            spacing = des.spacing,
            warnings = warnList.map { it.display },
            codeNotes = codeNotes,
            description = "${barsPerMeter}Ø${des.dia.toInt()} @ ${des.spacing.toInt()}mm (each way)"
        )
    }

    internal class BarSelection(val dia: Double, val spacing: Double, val asProvided: Double)

    /**
     * Horizontal bars for a wall face. ECP 203-2025 6-5-2-2-2 (printed 6-62) requires the diameter to be not less than
     * 0.25 of the vertical bar and not less than 8 mm (5 mm only for welded mesh, which this engine does not design),
     * and the spacing to be not more than min(15 x the vertical bar diameter, 200 mm).
     */
    private fun selectHorizontalBars(asRequired: Double, verticalBarDiameter: Double): BarSelection {
        val minDia = max(8.0, 0.25 * verticalBarDiameter)
        val maxSpacing = min(15.0 * verticalBarDiameter, 200.0)
        val bars = listOf(10.0, 12.0, 14.0, 16.0, 18.0, 20.0, 22.0, 25.0)
            .filter { it >= minDia - 1e-9 }.ifEmpty { listOf(25.0) }
        for (dia in bars) {
            val area = PI * dia * dia / 4.0
            val n = max(ceil(asRequired / area).toInt(), ceil(1000.0 / maxSpacing).toInt())
            val sp = (1000.0 / n).let { floor(it / 10.0) * 10.0 }
            if (sp >= 50.0 && sp <= maxSpacing + 1e-9) return BarSelection(dia, sp, (1000.0 / sp) * area)
        }
        val dia = bars.last()
        val area = PI * dia * dia / 4.0
        val n = max(ceil(asRequired / area).toInt(), ceil(1000.0 / maxSpacing).toInt())
        val sp = (1000.0 / n).let { floor(it / 10.0) * 10.0 }.coerceAtLeast(50.0)
        return BarSelection(dia, sp, (1000.0 / sp) * area)
    }

    /**
     * اختيار قطر السيخ المناسب
     */
    /**
     * Chooses diameter + spacing so provided steel is never below required:
     * smallest market diameter needing spacing >= 100mm after rounding DOWN to
     * 10mm. The previous count clamp coerceIn(.., 20) under-provided whenever
     * the thickness-based cap allowed 21-25 bars/m, and the 16mm fallback was
     * unchecked.
     */
    private fun selectBarsSafeECP(asRequired: Double): Pair<Double, Double> {
        val availableBars = listOf(10.0, 12.0, 14.0, 16.0, 18.0, 20.0, 22.0, 25.0)
        for (dia in availableBars) {
            val area = PI * dia * dia / 4
            val n = ceil(asRequired / area).toInt()
            val sp = (1000.0 / n).let { floor(it / 10.0) * 10.0 }
            if (sp >= 100.0) return dia to min(sp, 300.0)
        }
        val dia = availableBars.last()
        val area = PI * dia * dia / 4
        val n = ceil(asRequired / area).toInt()
        return dia to max((1000.0 / n).let { floor(it / 10.0) * 10.0 }, 50.0)  // congested but never under-provided
    }
}
