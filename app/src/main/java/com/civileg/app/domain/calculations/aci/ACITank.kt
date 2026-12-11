package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.calculations.Warn
import com.civileg.app.domain.calculations.warnEn

import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.calculations.base.*
import com.civileg.app.domain.entities.CodeReference
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.ReinforcementResult
import kotlin.math.*
import com.civileg.app.domain.entities.CheckDirection

/**
 * تصميم خزانات المياه حسب ACI 318 (= SBC 304)
 * (مراجع ACI 350 غير متاحة بمصدر حر — حُذفت قيمها غير الموثقة)
 * (SBC 304 §1.4.8 يستبعد الخزانات من النطاق: النتائج فحوص عناصر عامة؛ ACI 350 غير متاح)
 * يغطي الخزانات المستطيلة والدائرية (أرضية، مرتفعة، تحت الأرض)
 *
 * الاختلافات عن ECP:
 * - f'c = 0.8 × fcu (تحويل مكعب لأسطوانة)
 * - φ = 0.90 للانحناء، 0.75 للقص (Table 21.2.1)
 * - φ = 0.75 للقص
 * - طريقة Rn-ρ بدلاً من K-method
 * - معامل تحميل السائل: 1.4F (§5.3.7(a))
 * - ضبط الشقوق: إجهاد خدمة + حدود التباعد (24.3.2.1 + Table 24.3.2)
 */
class ACITank : TankDesign {

    companion object {
        private const val PHI_FLEXURE = 0.90  // ACI 318 (= SBC 304) Table 21.2.1
        private const val PHI_SHEAR = 0.75
        private const val GAMMA_W = 9.81
        private const val CONCRETE_DENSITY = 25.0
        private const val MIN_COVER = 50.0
        private const val MIN_WALL_THICKNESS = 200.0
        // ACI 350 could not be obtained from a free/legal source (paid, $205 at concrete.org).
        // Its unverifiable values (phi=0.65, 0.25mm crack limit, 0.20% environmental min) are REMOVED
        // per the no-unsourced-values rule; this page is rebased on ACI 318 = SBC 304 (on hand).
        // Wall minima: Table 11.6.1 on gross area; base slab: Table 7.6.1.1.
        private const val FLUID_LOAD_FACTOR = 1.4  // SBC 304/ACI 318 §5.3.7(a): F alone or with D
    }

    override fun calculateTank(
        length: Double, width: Double, height: Double,
        waterDepth: Double, fcu: Double, fy: Double, type: TankType
    ): TankResult = design(length, width, height, waterDepth, fcu, fy, type, baseThicknessMm = null)

    /**
     * The same design with the site values, of which this page uses the base thickness: the engineer's number when he
     * entered one, the app's proportion when he did not, and the sheet says which. Null keeps today's derivation.
     */
    override fun calculateTank(
        length: Double, width: Double, height: Double,
        waterDepth: Double, fcu: Double, fy: Double, type: TankType,
        site: TankSiteInputs?
    ): TankResult = design(length, width, height, waterDepth, fcu, fy, type, site?.baseThicknessMm)

    private fun design(
        length: Double, width: Double, height: Double,
        waterDepth: Double, fcu: Double, fy: Double, type: TankType,
        baseThicknessMm: Double?
    ): TankResult {
        InputGuard.positive("length", length)
        InputGuard.positive("width", width)
        InputGuard.positive("height", height)
        InputGuard.positive("waterDepth", waterDepth)
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)
        val warnList = mutableListOf<Warn>()
        val safetyChecks = mutableListOf<TankSafetyCheck>()
        val codeNotes = mutableListOf<String>()

