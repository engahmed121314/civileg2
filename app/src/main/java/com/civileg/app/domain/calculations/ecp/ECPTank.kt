package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.Warn
import com.civileg.app.domain.calculations.warnEn

import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.calculations.base.TankDesign
import com.civileg.app.domain.calculations.base.TankResult
import com.civileg.app.domain.calculations.base.TankSafetyCheck
import com.civileg.app.domain.calculations.base.upliftRatioNoLimit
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
        // ECP 203-2025 Tables 4-14/4-15: حد إجهاد تشغيل الحديد للتحكم في التشرخ،
        // أسطح شد القسمين الثالث والرابع (خزانات). كل زوج: [أقصى قطر سيخ مم، إجهاد تشغيل مسموح ن/مم²]
        // Table 4-14 is the fy = 240 table. Table 4-15 is the fy = 350 / 420 table, and its stress column is
        // shared by both of those grades; only beta_cr is split by grade there.
        private val CRACK_STRESS_HG = arrayOf(
            doubleArrayOf(10.0, 220.0), doubleArrayOf(12.0, 200.0), doubleArrayOf(18.0, 180.0),
            doubleArrayOf(22.0, 160.0), doubleArrayOf(25.0, 140.0), doubleArrayOf(32.0, 120.0)
        )
        private val CRACK_STRESS_MILD = arrayOf(
            doubleArrayOf(16.0, 140.0), doubleArrayOf(20.0, 120.0), doubleArrayOf(32.0, 100.0)
        )

        /**
         * إجهاد التشغيل المسموح من جدولي 4-14 و4-15 — للدرجات المجدولة فقط.
         *
         * Allowable service steel stress, ECP 203-2025 Tables 4-14 / 4-15, for a tabulated grade only: Table 4-14
         * covers fy = 240 and Table 4-15 covers fy = 350 and 420, and the footnote caps sections 3 and 4 at
         * fy <= 420. The tabulated diameter is the largest bar that stress is allowed for, so a diameter between
         * two tabulated ones takes the next larger tabulated row: the table steps on bar diameter, it does not
         * interpolate. A grade or a diameter the tables do not cover returns NaN, not tabulated: the nearest row
         * is never carried over to a value the tables do not state.
         */
        internal fun allowableServiceStress(barDiameter: Double, fy: Double): Double {
            val table = when (fy) {
                240.0 -> CRACK_STRESS_MILD
                350.0, 420.0 -> CRACK_STRESS_HG
                else -> return Double.NaN
            }
            return (table.firstOrNull { barDiameter <= it[0] } ?: return Double.NaN)[1]
        }

        private const val GAMMA_Q_WATER = 1.4 // ECP 203-2025 §3-2-1-1 Eq 3-3 note (printed 3-3): للسوائل المحصورة داخل عناصر محددة الأبعاد مثل الخزانات تُستبدل 1.60E بالقيمة 1.40E

        /**
         * نسبة تسليح وجه الشد في الانحناء، البند 6-2-5-6-1: 0.25% للصلب الطري، و0.15% عند fcu ≤ 30 و0.18% عند fcu ≥ 40
         * للصلب عالي المقاومة باستيفاء خطي بينهما. درجة بين العمودين تأخذ عمود الصلب الطري (الحد الأحفظ).
         */
        internal fun tensionFaceRatio(fy: Double, fcu: Double): Double = when {
            fy < 350.0 -> 0.0025
            fcu <= 30.0 -> 0.0015
            fcu >= 40.0 -> 0.0018
            else -> 0.0015 + 0.0003 * (fcu - 30.0) / 10.0
        }

        /**
         * النسبة الكلية للتسليح الأفقي في الحوائط، البند 6-2-5-6-2: 0.30% للصلب 240 و0.25% للصلب 350 فأكثر من مساحة
         * القطاع الفعلي. درجة بين العمودين تأخذ عمود 240 (الحد الأحفظ).
         */
        internal fun rhoHorizontalTotal(fy: Double): Double = if (fy >= 350.0) 0.0025 else 0.0030

    /**
     * البند 6-2-5-6-1: النسبة الكلية للتسليح الرأسي لا تقل عن 0.50% من مساحة القطاع المطلوبة A_creq، ولا تزيد
     * على 4% من مساحة القطاع الفعلي، والقطر لا يقل عن 10 مم، والمسافة بين الأسياخ لا تزيد على 250 مم.
     */
    internal const val MIN_TOTAL_VERTICAL_RATIO = 0.0050
    internal const val MAX_VERTICAL_SPACING = 250.0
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
                "The floor is treated as a slab carried on all four wall lines with equal fixity both ways once the designer confirms it (square plan: alpha = beta = 0.5)",
                notAssessed = !floorSupportConfirmed
            ))
            codeNotes.add("Exposure: water-retaining tank = Section 3 (ECP 203-2025 Table 4-11 item ج); seawater/aggressive exposure (Section 4) is not modelled")
        } else {
            safetyChecks.add(TankSafetyCheck(
                "Circular Tank Method", 0.0, 1.0, "-", false,
                "Circular wall/base model (hoop moment = gamma_w*h^3/15, H/12 thickness) has no printed source; factor 1.40 (Eq 3-3) and the code's printed minimum steel are applied",
                notAssessed = true
            ))
        }
        val wallDesignResult = if (isCircular) {
            designCircularWall(L, B, H, hW, fcu, fy, wallThickness, warnList, codeNotes, safetyChecks)
        } else {
            designRectangularWall(L, B, H, hW, fcu, fy, wallThickness, warnList, codeNotes, safetyChecks)
        }

        // 5. تصميم القاعدة
        val baseDesignResult = designBase(
            L, B, H, hW, fcu, fy, baseThickness, wallThickness,
            isCircular, isUnderground, warnList, codeNotes, safetyChecks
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
            safetyChecks.add(upliftRatioNoLimit(upliftFS))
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

        // Horizontal steel, each face. Its minimum is not the vertical one: the printed rules that bear on it are
        // the 4-3-4-7 (e)(1) band, per face and per direction, and half of the 6-2-5-6-2 horizontal total (0.30%
        // for fy 240, 0.25% for fy >= 350, of the actual section). Reading it off the vertical minimum would carry
        // the 0.50% floor of 6-2-5-6-1 into the horizontal direction, which that clause does not cover.
        val rhoMinHorizontal = max(rhoMinSection3(wallThickness), rhoHorizontalTotal(fy) / 2.0)
        val asHorizontal = max(rhoMinHorizontal * b * wallThickness, 5.0 * PI * 10.0 * 10.0 / 4.0)  // >= 5Φ10/m secondary steel (the tank design notes)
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

        // Crack control by service steel stress limit, ECP 203-2025 Tables 4-14/4-15, unfactored moment
        val fsService = maxMoment * 1e6 / (asProvided * des.lever)
        val fsAllowable = allowableServiceStress(barDiameter, fy)
        // Assessed only inside the stack's sourced scope: tabulated grade (fy 240/350/420) and wall height <= 3.0 m;
        // outside it the row is shown but NOT ASSESSED (not a strength failure).
        val crackAssessed = betaCrTabulated(fy) && max(H, hW) <= MAX_CANTILEVER_WALL_H + 1e-9
        val crackSafe = fsService <= fsAllowable || !crackAssessed
        safetyChecks.add(TankSafetyCheck(
            "Service Steel Stress (Crack)", fsService, fsAllowable, "MPa",
            fsService <= fsAllowable,
            "Service steel stress limit by bar diameter, ECP 203-2025 Tables 4-14 (fy 240) and 4-15 (fy 350/420), " +
                "exposure 3&4: a diameter between tabulated ones takes the next larger tabulated diameter, and a " +
                "grade or a diameter the tables do not cover is not tabulated",
            notAssessed = !crackAssessed
        ))

        // The bar call above is per face and two faces are built (BbsGenerator counts both). The vertical total the
        // printed rules limit is the sum of the two faces, so the row reports that sum against both rules that set it:
        // Table 6-14's bending row (sum of the two faces not less than 0.40%) and 6-2-5-6-1 (0.50% of A_creq, taken
        // on b·t here, which is not smaller than A_creq for the same section). 0.50% is the greater, so it governs.
        val rho = asProvided / (b * wallThickness)
        val rhoTotalTwoFaces = 2.0 * rho
        val rhoTotalMin = maxOf(0.0040, MIN_TOTAL_VERTICAL_RATIO)
        safetyChecks.add(TankSafetyCheck(
            "Wall Reinforcement Ratio", rhoTotalTwoFaces * 100.0, rhoTotalMin * 100.0, "%",
            rhoTotalTwoFaces >= rhoTotalMin - 1e-9,
            "Total vertical across the two faces built, each face ${barsPerMeter}Ø${barDiameter.toInt()}@${spacing.toInt()}mm: " +
                "Table 6-14 bending row requires the sum of the two faces not less than 0.40%, and 6-2-5-6-1 requires " +
                "0.50% of A_creq (taken on b·t here, which is not smaller than A_creq for the same section), so 0.50% governs"
        ))

        codeNotes.add(CodeReference.ECP.TANK_HYDROSTATIC)
        codeNotes.add("Wall: cantilever, M = γw·h³/6, Mu = 1.4·M (the tank design notes; factor ECP 203-2025 Eq 3-3)")
        codeNotes.add("As = Mu/(βcr·fy/γs·z), βcr = ${"%.2f".format(des.beta)} (ECP 203-2025 Table 4-14/4-15); cover ${cover.toInt()} mm (Table 4-13)")
        codeNotes.add("Vertical: ${barsPerMeter}Ø${barDiameter.toInt()} @ ${spacing.toInt()}mm, each face (two faces built)")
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
        warnList: MutableList<Warn>, codeNotes: MutableList<String>,
        safetyChecks: MutableList<TankSafetyCheck>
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

        val fs = fy / GAMMA_S

        // التسليح العمودي (للانحناء) أولاً: حدّا قطر وتباعد التسليح الحلقي يقاسان على سيخ التسليح الرأسي (البند 6-2-5-6-2)
        val Mu_Nmm = maxMoment * GAMMA_Q_WATER * 1e6
        // K-method حسب ECP 203
        val K = Mu_Nmm / (fcu * b * d * d)
        val leverArm = if (0.25 - K / 0.893 > 0) {
            d * (0.5 + sqrt(0.25 - K / 0.893))
        } else {
            d * 0.7
        }
        var asVerticalRequired = Mu_Nmm / (fs * leverArm)
        // الحد الأدنى للتسليح الرأسي: نسبة وجه الشد في الانحناء (البند 6-2-5-6-1)، وحد الجدران الخرسانية في القسم
        // الثالث لكل وجه واتجاه (البند 4-3-4-7 (هـ)(1))، ولا تقل عن نصف النسبة الكلية 0.40% (البند 6-2-5-6-1)
        val rhoVertBending = tensionFaceRatio(fy, fcu)
        val rhoVertSection3 = rhoMinSection3(wallThickness)
        val rhoMinVertical = verticalMinPerFace(wallThickness, fy, fcu)
        asVerticalRequired = max(asVerticalRequired, rhoMinVertical * b * wallThickness)
        val verticalMinSource = when {
            rhoVertSection3 >= maxOf(rhoVertBending, 0.0020) -> "the water-retaining wall minimum of clause 4-3-4-7 (e)(1)"
            rhoVertBending >= 0.0020 -> "the bending tension-face ratio of clause 6-2-5-6-1"
            else -> "half the 0.40% total vertical ratio of clause 6-2-5-6-1"
        }
        val (vertBarDia, vertSpacing) = selectBarsSafeECP(asVerticalRequired)
        val vertBarsPerMeter = ceil(1000.0 / vertSpacing).toInt()

        // التسليح الحلقي: الشد الحلقي المصمم، ثم الحد الأدنى، ثم إجهاد التشغيل
        // شد حلقي تصميمي: T × γQ = 1.40 (ECP 203-2025 Eq 3-3 note)
        var asHoopRequired = maxHoopTension * GAMMA_Q_WATER * 1000.0 / fs // mm²/m
        // الحد الأدنى للحلقة: الأكبر بين حد الجدران الخرسانية في القسم الثالث لكل وجه واتجاه (البند 4-3-4-7 (هـ)(1))
        // ونصف النسبة الكلية للتسليح الأفقي (البند 6-2-5-6-2)
        val rhoSection3 = rhoMinSection3(wallThickness)
        val rhoHalfHorizontal = rhoHorizontalTotal(fy) / 2.0
        val rhoMinHoop = max(rhoSection3, rhoHalfHorizontal)
        val asHoopMin = rhoMinHoop * b * wallThickness
        val hoopMinGoverned = asHoopMin > asHoopRequired + 1e-9
        asHoopRequired = max(asHoopRequired, asHoopMin)

        // حد تباعد التسليح الأفقي (البند 6-2-5-6-2): لا يزيد على 15 مرة قطر السيخ الرأسي أو 200 مم أيهما أصغر
        val hoopSpacingCap = min(15.0 * vertBarDia, 200.0)

        // جداول 4-14/4-15 مجدولة للصلب 240 و350 و420 فقط. لدرجة غير مجدولة لا يوجد إجهاد مسموح للمقارنة،
        // فلا يُصمَّم عليه ولا يُطلق تحذير ولا تُقرأ الحلقة غير آمنة: السطر يقرأ غير مُقيَّم مع سببه.
        val crackAssessed = betaCrTabulated(fy)

        // إجهاد التشغيل الحلقي: يُصمم له لا يُبلَّغ عنه فقط — تُرفع المساحة حتى يتحقق حد الجدول، ثم يُقرأ الإجهاد النهائي
        var hoopBarDia = 10.0
        var hoopSpacing = 200.0
        var asHoopProvided = 0.0
        var steelStress = 0.0
        var fsAllowable = 0.0
        var limitKnown = false
        var attempt = 0
        while (true) {
            val sel = selectHoopBars(asHoopRequired, hoopSpacingCap)
            hoopBarDia = sel.first
            hoopSpacing = sel.second
            asHoopProvided = (1000.0 / hoopSpacing) * (PI * hoopBarDia * hoopBarDia / 4.0)
            steelStress = maxHoopTension * 1000.0 / asHoopProvided // (kN/m -> N/m) / (mm²/m) = MPa
            if (!crackAssessed) break
            fsAllowable = allowableServiceStress(hoopBarDia, fy)
            // حد غير متاح لهذه الدرجة (NaN): لا مقارنة ولا تصميم عليه، فلا تُضخَّم المساحة بلا سبب.
            if (!fsAllowable.isFinite()) break
            limitKnown = true
            if (steelStress <= fsAllowable || attempt >= 8) break
            asHoopRequired = max(asHoopRequired * (steelStress / fsAllowable), asHoopRequired + 50.0)
            attempt++
        }
        val hoopBarArea = PI * hoopBarDia * hoopBarDia / 4.0
        val hoopBarsPerMeter = ceil(1000.0 / hoopSpacing).toInt()
        val crackCompared = crackAssessed && limitKnown
        val isCrackSafe = !crackCompared || steelStress <= fsAllowable

        // سطر إجهاد التشغيل: نفس السطر الذي يضيفه المسار المستطيل، فيصل إلى حكم الخزان بدل أن يبقى تحذيراً
        safetyChecks.add(TankSafetyCheck(
            "Service Steel Stress (Crack)",
            if (crackCompared) steelStress else 0.0,
            if (crackCompared) fsAllowable else 0.0,
            "MPa",
            if (crackCompared) steelStress <= fsAllowable else false,
            if (crackCompared) "ECP 203-2025 Tables 4-14/4-15: service steel stress limit by bar diameter, tension faces of exposure sections 3 and 4"
            else "ECP 203-2025 Tables 4-14/4-15 tabulate fy 240, 350 and 420 only; fy = ${"%.0f".format(fy)} has no allowable there, so the hoop service stress of ${String.format("%.1f", steelStress)} MPa is stated in the design notes and not compared",
            notAssessed = !crackCompared
        ))
        // حدا قطر وتباعد التسليح الأفقي (البند 6-2-5-6-2) كسطرين حقيقيين
        val hoopDiaLimit = max(8.0, 0.25 * vertBarDia)
        safetyChecks.add(TankSafetyCheck(
            "Hoop Bar Diameter", hoopBarDia, hoopDiaLimit, "mm", hoopBarDia >= hoopDiaLimit - 1e-9,
            "ECP 203-2025 clause 6-2-5-6-2: horizontal bar diameter not below 8 mm and not below 0.25 of the vertical bar diameter"
        ))
        safetyChecks.add(TankSafetyCheck(
            "Hoop Bar Spacing", hoopSpacing, hoopSpacingCap, "mm", hoopSpacing <= hoopSpacingCap + 1e-9,
            "ECP 203-2025 clause 6-2-5-6-2: horizontal bar spacing not above 15 vertical bar diameters or 200 mm"
        ))

        codeNotes.add(CodeReference.ECP.TANK_HYDROSTATIC)
        codeNotes.add("ECP 203-2025: hoop tension from the liquid pressure of Eq 3-3; hoop minimum per clause 4-3-4-7 (e)(1) per face and direction, not less than half the horizontal total of clause 6-2-5-6-2; service stress against Table 4-15")
        codeNotes.add("Max Hoop Tension T = γw×H×R = ${String.format("%.1f", maxHoopTension)} kN/m")
        codeNotes.add("Hoop minimum ρmin = ${"%.3f".format(rhoMinHoop * 100)}% of b·t per face, from ${if (rhoSection3 >= rhoHalfHorizontal) "the water-retaining wall minimum" else "half the horizontal total"}; ${if (hoopMinGoverned) "the minimum governs the hoop area" else "the hoop tension governs the hoop area"}")
        codeNotes.add("Hoop: ${hoopBarsPerMeter}Ø${hoopBarDia.toInt()} @ ${hoopSpacing.toInt()}mm, service stress ${String.format("%.1f", steelStress)} / ${String.format("%.1f", fsAllowable)} MPa")
        codeNotes.add("Vertical: ${vertBarsPerMeter}Ø${vertBarDia.toInt()} @ ${vertSpacing.toInt()}mm, minimum ρmin = ${"%.3f".format(rhoMinVertical * 100)}% of b·t per face from $verticalMinSource")

        if (crackCompared && !isCrackSafe) {
            warnList += Warn("التسليح الحلقي الموجود أقل من المطلوب - راجع الاختيار", "Provided hoop reinforcement is less than required - review the selection")
        }
        if (!crackCompared) {
            codeNotes.add("Hoop service stress ${String.format("%.1f", steelStress)} MPa is stated, not compared: ECP 203-2025 Tables 4-14/4-15 cover fy 240, 350 and 420 only")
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
        isCircular: Boolean, isUnderground: Boolean,
        warnList: MutableList<Warn>, codeNotes: MutableList<String>,
        safetyChecks: MutableList<TankSafetyCheck>
    ): ReinforcementResult {
        val b = 1000.0
        if (!isCircular) return designRectBase(L, B, hW, fcu, fy, baseThickness, wallThickness, warnList, codeNotes)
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
        // الحد الأدنى لتسليح الشد في القاعدة: نسبة وجه الشد في الانحناء (البند 6-2-5-6-1)، ولا تقل عن 5Φ12/م
        // من ملاحظات تصميم الخزانات، وهي نفس النسبة التي يستخدمها المسار المستطيل
        val rhoMinBase = tensionFaceRatio(fy, fcu)
        val asMin = max(rhoMinBase * b * baseThickness, 5.0 * PI * 12.0 * 12.0 / 4.0)
        if (asRequired < asMin) {
            asRequired = asMin
            codeNotes.add("تم تطبيق الحد الأدنى لتسليح الشد للقاعدة ρmin = ${"%.2f".format(rhoMinBase * 100)}% من b·t (ECP 203-2025 البند 6-2-5-6-1)")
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

    /**
     * الحد الأدنى للتسليح الرأسي في جدار خزان، لكل وجه: الأكبر بين نسبة وجه الشد في الانحناء (البند 6-2-5-6-1)،
     * وحد الجدران الخرسانية في القسم الثالث لكل وجه واتجاه (البند 4-3-4-7 (هـ)(1))، ونصف النسبة الكلية 0.40%
     * للتسليح الرأسي (البند 6-2-5-6-1).
     */
    internal fun verticalMinPerFace(t: Double, fy: Double, fcu: Double): Double =
        maxOf(tensionFaceRatio(fy, fcu), rhoMinSection3(t), 0.0020)

    /** A minimum-steel ratio together with the printed rule that produced it. */
    internal class MinSteelRule(val ratio: Double, val source: String)

    /** The governing minimum-steel ratio, the rule that produced it, and every printed rule that bore on it. */
    internal class MinSteelDecision(val ratio: Double, val source: String, val candidates: List<MinSteelRule>)

    /**
     * Vertical minimum steel for a wall face. Every printed rule that bears on it is listed and the greatest
     * governs:
     *  - 4-3-4-7 (e)(1) (printed 4-75): the thickness band, per face and per direction. That clause opens
     *    "نؤخذ أقل نسبة تسليح بالقطاعات الخرسانية في منشآت القسم الثالث والرابع", so it covers Section 3 and
     *    Section 4 alike, and Table 4-11 (printed 4-68) puts خزانات المياه under القسم الثالث item ج: a water
     *    tank is inside the band whichever section it is read as;
     *  - 6-2-5-6-1 (printed 6-61): "ألا تقل عن 0.50% من مساحة القطاع الخرساني المطلوبة في التصميم A_creq" - the
     *    clause's own floor on the TOTAL vertical ratio, so half of it per face when both faces carry the same
     *    bars. A_creq is not a separate input here; the floors in this file are taken on b*t, which is not
     *    smaller than A_creq for the same section;
     *  - Table 6-14 (printed 6-62) bending row: the tension-face ratio, 0.25% for fy 240 and 0.15% / 0.18% for
     *    fy >= 350 at fcu <= 30 / >= 40, with the sum of the two faces not less than 0.40%.
     * At every wall thickness this engine assesses the 0.50% floor governs: the band overtakes it only above
     * t about 467 mm, outside the 3.0 m cantilever scope.
     */
    internal fun governingVerticalRatio(fy: Double, fcu: Double, t: Double): MinSteelDecision {
        val candidates = mutableListOf(
            MinSteelRule(rhoMinSection3(t), "ECP 203-2025 4-3-4-7 (هـ)(1) (printed 4-75), per face and per direction"),
            MinSteelRule(MIN_TOTAL_VERTICAL_RATIO / 2.0, "ECP 203-2025 6-2-5-6-1 total 0.50% of A_creq (printed 6-61), half per face"),
            MinSteelRule(tensionFaceRatio(fy, fcu), "ECP 203-2025 Table 6-14 bending row, tension face (printed 6-62)")
        )
        val governing = candidates.maxByOrNull { it.ratio }!!
        return MinSteelDecision(governing.ratio, governing.source, candidates)
    }

    /**
     * Names the rule that produced a minimum-steel ratio and the value every other printed rule gave, so a later
     * change cannot delete the loser of the comparison on the grounds that the winner already covers it.
     */
    private fun minSteelNote(label: String, d: MinSteelDecision): String {
        val head = "$label: ρmin = ${"%.3f".format(d.ratio * 100)}%·b·t per face — ${d.source} governs"
        val others = d.candidates.filter { it.ratio < d.ratio - 1e-12 }
            .joinToString("; ") { "${"%.3f".format(it.ratio * 100)}% (${it.source})" }
        return if (others.isEmpty()) head else "$head; the other printed rules give $others"
    }

    /** ECP 203-2025 clause 4-3-4-7 (e)(1): 0.15% (t < 200) .. 0.30% (t >= 600), linear between, per face, per direction. */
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

    /**
     * betaCr for a tabulated fy only. Any other fy returns 1.0 (no crack-control reduction, indicative: the fy
     * applicability check fails). A diameter above the largest tabulated one returns NaN, not tabulated: the last
     * row is the ratio for a bar up to 32 mm, so carrying it over would credit a larger bar with a smaller bar's
     * ratio. That case is latent today only because the bar list this engine selects from stops at 25 mm.
     */
    internal fun betaCr(dia: Double, fy: Double): Double {
        val rows: List<Pair<Double, Double>> = when (fy) {
            240.0 -> listOf(16.0 to 1.00, 20.0 to 0.84, 32.0 to 0.69)
            350.0 -> listOf(10.0 to 1.00, 12.0 to 0.93, 18.0 to 0.85, 22.0 to 0.75, 25.0 to 0.65, 32.0 to 0.56)
            420.0 -> listOf(10.0 to 0.92, 12.0 to 0.83, 18.0 to 0.75, 22.0 to 0.67, 25.0 to 0.58, 32.0 to 0.50)
            else -> return 1.0
        }
        return (rows.firstOrNull { it.first >= dia } ?: return Double.NaN).second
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
            val spc = min(sp.coerceAtLeast(50.0), maxSpacing)
            val des = FlexureDesign(asReq, dia, spc, (1000.0 / spc) * area, d, beta, z, K, rhoMin, asMin >= asFlex)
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
        warnList: MutableList<Warn>, codeNotes: MutableList<String>
    ): ReinforcementResult {
        val cover = coverSection3(fcu)
        val ls = min(L, B)
        val r = max(L, B) / ls
        val alpha = if (r >= 2.0) 1.0 else r.pow(4) / (1.0 + r.pow(4))
        val wf = baseThickness / 1000.0 * CONCRETE_DENSITY + GAMMA_W * hW
        val supportM = GAMMA_W * hW * hW * hW / 6.0
        val spanM = alpha * wf * ls * ls / 8.0 - supportM
        val m = max(supportM, spanM)
        // The base slab is not a wall: Table 6-14 and 6-2-5-6-1 are wall rules, so the base keeps the
        // 4-3-4-7 (e)(1) band on the designed face and nothing else.
        val baseBand = MinSteelRule(rhoMinSection3(baseThickness), "ECP 203-2025 4-3-4-7 (هـ)(1) (printed 4-75), the base slab rule")
        val des = designWaterFlexure(
            m * LOAD_FACTOR_RECT * 1e6, fcu, fy, baseThickness, cover,
            MinSteelDecision(baseBand.ratio, baseBand.source, listOf(baseBand))
        )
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
            warnings = warnList.map { it.display },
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
    /**
     * أسياخ التسليح الحلقي: تُراعى المساحة المطلوبة وحد التباعد معاً. [spacingCap] هو حد البند 6-2-5-6-2
     * (15 مرة قطر السيخ الرأسي أو 200 مم أيهما أصغر)، فيُختار عدد الأسياخ الذي يحقق المساحة والحد في وقت واحد،
     * بدل أن يُختار التباعد من المساحة وحدها ثم يخالف الحد.
     */
    private fun selectHoopBars(asRequired: Double, spacingCap: Double): Pair<Double, Double> {
        val availableBars = listOf(10.0, 12.0, 14.0, 16.0, 18.0, 20.0, 22.0, 25.0)
        val barsForCap = ceil(1000.0 / spacingCap).toInt()
        for (dia in availableBars) {
            val area = PI * dia * dia / 4.0
            val barsForArea = ceil(asRequired / area).toInt()
            val n = max(barsForArea, barsForCap)
            val sp = (1000.0 / n).let { floor(it / 10.0) * 10.0 }
            if (sp >= 100.0) return dia to min(sp, 300.0)
        }
        val dia = availableBars.last()
        val area = PI * dia * dia / 4.0
        val n = max(ceil(asRequired / area).toInt(), barsForCap)
        return dia to max((1000.0 / n).let { floor(it / 10.0) * 10.0 }, 50.0)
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
