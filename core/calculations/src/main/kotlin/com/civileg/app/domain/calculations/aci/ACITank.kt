package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.calculations.base.*
import com.civileg.app.domain.entities.CodeReference
import com.civileg.app.domain.entities.ReinforcementResult
import kotlin.math.*
import com.civileg.core.text.format

/**
 * تصميم خزانات المياه حسب ACI 318 (كما هو مطبوع في SBC 304-CR-18)
 * يغطي الخزانات المستطيلة والدائرية (أرضية، مرتفعة، تحت الأرض)
 *
 * الاختلافات عن ECP:
 * - f'c = 0.8 × fcu (تحويل مكعب لأسطوانة)
 * - φ = 0.90 للانحناء (ACI 318-14 Table 21.2.1، كما هو مطبوع في SBC 304-CR-18 Table 21.2.1, printed p.169)
 * - φ = 0.75 للقص
 * - طريقة Rn-ρ بدلاً من K-method
 * - معامل تحميل السائل: 1.4F (ACI 318-14 §5.3.7(a)، كما هو مطبوع في SBC 304-CR-18, printed p.30)
 *
 * ACI 350 غير موثَّق ضمن المراجع المتاحة؛ بنوده الخاصة بالمنشآت المائية (حديد أدنى 0.20%، عرض شق 0.25mm)
 * NOT ASSESSED، وSBC 304-CR-18 §1.4.8 (printed p.1) يستبعد الخزانات من النطاق،
 * لذلك نتائج هذه الصفحة فحوص عناصر عامة وليست تصميم خزان.
 */
class ACITank : TankDesign {

    companion object {
        private const val PHI_FLEXURE = 0.90  // ACI 318-14 Table 21.2.1 (verified in SBC 304-CR-18 Table 21.2.1, printed p.169): flexure/axial tension phi=0.90; the old 0.65 (tied-column value, mis-cited to ACI 350-06) over-designed steel 38%
        private const val PHI_SHEAR = 0.75
        private const val GAMMA_W = 9.81
        private const val CONCRETE_DENSITY = 25.0
        private const val MIN_COVER = 50.0
        private const val MIN_WALL_THICKNESS = 200.0
        private const val MIN_BASE_THICKNESS = 250.0
        private const val CRACK_WIDTH_LIMIT = 0.25 // ACI 350-era 0.25mm crack limit: not a verified reference (unused constant, kept for traceability)
        private const val MIN_RHO_ENV = 0.0020  // ACI 350-era 0.20% environmental floor: not a verified reference; the rectangular check rows use the sourced 9.6.1.2 minimum instead
        private const val FLUID_LOAD_FACTOR = 1.4  // ACI 318-14 §5.3.7(a): F acting alone/with D takes 1.4 (verified in SBC 304-CR-18 §5.3.7(a), printed p.30); the old ACI 350-06 cite was wrong
        private const val DEFAULT_STEEL_RATIO_KG_M3 = 120.0
        private const val CONCRETE_COST_PER_M3 = 5000.0
        private const val STEEL_COST_PER_TON = 55000.0
    }

    override fun calculateTank(
        length: Double, width: Double, height: Double,
        waterDepth: Double, fcu: Double, fy: Double, type: TankType
    ): TankResult {
        InputGuard.positive("length", length)
        InputGuard.positive("width", width)
        InputGuard.positive("height", height)
        InputGuard.positive("waterDepth", waterDepth)
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)
        val warnings = mutableListOf<String>()
        val safetyChecks = mutableListOf<TankSafetyCheck>()
        val codeNotes = mutableListOf<String>()