        // Page scope: no ACI tank reference is verified. ACI clauses on this page are checked only as printed
        // in SBC 304, whose 1.4.8 excludes tanks and reservoirs, so no result here is a
        // code tank design. The generic member checks below still run; no tank-specific rule is applied.
        // This row keeps the page verdict off SAFE.
        safetyChecks.add(TankSafetyCheck(
            "Code Scope", 0.0, 0.0, "-",
            false,
            "ACI clauses are verified only as printed in SBC 304, whose 1.4.8 excludes tanks and reservoirs; no ACI 350 reference is verified. The rows below are generic member checks, not a tank design; ACI 350 environmental provisions (min steel 0.20%, crack width 0.25 mm, fs limit min(0.6fy, 240), liquid-face cover, H/12 sizing) are not checked",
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

        // 2. نوع الخزان
        val isCircular = type in listOf(TankType.CIRCULAR, TankType.CIRCULAR_GROUND,
            TankType.CIRCULAR_ELEVATED, TankType.CIRCULAR_UNDERGROUND)
        val isUnderground = type in listOf(TankType.RECTANGULAR_UNDERGROUND, TankType.CIRCULAR_UNDERGROUND)

        // 3. سمك الجدران والقاعدة
        val wallThickness = max(H / 12.0 * 1000, MIN_WALL_THICKNESS).let { ceil(it / 25.0) * 25.0 }
        // The base thickness is the app's proportion of the plan: no printed rule gives a tank base thickness on this
        // page either. TankBaseThickness is the one home of the proportion and of the sentence that says who chose the
        // number, so this page and the ECP one cannot state it differently.
        val baseProportion = TankBaseThickness.proportionFor(DesignCode.ACI, isCircular)
        val baseThicknessApp = TankBaseThickness.appProportionMm(baseProportion, B * 1000.0)
        // An entered thickness wins, is used as entered, and the line below says which of the two reached the checks.
        val baseThicknessEntered = baseThicknessMm?.takeIf { it > 0.0 }
        val baseThickness = baseThicknessEntered ?: baseThicknessApp

        // 4. الضغط الهيدروستاتيكي
        val maxPressure = GAMMA_W * hW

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
        val wallArea = if (isCircular) {
            val radius = min(L, B) / 2.0
            2 * PI * radius * H * wallThicknessM
        } else {
            2 * (L + B) * H * wallThicknessM
        }
        val baseArea = L * B * baseThicknessM
        val concreteVolume = wallArea + baseArea
        val steelWeightKgPerM3 = TankSteelBasis.KG_PER_M3 // the one home of the ratio (base/TankDesign.kt)
        val steelWeight = concreteVolume * steelWeightKgPerM3
        val cost = 0.0  // not priced: no verified unit rates; a cost exists only from user-entered prices

        // 8. فحص الرفع للخزانات تحت الأرض
        var upliftFS = 0.0
        if (isUnderground) {
            val tankWeight = concreteVolume * CONCRETE_DENSITY
            val upliftForce = L * B * H * GAMMA_W
            upliftFS = tankWeight / upliftForce
            // Buoyancy: resisting dead load at 0.9 vs uplift at 1.0F —
            // ACI 318/SBC 304 5.3.1 uplift combos + 5.3.7(c):
            // FS >= 1/0.9 = 1.111 replaces the unverifiable "ACI 350" 1.25
            safetyChecks.add(TankSafetyCheck(
                "Uplift Safety Factor", upliftFS, 1.111, "-",
                upliftFS >= 1.111, "SBC 304/ACI 318: 0.9D vs uplift (5.3.1, 5.3.7(c)) -> FS >= 1.111", direction = CheckDirection.MINIMUM
            ))
        }

        // isSafe = no SUPPORTED check failed; rows outside the sourced scope carry notAssessed and are not failures
        val isSafe = safetyChecks.none { !it.isSafe && !it.notAssessed }

        // What this run applied. No ACI 350 reference is verified, so the list says that and then names the ACI 318
        // member rules the numbers come from.
        val codeRefs = mutableListOf(
            "NO ACI 350 REFERENCE VERIFIED: THE TANK-SPECIFIC PROVISIONS (ENVIRONMENTAL MINIMUM STEEL, CRACK WIDTH, fs LIMIT) ARE NOT APPLIED.",
            "FLUID LOAD FACTOR 1.40: ACI 318 5.3.7(a).",
            "WALL MINIMUM STEEL: ACI 318 TABLE 11.6.1 (LONGITUDINAL ON GROSS AREA).",
            "FLEXURAL MINIMUM: ACI 318 9.6.1.2.",
            "CRACK CONTROL BY BAR SPACING: ACI 318 TABLE 24.3.2.",
            // One number cannot speak for both faces: the design's bar depth uses the water-face cover, and the drawing
            // shows that cover on every face, so the sheet says which face the number belongs to and what the other takes.
            "COVER: THE 50 mm DRAWN IS THE COVER THE DESIGN USED FOR THE WATER FACE, AND THE DRAWING SHOWS IT ON EVERY " +
                "FACE; THE EXTERIOR FACE TAKES 40 mm. NEITHER VALUE NAMES A VERIFIED TANK CLAUSE: ACI 350 IS NOT " +
                "VERIFIED HERE, SO THIS IS THE ENGINE'S OWN COVER."
        )

        // Who chose the base thickness, from the one home of the sentence.
        codeRefs.add(
            TankBaseThickness.note(baseThicknessEntered, baseThickness, baseProportion, baseThicknessApp, "NO ACI 350 REFERENCE IS VERIFIED AND THE PRINT GIVES NO TANK BASE THICKNESS")
        )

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
                TankType.RECTANGULAR_GROUND -> "ACI 318: Ground Rectangular - Cantilever Wall"
                TankType.CIRCULAR_GROUND -> "ACI 318: Ground Circular - Hoop Tension"
                TankType.RECTANGULAR_ELEVATED -> "ACI 318: Elevated Rectangular - Cantilever"
                TankType.CIRCULAR_ELEVATED -> "ACI 318: Elevated Circular - Hoop Tension"
                TankType.RECTANGULAR_UNDERGROUND -> "ACI 318: Underground Rectangular"
                TankType.CIRCULAR_UNDERGROUND -> "ACI 318: Underground Circular"
                TankType.RECTANGULAR -> "ACI 318: Rectangular Tank - Cantilever"
                TankType.CIRCULAR -> "ACI 318: Circular Tank - Hoop Tension"
            },
            recommendations = listOf(
                "Use water-stop joints at construction joints (ACI 318 7.3)",
                "Min cover: 50mm (water face), 40mm (exterior)",
                "Cure concrete minimum 7 days with wet burlap",
                "Perform leak test before backfill (underground tanks)"
            ),
            safetyChecks = safetyChecks,
            warnings = warnList.map { it.display }, warningsEn = warnList.map { it.en },
            coverMm = MIN_COVER,
            codeRefs = codeRefs
        )
    }

    /**
     * تصميم جدار مستطيل - طريقة الناتئ (Cantilever Wall)
     * M = γw × h³ / 6  (مع معامل تحميل 1.4F للسوائل)
     * ACI 318: Rn-ρ method مع f'c
     */
    private fun designRectangularWall(
        L: Double, B: Double, H: Double, hW: Double,
        fcPrime: Double, fy: Double, wallThickness: Double,
        warnList: MutableList<Warn>, codeNotes: MutableList<String>,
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
            warnEn(warnList, "ACI 318: Compression failure - increase wall thickness")
            0.025
        }

        // الحد الأدنى الرأسي — Table 11.6.1 من المساحة الكلية b×t، وحد الانحناء 9.6.1.2 على b×d (الأكبر)
        val rhoMinVert = if (fy >= 420.0) 0.0012 else 0.0015
        val rhoMinFlex = max(0.25 * sqrt(fcPrime) / fy, 1.4 / fy)  // ACI 318 9.6.1.2
        val asMinVert = max(rhoMinVert * b * wallThickness, rhoMinFlex * b * d)
        val rhoFinal = rho.coerceIn(0.0, 0.025)
        var asRequired = max(rhoFinal * b * d, asMinVert)

        // اختيار السيخ العمودي
        val (barDiameter, spacing) = selectBarsSafeACI(asRequired)
        val barArea = PI * barDiameter * barDiameter / 4.0
        val barsPerMeter = ceil(1000.0 / spacing).toInt()
        val asProvided = (1000.0 / spacing) * barArea

        // التسليح الأفقي — Table 11.6.1: transverse 0.0020/0.0025 من المساحة الكلية
        val asHoriz = (if (fy >= 420.0) 0.0020 else 0.0025) * b * wallThickness
        val (hBarDia, hSpacing) = selectBarsSafeACI(asHoriz)
        val hBarArea = PI * hBarDia * hBarDia / 4.0
        val hBarsPerMeter = ceil(1000.0 / hSpacing).toInt()

        // فحص القص — ACI 318 Table 22.5.5.1 as printed in SBC 304 Table 22.5.5.1,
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
            shearSafe, "ACI 318 Table 22.5.5.1 (as printed in SBC 304): Vc = least of (a)/(b)/(c), λ=1.0 normalweight; φ=0.75 (Table 21.2.1(b))"
        ))

        // ضبط الشقوق: fs من العزم غير المعامل (§24.3.2.1) ثم حد التباعد
        // s <= min(380*(280/fs) - 2.5*cc, 300*(280/fs)) — Table 24.3.2
        val jd = d * 0.875
        val serviceMoment = maxMoment / FLUID_LOAD_FACTOR
        val fs = serviceMoment * 1e6 / (asProvided * jd)  // N/mm²
        val cc = MIN_COVER
        val sMax = if (fs > 1.0) min(380.0 * (280.0 / fs) - 2.5 * cc, 300.0 * (280.0 / fs)) else 300.0
        val crackSafe = spacing <= sMax
        safetyChecks.add(TankSafetyCheck(
            "Crack Control (spacing)", spacing, sMax, "mm",
            crackSafe, "ACI 318 Table 24.3.2: s <= min(380(280/fs)-2.5cc, 300(280/fs)), fs unfactored (24.3.2.1,)"
        ))

        // فحص نسبة التسليح
        val rhoActual = asProvided / (b * wallThickness)
        val rhoMinGross = if (fy >= 420.0) 0.0012 else 0.0015
        // Printed as a percent, like the ECP twin of this row: the two numbers here are ratios, and the table
        // formats "%.2f", so they printed 0.00 / 0.00. The verdict still compares the ratios themselves.
        safetyChecks.add(TankSafetyCheck(
            "Wall Reinforcement Ratio", rhoActual * 100.0, rhoMinGross * 100.0, "%",
            rhoActual >= rhoMinGross, "SBC 304/ACI 318 Table 11.6.1: longitudinal min on gross area", direction = CheckDirection.MINIMUM
        ))

        val rhoActualD = asProvided / (b * d)
        safetyChecks.add(TankSafetyCheck(
            "Wall Flexural Minimum", rhoActualD * 100.0, rhoMinFlex * 100.0, "%",
            rhoActualD >= rhoMinFlex - 1e-9, "ACI 318 9.6.1.2 (as printed in SBC 304): ρ >= max(0.25√f'c/fy, 1.4/fy) on b×d", direction = CheckDirection.MINIMUM
        ))

        codeNotes.add(CodeReference.ACI.TANK_HYDROSTATIC)
        codeNotes.add("ACI 318 (= SBC 304): Water-Retaining Structure")
        codeNotes.add(String.format("f'c=%.0f MPa (0.8×fcu), φ_flex=%.2f", fcPrime, PHI_FLEXURE))
        codeNotes.add(String.format("Fluid load factor: %.1f", FLUID_LOAD_FACTOR))
        codeNotes.add(String.format("Vertical: %dØ%d @ %dmm", barsPerMeter, barDiameter.toInt(), spacing.toInt()))
        codeNotes.add(String.format("Horizontal: %dØ%d @ %dmm", hBarsPerMeter, hBarDia.toInt(), hSpacing.toInt()))
        codeNotes.add(String.format("ρ=%.4f", rhoFinal))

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

    /**
     * تصميم جدار دائري - طريقة شد الحلقة (Hoop Tension)
     * T = γw × h × R (معامل 1.4F)
     */
    private fun designCircularWall(
        L: Double, B: Double, H: Double, hW: Double,
        fcPrime: Double, fy: Double, wallThickness: Double,
        warnList: MutableList<Warn>, codeNotes: MutableList<String>,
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
        // Table 11.6.1: transverse minimum on gross area
        val asMin = (if (fy >= 420.0) 0.0020 else 0.0025) * b * wallThickness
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

        // فحص الشق الحلقي: إجهاد خدمي (غير معامل) على الخرسانة الكلية مقابل
        // fr = 0.62*sqrt(fc') — §19.2.3.1
        val hoopTensionService = GAMMA_W * hW * radius  // kN/m, unfactored
        val hoopStress = hoopTensionService * 1000.0 / (1000.0 * wallThickness)  // MPa
        val fct = 0.62 * sqrt(fcPrime)
        val isCrackSafe = hoopStress <= fct

        safetyChecks.add(TankSafetyCheck(
            "Hoop Tension Stress (service)", hoopStress, fct, "MPa",
            isCrackSafe, "ACI 318 §19.2.3.1: service hoop stress vs fr = 0.62*sqrt(fc')"
        ))

        codeNotes.add("ACI 318: Circular Tank - Hoop Tension")
        codeNotes.add(String.format("T_max = γw×H×R × %.1f = %.1f kN/m", FLUID_LOAD_FACTOR, maxHoopTension))
        codeNotes.add(String.format("Hoop: %dØ%d @ %dmm", hoopBarsPerMeter, hoopBarDia.toInt(), hoopSpacing.toInt()))
        codeNotes.add(String.format("Vertical: %dØ%d @ %dmm", vertBarsPerMeter, vertBarDia.toInt(), vertSpacing.toInt()))

        if (!isCrackSafe) {
            warnEn(warnList, "ACI 318: circular hoop cracking-onset indicator exceeded (indicator only); consider increasing wall thickness")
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

    /**
     * تصميم القاعدة - Rn-ρ method
     */
    private fun designBase(
        L: Double, B: Double, H: Double, hW: Double,
        fcPrime: Double, fy: Double, baseThickness: Double, wallThickness: Double,
        isCircular: Boolean, isUnderground: Boolean,
        warnList: MutableList<Warn>, codeNotes: MutableList<String>,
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
        // الحد الأدنى لبلاطة القاعدة — Table 7.6.1.1 من المساحة الكلية
        val rhoMinBase = if (fy < 420.0) 0.0020 else max(0.0018 * 420.0 / fy, 0.0014)
        val asMinBase = rhoMinBase * b * baseThickness
        val rhoFinal = rho.coerceIn(0.0, 0.025)
        var asRequired = max(rhoFinal * b * d, asMinBase)

        // اختيار التسليح
        val (barDiameter, spacing) = selectBarsSafeACI(asRequired)
        val barArea = PI * barDiameter * barDiameter / 4.0
        val barsPerMeter = ceil(1000.0 / spacing).toInt()
        val asProvided = (1000.0 / spacing) * barArea

        // فحص القص في اتجاه واحد للقاعدة عند مسافة d من وجه الحائط —
        // §22.5.6.1: Vc = 0.17*sqrt(fc')*b*d
        val shearArm = (projection - d / 1000.0).coerceAtLeast(0.0)
        val baseVu = totalPressure * shearArm  // kN/m
        val baseVc = PHI_SHEAR * 0.17 * sqrt(fcPrime) * b * d / 1000.0  // kN/m
        val baseShearSafe = baseVu <= baseVc
        safetyChecks.add(TankSafetyCheck(
            "Base One-Way Shear", baseVu, baseVc, "kN/m",
            baseShearSafe, "ACI 318 §22.5.6.1: Vc = 0.17*sqrt(fc')*b*d at d from wall face"
        ))
        if (!baseShearSafe) warnEn(warnList, "ACI 318: Base one-way shear FAILED — increase base thickness")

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