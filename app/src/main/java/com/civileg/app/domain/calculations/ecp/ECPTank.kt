package com.civileg.app.domain.calculations.ecp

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
        // ECP 203-2025 Tables 4-14/4-15 (printed 4-74): حد إجهاد تشغيل الحديد للتحكم في التشرخ،
        // أسطح شد القسمين الثالث والرابع (خزانات). كل زوج: [أقصى قطر سيخ مم، إجهاد تشغيل مسموح ن/مم²]
        private val CRACK_STRESS_HG = arrayOf(
            doubleArrayOf(10.0, 220.0), doubleArrayOf(12.0, 200.0), doubleArrayOf(18.0, 180.0),
            doubleArrayOf(22.0, 160.0), doubleArrayOf(25.0, 140.0), doubleArrayOf(32.0, 120.0)
        )
        private val CRACK_STRESS_MILD = arrayOf(
            doubleArrayOf(16.0, 140.0), doubleArrayOf(20.0, 120.0), doubleArrayOf(32.0, 100.0)
        )

        /** إجهاد التشغيل المسموح (Tables 4-14/4-15, printed 4-74) مع استيفاء خطي بين أقطار الجدول */
        internal fun allowableServiceStress(barDiameter: Double, fy: Double): Double {
            val table = if (fy <= 300.0) CRACK_STRESS_MILD else CRACK_STRESS_HG
            if (barDiameter <= table.first()[0]) return table.first()[1]
            for (i in 1 until table.size) {
                if (barDiameter <= table[i][0]) {
                    val d1 = table[i - 1][0]; val s1 = table[i - 1][1]
                    val d2 = table[i][0]; val s2 = table[i][1]
                    return s1 + (s2 - s1) * (barDiameter - d1) / (d2 - d1)
                }
            }
            return table.last()[1]
        }

        private const val GAMMA_Q_WATER = 1.4 // ECP 203-2025 §3-2-1-1 Eq 3-3 note (printed 3-3): للسوائل المحصورة داخل عناصر محددة الأبعاد مثل الخزانات تُستبدل 1.60E بالقيمة 1.40E

        // Rested/underground rectangular tank method (the tank design notes)
        private const val GAMMA_W_NOTES = 10.0   // kN/m3 water unit weight in the notes' worked examples
        private const val J_LEVER_TANK = 0.826   // lever-arm factor, constant in the notes' strip examples
        private const val KA_SOIL = 1.0 / 3.0    // active earth pressure coefficient (the tank design notes)
        private const val GAMMA_SOIL = 18.0      // kN/m3 moist soil unit weight (the tank design notes)

        /** الحد الأدنى لتسليح قطاعات الشد — ECP 203-2025 printed 6-61: 0.80% صلب طري / 0.40% عالي المقاومة */
        internal fun minRhoTension(fy: Double): Double = if (fy <= 300.0) 0.008 else 0.004
    }

    override fun calculateTank(
        length: Double, width: Double, height: Double, waterDepth: Double,
        fcu: Double, fy: Double, type: TankType
    ): TankResult = calculateTank(length, width, height, waterDepth, fcu, fy, type, floorSupportConfirmed = false)

    /**
     * [floorSupportConfirmed]: the designer confirms the floor is a slab carried on all four wall lines (the tank design notes model).
     * The rested/underground path always designs the floor on that model. The flag still gates the legacy
     * generic-rectangular floor check below; the app has no input for it yet, so the entry point passes false.
     */
    fun calculateTank(
        length: Double,     // mm
        width: Double,      // mm
        height: Double,     // mm
        waterDepth: Double, // mm
        fcu: Double,
        fy: Double,
        type: TankType,
        floorSupportConfirmed: Boolean,
        allowableBearing: Double? = null,  // user site input: soil bearing check appears only when supplied
        gwtDepthM: Double? = null          // user site input: underground uplift check appears only when supplied
    ): TankResult {
        InputGuard.positive("length", length)
        InputGuard.positive("width", width)
        InputGuard.positive("height", height)
        InputGuard.positive("waterDepth", waterDepth)
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)

        val warnings = mutableListOf<String>()
        val recommendations = mutableListOf<String>()
        val safetyChecks = mutableListOf<TankSafetyCheck>()
        val codeNotes = mutableListOf<String>()

        // تحويل إلى متر للنمذجة الإنشائية
        val L = length / 1000.0   // m
        val B = width / 1000.0    // m
        val H = height / 1000.0   // m
        val hW = waterDepth / 1000.0 // m

        // Rested (ground) and underground rectangular tanks: the tank design notes method
        // (two-way strips + moment distribution, Stage I uncracked + Stage II ultimate).
        if (type == TankType.RECTANGULAR_GROUND || type == TankType.RECTANGULAR_UNDERGROUND) {
            return designGroundRectangular(
                L, B, H, hW, fcu, fy,
                underground = type == TankType.RECTANGULAR_UNDERGROUND,
                allowableBearing = allowableBearing, gwtDepthM = gwtDepthM
            )
        }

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
                "NOT ASSESSED above 3.0 m: an open-top tank has no roof/top beam, only the cantilever wall (the tank design notes) is sourced",
                notAssessed = !inHeight
            ))
            val fyTabulated = betaCrTabulated(fy)
            safetyChecks.add(TankSafetyCheck(
                "Crack-Control Table Grade (fy 240/350/420)", fy, 420.0, "N/mm2", fyTabulated,
                "NOT ASSESSED for other grades: ECP 203-2025 Tables 4-14/4-15 exist for fy = 240, 350, 420 only; no interpolation; Section 3 needs fy <= 420",
                notAssessed = !fyTabulated
            ))
            val elevated = type == TankType.RECTANGULAR_ELEVATED
            safetyChecks.add(TankSafetyCheck(
                "Floor Model (floor on wall supports)", if (elevated) 1.0 else 0.0, 1.0, "-", elevated,
                "NOT ASSESSED for floors on soil: only the floor slab on wall supports (the tank design notes) is sourced",
                notAssessed = !elevated
            ))
            if (elevated) safetyChecks.add(TankSafetyCheck(
                "Floor Support Confirmation", if (floorSupportConfirmed) 1.0 else 0.0, 1.0, "-", floorSupportConfirmed,
                "NOT ASSESSED until the designer confirms the floor is a slab carried on all four wall lines with equal fixity both ways (square plan: alpha = beta = 0.5)",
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
            designCircularWall(L, B, H, hW, fcu, fy, wallThickness, warnings, codeNotes)
        } else {
            designRectangularWall(L, B, H, hW, fcu, fy, wallThickness, warnings, codeNotes, safetyChecks)
        }

        // 5. تصميم القاعدة
        val baseDesignResult = designBase(
            L, B, H, hW, fcu, fy, baseThickness, wallThickness,
            isCircular, isUnderground, warnings, codeNotes, safetyChecks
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
            warnings = warnings,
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
        warnings: MutableList<String>, codeNotes: MutableList<String>,
        safetyChecks: MutableList<TankSafetyCheck>
    ): ReinforcementResult {
        val b = 1000.0
        val cover = coverSection3(fcu)
        val maxMoment = GAMMA_W * hW * hW * hW / 6.0      // kN.m/m working
        val maxShear = GAMMA_W * hW * hW / 2.0            // kN/m working
        val Mu = maxMoment * LOAD_FACTOR_RECT
        val des = designWaterFlexure(Mu * 1e6, fcu, fy, wallThickness, cover)
        val d = des.d
        val K_bal = ECP2025FlexureLimits.kMax(fy)   // ECP 203-2025 Table 4-1
        if (des.K > K_bal) warnings.add("المقطع مفرط التسليح - يُنصح بزيادة سمك الجدار")
        if (!betaCrTabulated(fy)) warnings.add("fy = ${fy.toInt()} ليس في جداول βcr (240/350/420): التسليح استرشادي (بدون ضبط الشروخ) ولا يُعتمد")
        if (des.minGoverned) codeNotes.add("حكم التسليح الأدنى: max(ρmin = ${"%.3f".format(des.rhoMin * 100)}%·b·t (ECP 203-2025), 5Φ12/m (the tank design notes))")

        val barDiameter = des.dia
        val spacing = des.spacing
        val asRequired = des.asRequired
        val asProvided = des.asProvided
        val barsPerMeter = ceil(1000.0 / spacing).toInt()

        // Horizontal steel, each face: rho_min*b*t
        val asHorizontal = max(des.rhoMin * b * wallThickness, 5.0 * PI * 10.0 * 10.0 / 4.0)  // >= 5Φ10/m secondary steel (the tank design notes)
        val (hBarDia, hSpacing) = selectBarsSafeECP(asHorizontal)
        val hBarsPerMeter = ceil(1000.0 / hSpacing).toInt()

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
        val crackAssessed = betaCrTabulated(fy) && max(H, hW) <= MAX_CANTILEVER_WALL_H + 1e-9
        val crackSafe = fsService <= fsAllowable || !crackAssessed
        safetyChecks.add(TankSafetyCheck(
            "Service Steel Stress (Crack)", fsService, fsAllowable, "MPa",
            fsService <= fsAllowable, "ECP 203-2025 Tables 4-14/4-15 (printed 4-74): service fs limit by bar diameter, exposure 3&4",
            notAssessed = !crackAssessed
        ))

        val rho = asProvided / (b * wallThickness)
        safetyChecks.add(TankSafetyCheck(
            "Wall Reinforcement Ratio", rho * 100.0, des.rhoMin * 100.0, "%",
            rho >= des.rhoMin - 1e-9, "ECP 203-2025: ρmin = 0.15% (t<200) to 0.30% (t≥600) of b·t per face"
        ))

        codeNotes.add(CodeReference.ECP.TANK_HYDROSTATIC)
        codeNotes.add("Wall: cantilever, M = γw·h³/6, Mu = 1.4·M (the tank design notes; factor ECP 203-2025 Eq 3-3)")
        codeNotes.add("As = Mu/(βcr·fy/γs·z), βcr = ${"%.2f".format(des.beta)} (ECP 203-2025 Table 4-14/4-15); cover ${cover.toInt()} mm (Table 4-13)")
        codeNotes.add("Vertical: ${barsPerMeter}Ø${barDiameter.toInt()} @ ${spacing.toInt()}mm")
        codeNotes.add("Horizontal (each face, ρmin·b·t): ${hBarsPerMeter}Ø${hBarDia.toInt()} @ ${hSpacing.toInt()}mm")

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
            warnings = warnings,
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
        warnings: MutableList<String>, codeNotes: MutableList<String>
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
        val isCrackSafe = steelStress <= fsAllowable

        codeNotes.add(CodeReference.ECP.TANK_HYDROSTATIC)
        codeNotes.add("ECP 203-2025: hoop tension, loads per §3-2-1-1 Eq 3-3 note (printed 3-3); min steel printed 6-61; crack per Table 4-15 (printed 4-74)")
        codeNotes.add("Max Hoop Tension T = γw×H×R = ${String.format("%.1f", maxHoopTension)} kN/m")
        codeNotes.add("Hoop: ${hoopBarsPerMeter}Ø${hoopBarDia.toInt()} @ ${hoopSpacing.toInt()}mm")
        codeNotes.add("Vertical: ${vertBarsPerMeter}Ø${vertBarDia.toInt()} @ ${vertSpacing.toInt()}mm")

        if (!isCrackSafe) {
            warnings.add("التسليح الحلقي الموجود أقل من المطلوب - راجع الاختيار")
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
            warnings = warnings,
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
        isCircular: Boolean, isUnderground: Boolean,
        warnings: MutableList<String>, codeNotes: MutableList<String>,
        safetyChecks: MutableList<TankSafetyCheck>
    ): ReinforcementResult {
        val b = 1000.0
        if (!isCircular) return designRectBase(L, B, hW, fcu, fy, baseThickness, wallThickness, warnings, codeNotes)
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
        if (!baseShearSafe) warnings.add("ECP 203: Base one-way shear FAILED — increase base thickness")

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
            warnings = warnings,
            codeNotes = codeNotes,
            description = "${barsPerMeter}Ø${barDiameter.toInt()} @ ${spacing.toInt()}mm (each way)"
        )
    }


    /** ECP 203-2025 Table 4-13: min cover, Section 3 walls/slabs: 30 mm (fcu <= 25), 25 mm (fcu > 25). */
    internal fun coverSection3(fcu: Double): Double = if (fcu <= 25.0) 30.0 else 25.0

    /** ECP 203-2025 clause 4-3-2-4 e-1: 0.15% (t < 200) .. 0.30% (t >= 600), linear between, per face, per direction. */
    internal fun rhoMinSection3(t: Double): Double = when {
        t < 200.0 -> 0.0015
        t >= 600.0 -> 0.0030
        else -> 0.0015 + 0.0015 * (t - 200.0) / 400.0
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
    internal fun designWaterFlexure(muNmm: Double, fcu: Double, fy: Double, t: Double, cover: Double): FlexureDesign {
        val b = 1000.0
        val fs = fy / GAMMA_S
        val rhoMin = rhoMinSection3(t)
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
            val des = FlexureDesign(asReq, dia, min(sp.coerceAtLeast(50.0), 300.0), (1000.0 / min(sp.coerceAtLeast(50.0), 300.0)) * area, d, beta, z, K, rhoMin, asMin >= asFlex)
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
        warnings: MutableList<String>, codeNotes: MutableList<String>
    ): ReinforcementResult {
        val cover = coverSection3(fcu)
        val ls = min(L, B)
        val r = max(L, B) / ls
        val alpha = if (r >= 2.0) 1.0 else r.pow(4) / (1.0 + r.pow(4))
        val wf = baseThickness / 1000.0 * CONCRETE_DENSITY + GAMMA_W * hW
        val supportM = GAMMA_W * hW * hW * hW / 6.0
        val spanM = alpha * wf * ls * ls / 8.0 - supportM
        val m = max(supportM, spanM)
        val des = designWaterFlexure(m * LOAD_FACTOR_RECT * 1e6, fcu, fy, baseThickness, cover)
        val barsPerMeter = ceil(1000.0 / des.spacing).toInt()
        if (des.minGoverned) codeNotes.add("حكم التسليح الأدنى للقاعدة ρmin = ${"%.3f".format(des.rhoMin * 100)}% (ECP 203-2025)")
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
            warnings = warnings,
            codeNotes = codeNotes,
            description = "${barsPerMeter}Ø${des.dia.toInt()} @ ${des.spacing.toInt()}mm (each way)"
        )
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
    // ========================================================================
    // Rested (ground) and underground rectangular tanks - the tank design notes:
    // two-way wall-panel split, vertical strip by moment distribution (propped-
    // cantilever wall + floor strip), horizontal strip as a closed frame, Stage I
    // uncracked water-tightness sizing + Stage II ultimate design at 1.5 x working,
    // As = (1/beta_cr)*[Mus/(J*d*fy) +/- Nu/(fy/gamma_s)]. gamma_w = 10 kN/m3 and
    // gamma_c = 25 kN/m3 (the notes' loads), J = 0.826 (constant in the notes'
    // b = 1000 mm strip examples), cover 40 mm in Stage II, every thickness
    // rounded UP to a multiple of 50 mm.
    // ========================================================================

    private data class StripSection(
        val name: String,        // check-row name (English; unmapped names fall back to English on screen)
        val waterFace: Boolean,  // water face in tension (category three) vs air face (category two)
        val tension: Boolean,    // normal force sign: true = tension, false = compression
        val mWorking: Double,    // kN.m/m
        val nWorking: Double,    // kN/m (magnitude)
        val tMm: Double,         // member thickness the section is designed on
        val ft: Double,          // Stage I tensile stress N/mm2 (water sections only)
        val fctAllow: Double,    // Stage I allowable N/mm2
        val stage1Pass: Boolean,
        val asRequired: Double,  // mm2/m (governing face)
        val dia: Double, val barsPerM: Int, val asProvided: Double, val betaCr: Double
    )

    /** Stage I factor table (the tank design notes): printed for fcu 25/27.5/30 at t = 200/400/600 mm;
     *  linear interpolation between tabulated values, fcu clamped to the printed 25..30 range. */
    private fun stage1Factor(fcu: Double, tMm: Double): Double {
        fun interp(pts: List<Pair<Double, Double>>, t: Double): Double {
            if (t <= pts.first().first) return pts.first().second
            if (t >= pts.last().first) return pts.last().second
            for (i in 1 until pts.size) if (t <= pts[i].first) {
                val (t1, f1) = pts[i - 1]; val (t2, f2) = pts[i]
                return f1 + (f2 - f1) * (t - t1) / (t2 - t1)
            }
            return pts.last().second
        }
        val r25 = listOf(200.0 to 0.38, 400.0 to 0.30, 600.0 to 0.28)
        val r275 = listOf(200.0 to 0.40, 400.0 to 0.31, 600.0 to 0.30)
        val r30 = listOf(200.0 to 0.41, 400.0 to 0.33, 600.0 to 0.31)
        val fc = fcu.coerceIn(25.0, 30.0)
        return when {
            fc <= 25.0 -> interp(r25, tMm)
            fc <= 27.5 -> interp(r25, tMm) + (interp(r275, tMm) - interp(r25, tMm)) * (fc - 25.0) / 2.5
            else -> interp(r275, tMm) + (interp(r30, tMm) - interp(r275, tMm)) * (fc - 27.5) / 2.5
        }
    }

    /** eta by virtual thickness (the tank design notes): tv <= 100 -> 1.00, 200 -> 1.30, 400 -> 1.60, >= 600 -> 1.70. */
    private fun etaVirtualThickness(tvMm: Double): Double {
        val pts = listOf(100.0 to 1.00, 200.0 to 1.30, 400.0 to 1.60, 600.0 to 1.70)
        if (tvMm <= pts.first().first) return pts.first().second
        if (tvMm >= pts.last().first) return pts.last().second
        for (i in 1 until pts.size) if (tvMm <= pts[i].first) {
            val (t1, e1) = pts[i - 1]; val (t2, e2) = pts[i]
            return e1 + (e2 - e1) * (tvMm - t1) / (t2 - t1)
        }
        return 1.70
    }

    /** Round a required thickness UP to a multiple of 50 mm (the tank design notes). */
    private fun ceil50mm(xMm: Double): Double = ceil(xMm / 50.0 - 1e-9) * 50.0

    /**
     * beta_cr by largest bar diameter and category (the tank design notes' crack-control table):
     * rows fs = 220/200/180/160/140/120 N/mm2; beta_cr st 360/520 = 1.00/0.93/0.85/0.75/0.65/0.56,
     * st 400/600 = 0.92/0.83/0.75/0.67/0.58/0.50; category three/four (water face) largest
     * diameter = 8/10/12/18/22/28 mm, category two (air face) = 12/16/20/22/25 mm.
     * Null when the diameter exceeds the category's largest tabulated bar.
     */
    internal fun betaCrTank(dia: Double, fy: Double, waterFace: Boolean): Double? {
        val b360 = listOf(1.00, 0.93, 0.85, 0.75, 0.65, 0.56)
        val b400 = listOf(0.92, 0.83, 0.75, 0.67, 0.58, 0.50)
        val maxDia = if (waterFace) listOf(8.0, 10.0, 12.0, 18.0, 22.0, 28.0) else listOf(12.0, 16.0, 20.0, 22.0, 25.0)
        for (i in maxDia.indices) if (dia <= maxDia[i]) return if (fy <= 360.0) b360[i] else b400[i]
        return null
    }

    /** Stage I required thickness (the tank design notes): t = sqrt(M*10^6/(b*factor)) (+40 mm tension / -20 mm
     *  compression), factor by (fcu, t), iterated to convergence; rounded UP to 50 mm; min 250 mm. */
    private fun stage1Thickness(mKnM: Double, fcu: Double, tension: Boolean): Double {
        var t = 250.0
        repeat(30) {
            val f = stage1Factor(fcu, t)
            val tNew = sqrt(mKnM * 1e6 / (1000.0 * f)) + (if (tension) 40.0 else -20.0)
            if (abs(tNew - t) < 0.01) { t = tNew; return@repeat }
            t = tNew
        }
        return ceil50mm(max(t, 250.0))
    }

    /** Stage I stress check (the tank design notes): ft = +/-N/A + M/Z <= fct = 0.6*sqrt(fcu)/eta(tv),
     *  virtual thickness tv = t*(1 + fN/fM) tension / t*(1 - fN/fM) compression. Returns ft to fct. */
    private fun stage1Check(mKnM: Double, nKn: Double, tMm: Double, fcu: Double, tension: Boolean): Pair<Double, Double> {
        val a = 1000.0 * tMm
        val z = 1000.0 * tMm * tMm / 6.0
        val fN = nKn * 1e3 / a
        val fM = mKnM * 1e6 / z
        val tv = tMm * (1.0 + (if (tension) fN / fM else -fN / fM))
        val fct = 0.6 * sqrt(fcu) / etaVirtualThickness(tv)
        val ft = if (tension) fN + fM else -fN + fM
        return ft to fct
    }

    /** Fixed-end moment of a propped cantilever (fixed base, hinged top) under load w(xi), xi from the fixed
     *  end: M_b = integral w(xi)*[xi - 3*xi^2/(2L) + xi^3/(2L^2)] dxi (force method; checks: full triangle
     *  max at base -> w*L^2/15, uniform -> w*L^2/8, matching the tank design notes' coefficients). */
    private fun femProppedCantilever(w: (Double) -> Double, L: Double): Double {
        val n = 4000
        val h = L / n
        var s = 0.0
        for (i in 0..n) {
            val xi = i * h
            val k = xi - 3 * xi * xi / (2 * L) + xi * xi * xi / (2 * L * L)
            val c = when {
                i == 0 || i == n -> 1.0
                i % 2 == 1 -> 4.0
                else -> 2.0
            }
            s += c * w(xi) * k
        }
        return s * h / 3.0
    }

    private fun shearMomentFromTop(w: (Double) -> Double, hp: Double, ra: Double, x: Double): Pair<Double, Double> {
        // V(x) = Ra - integral_0^x w(hp - s) ds ; M(x) = Ra*x - integral_0^x w(hp - s)*(x - s) ds
        val n = 2000
        val h = x / n
        if (h <= 0.0) return ra to 0.0
        var sv = 0.0; var sm = 0.0
        for (i in 0..n) {
            val s = i * h
            val c = when {
                i == 0 || i == n -> 1.0
                i % 2 == 1 -> 4.0
                else -> 2.0
            }
            sv += c * w(hp - s)
            sm += c * w(hp - s) * (x - s)
        }
        return (ra - sv * h / 3.0) to (ra * x - sm * h / 3.0)
    }

    private class StripAnalysis(
        val mSupport: Double, val mWallSpan: Double, val ra: Double, val rb: Double,
        val mFloorSpan: Double, val mHzSupport: Double, val mHzSpan: Double, val tHz: Double,
        val nWallBase: Double, val nWallX: Double, val tFloor: Double
    )

    /**
     * Strip analysis (the tank design notes): the wall panel's two-way split
     * r = 0.76*sh/(0.87*hp), alpha = r^4/(1+r^4) vertical share, beta = 1/(1+r^4) horizontal share.
     * The vertical strip is a propped cantilever (fixed base, hinged top at the ring beam) carrying the
     * alpha triangle over the full height plus the beta triangle over the bottom 1.0 m, joint-balanced
     * with the floor strip (uniform load wFloor, symmetric far end) in one moment-distribution pass.
     * The horizontal strip is a closed square frame at 1.0 m above the base: M_support = wL^2/12,
     * M_span = wL^2/24, T = wL/2 (external pressure: T flips to compression, faces swap).
     */
    private fun analyzeStrips(
        pressureBase: Double, hp: Double, sh: Double, l1: Double,
        wFloor: Double, twMm: Double, tfMm: Double, wallHeight: Double
    ): StripAnalysis {
        val r = 0.76 * sh / (0.87 * hp)
        val r4 = r.pow(4)
        val alpha = r4 / (1 + r4)
        val beta = 1.0 / (1 + r4)
        val patchH = min(1.0, hp)
        val w: (Double) -> Double = { xi ->
            alpha * pressureBase * (hp - xi) / hp +
                if (xi <= patchH) beta * pressureBase * (patchH - xi) / patchH else 0.0
        }
        val femBa = femProppedCantilever(w, hp)
        val femBc = wFloor * l1 * l1 / 12.0
        val iRatio = (tfMm / twMm).pow(3)
        val kba = 0.75 * (1.0 / hp)
        val kbc = 0.5 * (iRatio / l1)
        val dfBa = kba / (kba + kbc)
        val mBa = femBa - dfBa * (femBa + femBc)
        val pAlpha = alpha * pressureBase * hp / 2.0
        val pBeta = beta * pressureBase * patchH / 2.0
        val rb = (pAlpha * (hp - hp / 3.0) + pBeta * (hp - patchH / 3.0) + mBa) / hp
        val ra = pAlpha + pBeta - rb
        // zero shear from the top: bisection on V(x) = Ra - integral of the load above the section
        var lo = 0.0; var hi = hp
        repeat(80) {
            val mid = (lo + hi) / 2.0
            val (v, _) = shearMomentFromTop(w, hp, ra, mid)
            if (v > 0) lo = mid else hi = mid
        }
        val x = (lo + hi) / 2.0
        val (_, mPos) = shearMomentFromTop(w, hp, ra, x)
        val mFloorSpan = wFloor * l1 * l1 / 8.0 + abs(mBa)
        val wHz = if (hp > 1.0) beta * pressureBase * (hp - 1.0) / hp else 0.0
        return StripAnalysis(
            mSupport = mBa, mWallSpan = mPos, ra = ra, rb = rb,
            mFloorSpan = mFloorSpan,
            mHzSupport = wHz * sh * sh / 12.0, mHzSpan = wHz * sh * sh / 24.0, tHz = wHz * sh / 2.0,
            nWallBase = twMm / 1000.0 * wallHeight * CONCRETE_DENSITY,
            nWallX = twMm / 1000.0 * x * CONCRETE_DENSITY,
            tFloor = rb
        )
    }

    /**
     * One design section (the tank design notes): Stage I water-tightness check for water-face sections,
     * Stage II ultimate at 1.5 x working. beta_cr from the assumed bar diameter; the diameter is accepted
     * when the bar count lands in 5..10 per metre (the notes' detailing rule), minimum main steel 5 dia 12/m.
     */
    private fun designTankSection(
        name: String, waterFace: Boolean, tension: Boolean,
        mWorking: Double, nWorking: Double, tMm: Double, fcu: Double, fy: Double
    ): StripSection {
        val cover = 40.0 // mm, the tank design notes' Stage II examples
        val d = tMm - cover
        val (ft, fct) = if (waterFace) stage1Check(mWorking, nWorking, tMm, fcu, tension) else 0.0 to Double.MAX_VALUE
        val stage1Pass = !waterFace || ft <= fct + 1e-9
        val mu = 1.5 * mWorking   // the tank design notes: ultimate = 1.5 x working
        val nu = 1.5 * nWorking
        fun asFor(bcr: Double): Double {
            if (nu <= 1e-9) return (1.0 / bcr) * (mu * 1e6 / (J_LEVER_TANK * d * fy)) // pure bending
            val e = mu / nu // m
            return if (tension) {
                if (e <= tMm / 2000.0 - cover / 1000.0) {
                    // small eccentricity: two-layer split, governing face (the tank design notes)
                    val a = tMm / 2000.0 - e - cover / 1000.0
                    val b2 = tMm / 2000.0 + e - cover / 1000.0
                    val t1 = nu * b2 / (a + b2)
                    t1 * 1e3 / (bcr * fy / GAMMA_S)
                } else {
                    val es = e - tMm / 2000.0 + cover / 1000.0
                    val mus = nu * es
                    (1.0 / bcr) * (mus * 1e6 / (J_LEVER_TANK * d * fy) + nu * 1e3 / (fy / GAMMA_S))
                }
            } else {
                // compression: large-eccentricity branch (the only one the notes' tank examples need);
                // at small e/t the same expression degrades to the minimum, never below zero
                val es = e + tMm / 2000.0 - cover / 1000.0
                val mus = nu * es
                ((1.0 / bcr) * (mus * 1e6 / (J_LEVER_TANK * d * fy) - nu * 1e3 / (fy / GAMMA_S))).coerceAtLeast(0.0)
            }
        }
        val asMin = 5.0 * PI * 12.0 * 12.0 / 4.0 // 5 dia 12/m main minimum (the tank design notes)
        // Deterministic bar rule: the smallest tabulated diameter whose count lands in the sourced
        // 5-10 bars/m range. The notes' Example 1 shows the designer's own 5 dia 16/m for the floor;
        // this rule gives 8 dia 12/m for the same section - both satisfy the 5-10 rule, and the As
        // check passes under each bar's own beta_cr.
        var dia = 25.0; var n = 5; var bcr = betaCrTank(25.0, fy, waterFace) ?: 0.50; var asReq = asMin
        for (dd in listOf(12.0, 14.0, 16.0, 18.0, 20.0, 22.0, 25.0)) {
            val b = betaCrTank(dd, fy, waterFace) ?: continue
            val aS = max(asFor(b), asMin)
            val nn = max(5, ceil(aS / (PI * dd * dd / 4.0)).toInt())
            dia = dd; n = nn; bcr = b; asReq = aS
            if (nn <= 10) break // accepted: 5-10 bars per metre (the tank design notes)
        }
        val asProv = n * PI * dia * dia / 4.0
        return StripSection(name, waterFace, tension, mWorking, nWorking, tMm, ft, fct, stage1Pass, asReq, dia, n, asProv, bcr)
    }

    /**
     * Rested (ground) or underground rectangular tank, full method of the tank design notes.
     * Underground adds the during-repair case (empty tank + earth pressure ka = 1/3, gamma_soil = 18 kN/m3)
     * with faces swapped and the horizontal frame in compression, and the uplift check when the user
     * enters the groundwater depth. [allowableBearing] and [gwtDepthM] are user site inputs; their
     * checks appear only when the user supplies them (user-input-driven, no engineering claim).
     */
    private fun designGroundRectangular(
        L: Double, B: Double, H: Double, hW: Double, fcu: Double, fy: Double, underground: Boolean,
        allowableBearing: Double?, gwtDepthM: Double?
    ): TankResult {
        require(fy == 360.0 || fy == 400.0) {
            "Tank design per the tank design notes needs st 360/520 or st 400/600 (beta_cr tabulated); fy = ${fy.toInt()} is not tabulated"
        }
        val warnings = mutableListOf<String>()
        val codeNotes = mutableListOf<String>()
        val checks = mutableListOf<TankSafetyCheck>()
        val a = L * B
        val perim = 2.0 * (L + B)
        val sH = max(L, B)   // governing wall plan span
        val l1 = min(L, B)   // floor strip span (perpendicular)
        val twPre = ceil50mm(max(min(sH, H) * 1000.0 / 16.0, 250.0)) // wall panel short span / 16, min 250 mm (the notes)
        val tfPre = ceil50mm(max(l1 * 1000.0 / 12.0, 400.0))         // floor short span / 12, min 400 mm (the notes)
        val rf4 = (sH / l1).pow(4)

        var fGross = 0.0; var fNet = 0.0; var upliftFs = 0.0
        var wFloorW = 0.0; var wWalls = 0.0; var wBeams = 0.0
        // The notes analyze on the preliminary thicknesses; a floor Stage I increase re-runs the analysis
        // once with the final floor thickness (SigmaW and I_base/I_w take the chosen tf). The wall is
        // analyzed on its preliminary thickness; a wall Stage I increase is local to the section design
        // (the notes' own Example 1 designs the hz corner on t = 350 over a t = 250 analysis).
        fun loadsAndAnalysis(tf: Double): Pair<StripAnalysis, StripAnalysis?> {
            wFloorW = tf / 1000.0 * CONCRETE_DENSITY * a
            wWalls = perim * H * twPre / 1000.0 * CONCRETE_DENSITY
            wBeams = 3.0 * perim // top ring beam allowance (the tank design notes: 250x500 beam o.w.)
            val wWater = a * hW * GAMMA_W_NOTES
            fGross = (wFloorW + wWalls + wBeams + wWater) / a
            fNet = fGross - tf / 1000.0 * CONCRETE_DENSITY - GAMMA_W_NOTES * hW
            val wFloorStrip = fNet / (1 + rf4)
            val fullCase = analyzeStrips(GAMMA_W_NOTES * hW, hW, sH, l1, wFloorStrip, twPre, tf, H)
            val earthCase = if (underground) {
                val fGrossEmpty = (wFloorW + wWalls + wBeams) / a
                analyzeStrips(KA_SOIL * GAMMA_SOIL * H, H, sH, l1, (fGrossEmpty - tf / 1000.0 * CONCRETE_DENSITY) / (1 + rf4), twPre, tf, H)
            } else null
            return fullCase to earthCase
        }
        var full = loadsAndAnalysis(tfPre).first
        var earth = loadsAndAnalysis(tfPre).second
        val tfFinal = max(tfPre, stage1Thickness(full.mFloorSpan, fcu, tension = true))
        if (tfFinal != tfPre) {
            full = loadsAndAnalysis(tfFinal).first
            earth = loadsAndAnalysis(tfFinal).second
        }
        val tf = tfFinal
        // Each wall section is designed on max(preliminary, its own Stage I requirement) - the notes'
        // per-section rule; the reported wall thickness is the maximum over the wall's sections.
        fun wallDesignT(mKnM: Double, tension: Boolean, waterFace: Boolean): Double =
            if (waterFace) max(twPre, stage1Thickness(mKnM, fcu, tension)) else twPre

        // Full (water) case sections
        val sec1 = designTankSection("Floor midspan (water)", true, true, full.mFloorSpan, full.tFloor, tf, fcu, fy)
        val sec2 = designTankSection("Wall base (water)", true, false, full.mSupport, full.nWallBase, wallDesignT(full.mSupport, false, true), fcu, fy)
        val sec3 = designTankSection("Wall span (air)", false, false, full.mWallSpan, full.nWallX, twPre, fcu, fy)
        val sec4 = designTankSection("Wall corner (water)", true, true, full.mHzSupport, full.tHz, wallDesignT(full.mHzSupport, true, true), fcu, fy)
        val sec5 = designTankSection("Wall midspan, horizontal (air)", false, true, full.mHzSpan, full.tHz, twPre, fcu, fy)
        var vertWater = sec2; var vertAir = sec3; var horizWater = sec4; var horizAir = sec5
        var tw = maxOf(sec2.tMm, sec3.tMm, sec4.tMm, sec5.tMm)
        fun stage2Safe(s: StripSection) = s.asProvided >= s.asRequired - 1e-6 && s.barsPerM <= 10

        earth?.let { e ->
            // During-repair case (empty + earth pressure): faces swap, horizontal frame in compression.
            val sec2e = designTankSection("Wall base, earth case (air)", false, false, e.mSupport, e.nWallBase, twPre, fcu, fy)
            val sec3e = designTankSection("Wall span, earth case (water)", true, false, e.mWallSpan, e.nWallX, wallDesignT(e.mWallSpan, false, true), fcu, fy)
            val sec4e = designTankSection("Wall corner, earth case (air)", false, false, e.mHzSupport, e.tHz, twPre, fcu, fy)
            val sec5e = designTankSection("Wall midspan hz, earth case (water)", true, false, e.mHzSpan, e.tHz, wallDesignT(e.mHzSpan, false, true), fcu, fy)
            tw = maxOf(tw, sec2e.tMm, sec3e.tMm, sec4e.tMm, sec5e.tMm)
            if (sec3e.asRequired > vertWater.asRequired) vertWater = sec3e
            if (sec2e.asRequired > vertAir.asRequired) vertAir = sec2e
            if (sec5e.asRequired > horizWater.asRequired) horizWater = sec5e
            if (sec4e.asRequired > horizAir.asRequired) horizAir = sec4e
            listOf(sec2e, sec3e, sec4e, sec5e).forEach { s ->
                if (s.waterFace) checks.add(TankSafetyCheck("Stage I Water-Tightness (${s.name})", s.ft, s.fctAllow, "MPa", s.stage1Pass, "the tank design notes: ft <= fct, uncracked section"))
                checks.add(TankSafetyCheck("Stage II Steel (${s.name})", s.asProvided, s.asRequired, "mm2/m", stage2Safe(s), "the tank design notes: 1.5 x working, J = 0.826, beta_cr = ${"%.2f".format(s.betaCr)}"))
            }
        }

        // The notes detail 5-10 bars/m; a section needing more than 10 bars/m is under-sized, so its
        // Stage II row fails (increase the member thickness) even when the raw areas compare safe.
        listOf(sec1, vertWater, vertAir, horizWater, horizAir).forEach { s ->
            if (s.barsPerM > 10) warnings.add("${s.name}: ${s.barsPerM} bars/m is over the 5-10 bars/m detailing rule (the tank design notes); increase the member thickness")
        }
        listOf(sec1, sec2, sec4).forEach { s ->
            checks.add(TankSafetyCheck("Stage I Water-Tightness (${s.name})", s.ft, s.fctAllow, "MPa", s.stage1Pass, "the tank design notes: ft <= fct, uncracked section"))
        }
        listOf(
            "Floor (sec 1-1)" to sec1,
            "Wall vertical, water face" to vertWater,
            "Wall vertical, air face" to vertAir,
            "Wall horizontal, water face" to horizWater,
            "Wall horizontal, air face" to horizAir
        ).forEach { (label, s) ->
            checks.add(TankSafetyCheck("Stage II Steel ($label)", s.asProvided, s.asRequired, "mm2/m", stage2Safe(s), "the tank design notes: 1.5 x working, J = 0.826, beta_cr = ${"%.2f".format(s.betaCr)}"))
        }
        allowableBearing?.let { qa ->
            checks.add(TankSafetyCheck("Soil Bearing (user input)", fGross, qa, "kN/m2", fGross <= qa + 1e-9, "the tank design notes: f_gross = SigmaW/A vs the allowable bearing entered by the user"))
        }
        if (underground && gwtDepthM != null) {
            val hGwt = (H - gwtDepthM).coerceIn(0.0, H)
            if (hGwt > 0.0) {
                val wEmpty = tf / 1000.0 * CONCRETE_DENSITY * a + perim * H * tw / 1000.0 * CONCRETE_DENSITY + 3.0 * perim
                upliftFs = wEmpty / (a * hGwt * GAMMA_W_NOTES)
                checks.add(TankSafetyCheck("Uplift, empty tank (user GWT)", upliftFs, 1.5, "-", upliftFs >= 1.5, "the tank design notes: weight/buoyancy >= 1.5 with groundwater"))
            }
        }

        codeNotes.add("Rested/underground rectangular tank: two-way strips + moment distribution (the tank design notes)")
        codeNotes.add("tw = panel short span/16 min 250 mm; tf = floor span/12 min 400 mm; Stage I sizing sqrt(M*10^3/factor) rounded up to 50 mm (the tank design notes)")
        codeNotes.add("Loads: gamma_w = 10, gamma_c = 25 kN/m3, top ring beam 3 kN/m' (the tank design notes); f_gross = ${"%.1f".format(fGross)}, f_net = ${"%.1f".format(fNet)} kN/m2")
        codeNotes.add("Stage II: 1.5 x working, J = 0.826, beta_cr by bar diameter and face category (the tank design notes)")
        if (underground) codeNotes.add("During-repair case: empty tank + earth pressure ka = 1/3, gamma_soil = 18 kN/m3 (the tank design notes)")
        fun bars(s: StripSection) = "${s.barsPerM}Ø${s.dia.toInt()}/m'"
        codeNotes.add("Floor: ${bars(sec1)} both ways, both faces; wall vertical: water ${bars(vertWater)}, air ${bars(vertAir)}; wall horizontal: water ${bars(horizWater)}, air ${bars(horizAir)}; 4Ø22 corner bars (the tank design notes)")

        val wallVertical = ReinforcementResult(
            astRequired = vertWater.asRequired, astProvided = vertWater.asProvided,
            barDiameter = vertWater.dia, numberOfBars = vertWater.barsPerM,
            // ties carry the other wall direction for the screen: the governing horizontal set
            tiesDiameter = horizWater.dia, tiesSpacing = floor((1000.0 / horizWater.barsPerM) / 10.0) * 10.0,
            isSafe = vertWater.asProvided >= vertWater.asRequired - 1e-6 && vertAir.asProvided >= vertAir.asRequired - 1e-6,
            utilizationRatio = vertWater.asRequired / vertWater.asProvided,
            spacing = floor((1000.0 / vertWater.barsPerM) / 10.0) * 10.0,
            warnings = warnings, codeNotes = codeNotes,
            description = "V water: ${bars(vertWater)}, V air: ${bars(vertAir)}, H water: ${bars(horizWater)}, H air: ${bars(horizAir)}"
        )
        val baseRft = ReinforcementResult(
            astRequired = sec1.asRequired, astProvided = sec1.asProvided,
            barDiameter = sec1.dia, numberOfBars = sec1.barsPerM,
            tiesDiameter = sec1.dia, tiesSpacing = floor((1000.0 / sec1.barsPerM) / 10.0) * 10.0,
            isSafe = sec1.asProvided >= sec1.asRequired - 1e-6,
            utilizationRatio = sec1.asRequired / sec1.asProvided,
            spacing = floor((1000.0 / sec1.barsPerM) / 10.0) * 10.0,
            warnings = warnings, codeNotes = codeNotes,
            description = "${bars(sec1)} each way, both faces"
        )
        // Quantities from the designed bars (kg = As[mm2/m] * length[m] * 0.00785), both faces where the
        // tank design notes detail both faces; ring beam cage not designed by the notes' strip method.
        val steelKg = (4.0 * sec1.asProvided * a +
            (vertWater.asProvided + vertAir.asProvided + horizWater.asProvided + horizAir.asProvided) * perim * H) * 0.00785
        val concreteM3 = perim * H * tw / 1e6 + a * tf / 1e6 + 0.25 * 0.5 * perim // walls + floor + ring beam

        return TankResult(
            wallThickness = tw, baseThickness = tf,
            wallReinforcement = wallVertical, baseReinforcement = baseRft,
            capacityM3 = a * hW,
            concreteVolume = concreteM3, steelWeight = steelKg, cost = 0.0,
            isSafe = checks.none { !it.isSafe },
            pressure = GAMMA_W_NOTES * hW,
            maxMomentWall = full.mSupport,
            maxShearWall = full.rb,
            factorOfSafetyUplift = upliftFs,
            structuralSystem = if (underground) "Underground Rectangular - Two-Way Strips + Earth Pressure (the tank design notes)"
            else "Ground Rectangular - Two-Way Strips (the tank design notes)",
            recommendations = listOf(
                "Water-stop في مفاصل التقاء الحوائط بالقاعدة (the tank design notes, تفاصيل التسليح)",
                "اختبار التسريب قبل الردم (للخزانات تحت الأرض)"
            ),
            safetyChecks = checks, warnings = warnings, coverMm = 40.0 // the tank design notes' Stage II cover
        )
    }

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