        // Page scope: no ACI tank reference is verified. ACI clauses on this page are checked only as printed
        // in SBC 304-CR-18, whose 1.4.8 (printed p.1) excludes tanks and reservoirs, so no result here is a
        // code tank design. The generic member checks below still run; every tank-specific rule is NOT ASSESSED.
        // This row keeps the page verdict off SAFE.
        safetyChecks.add(TankSafetyCheck(
            "Code Scope", 0.0, 0.0, "-",
            false,
            "NOT ASSESSED as a tank: ACI clauses are verified only as printed in SBC 304-CR-18, whose 1.4.8 (printed p.1) excludes tanks and reservoirs; no ACI 350 reference is verified. The rows below are generic member checks, not a tank design; ACI 350 environmental provisions (min steel 0.20%, crack width 0.25 mm, fs limit min(0.6fy, 240), liquid-face cover, H/12 sizing) are NOT ASSESSED",
            notAssessed = true
        ))

        // تحويل إلى متر
        val L = length / 1000.0
        val B = width / 1000.0
        val H = height / 1000.0
        val hW = waterDepth / 1000.0

        // f'c = 0.8 × fcu (مكعب → أسطوانة)
        val fcPrime = 0.8 * fcu

        // 1. السعة
        val capacityM3 = L * B * hW

        // 2. سمك الجدران والقاعدة
        val wallThickness = max(H / 12.0 * 1000, MIN_WALL_THICKNESS).let { ceil(it / 25.0) * 25.0 }
        val baseThickness = max(B / 10.0 * 1000, MIN_BASE_THICKNESS).let { ceil(it / 25.0) * 25.0 }

        // 3. الضغط الهيدروستاتيكي الأقصى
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

        // 8. فحص الرفع للخزانات تحت الأرض
        var upliftFS = 0.0
        if (isUnderground) {
            val tankWeight = concreteVolume * CONCRETE_DENSITY
            val upliftForce = L * B * H * GAMMA_W
            upliftFS = tankWeight / upliftForce
            safetyChecks.add(TankSafetyCheck(
                "Uplift Safety Factor", upliftFS, 1.25, "-",
                upliftFS >= 1.25, "NOT ASSESSED: weight/buoyancy ratio computed (groundwater at the surface assumed); the 1.25 acceptance limit is an app value, not a located ACI 318 clause",
                notAssessed = true
            ))
        }

