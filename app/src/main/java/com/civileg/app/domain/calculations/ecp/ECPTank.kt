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
import com.civileg.app.domain.entities.CheckDirection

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
        /**
         * ECP 203-2025 Table 21-2: min cover for concrete continuously wet or in contact with water, cast in place, 35 mm.
         */
        internal const val WATER_CONTACT_COVER = 35.0
        /**
         * ECP 203-2025 clause 4-3-2-4 item 2: a slab fixed on the ground takes 0.15% of b.t on its bottom face at every
         * thickness, and on its top face the previous item's band. One rule for both base shapes.
         */
        internal const val BASE_BOTTOM_RHO_MIN = 0.0015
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
            designCircularWall(L, B, H, hW, fcu, fy, wallThickness, warnList, codeNotes)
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
            // Computed forces stay informational: the 1.25 acceptance limit has no printed source, so no pass/fail is claimed.
            safetyChecks.add(TankSafetyCheck(
                "Uplift Safety Factor (informational)", upliftFS, 1.25, "-",
                false, "NOT ASSESSED: weight/buoyancy ratio is computed (groundwater at the surface assumed); the 1.25 acceptance limit is an app value, not a code value",
                notAssessed = true
            ))
            // What the underground answer does and does not reach. The engine adds the buoyancy row above and nothing else:
            // no lateral earth pressure, no groundwater load, no change to any wall or base design. An underground tank
            // read as designed for the soil it sits in would be a false claim, so the sheet says so in words.
            warnList += Warn(
                "الخزان تحت الأرض: لا يُضاف ضغط التربة ولا المياه الجوفية إلى التصميم - الجدران والقاعدة محسوبتان لحمل الماء فقط، وبند الطفو استرشادي",
                "Underground tank: lateral earth pressure and groundwater are not added to the design. The walls and base are designed for the water load only, and the buoyancy row is informational"
            )
        }

        val isSafe = safetyChecks.none { !it.isSafe && !it.notAssessed }

        // 9. التوصيات
        recommendations.add("استخدام SBR أو Water-stop في المفاصل الإنشائية")
        recommendations.add("الغطاء ${tankCover(fcu).toInt()}mm: يحكمه جدول 21-2 (خرسانة ملامسة للماء) وهو أكبر من غطاء التحكم في الشروخ (جدول 4-13، القسم 3). تطبيق ${tankCover(fcu).toInt()}mm على كل الأوجه قرار من التطبيق (محافظ) لأن النص قُرئ على أنه يخص وجه الماء فقط. القيمة لخزانات المياه العذبة من القسم 3 فقط")
        codeNotes.add("Cover ${tankCover(fcu).toInt()} mm: governed by Table 21-2 (concrete in contact with water), which exceeds the crack-control cover (Table 4-13, Section 3). ${tankCover(fcu).toInt()} mm on every face is an app decision (conservative): the print was read as applying to the water-side face only. The value covers fresh-water Section 3 tanks only.")
        // The cover carries a condition the page cannot ask about: Table 21-2's water-contact row assumes water without a
        // high chloride concentration, and high chlorides send the cover to Tables 22-2 and 24-2. Warnings are what reaches
        // the PDF and the sheet, so the condition travels with the number instead of staying in a code note nobody renders.
        warnList += Warn(
            "الغطاء مشروط: صف الماء في الجدول 21-2 يفترض ماءً بلا تركيزات كلوريد عالية؛ ومع التركيزات العالية يحكم الجدولان 22-2 و24-2 والغطاء أكبر. الصفحة لا تسأل عن كيمياء الماء",
            "The cover is conditional: Table 21-2's water-contact row assumes water without a high chloride concentration; with high chlorides Tables 22-2 and 24-2 govern and the cover is larger. This page does not ask for the water chemistry"
        )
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
                // No soil analysis exists in this engine: the underground case adds the buoyancy row only. The string
                // used to claim "Soil + Hydrostatic" and nothing computed the soil.
                TankType.RECTANGULAR_UNDERGROUND -> "Underground Rectangular - Water Load Only (no earth-pressure model)"
                TankType.CIRCULAR_UNDERGROUND -> "Underground Circular - Water Load Only (no earth-pressure model)"
                TankType.RECTANGULAR -> "Rectangular Tank - Cantilever Method"
                TankType.CIRCULAR -> "Circular Tank - Hoop Tension Method"
            },
            recommendations = recommendations,
            safetyChecks = safetyChecks,
            warnings = warnList.map { it.display }, warningsEn = warnList.map { it.en },
            coverMm = tankCover(fcu)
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
        val cover = tankCover(fcu)
        val maxMoment = GAMMA_W * hW * hW * hW / 6.0      // kN.m/m working
        val maxShear = GAMMA_W * hW * hW / 2.0            // kN/m working
        val Mu = maxMoment * LOAD_FACTOR_RECT
        val des = designWaterFlexure(Mu * 1e6, fcu, fy, wallThickness, cover) { d ->
            tankWallVerticalMin(d, wallThickness, fy).area
        }
        val d = des.d
        val verticalFloor = tankWallVerticalMin(d, wallThickness, fy)
        val horizontalFloor = tankWallHorizontalMin(wallThickness, fy)
        val K_bal = ECP2025FlexureLimits.kMax(fy)   // ECP 203-2025 Table 4-1
        if (des.K > K_bal) warnList += Warn("المقطع مفرط التسليح - يُنصح بزيادة سمك الجدار", "Section is over-reinforced - increase wall thickness")
        if (!betaCrTabulated(fy)) warnList += Warn("fy = ${fy.toInt()} ليس في جداول βcr (240/350/420): التسليح استرشادي (بدون ضبط الشروخ) ولا يُعتمد", "fy = ${fy.toInt()} is not in the beta_cr tables (240/350/420): reinforcement is indicative (no crack control) and not for approval")
        if (des.minGoverned) codeNotes.add("حكم التسليح الأدنى: max(ρmin = ${"%.3f".format(des.rhoMin * 100)}%·b·t (ECP 203-2025), 5Φ12/m (the tank design notes))")

        val barDiameter = des.dia
        val spacing = des.spacing
        val asRequired = des.asRequired
        val asProvided = des.asProvided
        val barsPerMeter = ceil(1000.0 / spacing).toInt()

        // Horizontal steel, each face: rho_min*b*t
        val asHorizontal = max(horizontalFloor.area, 5.0 * PI * 10.0 * 10.0 / 4.0)  // >= 5Φ10/m secondary steel (the tank design notes)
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
        val rhoFloor = verticalFloor.area / (b * wallThickness)
        safetyChecks.add(TankSafetyCheck(
            "Wall Reinforcement Ratio", rho * 100.0, rhoFloor * 100.0, "%",
            rho >= rhoFloor - 1e-9, "ECP 203-2025: the governing minimum is the " + verticalFloor.rule, direction = CheckDirection.MINIMUM
        ))

        codeNotes.add(CodeReference.ECP.TANK_HYDROSTATIC)
        codeNotes.add("Wall: cantilever, M = γw·h³/6, Mu = 1.4·M (the tank design notes; factor ECP 203-2025 Eq 3-3)")
        codeNotes.add("As = Mu/(βcr·fy/γs·z), βcr = ${"%.2f".format(des.beta)} (ECP 203-2025 Table 4-14/4-15); cover ${cover.toInt()} mm (Table 21-2 over Table 4-13)")
        codeNotes.add("Vertical minimum " + "%.0f".format(verticalFloor.area) + " mm2/m governed by the " + verticalFloor.rule)
        codeNotes.add("Horizontal minimum " + "%.0f".format(horizontalFloor.area) + " mm2/m governed by the " + horizontalFloor.rule)
        codeNotes.add("Vertical: ${barsPerMeter}Ø${barDiameter.toInt()} @ ${spacing.toInt()}mm")
        codeNotes.add("Horizontal (each face): ${hBarsPerMeter}Ø${hBarDia.toInt()} @ ${hSpacing.toInt()}mm")

        return ReinforcementResult(
            astRequired = asRequired,
            astProvided = asProvided,
            barDiameter = barDiameter,
            numberOfBars = barsPerMeter,
            tiesDiameter = hBarDia,
            tiesSpacing = hSpacing,
            isSafe = shearCheck && crackSafe && rho >= rhoFloor - 1e-9,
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
        val d = wallThickness - tankCover(fcu) - 8.0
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

        // الحد الأدنى - the hoop is wholly in tension and the vertical is the bending direction, so they take different rows
        val hoopFloor = tankWallHoopMin(wallThickness, fy)
        val vertFloor = tankWallVerticalMin(d, wallThickness, fy)
        asHoopRequired = max(asHoopRequired, hoopFloor.area)
        asVerticalRequired = max(asVerticalRequired, vertFloor.area)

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
        codeNotes.add("Hoop minimum " + "%.0f".format(hoopFloor.area) + " mm2/m governed by the " + hoopFloor.rule)
        codeNotes.add("Vertical minimum " + "%.0f".format(vertFloor.area) + " mm2/m governed by the " + vertFloor.rule)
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
        isCircular: Boolean, isUnderground: Boolean,
        warnList: MutableList<Warn>, codeNotes: MutableList<String>,
        safetyChecks: MutableList<TankSafetyCheck>
    ): ReinforcementResult {
        val b = 1000.0
        if (!isCircular) return designRectBase(L, B, hW, fcu, fy, baseThickness, wallThickness, warnList, codeNotes)
        val d = baseThickness - tankCover(fcu) - 8.0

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
        // The cantilever base is in tension on its top face. That face is in hoop tension exactly as the wall's hoop is,
        // so it takes Table 6-14's wholly-in-tension row as its floor, with the band and the 0.15% under it - not the
        // ground-slab band alone, which would be the right rule for the wrong stress state.
        val baseFloor = tankCircularBaseMin(baseThickness, fy)
        if (asRequired < baseFloor.area) {
            asRequired = baseFloor.area
            codeNotes.add("تم تطبيق التسليح الأدنى لسطح القاعدة المعرض للشد " + "%.0f".format(baseFloor.area) + " مم²/م (" + baseFloor.rule + ")")
        }
        // The circular base is modelled with one layer, so the bottom face's own minimum is stated and not designed: it is
        // not in the bar schedule, and saying so is what stops the number being read as a second layer.
        val bottomFloor = tankBaseMin(baseThickness, topFaceGoverns = false)
        codeNotes.add("Circular base bottom face: minimum " + "%.0f".format(bottomFloor.area) + " mm2/m each way (" + bottomFloor.rule + "). The circular base is modelled with one layer, so this bottom layer is a stated value and is not in the bar schedule.")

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
     * The one cover every tank path uses (design depth, shear depth, bar schedule, sheet and drawing). The code asks for the
     * crack-control cover (Table 4-13) and the durability cover (Table 21-2) at once, so the larger governs: 35 mm.
     * Applying it on every face is an app decision (conservative): the print was read as applying to the water side only.
     */
    internal fun tankCover(fcu: Double): Double = max(coverSection3(fcu), WATER_CONTACT_COVER)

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

    /** One minimum-steel floor: the area per metre it demands and the rule that demands it, so the sheet can name the winner. */
    internal class SteelFloor(val area: Double, val rule: String)

    /**
     * ECP 203-2025 Table 6-14 (printed 6-62), wholly-in-tension row: 0.80% for ordinary steel, 0.45% for high-strength.
     * This is the row a circular wall's hoop falls under, because internal pressure puts it in pure tension.
     */
    internal fun rho614WhollyInTension(fy: Double): Double = if (fy <= 300.0) 0.0080 else 0.0045

    /** Table 6-14 bending row, steel on the tension face: 0.25% / 0.18% / 0.15%. The clause also sets a 0.40% total. */
    internal fun rho614BendingTensionFace(fy: Double): Double = when {
        fy <= 300.0 -> 0.0025
        fy <= 400.0 -> 0.0018
        else -> 0.0015
    }

    /**
     * Total vertical steel per metre in a tank wall, rectangular or circular. The greatest of:
     *  - the water-retaining band, clause 4-3-2-4 (هـ-1), rhoMinSection3(t) of b.t;
     *  - 0.50% of A_c,req as clause 6-2-5-6-1 prints it, the concrete area the design requires (b.d);
     *  - 0.50% of b.t, the app's own conservative addition, kept because dropping it would reduce steel. Not a clause value;
     *  - Table 6-14's bending row with the clause's 0.40% total floor.
     * The greatest governs, and the rule that produced it travels with the number.
     */
    internal fun tankWallVerticalMin(d: Double, t: Double, fy: Double): SteelFloor {
        val b = 1000.0
        return listOf(
            SteelFloor(rhoMinSection3(t) * b * t, "clause 4-3-2-4 (هـ-1) band, " + "%.3f".format(rhoMinSection3(t) * 100) + "% of b.t"),
            SteelFloor(0.005 * b * d, "clause 6-2-5-6-1, 0.50% of A_c,req = b.d"),
            SteelFloor(0.005 * b * t, "app addition, 0.50% of b.t (conservative, not a clause value)"),
            SteelFloor(max(rho614BendingTensionFace(fy), 0.0040) * b * t, "Table 6-14 bending row with its 0.40% total")
        ).maxBy { it.area }
    }

    /**
     * Hoop steel of a circular wall under internal pressure: the section is wholly in tension, so Table 6-14's
     * wholly-in-tension row applies, with the band and the same 0.50% floor under it. A_c,req in pure tension is b.t.
     */
    internal fun tankWallHoopMin(t: Double, fy: Double): SteelFloor {
        val b = 1000.0
        return listOf(
            SteelFloor(rhoMinSection3(t) * b * t, "clause 4-3-2-4 (هـ-1) band"),
            SteelFloor(rho614WhollyInTension(fy) * b * t, "Table 6-14 wholly-in-tension row, " + "%.2f".format(rho614WhollyInTension(fy) * 100) + "% of b.t"),
            SteelFloor(0.005 * b * t, "clause 6-2-5-6-1, 0.50% of A_c,req = b.t in pure tension")
        ).maxBy { it.area }
    }

    /** Horizontal steel each face: the band, or clause 6-2-5-6-2 (0.30% at fy 240, 0.25% at fy 350 and above). */
    internal fun tankWallHorizontalMin(t: Double, fy: Double): SteelFloor {
        val b = 1000.0
        return listOf(
            SteelFloor(rhoMinSection3(t) * b * t, "clause 4-3-2-4 (هـ-1) band"),
            SteelFloor((if (fy <= 300.0) 0.0030 else 0.0025) * b * t, "clause 6-2-5-6-2")
        ).maxBy { it.area }
    }

    /**
     * Base minimum steel per metre, one rule for both base shapes: clause 4-3-2-4 item 2. The top face takes the
     * previous item's band, the bottom face takes 0.15% of b.t at every thickness, and the face whose moment governs
     * takes that face's minimum. The tank design notes' 5 bars of 12 mm per metre sits under both.
     */
    internal fun tankBaseMin(t: Double, topFaceGoverns: Boolean): SteelFloor {
        val b = 1000.0
        val notesFloor = 5.0 * PI * 12.0 * 12.0 / 4.0
        return if (topFaceGoverns)
            SteelFloor(
                max(rhoMinSection3(t) * b * t, notesFloor),
                "clause 4-3-2-4 (هـ-1) band on the top face, " + "%.3f".format(rhoMinSection3(t) * 100) + "% of b.t"
            )
        else
            SteelFloor(
                max(BASE_BOTTOM_RHO_MIN * b * t, notesFloor),
                "clause 4-3-2-4 item 2, 0.15% of b.t on the bottom face"
            )
    }

    /**
     * Minimum steel per metre on the tension face of a circular base, which is in hoop tension like the wall's hoop and
     * is floored by the same row. The greatest of Table 6-14's wholly-in-tension row, the 4-3-2-4 band, the 0.15% the
     * same clause sets for a bottom face, and the tank notes' 5 bars of 12 mm per metre. Every one is a floor, so none
     * of them can collapse because another is small, and the rule that produced the bar is named with it.
     */
    internal fun tankCircularBaseMin(t: Double, fy: Double): SteelFloor {
        val b = 1000.0
        return listOf(
            SteelFloor(rho614WhollyInTension(fy) * b * t, "Table 6-14 wholly-in-tension row, " + "%.2f".format(rho614WhollyInTension(fy) * 100) + "% of b.t on the face in tension"),
            SteelFloor(rhoMinSection3(t) * b * t, "clause 4-3-2-4 (هـ-1) band"),
            SteelFloor(BASE_BOTTOM_RHO_MIN * b * t, "clause 4-3-2-4 item 2, 0.15% of b.t"),
            SteelFloor(5.0 * PI * 12.0 * 12.0 / 4.0, "the tank design notes' 5 bars of 12 mm per metre")
        ).maxBy { it.area }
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
        /** A minimum that depends on the effective depth, because the clause it comes from is a share of A_c,req. */
        minAreaAt: (d: Double) -> Double = { 0.0 }
    ): FlexureDesign {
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
            val asReq = max(max(asFlex, asMin), minAreaAt(d))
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
        warnList: MutableList<Warn>, codeNotes: MutableList<String>
    ): ReinforcementResult {
        val cover = tankCover(fcu)
        val ls = min(L, B)
        val r = max(L, B) / ls
        val alpha = if (r >= 2.0) 1.0 else r.pow(4) / (1.0 + r.pow(4))
        val wf = baseThickness / 1000.0 * CONCRETE_DENSITY + GAMMA_W * hW
        val supportM = GAMMA_W * hW * hW * hW / 6.0
        val spanM = alpha * wf * ls * ls / 8.0 - supportM
        val m = max(supportM, spanM)
        // One bar set, placed on the face whose moment governs, and the minimum that applies is that face's minimum:
        // clause 4-3-2-4 (هـ-1) on the top face (support moment at the wall), item 2 (0.15% of b.t) on the bottom face.
        val supportGoverns = supportM >= spanM
        val baseFloor = tankBaseMin(baseThickness, topFaceGoverns = supportGoverns)
        val des = designWaterFlexure(m * LOAD_FACTOR_RECT * 1e6, fcu, fy, baseThickness, cover) { baseFloor.area }
        val barsPerMeter = ceil(1000.0 / des.spacing).toInt()
        codeNotes.add("Base minimum steel " + "%.0f".format(baseFloor.area) + " mm2/m governed by the " + baseFloor.rule + " (" + (if (supportGoverns) "support moment governs" else "span moment governs") + ")")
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
