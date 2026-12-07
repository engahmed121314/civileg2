package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.calculations.Warn
import com.civileg.app.domain.calculations.warnEn

import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.calculations.base.*
import com.civileg.app.domain.entities.CodeReference
import com.civileg.app.domain.entities.ReinforcementResult
import kotlin.math.*
import com.civileg.app.domain.entities.CheckDirection

/**
 * تصميم خزانات المياه حسب SBC 304
 * SBC 304-CR-18 §1.4.8 يستبعد الخزانات والمستودعات المائية من نطاق الكود،
 * لذلك نتائج هذه الصفحة فحوص عناصر عامة وليست تصميم خزان.
 * - f'c = 0.8 × fcu (تحويل مكعب-أسطوانة؛ لا يوجد γc في SBC 304)
 * - معاملات φ: 0.90 للانحناء، 0.75 للقص (Table 21.2.1, printed)
 * - معامل تحميل السائل: 1.4F
 * - أقطار حديد مختلفة (14, 16, 20, 25, 32mm شائعة في السوق السعودي)
 */
class SBCTank : TankDesign {

    companion object {
        private const val PHI_FLEXURE = 0.90
        private const val PHI_SHEAR = 0.75
        private const val GAMMA_W = 9.81
        private const val CONCRETE_DENSITY = 25.0
        private const val MIN_COVER = 50.0
        private const val MIN_WALL_THICKNESS = 200.0
        private const val MIN_BASE_THICKNESS = 250.0
        private const val CRACK_WIDTH_LIMIT = 0.25
        // Table 11.6.1 (printed) cast-in-place walls, deformed bars <=16mm, fy>=420:
        // transverse (horizontal) 0.0020, longitudinal (vertical) 0.0012 of GROSS area;
        // fy<420 or bars >16mm: 0.0025 / 0.0015
        private const val FLUID_LOAD_FACTOR = 1.4
        // The one app steel estimate for tanks, shared so the printed basis cannot drift from the number.
        private const val DEFAULT_STEEL_RATIO_KG_M3 = TankSteelEstimate.KG_PER_M3
        /** "max(H/12 = 250, 200) = 250 mm", plus ", rounded up to 225 mm" when the 25 mm step moved the number. */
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
    }

    override fun calculateTank(
        length: Double, width: Double, height: Double,
        waterDepth: Double, fcu: Double, fy: Double, type: TankType
    ): TankResult {
        // ── InputGuard (ADR-010) — SBC 304 ──
        InputGuard.positive("length", length)
        InputGuard.positive("width", width)
        InputGuard.positive("height", height)
        InputGuard.positive("waterDepth", waterDepth)
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)
        InputGuard.notNull("type", type)

        val warnList = mutableListOf<Warn>()
        val safetyChecks = mutableListOf<TankSafetyCheck>()
        val codeNotes = mutableListOf<String>()

        // Page scope: SBC 304-CR-18 1.4.8 excludes tanks and reservoirs from the code,
        // so no result on this page is a code tank design. The generic member checks below still run;
        // every tank-specific rule is NOT ASSESSED. This row keeps the page verdict off SAFE.
        safetyChecks.add(TankSafetyCheck(
            "Code Scope", 0.0, 0.0, "-",
            false,
            "NOT ASSESSED as a tank: SBC 304-CR-18 1.4.8 excludes tanks and reservoirs. The rows below are generic member checks, not a tank design; tank-specific rules (environmental min steel 0.20%, crack width 0.25 mm, fs limit min(0.6fy, 240), liquid-face cover) have no printed source in the supplied references. The wall and base thicknesses come from an app rule this page applies, max(H/12, 200 mm) and max(B/10, 250 mm), not from an SBC 304 clause; the Wall Thickness step prints the rule and the branch that set the number",
            notAssessed = true
        ))

        val L = length / 1000.0
        val B = width / 1000.0
        val H = height / 1000.0
        val hW = waterDepth / 1000.0

        // SBC 304 follows ACI: f'c = 0.8 x fcu
        val fcPrime = 0.8 * fcu  // SBC 304 follows ACI: f'c = 0.8 x fcu