        // isSafe = no SUPPORTED check failed; rows outside the sourced scope carry notAssessed and are not failures
        val isSafe = safetyChecks.none { !it.isSafe && !it.notAssessed }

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
            maxShearWall = GAMMA_W * hW * hW / 2.0,
            factorOfSafetyUplift = upliftFS,
            structuralSystem = when (type) {
                TankType.RECTANGULAR_GROUND -> "ACI 318 (as printed in SBC 304-CR-18): Ground Rectangular - Cantilever Wall; tank provisions NOT ASSESSED"
                TankType.CIRCULAR_GROUND -> "ACI 318 (as printed in SBC 304-CR-18): Ground Circular - Hoop Tension; tank provisions NOT ASSESSED"
                TankType.RECTANGULAR_ELEVATED -> "ACI 318 (as printed in SBC 304-CR-18): Elevated Rectangular - Cantilever; tank provisions NOT ASSESSED"
                TankType.CIRCULAR_ELEVATED -> "ACI 318 (as printed in SBC 304-CR-18): Elevated Circular - Hoop Tension; tank provisions NOT ASSESSED"
                TankType.RECTANGULAR_UNDERGROUND -> "ACI 318 (as printed in SBC 304-CR-18): Underground Rectangular; tank provisions NOT ASSESSED"
                TankType.CIRCULAR_UNDERGROUND -> "ACI 318 (as printed in SBC 304-CR-18): Underground Circular; tank provisions NOT ASSESSED"
                TankType.RECTANGULAR -> "ACI 318 (as printed in SBC 304-CR-18): Rectangular Tank - Cantilever; tank provisions NOT ASSESSED"
                TankType.CIRCULAR -> "ACI 318 (as printed in SBC 304-CR-18): Circular Tank - Hoop Tension; tank provisions NOT ASSESSED"
            },
            recommendations = listOf(
                "Use water-stop joints at all construction joints",
                "Min cover: 50mm (water face), 40mm (exterior)",
                "Cure concrete minimum 7 days with wet burlap",
                "Perform leak test before backfill (underground tanks)"
            ),
            safetyChecks = safetyChecks,
            warnings = warnings
        )
    }

    /**
     * تصميم جدار مستطيل - طريقة الناتئ (Cantilever Wall)
     * M = γw × h³ / 6  (مع معامل تحميل 1.4F للسوائل)
     * ACI 318-14 (كما هو مطبوع في SBC 304-CR-18): طريقة Rn-ρ مع f'c
     */
    private fun designRectangularWall(
        L: Double, B: Double, H: Double, hW: Double,
        fcPrime: Double, fy: Double, wallThickness: Double,
        warnings: MutableList<String>, codeNotes: MutableList<String>,
        safetyChecks: MutableList<TankSafetyCheck>
    ): ReinforcementResult {
        val d = wallThickness - MIN_COVER - 10.0
        val b = 1000.0

        // العزم الأقصى عند القاعدة (معامل 1.4F للسوائل)
        val maxMoment = GAMMA_W * hW * hW * hW / 6.0 * FLUID_LOAD_FACTOR
        val maxShear = GAMMA_W * hW * hW / 2.0 * FLUID_LOAD_FACTOR

        // Rn-ρ method (ACI 318)
        val Mu_Nmm = maxMoment * 1e6
        val Rn = Mu_Nmm / (PHI_FLEXURE * b * d * d)

        // β₁ = 0.85 (fc' ≤ 28 MPa)
        val beta1 = if (fcPrime <= 28.0) 0.85 else max(0.65, 0.85 - 0.05 * (fcPrime - 28.0) / 7.0)

        // ρ = (0.85 × f'c / fy) × [1 - √(1 - 2×Rn/(0.85×f'c))]
        val discriminant = 1.0 - 2.0 * Rn / (0.85 * fcPrime)
        val rho = if (discriminant > 0) {
            (0.85 * fcPrime / fy) * (1.0 - sqrt(discriminant))
        } else {
            warnings.add("ACI 318: Compression failure - increase wall thickness")
            0.025
        }

        // ρ_min: ACI 318-14 9.6.1.2 (مطبوع في SBC 304-CR-18 printed p.68)؛ حد 0.20% البيئي غير موثق
        val rhoMin = max(MIN_RHO_ENV, max(0.25 * sqrt(fcPrime) / fy, 1.4 / fy))  // ACI 318-14 9.6.1.2 (1.33 was a typo: 1.63% min steel)
        val rhoMax = 0.025
        val rhoFinal = rho.coerceIn(rhoMin, rhoMax)
        var asRequired = rhoFinal * b * d

        // اختيار السيخ العمودي
        val (barDiameter, spacing) = selectBarsSafeACI(asRequired)
        val barArea = PI * barDiameter * barDiameter / 4.0
        val barsPerMeter = ceil(1000.0 / spacing).toInt()
        val asProvided = (1000.0 / spacing) * barArea

        // التسليح الأفقي (30-40% من العمودي)
        val asHoriz = asProvided * 0.35
        val (hBarDia, hSpacing) = selectBarsSafeACI(asHoriz)
        val hBarArea = PI * hBarDia * hBarDia / 4.0
        val hBarsPerMeter = ceil(1000.0 / hSpacing).toInt()

        // فحص القص — ACI 318-14 Table 22.5.5.1 as printed in SBC 304-CR-18 Table 22.5.5.1 (printed p.182),
        // nonprestressed, no axial load:
        // Vc = least of (a) (0.16λ√f'c + 17ρw·Vu·d/Mu)·bw·d, (b) (0.16λ√f'c + 17ρw)·bw·d, (c) 0.29λ√f'c·bw·d; λ = 1.0 normalweight.
        // The 0.17√f'c form this replaces is printed in that edition only for members WITH axial load (Table 22.5.6.1).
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
            shearSafe, "ACI 318-14 Table 22.5.5.1 (as printed in SBC 304-CR-18, printed p.182): Vc = least of (a)/(b)/(c), λ=1.0 normalweight; φ=0.75 (Table 21.2.1(b))"
        ))

        // فحص عرض الشق: إجهاد الحديد عند الخدمة — حد practice من عصر ACI 350، غير موثق (NOT ASSESSED)
        // wk ≈ 0.011 × β × fs × (dc × A)^(1/3) / (dc × (d_c * A)^...)
        // Simplified: fs = M / (As × jd), check fs ≤ allowable
        val jd = d * 0.875
        val mService = maxMoment / FLUID_LOAD_FACTOR  // crack control is a SERVICE check; maxMoment is factored
        val fs = mService * 1e6 / (asProvided * jd)  // N/mm²
        val fsAllowable = min(fy * 0.6, 240.0)  // practice limit (ACI 350-era), not a verified reference: the check row is NOT ASSESSED
        val crackSafe = fs <= fsAllowable
        safetyChecks.add(TankSafetyCheck(
            "Crack Control (fs)", fs, fsAllowable, "MPa",
            crackSafe, "NOT ASSESSED: fs = M_service/(As·jd) computed; the limit min(0.6fy, 240 MPa) is ACI 350-era practice and ACI 350 is not a verified reference",
            notAssessed = true
        ))

        // فحص نسبة التسليح
        val rhoActual = asProvided / (b * d)
        val rhoMinSourced = max(0.25 * sqrt(fcPrime) / fy, 1.4 / fy)  // ACI 318-14 9.6.1.2 (as printed in SBC 304-CR-18, printed p.68)
        safetyChecks.add(TankSafetyCheck(
            "Wall Reinforcement Ratio", rhoActual * 100.0, rhoMinSourced * 100.0, "%",
            rhoActual >= rhoMinSourced, "ACI 318-14 9.6.1.2 (as printed in SBC 304-CR-18, printed p.68): ρ >= max(0.25√f'c/fy, 1.4/fy). The 0.20% environmental floor is ACI 350-era, not verified: NOT ASSESSED (see Code Scope row)"
        ))

        codeNotes.add(CodeReference.ACI.TANK_HYDROSTATIC)
        codeNotes.add("ACI 318 as printed in SBC 304-CR-18; ACI 350 provisions NOT ASSESSED (no verified reference)")
        codeNotes.add(String.format("f'c=%.0f MPa (0.8×fcu), φ_flex=%.2f", fcPrime, PHI_FLEXURE))
        codeNotes.add(String.format("Fluid load factor: %.1f", FLUID_LOAD_FACTOR))
        codeNotes.add(String.format("Vertical: %dØ%d @ %dmm", barsPerMeter, barDiameter.toInt(), spacing.toInt()))
        codeNotes.add(String.format("Horizontal: %dØ%d @ %dmm", hBarsPerMeter, hBarDia.toInt(), hSpacing.toInt()))
        codeNotes.add(String.format("ρ=%.4f, ρ_min=%.4f", rhoFinal, rhoMin))

        return ReinforcementResult(
            astRequired = asRequired,
            astProvided = asProvided,
            barDiameter = barDiameter,
            numberOfBars = barsPerMeter,
            tiesDiameter = hBarDia,
            tiesSpacing = hSpacing,
            isSafe = shearSafe && rhoActual >= rhoMinSourced,  // sourced checks only; crack/fs row is NOT ASSESSED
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

    /**
     * تصميم جدار دائري - طريقة شد الحلقة (Hoop Tension)
     * T = γw × h × R (معامل 1.4F)
     */
    private fun designCircularWall(
        L: Double, B: Double, H: Double, hW: Double,
        fcPrime: Double, fy: Double, wallThickness: Double,
        warnings: MutableList<String>, codeNotes: MutableList<String>,
        safetyChecks: MutableList<TankSafetyCheck>
    ): ReinforcementResult {
        val radius = min(L, B) / 2.0
        val d = wallThickness - MIN_COVER - 10.0
        val b = 1000.0

        // أقصى شد حلقي عند القاعدة
        val maxHoopTension = GAMMA_W * hW * radius * FLUID_LOAD_FACTOR

        // عزم الانحناء العمودي
        val maxMoment = GAMMA_W * hW * hW * hW / 15.0 * FLUID_LOAD_FACTOR

        // تصميم التسليح الحلقي: As = T / φ × fy
        var asHoopRequired = maxHoopTension * 1000.0 / (PHI_FLEXURE * fy)
        val asMin = MIN_RHO_ENV * b * d
        asHoopRequired = max(asHoopRequired, asMin)

        // تصميم التسليح العمودي (Rn-ρ method)
        val Mu_Nmm = maxMoment * 1e6
        val Rn = Mu_Nmm / (PHI_FLEXURE * b * d * d)
        val disc = 1.0 - 2.0 * Rn / (0.85 * fcPrime)
        val rhoVert = if (disc > 0) (0.85 * fcPrime / fy) * (1.0 - sqrt(disc)) else 0.0
        var asVerticalRequired = max(rhoVert * b * d, asMin * 0.6)

        // اختيار أسياخ الحلقة
        val (hoopBarDia, hoopSpacing) = selectBarsSafeACI(asHoopRequired)
        val hoopBarArea = PI * hoopBarDia * hoopBarDia / 4.0
        val hoopBarsPerMeter = ceil(1000.0 / hoopSpacing).toInt()

        // اختيار أسياخ عمودية
        val (vertBarDia, vertSpacing) = selectBarsSafeACI(asVerticalRequired)
        val vertBarArea = PI * vertBarDia * vertBarDia / 4.0
        val vertBarsPerMeter = ceil(1000.0 / vertSpacing).toInt()

        // فحص الشق الحلقي
        val hoopStress = maxHoopTension / (wallThickness / 1000.0)
        val fct = 0.62 * sqrt(fcPrime) * 1000.0  // kN/m² (was MPa vs kN/m² mix: the check could never pass)
        val isCrackSafe = hoopStress <= fct

        safetyChecks.add(TankSafetyCheck(
            "Hoop Tension Stress", hoopStress, fct, "kN/m²",
            isCrackSafe, "NOT ASSESSED: hoop tension on gross wall (factored T) vs fct=0.62√f'c is a cracking-onset indicator, not a located ACI 318 clause",
            notAssessed = true
        ))

        codeNotes.add("ACI 318: Circular Tank - Hoop Tension (T = gamma_w*hW*R, statics)")
        codeNotes.add(String.format("T_max = γw×H×R × %.1f = %.1f kN/m", FLUID_LOAD_FACTOR, maxHoopTension))
        codeNotes.add(String.format("Hoop: %dØ%d @ %dmm", hoopBarsPerMeter, hoopBarDia.toInt(), hoopSpacing.toInt()))
        codeNotes.add(String.format("Vertical: %dØ%d @ %dmm", vertBarsPerMeter, vertBarDia.toInt(), vertSpacing.toInt()))

        if (!isCrackSafe) {
            warnings.add("ACI 318: circular hoop cracking-onset indicator exceeded (indicator only, NOT ASSESSED); consider increasing wall thickness")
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

    /**
     * تصميم القاعدة - Rn-ρ method
     */
    private fun designBase(
        L: Double, B: Double, H: Double, hW: Double,
        fcPrime: Double, fy: Double, baseThickness: Double, wallThickness: Double,
        isCircular: Boolean, isUnderground: Boolean,
        warnings: MutableList<String>, codeNotes: MutableList<String>,
        safetyChecks: MutableList<TankSafetyCheck>
    ): ReinforcementResult {
        val d = baseThickness - MIN_COVER - 10.0
        val b = 1000.0

        // حمولات القاعدة
        val baseSelfWeight = baseThickness / 1000.0 * CONCRETE_DENSITY
        val waterPressureOnBase = GAMMA_W * hW * FLUID_LOAD_FACTOR
        val totalPressure = waterPressureOnBase + baseSelfWeight

        // العزم التصميمي (ناتئ من وجه الجدار الداخلي)
        val projection = if (isCircular) min(L, B) / 2.0
            else min(L, B) / 2.0 - wallThickness / 2000.0
        val maxMoment = totalPressure * projection * projection / 2.0

        // Rn-ρ method
        val Mu_Nmm = maxMoment * 1e6
        val Rn = Mu_Nmm / (PHI_FLEXURE * b * d * d)
        val disc = 1.0 - 2.0 * Rn / (0.85 * fcPrime)
        val rho = if (disc > 0) (0.85 * fcPrime / fy) * (1.0 - sqrt(disc)) else 0.0
        val rhoMin = max(MIN_RHO_ENV, max(0.25 * sqrt(fcPrime) / fy, 1.4 / fy))  // ACI 318-14 9.6.1.2 (1.33 was a typo: 1.63% min steel)
        val rhoFinal = rho.coerceIn(rhoMin, 0.025)
        var asRequired = rhoFinal * b * d

        // اختيار التسليح
        val (barDiameter, spacing) = selectBarsSafeACI(asRequired)
        val barArea = PI * barDiameter * barDiameter / 4.0
        val barsPerMeter = ceil(1000.0 / spacing).toInt()
        val asProvided = (1000.0 / spacing) * barArea

        // فحص قص الاختراق (ACI 318-22.6.5)
        val b0 = if (isCircular) 2 * PI * (wallThickness / 1000.0 + d / 1000.0)
            else 2.0 * (2.0 * wallThickness / 1000.0 + 2.0 * d / 1000.0)
        val vc_punch = 0.33 * sqrt(fcPrime)  // MPa
        val punchingCap = PHI_SHEAR * vc_punch * (b0 * 1000.0) * d / 1000.0 // b0 m -> mm
        val punchingLoad = totalPressure * L * B * 0.5
        codeNotes.add(String.format("Base punching shear: NOT ASSESSED (surrogate only; applicability, load model and critical perimeter unverified). Computed load=%.2f kN, capacity=%.2f kN, not a pass/fail verdict", punchingLoad, punchingCap))

        codeNotes.add(String.format("Base: %dØ%d @ %dmm (each way)", 
            barsPerMeter, barDiameter.toInt(), spacing.toInt()))

        return ReinforcementResult(
            astRequired = asRequired,
            astProvided = asProvided,
            barDiameter = barDiameter,
            numberOfBars = barsPerMeter,
            tiesDiameter = barDiameter,
            tiesSpacing = spacing,
            isSafe = asProvided >= asRequired - 1e-6, // flexural steel coverage; punching surrogate carries no verdict
            utilizationRatio = asRequired / asProvided,
            spacing = spacing,
            warnings = warnings,
            codeNotes = codeNotes,
            description = String.format("%dØ%d @ %dmm (each way)", 
                barsPerMeter, barDiameter.toInt(), spacing.toInt())
        )
    }

    /**
     * Bar selection that never under-provides: smallest market diameter whose
     * ceil count gives spacing >= 100mm; spacing capped at 300mm (safe side,
     * adds steel); falls back to the largest diameter at tighter spacing
     * instead of clamping. The old floor(1000/n).coerceIn(100,300) silently
     * delivered LESS steel than required whenever more than 10 bars/m were
     * needed (spacing clamped up to 100mm).
     */
    private fun selectBarsSafeACI(asRequired: Double): Pair<Double, Double> {
        val availableBars = listOf(10.0, 12.0, 14.0, 16.0, 18.0, 20.0, 22.0, 25.0)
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