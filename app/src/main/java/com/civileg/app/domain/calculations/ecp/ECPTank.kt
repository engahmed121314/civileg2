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
         * ECP 203-2025 Table 2-21: min cover for concrete continuously wet or in contact with water, cast in place, 35 mm.
         */
        internal const val WATER_CONTACT_COVER = 35.0
        /**
         * ECP 203-2025 clause 4-3-2-7 item 2: the bottom face of a slab fixed on the ground takes 0.15% of b.t for every
         * thickness; its top face takes item 1. One rule for both base shapes.
         */
        internal const val BASE_BOTTOM_RHO_MIN = 0.0015
        private const val MIN_WALL_THICKNESS = 250.0 // the tank design notes: tw not less than 250 mm (rectangular)
        private const val MIN_BASE_THICKNESS = 250.0 // سمك أدنى للقاعدة mm
        /** "max(H/10 = 290, 250) = 290 mm", plus ", rounded up to 300 mm" when the 25 mm step moved the number. */
        private fun thicknessLine(rule: String, raw: Double, floor: Double, applied: Double): String {
            val nominal = max(raw, floor)
            val rounded = if (applied > nominal + 1e-9) ", rounded up to ${"%.0f".format(applied)} mm" else ""
            return "max($rule = ${"%.0f".format(raw)}, ${"%.0f".format(floor)}) = ${"%.0f".format(nominal)} mm$rounded"
        }

        /** Which branch of the app rule set the thickness: the ratio rule, the minimum, or both the same. */
        private fun thicknessGoverned(raw: Double, floor: Double, ruleName: String, floorName: String): String = when {
            raw > floor + 1e-9 -> "the $ruleName governed"
            raw < floor - 1e-9 -> "the $floorName governed"
            else -> "the rule and the minimum give the same thickness"
        }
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

    /**
     * The design for [type]. The only location the page asks about is whether the tank is underground: that decides the
     * buoyancy ratio and the backfill recommendation. The elevated case (a tank standing on columns) has no model here,
     * the page says so in words, and no branch below pretends to design one.
     */
    override fun calculateTank(
        length: Double,     // mm
        width: Double,      // mm
        height: Double,     // mm
        waterDepth: Double, // mm
        fcu: Double,
        fy: Double,
        type: TankType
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

        // 2. Thickness. An app rule, not a code clause: ECP 203-2025 has no located wall or base thickness sizing rule for
        // tanks, so the rule below is this app's choice and not a code requirement. The page prints the rule it applied and
        // which branch of it governed the number, because a rule applied but not admitted reads as a code rule on the sheet.
        val isCircular = type == TankType.CIRCULAR || type == TankType.CIRCULAR_GROUND ||
                type == TankType.CIRCULAR_UNDERGROUND
        val wallThickness: Double
        val baseThickness: Double
        val thicknessRule: String
        val thicknessBasis: String
        if (isCircular) {
            // circular: unchanged app rule (the design reference cover rectangular tanks only)
            val wallRaw = H / 12.0 * 1000
            val baseRaw = B / 10.0 * 1000
            wallThickness = max(wallRaw, 200.0).let { ceil(it / 25.0) * 25.0 }
            baseThickness = max(baseRaw, MIN_BASE_THICKNESS).let { ceil(it / 25.0) * 25.0 }
            thicknessRule = "t_w = max(H/12, 200 mm); t_f = max(B/10, 250 mm)"
            thicknessBasis = "t_w = ${thicknessLine("H/12", wallRaw, 200.0, wallThickness)} (${thicknessGoverned(wallRaw, 200.0, "H/12 rule", "200 mm minimum")}); " +
                "t_f = ${thicknessLine("B/10", baseRaw, MIN_BASE_THICKNESS, baseThickness)} (${thicknessGoverned(baseRaw, MIN_BASE_THICKNESS, "B/10 rule", "250 mm minimum")})"
        } else {
            // cantilever wall tw = H/10, not less than 250 mm (h <= 3.0 m); floor slab tf = Ls/16, not less than 250 mm
            // (Ls = shorter span). Both are the tank design notes, and neither carries a located ECP 203-2025 clause.
            val wallRaw = H / 10.0 * 1000
            val baseRaw = min(L, B) / 16.0 * 1000
            wallThickness = max(wallRaw, MIN_WALL_THICKNESS).let { ceil(it / 25.0) * 25.0 }
            baseThickness = max(baseRaw, MIN_BASE_THICKNESS).let { ceil(it / 25.0) * 25.0 }
            thicknessRule = "t_w = max(H/10, 250 mm); t_f = max(Ls/16, 250 mm)"
            thicknessBasis = "t_w = ${thicknessLine("H/10", wallRaw, MIN_WALL_THICKNESS, wallThickness)} (${thicknessGoverned(wallRaw, MIN_WALL_THICKNESS, "H/10 rule", "250 mm minimum")}); " +
                "t_f = ${thicknessLine("Ls/16", baseRaw, MIN_BASE_THICKNESS, baseThickness)} (${thicknessGoverned(baseRaw, MIN_BASE_THICKNESS, "Ls/16 rule", "250 mm minimum")})"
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
                "Above 3.0 m the wall model has no source: an open-top tank has no roof/top beam, and only the cantilever wall (the tank design notes) is sourced",
                notAssessed = !inHeight
            ))
            val fyTabulated = betaCrTabulated(fy)
            safetyChecks.add(TankSafetyCheck(
                "Crack-Control Table Grade (fy 240/350/420)", fy, 420.0, "N/mm2", fyTabulated,
                "For fy other than 240, 350 or 420 the tables do not apply: ECP 203-2025 Tables 4-14/4-15 print those three grades only, no interpolation is applied, and Section 3 needs fy <= 420",
                notAssessed = !fyTabulated
            ))
            // The base is designed as a floor slab carried on the four wall lines (the tank design notes). That model has a
            // printed source for a floor spanning between walls; a base bearing on soil has none, and both the ground and
            // the underground tank sit on soil. So the row names the model that produced the base steel and the app does
            // not judge the base as a code check. It no longer depends on a location the user picks: the elevated case is
            // off the page, and the two rows that used to gate on it went with it.
            safetyChecks.add(TankSafetyCheck(
                "Base Model (floor on wall supports)", 1.0, 1.0, "-", false,
                "The base is designed as a floor slab carried on the four wall lines, the model the tank design notes print; a base bearing on soil has no sourced model in the references held, so the app does not judge the base",
                notAssessed = true
            ))
            codeNotes.add("Exposure: water-retaining tank = Section 3 (ECP 203-2025 Table 4-11 item ج); seawater/aggressive exposure (Section 4) is not modelled")
        } else {
            safetyChecks.add(TankSafetyCheck(
                "Circular Tank Method", 0.0, 1.0, "-", false,
                "The circular wall/base model (hoop M = γh³/15, H/12 thickness) has no printed source; factor 1.40 (Eq 3-3) and min steel (printed 6-61) are applied",
                notAssessed = true
            ))
        }
        val wallDesignResult = if (isCircular) {
            designCircularWall(L, B, H, hW, fcu, fy, wallThickness, warnList, codeNotes)
        } else {
            designRectangularWall(L, B, H, hW, fcu, fy, wallThickness, warnList, codeNotes, safetyChecks)
        }

        // 5. تصميم القاعدة
        val baseDesign = designBase(
            L, B, H, hW, fcu, fy, baseThickness, wallThickness,
            isCircular, isUnderground, warnList, codeNotes, safetyChecks
        )

        // 6. حساب الكميات
        val wallThicknessM = wallThickness / 1000.0
        val baseThicknessM = baseThickness / 1000.0
        // The concrete is measured on the members that exist (TankConcrete): the base slab on the outer footprint, the
        // walls as the outer envelope minus the inner void so the corner where two walls meet is counted once, and a
        // roof slab where the tank is covered. The old form (inner perimeter x height x thickness + inner footprint x
        // base thickness) under-counted the walls, counted each corner twice and had no roof at all.
        val members = com.civileg.app.domain.calculations.base.TankConcrete.of(
            lengthM = L, widthM = B, heightM = H,
            wallThicknessMm = wallThickness, baseThicknessMm = baseThickness,
            isCircular = isCircular, hasRoof = isUnderground
        )
        val concreteVolume = members.totalM3 // m³
        // One app estimate, not a take-off: kept as a record beside the take-off, never printed as the quantity.
        val steelWeightKgPerM3 = com.civileg.app.domain.calculations.base.TankSteelEstimate.KG_PER_M3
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
                "Uplift ratio (tank weight / buoyancy)", upliftFS, 0.0, "-", false,
                "The ratio of tank weight to buoyancy is computed with groundwater at the surface; no uplift acceptance factor is printed in the code text held, so no pass or fail is claimed",
                notAssessed = true
            ))
        }

        val isSafe = safetyChecks.none { !it.isSafe && !it.notAssessed }

        // 9. التوصيات
        recommendations.add("استخدام SBR أو Water-stop في المفاصل الإنشائية")
        recommendations.add("الغطاء ${tankCover(fcu).toInt()}mm: يحكمه جدول 2-21 (خرسانة ملامسة للماء) وهو أكبر من غطاء التحكم في الشروخ (جدول 4-13، القسم 3). تطبيق ${tankCover(fcu).toInt()}mm على كل الأوجه قرار من التطبيق (محافظ) لأن النص قُرئ على أنه يخص وجه الماء فقط. القيمة لخزانات المياه العذبة من القسم 3 فقط")
        codeNotes.add("Cover ${tankCover(fcu).toInt()} mm: governed by Table 2-21 (concrete in contact with water), which exceeds the crack-control cover (Table 4-13, Section 3). ${tankCover(fcu).toInt()} mm on every face is an app decision (conservative): the print was read as applying to the water-side face only. The value covers fresh-water Section 3 tanks only.")
        recommendations.add("معالجة بمياه نظيفة لمدة 7 أيام على الأقل")
        recommendations.add("اختبار التسريب قبل الردم (للخزانات تحت الأرض)")
        if (isUnderground) recommendations.add("توفير طبقة ردم نظيفة حول الخزان")
        if (wallThickness > 350) recommendations.add("اعتبار استخدام سائل إضافي بلاستيكي (Superplasticizer) للقذف")

        return TankResult(
            wallThickness = wallThickness,
            baseThickness = baseThickness,
            thicknessRule = thicknessRule,
            thicknessBasis = thicknessBasis,
            wallReinforcement = wallDesignResult,
            baseReinforcement = baseDesign.bottom,
            baseTopReinforcement = baseDesign.top,
            baseEdgeMomentKNm = baseDesign.edgeMomentKNm,
            baseMidspanMomentKNm = baseDesign.midspanMomentKNm,
            capacityM3 = capacityM3,
            concreteVolume = concreteVolume,
            steelWeight = steelWeight,
            baseVolumeM3 = members.baseM3,
            wallVolumeM3 = members.wallsM3,
            roofVolumeM3 = members.roofM3,
            roofThicknessMm = members.roofThicknessMm,
            steelEstimateKg = steelWeight,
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
                TankType.RECTANGULAR_UNDERGROUND -> "Underground Rectangular - Soil + Hydrostatic"
                TankType.CIRCULAR_UNDERGROUND -> "Underground Circular - Soil + Hydrostatic"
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
        val des = designWaterFlexure(Mu * 1e6, fcu, fy, wallThickness, cover)
        val d = des.d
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
        // outside it the row prints its value and the reason, and is not a strength failure.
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
            rho >= des.rhoMin - 1e-9, "ECP 203-2025: ρmin = 0.15% (t<200) to 0.30% (t≥600) of b·t per face", direction = CheckDirection.MINIMUM
        ))

        codeNotes.add(CodeReference.ECP.TANK_HYDROSTATIC)
        codeNotes.add("Wall: cantilever, M = γw·h³/6, Mu = 1.4·M (the tank design notes; factor ECP 203-2025 Eq 3-3)")
        codeNotes.add("As = Mu/(βcr·fy/γs·z), βcr = ${"%.2f".format(des.beta)} (ECP 203-2025 Table 4-14/4-15); cover ${cover.toInt()} mm (Table 2-21 over Table 4-13)")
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

        // Clause 4-3-2-7 item 1 (walls of Sections 3 and 4): rhoMinSection3(t) of b.t on each face, each direction.
        // The old 0.4% tension-member rule is gone from the wall. Hoop total = both faces; vertical = the one modelled layer.
        val rhoWall = rhoMinSection3(wallThickness)
        val asMinFace = rhoWall * b * wallThickness
        asHoopRequired = max(asHoopRequired, 2.0 * asMinFace)
        asVerticalRequired = max(asVerticalRequired, asMinFace)

        // Two layers (inside and outside face). No clause read states how hoop tension steel is distributed between the
        // faces, so the required total is split equally: an app decision with no clause behind it. Each layer is chosen alone.
        val (hoopBarDia, hoopSpacing) = selectBarsSafeECP(asHoopRequired / 2.0)
        val hoopBarArea = PI * hoopBarDia * hoopBarDia / 4
        val hoopBarsPerMeter = ceil(1000.0 / hoopSpacing).toInt()
        val asHoopLayer = (1000.0 / hoopSpacing) * hoopBarArea
        val asHoopProvided = 2.0 * asHoopLayer

        // اختيار الأسياخ العمودية
        val (vertBarDia, vertSpacing) = selectBarsSafeECP(asVerticalRequired)
        val vertBarArea = PI * vertBarDia * vertBarDia / 4
        val vertBarsPerMeter = ceil(1000.0 / vertSpacing).toInt()

        // إجهاد تشغيل الحديد الحلقي (شد خدمة غير مضروب في معاملات) — التحكم في التشرخ Table 4-15 (printed 4-74)
        val steelStress = maxHoopTension * 1000.0 / asHoopProvided // (kN/m -> N/m) / (mm²/m) = MPa
        val fsAllowable = allowableServiceStress(hoopBarDia, fy)
        val isCrackSafe = steelStress <= fsAllowable

        codeNotes.add(CodeReference.ECP.TANK_HYDROSTATIC)
        codeNotes.add("ECP 203-2025: hoop tension, loads per §3-2-1-1 Eq 3-3 note (printed 3-3); min steel clause 4-3-2-7 item 1; crack per Table 4-15 (printed 4-74)")
        codeNotes.add("Max Hoop Tension T = γw×H×R = ${String.format("%.1f", maxHoopTension)} kN/m")
        codeNotes.add("Hoop, two layers (inside and outside face), each: ${hoopBarsPerMeter}Ø${hoopBarDia.toInt()} @ ${hoopSpacing.toInt()}mm")
        codeNotes.add("The required hoop area is split equally between the two faces. This is an app decision: no clause read states how hoop tension steel is distributed between the two faces.")
        codeNotes.add("حديد الحلقات في طبقتين (الوجه الداخلي والخارجي)، كل طبقة: ${hoopBarsPerMeter}Ø${hoopBarDia.toInt()} @ ${hoopSpacing.toInt()}mm")
        codeNotes.add("المساحة الحلقية المطلوبة مقسومة بالتساوي بين الوجهين. هذا قرار من التطبيق: لم يُقرأ بند ينص على توزيع حديد شد الحلقات بين الوجهين")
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
            description = "Hoop (2 layers, each): ${hoopBarsPerMeter}Ø${hoopBarDia.toInt()}@${hoopSpacing.toInt()}mm, Vert: ${vertBarsPerMeter}Ø${vertBarDia.toInt()}@${vertSpacing.toInt()}mm"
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
    ): BaseDesign {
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

        // ---- The edge moment. The circular base is a disc fixed at the wall, so the cantilever's tension face is the TOP
        // of the slab, not the bottom. The model is the cantilever strip of the tank design notes - the same model the
        // rectangular base takes its edge moment from - taken here over the full radius. No printed clause covers a
        // circular base's plate moments, so the page prints the moment and says the model is the app's.
        val cover = tankCover(fcu)
        val edgeMoment = maxMomentBase // kN.m/m, hogging: tension at the top face
        val topDesign = designWaterFlexure(
            edgeMoment * GAMMA_Q_WATER * 1e6, fcu, fy, baseThickness, cover, rhoMinSection3(baseThickness)
        )
        // ---- The bottom face. A cantilever strip produces no sagging moment, so the bottom face carries the clause
        // 4-3-2-7 item 2 minimum, and the page says the model gives it no moment to design for.
        val bottomDesign = designWaterFlexure(0.0, fcu, fy, baseThickness, cover, BASE_BOTTOM_RHO_MIN)

        // One-way shear at d from the wall face: ECP 203-2025 Eq 4-29 (printed 4-19). d is the one declared above for
        // this branch, from the same cover; the shear and the flexure must use the same effective depth.
        val shearArm = (projection - d / 1000.0).coerceAtLeast(0.0)
        val baseVu = totalPressure * shearArm
        val qsu = 0.16 * sqrt(fcu / GAMMA_C)
        val baseVc = qsu * 1000.0 * d / 1000.0
        val baseShearSafe = baseVu <= baseVc
        safetyChecks.add(TankSafetyCheck(
            "Base One-Way Shear", baseVu, baseVc, "kN/m",
            baseShearSafe, "ECP 203-2025 Eq 4-29 (printed 4-19): qsu = 0.16*sqrt(fcu/gamma_c) at d from wall face"
        ))
        if (!baseShearSafe) warnEn(warnList, "ECP 203: Base one-way shear FAILED — increase base thickness")

        codeNotes.add("Circular base: modelled as a cantilever strip fixed at the wall over the full radius ${"%.2f".format(projection)} m under ${"%.2f".format(totalPressure)} kN/m2; edge moment ${"%.2f".format(edgeMoment)} kN.m/m, hogging, tension at the TOP face. No printed clause covers a circular base's plate moments: the model is the app's, and it is the same cantilever the rectangular base takes its edge moment from.")
        codeNotes.add("قاعدة دائرية: تُحسب كشريط ناتئ مثبت في الحائط على نصف القطر الكامل ${"%.2f".format(projection)} م تحت ${"%.2f".format(totalPressure)} كيلونيوتن/م²؛ عزم الحافة ${"%.2f".format(edgeMoment)} كيلونيوتن.م/م سالب (شد في السطح العلوي). لا يوجد بند مطبوع يغطي عزوم بلاطة قاعدة دائرية: النموذج من التطبيق، وهو نفس الناتئ الذي تؤخذ منه قاعدة الخزان المستطيلة عزم حافتها.")
        codeNotes.add("Circular base bottom face: the cantilever model produces no sagging moment, so this face carries the clause 4-3-2-7 item 2 minimum (0.15% of b.t each way) and no designed moment. The page prints it as the minimum it is.")
        codeNotes.add("السطح السفلي للقاعدة الدائرية: نموذج الناتئ لا ينتج عزماً موجباً، لذلك تحمل هذه الطبقة الحد الأدنى للبند 4-3-2-7 فقرة 2 (0.15% من b·t في كل اتجاه) ولا عزم مصمماً. تعرض الصفحة أنها الحد الأدنى.")

        fun face(des: FlexureDesign, faceName: String): ReinforcementResult {
            val barsPerMeter = ceil(1000.0 / des.spacing).toInt()
            return ReinforcementResult(
                astRequired = des.asRequired,
                astProvided = des.asProvided,
                barDiameter = des.dia,
                numberOfBars = barsPerMeter,
                tiesDiameter = des.dia,
                tiesSpacing = des.spacing,
                isSafe = des.asProvided >= des.asRequired - 1e-6 && baseShearSafe,
                utilizationRatio = des.asRequired / des.asProvided,
                spacing = des.spacing,
                warnings = warnList.map { it.display },
                codeNotes = codeNotes,
                description = "${barsPerMeter}Ø${des.dia.toInt()} @ ${des.spacing.toInt()}mm (each way), $faceName"
            )
        }

        // Two faces, as the rectangular base has: the top takes the edge moment, the bottom takes the minimum. Both are
        // recorded so the page, the sheet and the drawing print the moment each mat was designed for.
        return BaseDesign(
            bottom = face(bottomDesign, "bottom face"),
            top = face(topDesign, "top face"),
            edgeMomentKNm = -edgeMoment,
            midspanMomentKNm = 0.0
        )
    }


    /** ECP 203-2025 Table 4-13: min cover, Section 3 walls/slabs: 30 mm (fcu <= 25), 25 mm (fcu > 25). */
    internal fun coverSection3(fcu: Double): Double = if (fcu <= 25.0) 30.0 else 25.0

    /**
     * The one cover every tank path uses (design depth, shear depth, bar schedule, sheet and drawing). The code asks for the
     * crack-control cover (Table 4-13) and the durability cover (Table 2-21) at once, so the larger governs: 35 mm.
     * Applying it on every face is an app decision (conservative): the print was read as applying to the water side only.
     */
    internal fun tankCover(fcu: Double): Double = max(coverSection3(fcu), WATER_CONTACT_COVER)

    /** ECP 203-2025 clause 4-3-2-7 item 1: 0.15% (t < 200) .. 0.30% (t >= 600), linear between, per face, per direction. */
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
    internal fun designWaterFlexure(
        muNmm: Double, fcu: Double, fy: Double, t: Double, cover: Double, rhoMinOverride: Double? = null
    ): FlexureDesign {
        val b = 1000.0
        val fs = fy / GAMMA_S
        val rhoMin = rhoMinOverride ?: rhoMinSection3(t)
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
     * The tank base, designed as a floor slab carried on the four wall lines (the tank design notes, printed and
     * Example 1): wf = tf*gamma_c + gamma_w*h,
     * strip load alpha*wf over the short span Ls (alpha = r^4/(1+r^4), r = L/Ls, one-way alpha = 1 for r >= 2; both ends taken as simple, m = 1).
     * Support moment = wall base moment (gamma_w h^3/6); span moment = alpha*wf*Ls^2/8 - support moment. Mu = 1.4 M (ECP 203-2025 Eq 3-3).
     * The two moments are designed separately, each on its own tension face: the span moment is sagging and its steel sits at
     * the bottom of the base, the support moment at the wall is hogging and its steel sits at the top. betaCr route, the
     * one tank cover (Table 2-21 over Table 4-13), rho_min per face.
     * Floors on soil have no sourced model: the "Base Model (floor on wall supports)" row states that the floor model has no source and the steel
     * below is indicative only.
     */
    private fun designRectBase(
        L: Double, B: Double, hW: Double, fcu: Double, fy: Double, baseThickness: Double, wallThickness: Double,
        warnList: MutableList<Warn>, codeNotes: MutableList<String>
    ): BaseDesign {
        val cover = tankCover(fcu)
        val ls = min(L, B)
        val r = max(L, B) / ls
        val alpha = if (r >= 2.0) 1.0 else r.pow(4) / (1.0 + r.pow(4))
        val wf = baseThickness / 1000.0 * CONCRETE_DENSITY + GAMMA_W * hW
        val supportM = GAMMA_W * hW * hW * hW / 6.0
        val spanM = alpha * wf * ls * ls / 8.0 - supportM
        // Two moments, two tension faces: the support moment at the wall is hogging, so its steel belongs at the top of the
        // base, and the span moment is sagging, so its steel belongs at the bottom. Each face takes the minimum that applies
        // to it: clause 4-3-2-7 item 1 on the top face, item 2 (0.15% of b.t) on the bottom face of a slab on the ground.
        // Both moments are recorded signed (negative hogging) and printed on the page. The top mat is designed on the
        // larger of the two hogging values: the edge moment, or the midspan moment when the model makes the span hogging
        // too (a square base where the edge moment exceeds the simple-span moment). The bottom mat carries the sagging
        // moment, and where the model returns none it is the item 2 minimum and the page says so.
        val edgeMoment = -supportM
        val midspanMoment = spanM
        val bottomM = max(spanM, 0.0)
        val topM = max(supportM, max(-spanM, 0.0))
        val bottom = designWaterFlexure(bottomM * LOAD_FACTOR_RECT * 1e6, fcu, fy, baseThickness, cover, BASE_BOTTOM_RHO_MIN)
        val top = designWaterFlexure(topM * LOAD_FACTOR_RECT * 1e6, fcu, fy, baseThickness, cover, rhoMinSection3(baseThickness))
        val bottomBars = ceil(1000.0 / bottom.spacing).toInt()
        val topBars = ceil(1000.0 / top.spacing).toInt()
        if (bottom.minGoverned) codeNotes.add("حكم التسليح الأدنى للسطح السفلي للقاعدة ρmin = ${"%.3f".format(bottom.rhoMin * 100)}% (ECP 203-2025 البند 4-3-2-7 فقرة 2)")
        if (top.minGoverned) codeNotes.add("حكم التسليح الأدنى للسطح العلوي للقاعدة ρmin = ${"%.3f".format(top.rhoMin * 100)}% (ECP 203-2025 البند 4-3-2-7 فقرة 1)")
        codeNotes.add("Base floor: wf = ${"%.2f".format(wf)} kN/m², α = ${"%.2f".format(alpha)}, M_span = ${"%.2f".format(spanM)}, M_support = ${"%.2f".format(supportM)} kN.m/m (the tank design notes)")
        codeNotes.add("Base bottom (span moment): ${bottomBars}Ø${bottom.dia.toInt()} @ ${bottom.spacing.toInt()}mm (each way), βcr = ${"%.2f".format(bottom.beta)}; minimum clause 4-3-2-7 item 2, 0.15% of b.t")
        codeNotes.add("Base top (larger hogging: edge ${"%.2f".format(edgeMoment)} / midspan ${"%.2f".format(midspanMoment)} kN.m/m): ${topBars}Ø${top.dia.toInt()} @ ${top.spacing.toInt()}mm (each way), βcr = ${"%.2f".format(top.beta)}; minimum clause 4-3-2-7 item 1, ${"%.3f".format(rhoMinSection3(baseThickness) * 100)}% of b.t")
        val bottomResult = ReinforcementResult(
            astRequired = bottom.asRequired,
            astProvided = bottom.asProvided,
            barDiameter = bottom.dia,
            numberOfBars = bottomBars,
            tiesDiameter = bottom.dia,
            tiesSpacing = bottom.spacing,
            isSafe = bottom.asProvided >= bottom.asRequired - 1e-6,
            utilizationRatio = bottom.asRequired / bottom.asProvided,
            spacing = bottom.spacing,
            warnings = warnList.map { it.display },
            codeNotes = codeNotes,
            description = "${bottomBars}Ø${bottom.dia.toInt()} @ ${bottom.spacing.toInt()}mm (each way), bottom face"
        )
        val topResult = ReinforcementResult(
            astRequired = top.asRequired,
            astProvided = top.asProvided,
            barDiameter = top.dia,
            numberOfBars = topBars,
            tiesDiameter = top.dia,
            tiesSpacing = top.spacing,
            isSafe = top.asProvided >= top.asRequired - 1e-6,
            utilizationRatio = top.asRequired / top.asProvided,
            spacing = top.spacing,
            warnings = warnList.map { it.display },
            codeNotes = codeNotes,
            description = "${topBars}Ø${top.dia.toInt()} @ ${top.spacing.toInt()}mm (each way), top face"
        )
        return BaseDesign(bottom = bottomResult, top = topResult, edgeMomentKNm = edgeMoment, midspanMomentKNm = midspanMoment)
    }

    /** The base as the engine designed it: one mat per tension face, and the two model moments (kN.m/m, negative hogging). */
    private data class BaseDesign(
        val bottom: ReinforcementResult,
        val top: ReinforcementResult?,
        val edgeMomentKNm: Double,
        val midspanMomentKNm: Double
    )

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