        // 1. السعة
        val capacityM3 = L * B * hW

        // 2. سمك الجدران والقاعدة — an app rule, not an SBC 304 clause: no clause sizing a tank wall or base was located in
        // the references held. The page prints the rule and the branch that set the number (see the Code Scope row).
        val wallRaw = H / 12.0 * 1000
        val baseRaw = B / 10.0 * 1000
        val wallThickness = max(wallRaw, MIN_WALL_THICKNESS).let { ceil(it / 25.0) * 25.0 }
        val baseThickness = max(baseRaw, MIN_BASE_THICKNESS).let { ceil(it / 25.0) * 25.0 }
        val thicknessRule = "t_w = max(H/12, ${"%.0f".format(MIN_WALL_THICKNESS)} mm); t_f = max(B/10, ${"%.0f".format(MIN_BASE_THICKNESS)} mm)"
        val thicknessBasis = "t_w = ${thicknessLine("H/12", wallRaw, MIN_WALL_THICKNESS, wallThickness)} " +
            "(${thicknessGoverned(wallRaw, MIN_WALL_THICKNESS, "H/12 rule", "200 mm minimum")}); " +
            "t_f = ${thicknessLine("B/10", baseRaw, MIN_BASE_THICKNESS, baseThickness)} " +
            "(${thicknessGoverned(baseRaw, MIN_BASE_THICKNESS, "B/10 rule", "250 mm minimum")})"

        // 3. الضغط الهيدروستاتيكي
        val maxPressure = GAMMA_W * hW

        // 4. نوع الخزان
        val isCircular = type in listOf(TankType.CIRCULAR, TankType.CIRCULAR_GROUND,
            TankType.CIRCULAR_UNDERGROUND)
        val isUnderground = type in listOf(TankType.RECTANGULAR_UNDERGROUND, TankType.CIRCULAR_UNDERGROUND)

        // 5. تصميم الجدران
        val wallDesignResult = if (isCircular) {
            designCircularWall(L, B, H, hW, fcPrime, fy, wallThickness, warnList, codeNotes, safetyChecks)
        } else {
            designRectangularWall(L, B, H, hW, fcPrime, fy, wallThickness, warnList, codeNotes, safetyChecks)
        }

        // 6. تصميم القاعدة
        val baseDesignResult = designBase(
            L, B, H, hW, fcPrime, fy, baseThickness, wallThickness,
            isCircular, isUnderground, warnList, codeNotes, safetyChecks
        )

        // 7. الكميات والتكلفة
        val wallThicknessM = wallThickness / 1000.0
        val baseThicknessM = baseThickness / 1000.0
        // Measured on the members that exist (TankConcrete): base slab on the outer footprint, walls as the outer
        // envelope minus the inner void (the wall corner is counted once), and a roof slab where the tank is covered.
        val members = com.civileg.app.domain.calculations.base.TankConcrete.of(
            lengthM = L, widthM = B, heightM = H,
            wallThicknessMm = wallThickness, baseThicknessMm = baseThickness,
            isCircular = isCircular, hasRoof = isUnderground
        )
        val concreteVolume = members.totalM3
        val steelWeightKgPerM3 = DEFAULT_STEEL_RATIO_KG_M3
        val steelWeight = concreteVolume * steelWeightKgPerM3
        val cost = 0.0  // not priced: no verified unit rates; a cost exists only from user-entered prices

        // 8. فحص الرفع
        var upliftFS = 0.0
        if (isUnderground) {
            val tankWeight = concreteVolume * CONCRETE_DENSITY
            val upliftForce = L * B * H * GAMMA_W
            upliftFS = tankWeight / upliftForce
            safetyChecks.add(TankSafetyCheck(
                "Uplift ratio (tank weight / buoyancy)", upliftFS, 0.0, "-", false,
                "NOT ASSESSED: the ratio of tank weight to buoyancy is computed with groundwater at the surface; no uplift acceptance factor is printed in the code text held, so no pass or fail is claimed",
                notAssessed = true
            ))
        }

