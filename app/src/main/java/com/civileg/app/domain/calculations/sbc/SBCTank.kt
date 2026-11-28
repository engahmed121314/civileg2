package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.calculations.base.*
import com.civileg.app.domain.entities.CodeReference
import com.civileg.app.domain.entities.ReinforcementResult
import kotlin.math.*

/**
 * تصميم خزانات المياه حسب SBC 304
 * SBC 304 يتبع منهجية ACI 318/350 للمنشآت المائية مع اختلاف في:
 * - f'c = 0.8 × fcu (تحويل مكعب-أسطوانة؛ لا يوجد γc في SBC 304)
 * - معاملات φ: 0.90 للانحناء، 0.75 للقص (Table 21.2.1, printed p.167)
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
        // Table 11.6.1 (printed p.87) cast-in-place walls, deformed bars <=16mm, fy>=420:
        // transverse (horizontal) 0.0020, longitudinal (vertical) 0.0012 of GROSS area;
        // fy<420 or bars >16mm: 0.0025 / 0.0015
        private const val FLUID_LOAD_FACTOR = 1.4
        private const val DEFAULT_STEEL_RATIO_KG_M3 = 120.0
        private const val CONCRETE_COST_PER_M3 = 5000.0
        private const val STEEL_COST_PER_TON = 55000.0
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

        val warnings = mutableListOf<String>()
        val safetyChecks = mutableListOf<TankSafetyCheck>()
        val codeNotes = mutableListOf<String>()

        val L = length / 1000.0
        val B = width / 1000.0
        val H = height / 1000.0
        val hW = waterDepth / 1000.0

        // SBC 304 follows ACI: f'c = 0.8 x fcu
        val fcPrime = 0.8 * fcu  // SBC 304 follows ACI: f'c = 0.8 x fcu

        // 1. السعة
        val capacityM3 = L * B * hW

        // 2. سمك الجدران والقاعدة
        val wallThickness = max(H / 12.0 * 1000, MIN_WALL_THICKNESS).let { ceil(it / 25.0) * 25.0 }
        val baseThickness = max(B / 10.0 * 1000, MIN_BASE_THICKNESS).let { ceil(it / 25.0) * 25.0 }

        // 3. الضغط الهيدروستاتيكي
        val maxPressure = GAMMA_W * hW

        // 4. نوع الخزان
        val isCircular = type in listOf(TankType.CIRCULAR, TankType.CIRCULAR_GROUND,
            TankType.CIRCULAR_ELEVATED, TankType.CIRCULAR_UNDERGROUND)
        val isUnderground = type in listOf(TankType.RECTANGULAR_UNDERGROUND, TankType.CIRCULAR_UNDERGROUND)

        // 5. تصميم الجدران
        val wallDesignResult = if (isCircular) {
            designCircularWall(L, B, H, hW, fcPrime, fy, wallThickness, warnings, codeNotes, safetyChecks)
        } else {
            designRectangularWall(L, B, H, hW, fcPrime, fy, wallThickness, warnings, codeNotes, safetyChecks)
        }

        // 6. تصميم القاعدة
        val baseDesignResult = designBase(
            L, B, H, hW, fcPrime, fy, baseThickness, wallThickness,
            isCircular, isUnderground, warnings, codeNotes, safetyChecks
        )

        // 7. الكميات والتكلفة
        val wallThicknessM = wallThickness / 1000.0
        val baseThicknessM = baseThickness / 1000.0
        val wallArea = if (isCircular) {
            val radius = min(L, B) / 2.0
            2 * PI * radius * H * wallThicknessM
        } else {
            2 * (L + B) * H * wallThicknessM
        }
        val baseArea = L * B * baseThicknessM
        val concreteVolume = wallArea + baseArea
        val steelWeightKgPerM3 = DEFAULT_STEEL_RATIO_KG_M3
        val steelWeight = concreteVolume * steelWeightKgPerM3
        val cost = concreteVolume * CONCRETE_COST_PER_M3 + (steelWeight / 1000.0) * STEEL_COST_PER_TON

        // 8. فحص الرفع
        var upliftFS = 0.0
        if (isUnderground) {
            val tankWeight = concreteVolume * CONCRETE_DENSITY
            val upliftForce = L * B * H * GAMMA_W
            upliftFS = tankWeight / upliftForce
            safetyChecks.add(TankSafetyCheck(
                "Uplift Safety Factor", upliftFS, 1.25, "-",
                upliftFS >= 1.25, "SBC 304: Stability against buoyancy"
            ))
        }

        val isSafe = safetyChecks.all { it.isSafe }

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
            maxMomentWall = if (isCircular) GAMMA_W * hW * hW * hW / 15.0 * FLUID_LOAD_FACTOR else GAMMA_W * hW * hW * hW / 6.0 * FLUID_LOAD_FACTOR,
            maxMomentBase = { val baseSelfWeight = baseThickness / 1000.0 * CONCRETE_DENSITY; val waterPressureOnBase = GAMMA_W * hW * FLUID_LOAD_FACTOR; val totalPressure = waterPressureOnBase + baseSelfWeight; val projection = if (isCircular) min(L, B) / 2.0 else min(L, B) / 2.0 - wallThickness / 2000.0; totalPressure * projection * projection / 2.0 }(),
            maxShearWall = GAMMA_W * hW * hW / 2.0 * FLUID_LOAD_FACTOR,
            factorOfSafetyUplift = upliftFS,
            structuralSystem = when (type) {
                TankType.RECTANGULAR_GROUND -> "SBC 304: Ground Rectangular - Cantilever Wall"
                TankType.CIRCULAR_GROUND -> "SBC 304: Ground Circular - Hoop Tension"
                TankType.RECTANGULAR_ELEVATED -> "SBC 304: Elevated Rectangular"
                TankType.CIRCULAR_ELEVATED -> "SBC 304: Elevated Circular"
                TankType.RECTANGULAR_UNDERGROUND -> "SBC 304: Underground Rectangular"
                TankType.CIRCULAR_UNDERGROUND -> "SBC 304: Underground Circular"
                TankType.RECTANGULAR -> "SBC 304: Rectangular Tank"
                TankType.CIRCULAR -> "SBC 304: Circular Tank"
            },
            recommendations = listOf(
                "Use water-stop at all construction joints",
                "Min cover: 50mm (water face)",
                "Wet curing minimum 7 days",
                "Leak test required before backfill"
            ),
            safetyChecks = safetyChecks,
            warnings = warnings
        )
    }

    private fun designRectangularWall(
        L: Double, B: Double, H: Double, hW: Double,
        fcPrime: Double, fy: Double, wallThickness: Double,
        warnings: MutableList<String>, codeNotes: MutableList<String>,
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
            warnings.add("SBC 304: Compression failure - increase wall thickness")
            0.025
        }

        // الحد الأدنى الرأسي — Table 11.6.1 (printed p.87) من المساحة الكلية b×t
        val rhoMinVert = if (fy >= 420.0) 0.0012 else 0.0015
        val asMinVert = rhoMinVert * b * wallThickness
        val rhoFinal = rho.coerceIn(0.0, 0.025)
        var asRequired = max(rhoFinal * b * d, asMinVert)

        // أقطار حديد السوق السعودي: 14, 16, 20, 25, 32
        val barDiameter = selectBarDiameterSBC(asRequired, wallThickness)
        val barArea = PI * barDiameter * barDiameter / 4.0
        val barsPerMeter = ceil(asRequired / barArea).toInt().coerceIn(7, 20)
        val spacing = floor(1000.0 / barsPerMeter).coerceIn(100.0, 300.0)
        val asProvided = (1000.0 / spacing) * barArea

        // التسليح الأفقي — Table 11.6.1 (printed p.87): transverse 0.0020/0.0025 من المساحة الكلية
        val rhoMinHoriz = if (fy >= 420.0) 0.0020 else 0.0025
        val asHoriz = rhoMinHoriz * b * wallThickness
        val hBarDia = selectBarDiameterSBC(asHoriz, wallThickness)
        val hBarArea = PI * hBarDia * hBarDia / 4.0
        val hBarsPerMeter = ceil(asHoriz / hBarArea).toInt().coerceIn(6, 16)
        val hSpacing = floor(1000.0 / hBarsPerMeter).coerceIn(100.0, 300.0)

        // فحص القص
        val Vc = PHI_SHEAR * 0.17 * sqrt(fcPrime) * b * d / 1000.0
        val shearSafe = maxShear <= Vc
        safetyChecks.add(TankSafetyCheck(
            "Wall Shear", maxShear, Vc, "kN/m",
            shearSafe, "SBC 304/ACI 318: Vc = 0.17√f'c × b × d"
        ))

        // ضبط الشقوق حسب SBC 304: إجهاد الحديد عند الخدمة (عزم غير مضروب في المعامل —
        // §24.3.2.1 printed p.194) ثم حد التباعد من Table 24.3.2 (printed p.196):
        // s <= min(380*(280/fs) - 2.5*cc, 300*(280/fs))
        val jd = d * 0.875
        val serviceMoment = maxMoment / FLUID_LOAD_FACTOR
        val fs = serviceMoment * 1e6 / (asProvided * jd)
        val cc = MIN_COVER
        val sMax = if (fs > 1.0) min(380.0 * (280.0 / fs) - 2.5 * cc, 300.0 * (280.0 / fs)) else 300.0
        val crackSafe = spacing <= sMax
        safetyChecks.add(TankSafetyCheck(
            "Crack Control (spacing)", spacing, sMax, "mm",
            crackSafe, "SBC 304 Table 24.3.2 (printed p.196): s <= min(380(280/fs)-2.5cc, 300(280/fs)), fs from unfactored moment (24.3.2.1, printed p.194)"
        ))

        val rhoActual = asProvided / (b * wallThickness)
        safetyChecks.add(TankSafetyCheck(
            "Wall Reinforcement Ratio", rhoActual, if (fy >= 420.0) 0.0012 else 0.0015, "-",
            rhoActual >= (if (fy >= 420.0) 0.0012 else 0.0015), "SBC 304 Table 11.6.1 (printed p.87): longitudinal min on gross area"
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
            isSafe = shearSafe && crackSafe && rhoActual >= (if (fy >= 420.0) 0.0012 else 0.0015),
            utilizationRatio = asRequired / asProvided,
            spacing = spacing,
            warnings = warnings,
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
        warnings: MutableList<String>, codeNotes: MutableList<String>,
        safetyChecks: MutableList<TankSafetyCheck>
    ): ReinforcementResult {
        val radius = min(L, B) / 2.0
        val d = wallThickness - MIN_COVER - 10.0
        val b = 1000.0

        val maxHoopTension = GAMMA_W * hW * radius * FLUID_LOAD_FACTOR
        val maxMoment = GAMMA_W * hW * hW * hW / 15.0 * FLUID_LOAD_FACTOR

        // تسليح حلقي
        var asHoopRequired = maxHoopTension * 1000.0 / (PHI_FLEXURE * fy)
        // Table 11.6.1 (printed p.87): transverse minimum on gross area
        val asMin = (if (fy >= 420.0) 0.0020 else 0.0025) * b * wallThickness
        asHoopRequired = max(asHoopRequired, asMin)

        // تسليح عمودي (Rn-ρ)
        val Mu_Nmm = maxMoment * 1e6
        val Rn = Mu_Nmm / (PHI_FLEXURE * b * d * d)
        val disc = 1.0 - 2.0 * Rn / (0.85 * fcPrime)
        val rhoVert = if (disc > 0) (0.85 * fcPrime / fy) * (1.0 - sqrt(disc)) else 0.0
        var asVerticalRequired = max(rhoVert * b * d, asMin * 0.6)

        // اختيار الأسياخ (أقطار سوقية)
        val hoopBarDia = selectBarDiameterSBC(asHoopRequired, wallThickness)
        val hoopBarArea = PI * hoopBarDia * hoopBarDia / 4.0
        val hoopBarsPerMeter = ceil(asHoopRequired / hoopBarArea).toInt().coerceIn(7, 20)
        val hoopSpacing = floor(1000.0 / hoopBarsPerMeter).coerceIn(100.0, 300.0)

        val vertBarDia = selectBarDiameterSBC(asVerticalRequired, wallThickness)
        val vertBarArea = PI * vertBarDia * vertBarDia / 4.0
        val vertBarsPerMeter = ceil(asVerticalRequired / vertBarArea).toInt().coerceIn(6, 16)
        val vertSpacing = floor(1000.0 / vertBarsPerMeter).coerceIn(100.0, 300.0)

        // فحص الشق: إجهاد شد خدمي (غير مضروب في معامل التحميل) على الخرسانة الكلية
        // مقابل مقاومة الشد fr = 0.62*sqrt(fc') — SBC 304 §19.2.3.1 (printed p.151)
        val hoopTensionService = GAMMA_W * hW * radius  // kN/m, unfactored
        val hoopStress = hoopTensionService * 1000.0 / (1000.0 * wallThickness)  // MPa
        val fct = 0.62 * sqrt(fcPrime)
        val isCrackSafe = hoopStress <= fct

        safetyChecks.add(TankSafetyCheck(
            "Hoop Tension Stress (service)", hoopStress, fct, "MPa",
            isCrackSafe, "SBC 304 §19.2.3.1 (printed p.151): service hoop stress vs fr = 0.62*sqrt(fc')"
        ))

        codeNotes.add("SBC 304: Circular Tank - Hoop Tension")
        codeNotes.add(String.format("Hoop: %dØ%d @ %dmm", hoopBarsPerMeter, hoopBarDia.toInt(), hoopSpacing.toInt()))
        codeNotes.add(String.format("Vertical: %dØ%d @ %dmm", vertBarsPerMeter, vertBarDia.toInt(), vertSpacing.toInt()))

        if (!isCrackSafe) {
            warnings.add("SBC 304: Increase wall thickness for crack control")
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
            warnings = warnings,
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
        warnings: MutableList<String>, codeNotes: MutableList<String>,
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
        // الحد الأدنى لبلاطة القاعدة — Table 7.6.1.1 (printed p.48) من المساحة الكلية
        val rhoMinBase = if (fy < 420.0) 0.0020 else max(0.0018 * 420.0 / fy, 0.0014)
        val asMinBase = rhoMinBase * b * baseThickness
        val rhoFinal = rho.coerceIn(0.0, 0.025)
        var asRequired = max(rhoFinal * b * d, asMinBase)

        val barDiameter = selectBarDiameterSBC(asRequired, baseThickness)
        val barArea = PI * barDiameter * barDiameter / 4.0
        val barsPerMeter = ceil(asRequired / barArea).toInt().coerceIn(6, 20)
        val spacing = floor(1000.0 / barsPerMeter).coerceIn(100.0, 300.0)
        val asProvided = (1000.0 / spacing) * barArea

        // فحص القص في اتجاه واحد لبلاطة القاعدة عند مسافة d من وجه الحائط —
        // SBC 304 §22.5.6.1 (printed p.174): Vc = 0.17*sqrt(fc')*b*d
        val shearArm = (projection - d / 1000.0).coerceAtLeast(0.0)
        val baseVu = totalPressure * shearArm  // kN/m per metre strip
        val baseVc = PHI_SHEAR * 0.17 * sqrt(fcPrime) * b * d / 1000.0  // kN/m
        val baseShearSafe = baseVu <= baseVc
        safetyChecks.add(TankSafetyCheck(
            "Base One-Way Shear", baseVu, baseVc, "kN/m",
            baseShearSafe, "SBC 304 §22.5.6.1 (printed p.174): Vc = 0.17*sqrt(fc')*b*d at d from wall face"
        ))
        if (!baseShearSafe) warnings.add("SBC 304: Base one-way shear FAILED — increase base thickness")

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
            warnings = warnings,
            codeNotes = codeNotes,
            description = String.format("%dØ%d @ %dmm (each way)", 
                barsPerMeter, barDiameter.toInt(), spacing.toInt())
        )
    }

    /** أقطار حديد شائعة في السوق السعودي */
    private fun selectBarDiameterSBC(asRequired: Double, thickness: Double): Double {
        // أقطار السوق السعودي: 14, 16, 20, 25, 32mm (12mm نادر)
        val availableBars = listOf(12.0, 14.0, 16.0, 20.0, 25.0, 32.0)
        val maxBars = (1000.0 / min(25.0, thickness / 10.0)).toInt().coerceAtMost(25)
        return availableBars.firstOrNull { dia ->
            val area = PI * dia * dia / 4.0
            ceil(asRequired / area).toInt() <= maxBars
        } ?: 16.0
    }
}