        // isSafe = no SUPPORTED check failed; rows outside the sourced scope carry notAssessed and are not failures
        val isSafe = safetyChecks.none { !it.isSafe && !it.notAssessed }

        return TankResult(
            wallThickness = wallThickness,
            baseThickness = baseThickness,
            thicknessRule = thicknessRule,
            thicknessBasis = thicknessBasis,
            wallReinforcement = wallDesignResult,
            baseReinforcement = baseDesignResult,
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
            maxMomentWall = if (isCircular) GAMMA_W * hW * hW * hW / 15.0 * FLUID_LOAD_FACTOR else GAMMA_W * hW * hW * hW / 6.0 * FLUID_LOAD_FACTOR,
            maxMomentBase = { val baseSelfWeight = baseThickness / 1000.0 * CONCRETE_DENSITY; val waterPressureOnBase = GAMMA_W * hW * FLUID_LOAD_FACTOR; val totalPressure = waterPressureOnBase + baseSelfWeight; val projection = if (isCircular) min(L, B) / 2.0 else min(L, B) / 2.0 - wallThickness / 2000.0; totalPressure * projection * projection / 2.0 }(),
            maxShearWall = GAMMA_W * hW * hW / 2.0 * FLUID_LOAD_FACTOR,
            factorOfSafetyUplift = upliftFS,
            structuralSystem = when (type) {
                TankType.RECTANGULAR_GROUND -> "SBC 304-CR-18 (generic member checks; tanks excluded by 1.4.8, NOT ASSESSED): Ground Rectangular - Cantilever Wall"
                TankType.CIRCULAR_GROUND -> "SBC 304-CR-18 (generic member checks; tanks excluded by 1.4.8, NOT ASSESSED): Ground Circular - Hoop Tension"
                TankType.RECTANGULAR_UNDERGROUND -> "SBC 304-CR-18 (generic member checks; tanks excluded by 1.4.8, NOT ASSESSED): Underground Rectangular"
                TankType.CIRCULAR_UNDERGROUND -> "SBC 304-CR-18 (generic member checks; tanks excluded by 1.4.8, NOT ASSESSED): Underground Circular"
                TankType.RECTANGULAR -> "SBC 304-CR-18 (generic member checks; tanks excluded by 1.4.8, NOT ASSESSED): Rectangular Tank"
                TankType.CIRCULAR -> "SBC 304-CR-18 (generic member checks; tanks excluded by 1.4.8, NOT ASSESSED): Circular Tank"
            },
            recommendations = listOf(
                "Use water-stop at all construction joints",
                "Min cover: 50mm (water face)",
                "Wet curing minimum 7 days",
                "Leak test required before backfill"
            ),
            safetyChecks = safetyChecks,
            warnings = warnList.map { it.display }, warningsEn = warnList.map { it.en },
            // The depth calculations above already deduct MIN_COVER, but the result carried the field's 0.0 default,
            // so the bar schedule was generated with cover 0 and InputGuard rejected it (cover must be 20..75).
            // The cover the design used is the one the schedule must use.
            coverMm = MIN_COVER
        )
    }

    private fun designRectangularWall(
        L: Double, B: Double, H: Double, hW: Double,
        fcPrime: Double, fy: Double, wallThickness: Double,
        warnList: MutableList<Warn>, codeNotes: MutableList<String>,
        safetyChecks: MutableList<TankSafetyCheck>
    ): ReinforcementResult {
        val d = wallThickness - MIN_COVER - 10.0
        val b = 1000.0

        val maxMoment = GAMMA_W * hW * hW * hW / 6.0 * FLUID_LOAD_FACTOR
        val maxShear = GAMMA_W * hW * hW / 2.0 * FLUID_LOAD_FACTOR

        // Rn-ρ method
        val Mu_Nmm = maxMoment * 1e6
        val Rn = Mu_Nmm / (PHI_FLEXURE * b * d * d)
        val disc = 1.0 - 2.0 * Rn / (0.85 * fcPrime)
        val rho = if (disc > 0) {
            (0.85 * fcPrime / fy) * (1.0 - sqrt(disc))
        } else {
            warnEn(warnList, "SBC 304: Compression failure - increase wall thickness")
            0.025
        }

        // الحد الأدنى الرأسي — Table 11.6.1 (printed) من المساحة الكلية b×t، وحد الانحناء 9.6.1.2 على b×d (الأكبر)
        val rhoMinVert = if (fy >= 420.0) 0.0012 else 0.0015
        val rhoMinFlex = max(0.25 * sqrt(fcPrime) / fy, 1.4 / fy)  // SBC 304-CR-18 9.6.1.2
        val asMinVert = max(rhoMinVert * b * wallThickness, rhoMinFlex * b * d)
        val rhoFinal = rho.coerceIn(0.0, 0.025)
        var asRequired = max(rhoFinal * b * d, asMinVert)

        // أقطار حديد السوق السعودي: 14, 16, 20, 25, 32
        val (barDiameter, spacing) = selectBarsSafeSBC(asRequired)
        val barArea = PI * barDiameter * barDiameter / 4.0
        val barsPerMeter = ceil(1000.0 / spacing).toInt()
        val asProvided = (1000.0 / spacing) * barArea

        // التسليح الأفقي — Table 11.6.1 (printed): transverse 0.0020/0.0025 من المساحة الكلية
        val rhoMinHoriz = if (fy >= 420.0) 0.0020 else 0.0025
        val asHoriz = rhoMinHoriz * b * wallThickness
        val (hBarDia, hSpacing) = selectBarsSafeSBC(asHoriz)
        val hBarArea = PI * hBarDia * hBarDia / 4.0
        val hBarsPerMeter = ceil(1000.0 / hSpacing).toInt()

        // فحص القص — SBC 304-CR-18 Table 22.5.5.1, nonprestressed, no axial load:
        // Vc = least of (a) (0.16λ√f'c + 17ρw·Vu·d/Mu)·bw·d, (b) (0.16λ√f'c + 17ρw)·bw·d, (c) 0.29λ√f'c·bw·d; λ = 1.0 normalweight.
        // The 0.17√f'c form this replaces is printed in this edition only for members WITH axial load (Table 22.5.6.1).
        val lambda = 1.0  // normalweight concrete
        val rhoW = asProvided / (b * d)
        val vuDOverMu = maxShear * (d / 1000.0) / maxMoment  // Mu simultaneous with Vu at the section (table footnote [1])
        val vcA = (0.16 * lambda * sqrt(fcPrime) + 17.0 * rhoW * vuDOverMu) * b * d / 1000.0
        val vcB = (0.16 * lambda * sqrt(fcPrime) + 17.0 * rhoW) * b * d / 1000.0
        val vcC = 0.29 * lambda * sqrt(fcPrime) * b * d / 1000.0
        val Vc = PHI_SHEAR * minOf(vcA, vcB, vcC)
        val shearSafe = maxShear <= Vc
        safetyChecks.add(TankSafetyCheck(
            "Wall Shear", maxShear, Vc, "kN/m",
            shearSafe, "SBC 304-CR-18 Table 22.5.5.1: Vc = least of (a)/(b)/(c), λ=1.0 normalweight; φ=0.75 (Table 21.2.1(b), printed)"
        ))

        // ضبط الشقوق حسب SBC 304: إجهاد الحديد عند الخدمة (عزم غير مضروب في المعامل —
        // §24.3.2.1 printed) ثم حد التباعد من Table 24.3.2 (printed):
        // s <= min(380*(280/fs) - 2.5*cc, 300*(280/fs))
        val jd = d * 0.875
        val serviceMoment = maxMoment / FLUID_LOAD_FACTOR
        val fs = serviceMoment * 1e6 / (asProvided * jd)
        val cc = MIN_COVER
        val sMax = if (fs > 1.0) min(380.0 * (280.0 / fs) - 2.5 * cc, 300.0 * (280.0 / fs)) else 300.0
        val crackSafe = spacing <= sMax
        safetyChecks.add(TankSafetyCheck(
            "Crack Control (spacing)", spacing, sMax, "mm",
            crackSafe, "SBC 304 Table 24.3.2 (printed): s <= min(380(280/fs)-2.5cc, 300(280/fs)), fs from unfactored moment (24.3.2.1, printed)"
        ))

        val rhoActual = asProvided / (b * wallThickness)
        val rhoMinGross = if (fy >= 420.0) 0.0012 else 0.0015
        // Printed as a percent, like the ECP twin of this row: the two numbers here are ratios, and the table
        // formats "%.2f", so they printed 0.00 / 0.00. The verdict still compares the ratios themselves.
        safetyChecks.add(TankSafetyCheck(
            "Wall Reinforcement Ratio", rhoActual * 100.0, rhoMinGross * 100.0, "%",
            rhoActual >= rhoMinGross, "SBC 304 Table 11.6.1 (printed): longitudinal min on gross area", direction = CheckDirection.MINIMUM
        ))

        val rhoActualD = asProvided / (b * d)
        safetyChecks.add(TankSafetyCheck(
            "Wall Flexural Minimum", rhoActualD * 100.0, rhoMinFlex * 100.0, "%",
            rhoActualD >= rhoMinFlex - 1e-9, "SBC 304-CR-18 9.6.1.2: ρ >= max(0.25√f'c/fy, 1.4/fy) on b×d", direction = CheckDirection.MINIMUM
        ))

        codeNotes.add(CodeReference.SBC.TANK_HYDROSTATIC)
        codeNotes.add(String.format("SBC 304: f'c=%.1f MPa (0.8×fcu)", fcPrime))
        codeNotes.add(String.format("Vertical: %dØ%d @ %dmm", barsPerMeter, barDiameter.toInt(), spacing.toInt()))
        codeNotes.add(String.format("Horizontal: %dØ%d @ %dmm", hBarsPerMeter, hBarDia.toInt(), hSpacing.toInt()))

        return ReinforcementResult(
            astRequired = asRequired,
            astProvided = asProvided,
            barDiameter = barDiameter,
            numberOfBars = barsPerMeter,
            tiesDiameter = hBarDia,
            tiesSpacing = hSpacing,
            isSafe = shearSafe && crackSafe && rhoActual >= (if (fy >= 420.0) 0.0012 else 0.0015) && rhoActualD >= rhoMinFlex - 1e-9,
            utilizationRatio = asRequired / asProvided,
            spacing = spacing,
            warnings = warnList.map { it.display },
            codeNotes = codeNotes,
            description = String.format("V: %dØ%d@%dmm, H: %dØ%d@%dmm", 
                barsPerMeter, barDiameter.toInt(), spacing.toInt(),
                hBarsPerMeter, hBarDia.toInt(), hSpacing.toInt()
            )
        )
    }

    private fun designCircularWall(
        L: Double, B: Double, H: Double, hW: Double,
        fcPrime: Double, fy: Double, wallThickness: Double,
        warnList: MutableList<Warn>, codeNotes: MutableList<String>,
        safetyChecks: MutableList<TankSafetyCheck>
    ): ReinforcementResult {
        val radius = min(L, B) / 2.0
        val d = wallThickness - MIN_COVER - 10.0
        val b = 1000.0

        val maxHoopTension = GAMMA_W * hW * radius * FLUID_LOAD_FACTOR
        val maxMoment = GAMMA_W * hW * hW * hW / 15.0 * FLUID_LOAD_FACTOR

        // تسليح حلقي
        var asHoopRequired = maxHoopTension * 1000.0 / (PHI_FLEXURE * fy)
        // Table 11.6.1 (printed): transverse minimum on gross area
        val asMin = (if (fy >= 420.0) 0.0020 else 0.0025) * b * wallThickness
        asHoopRequired = max(asHoopRequired, asMin)

        // تسليح عمودي (Rn-ρ)
        val Mu_Nmm = maxMoment * 1e6
        val Rn = Mu_Nmm / (PHI_FLEXURE * b * d * d)
        val disc = 1.0 - 2.0 * Rn / (0.85 * fcPrime)
        val rhoVert = if (disc > 0) (0.85 * fcPrime / fy) * (1.0 - sqrt(disc)) else 0.0
        var asVerticalRequired = max(rhoVert * b * d, asMin * 0.6)

        // اختيار الأسياخ (أقطار سوقية)
        val (hoopBarDia, hoopSpacing) = selectBarsSafeSBC(asHoopRequired)
        val hoopBarArea = PI * hoopBarDia * hoopBarDia / 4.0
        val hoopBarsPerMeter = ceil(1000.0 / hoopSpacing).toInt()

        val (vertBarDia, vertSpacing) = selectBarsSafeSBC(asVerticalRequired)
        val vertBarArea = PI * vertBarDia * vertBarDia / 4.0
        val vertBarsPerMeter = ceil(1000.0 / vertSpacing).toInt()

        // فحص الشق: إجهاد شد خدمي (غير مضروب في معامل التحميل) على الخرسانة الكلية
        // مقابل مقاومة الشد fr = 0.62*sqrt(fc') — SBC 304 §19.2.3.1 (printed)
        val hoopTensionService = GAMMA_W * hW * radius  // kN/m, unfactored
        val hoopStress = hoopTensionService * 1000.0 / (1000.0 * wallThickness)  // MPa
        val fct = 0.62 * sqrt(fcPrime)
        val isCrackSafe = hoopStress <= fct

        safetyChecks.add(TankSafetyCheck(
            "Hoop Tension Stress (service)", hoopStress, fct, "MPa",
            isCrackSafe, "SBC 304 §19.2.3.1 (printed): service hoop stress vs fr = 0.62*sqrt(fc')"
        ))

        codeNotes.add("SBC 304: Circular Tank - Hoop Tension")
        codeNotes.add(String.format("Hoop: %dØ%d @ %dmm", hoopBarsPerMeter, hoopBarDia.toInt(), hoopSpacing.toInt()))
        codeNotes.add(String.format("Vertical: %dØ%d @ %dmm", vertBarsPerMeter, vertBarDia.toInt(), vertSpacing.toInt()))

        if (!isCrackSafe) {
            warnEn(warnList, "SBC 304: circular hoop cracking-onset indicator exceeded (indicator only); consider increasing wall thickness")
        }

        return ReinforcementResult(
            astRequired = asHoopRequired,
            astProvided = (1000.0 / hoopSpacing) * hoopBarArea,
            barDiameter = hoopBarDia,
            numberOfBars = hoopBarsPerMeter,
            tiesDiameter = vertBarDia,
            tiesSpacing = vertSpacing,
            isSafe = isCrackSafe,
            utilizationRatio = asHoopRequired / ((1000.0 / hoopSpacing) * hoopBarArea),
            spacing = hoopSpacing,
            warnings = warnList.map { it.display },
            codeNotes = codeNotes,
            description = String.format("Hoop: %dØ%d@%dmm, Vert: %dØ%d@%dmm", 
                hoopBarsPerMeter, hoopBarDia.toInt(), hoopSpacing.toInt(),
                vertBarsPerMeter, vertBarDia.toInt(), vertSpacing.toInt()
            )
        )
    }

    private fun designBase(
        L: Double, B: Double, H: Double, hW: Double,
        fcPrime: Double, fy: Double, baseThickness: Double, wallThickness: Double,
        isCircular: Boolean, isUnderground: Boolean,
        warnList: MutableList<Warn>, codeNotes: MutableList<String>,
        safetyChecks: MutableList<TankSafetyCheck>
    ): ReinforcementResult {
        val d = baseThickness - MIN_COVER - 10.0
        val b = 1000.0

        val baseSelfWeight = baseThickness / 1000.0 * CONCRETE_DENSITY
        val waterPressureOnBase = GAMMA_W * hW * FLUID_LOAD_FACTOR
        val totalPressure = waterPressureOnBase + baseSelfWeight

        val projection = if (isCircular) min(L, B) / 2.0
            else min(L, B) / 2.0 - wallThickness / 2000.0
        val maxMoment = totalPressure * projection * projection / 2.0

        // Rn-ρ method
        val Mu_Nmm = maxMoment * 1e6
        val Rn = Mu_Nmm / (PHI_FLEXURE * b * d * d)
        val disc = 1.0 - 2.0 * Rn / (0.85 * fcPrime)
        val rho = if (disc > 0) (0.85 * fcPrime / fy) * (1.0 - sqrt(disc)) else 0.0
        // الحد الأدنى لبلاطة القاعدة — Table 7.6.1.1 (printed) من المساحة الكلية
        val rhoMinBase = if (fy < 420.0) 0.0020 else max(0.0018 * 420.0 / fy, 0.0014)
        val asMinBase = rhoMinBase * b * baseThickness
        val rhoFinal = rho.coerceIn(0.0, 0.025)
        var asRequired = max(rhoFinal * b * d, asMinBase)

        val (barDiameter, spacing) = selectBarsSafeSBC(asRequired)
        val barArea = PI * barDiameter * barDiameter / 4.0
        val barsPerMeter = ceil(1000.0 / spacing).toInt()
        val asProvided = (1000.0 / spacing) * barArea

        // فحص القص في اتجاه واحد لبلاطة القاعدة عند مسافة d من وجه الحائط —
        // SBC 304 §22.5.6.1 (printed): Vc = 0.17*sqrt(fc')*b*d
        val shearArm = (projection - d / 1000.0).coerceAtLeast(0.0)
        val baseVu = totalPressure * shearArm  // kN/m per metre strip
        val baseVc = PHI_SHEAR * 0.17 * sqrt(fcPrime) * b * d / 1000.0  // kN/m
        val baseShearSafe = baseVu <= baseVc
        safetyChecks.add(TankSafetyCheck(
            "Base One-Way Shear", baseVu, baseVc, "kN/m",
            baseShearSafe, "SBC 304 §22.5.6.1 (printed): Vc = 0.17*sqrt(fc')*b*d at d from wall face"
        ))
        if (!baseShearSafe) warnEn(warnList, "SBC 304: Base one-way shear FAILED — increase base thickness")

        codeNotes.add(String.format("Base: %dØ%d @ %dmm (each way)", 
            barsPerMeter, barDiameter.toInt(), spacing.toInt()))

        return ReinforcementResult(
            astRequired = asRequired,
            astProvided = asProvided,
            barDiameter = barDiameter,
            numberOfBars = barsPerMeter,
            tiesDiameter = barDiameter,
            tiesSpacing = spacing,
            isSafe = asProvided >= asRequired - 1e-6 && baseShearSafe,
            utilizationRatio = asRequired / asProvided,
            spacing = spacing,
            warnings = warnList.map { it.display },
            codeNotes = codeNotes,
            description = String.format("%dØ%d @ %dmm (each way)", 
                barsPerMeter, barDiameter.toInt(), spacing.toInt())
        )
    }

    /** أقطار حديد شائعة في السوق السعودي */
    /**
     * Bar selection that never under-provides: smallest market diameter whose
     * ceil count gives spacing >= 100mm; spacing capped at 300mm (safe side,
     * adds steel); falls back to the largest diameter at tighter spacing
     * instead of clamping. The old floor(1000/n).coerceIn(100,300) silently
     * delivered LESS steel than required whenever more than 10 bars/m were
     * needed (spacing clamped up to 100mm).
     */
    private fun selectBarsSafeSBC(asRequired: Double): Pair<Double, Double> {
        val availableBars = listOf(12.0, 14.0, 16.0, 20.0, 25.0, 32.0)
        for (dia in availableBars) {
            val area = PI * dia * dia / 4.0
            val n = ceil(asRequired / area).toInt()
            val sp = floor(1000.0 / n).toInt()
            if (sp >= 100) return dia to min(sp, 300).toDouble()
        }
        val dia = availableBars.last()
        val area = PI * dia * dia / 4.0
        val n = ceil(asRequired / area).toInt()
        return dia to floor(1000.0 / n)  // congested (<100mm) but never under-provided
    }
}