package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.calculations.Warn
import com.civileg.app.domain.calculations.warnEn

import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.calculations.base.*
import com.civileg.app.domain.entities.CodeReference
import com.civileg.app.domain.entities.ReinforcementResult
import kotlin.math.*
import com.civileg.app.domain.entities.CheckDirection

/**
 * تصميم خزانات المياه حسب ACI 318-14 (= SBC 304-CR-18)
 * (مراجع ACI 350-06 غير متاحة بمصدر حر — حُذفت قيمها غير الموثقة)
 * (SBC 304-CR-18 §1.4.8 يستبعد الخزانات من النطاق: النتائج فحوص عناصر عامة؛ ACI 350 غير متاح)
 * يغطي الخزانات المستطيلة والدائرية (أرضية، مرتفعة، تحت الأرض)
 *
 * الاختلافات عن ECP:
 * - f'c = 0.8 × fcu (تحويل مكعب لأسطوانة)
 * - φ = 0.90 للانحناء، 0.75 للقص (Table 21.2.1, printed)
 * - φ = 0.75 للقص
 * - طريقة Rn-ρ بدلاً من K-method
 * - معامل تحميل السائل: 1.4F (§5.3.7(a), printed)
 * - ضبط الشقوق: إجهاد خدمة + حدود التباعد (24.3.2.1 + Table 24.3.2)
 */
class ACITank : TankDesign {

    companion object {
        private const val PHI_FLEXURE = 0.90  // ACI 318-14 (= SBC 304-CR-18) Table 21.2.1, printed
        private const val PHI_SHEAR = 0.75
        private const val GAMMA_W = 9.81
        private const val CONCRETE_DENSITY = 25.0
        // ACI 318-14 Table 20.6.1.3.1 - Specified concrete cover for cast-in-place nonprestressed concrete
        // members, read from the SBC 304-CR-18 print (the copy on hand reproduces the ACI table). The rows,
        // as printed: cast against and permanently in contact with ground, all members and all bars, 75;
        // exposed to weather or in contact with ground, Dia 18 through Dia 50, 50, and Dia 16 bar, MW200 or
        // MD200 wire and smaller, 40; not exposed, slabs, joists and walls, 40 for Dia 40 and Dia 50 and 20
        // for Dia 36 bar and smaller, beams, columns, pedestals and tension ties, 40.
        // 75 belongs to the cast-against-ground row alone, and the table has no row for a face in contact
        // with liquid, so no liquid-face cover is taken from it.
        private const val COVER_CAST_AGAINST_GROUND = 75.0
        private const val COVER_EXPOSED_DIA_18_TO_50 = 50.0
        private const val COVER_EXPOSED_DIA_16_AND_SMALLER = 40.0
        private const val MIN_WALL_THICKNESS = 200.0
        private const val MIN_BASE_THICKNESS = 250.0
        // ACI 350-06 could not be obtained from a free/legal source (paid, $205 at concrete.org).
        // Its unverifiable values (phi=0.65, 0.25mm crack limit, 0.20% environmental min) are REMOVED
        // per the no-unsourced-values rule; this page is rebased on ACI 318-14 = SBC 304-CR-18 (on hand).
        // Wall minima: Table 11.6.1 (printed) on gross area; base slab: Table 7.6.1.1 (printed).
        private const val FLUID_LOAD_FACTOR = 1.4  // SBC 304/ACI 318-14 §5.3.7(a) (printed): F alone or with D
    }

    override fun calculateTank(
        length: Double, width: Double, height: Double,
        waterDepth: Double, fcu: Double, fy: Double, type: TankType,
        coverInputs: TankCoverInputs?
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
        // The exposure class and the environmental condition are not read on this page: its cover is a fixed pair of
        // values and no ACI exposure table has been read, so the inputs are carried and ignored rather than mapped.
        if (coverInputs != null) {
            codeNotes.add("Exposure class and environmental condition are not used on the ACI tank page: its cover is not derived from an exposure class, and no ACI exposure table is read in this lane")
        }

        // Page scope: no ACI tank reference is verified. ACI clauses on this page are checked only as printed
        // in SBC 304-CR-18, whose 1.4.8 excludes tanks and reservoirs, so no result here is a
        // code tank design. The generic member checks below still run; every tank-specific rule is NOT ASSESSED.
        // This row keeps the page verdict off SAFE.
        safetyChecks.add(TankSafetyCheck(
            "Code Scope", 0.0, 0.0, "-",
            false,
            "NOT ASSESSED as a tank: ACI clauses are verified only as printed in SBC 304-CR-18, whose 1.4.8 excludes tanks and reservoirs; no ACI 350 reference is verified. The rows below are generic member checks, not a tank design; ACI 350 environmental provisions (min steel 0.20%, crack width 0.25 mm, fs limit min(0.6fy, 240), liquid-face cover, H/12 sizing) are NOT ASSESSED",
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
        // The base of every type except the two elevated ones sits on the ground and is cast against it, so
        // Table 20.6.1.3.1 gives 75 mm to that face, where the tension steel of a base under upward water
        // pressure lies. An elevated tank's base is a suspended slab: its soffit is exposed to weather, the
        // 50 mm / 40 mm row by bar diameter, and d takes the larger of the two.
        val baseCastAgainstGround = type !in listOf(TankType.RECTANGULAR_ELEVATED, TankType.CIRCULAR_ELEVATED)
        val baseCover = if (baseCastAgainstGround) COVER_CAST_AGAINST_GROUND else COVER_EXPOSED_DIA_18_TO_50

        // 5. تصميم الجدران
        val wallDesignResult = if (isCircular) {
            designCircularWall(L, B, H, hW, fcPrime, fy, wallThickness, warnList, codeNotes, safetyChecks)
        } else {
            designRectangularWall(L, B, H, hW, fcPrime, fy, wallThickness, warnList, codeNotes, safetyChecks)
        }

        // 6. تصميم القاعدة
        val baseDesignResult = designBase(
            L, B, H, hW, fcPrime, fy, baseThickness, wallThickness,
            isCircular, isUnderground, baseCover, warnList, codeNotes, safetyChecks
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
            // ACI 318-14/SBC 304 5.3.1 uplift combos (printed) + 5.3.7(c) (printed):
            // FS >= 1/0.9 = 1.111 replaces the unverifiable "ACI 350" 1.25
            safetyChecks.add(TankSafetyCheck(
                "Uplift Safety Factor", upliftFS, 1.111, "-",
                upliftFS >= 1.111, "SBC 304/ACI 318-14: 0.9D vs uplift (5.3.1, 5.3.7(c)) -> FS >= 1.111", direction = CheckDirection.MINIMUM
            ))
        }

        // isSafe = no SUPPORTED check failed; rows outside the sourced scope carry notAssessed and are not failures
        val isSafe = safetyChecks.none { !it.isSafe && !it.notAssessed }

        // Cover per face, the same rows the SBC tank page applies. The wall's d is taken to the liquid face,
        // which the table has no row for; the base's bottom face is cast against ground on every type but the
        // two elevated ones, and the table gives that row 75 to all bars.
        val wallCoverForBar = if (wallDesignResult.barDiameter >= 18.0) COVER_EXPOSED_DIA_18_TO_50 else COVER_EXPOSED_DIA_16_AND_SMALLER
        val wallCoverRef = "WALL COVER: d IS TAKEN TO THE LIQUID FACE, WHICH ACI 318-14 TABLE 20.6.1.3.1 HAS NO ROW FOR; THE COVER USED IS 50 MM, THE TABLE'S EXPOSED-FACE VALUE FOR DIA 18 THROUGH DIA 50. THE FACE EXPOSED TO WEATHER OR IN CONTACT WITH GROUND TAKES ${wallCoverForBar.toInt()} MM TO THE DIA ${wallDesignResult.barDiameter.toInt()} BAR."
        val baseCoverForBar = if (baseDesignResult.barDiameter >= 18.0) COVER_EXPOSED_DIA_18_TO_50 else COVER_EXPOSED_DIA_16_AND_SMALLER
        val baseCoverRef = if (baseCastAgainstGround)
            "BASE COVER 75 MM TO THE FACE CAST AGAINST GROUND: ACI 318-14 TABLE 20.6.1.3.1 (CAST AGAINST AND PERMANENTLY IN CONTACT WITH GROUND, ALL MEMBERS, ALL BARS)."
        else
            "BASE COVER: THE SOFFIT IS EXPOSED TO WEATHER OR IN CONTACT WITH GROUND AND TAKES ${baseCoverForBar.toInt()} MM TO THE DIA ${baseDesignResult.barDiameter.toInt()} BAR BY ACI 318-14 TABLE 20.6.1.3.1; d USES 50 MM."
        // The 75 row needs the base to be cast against ground, and the print carries no rule for a base cast
        // on a blinding layer. The page states the assumption so the reader sees the app decided it.
        val baseCastAssumption = if (baseCastAgainstGround)
            "BASE TAKEN AS CAST AGAINST GROUND: THE TABLE HAS NO ROW FOR A BASE CAST ON BLINDING AND THE PRINT CARRIES NO SUCH RULE, SO THE 75 MM ROW IS THIS APP'S ASSUMPTION, NOT A CODE REQUIREMENT."
        else null

        // What this run applied. No ACI 350 reference is verified, so the list says that and then names the ACI 318-14
        // member rules the numbers come from.
        val codeRefs = listOfNotNull(
            "NO ACI 350 REFERENCE VERIFIED: THE TANK-SPECIFIC PROVISIONS (ENVIRONMENTAL MINIMUM STEEL, CRACK WIDTH, fs LIMIT) ARE NOT APPLIED.",
            "FLUID LOAD FACTOR 1.40: ACI 318-14 5.3.7(a).",
            "WALL MINIMUM STEEL: ACI 318-14 TABLE 11.6.1 (LONGITUDINAL ON GROSS AREA).",
            "FLEXURAL MINIMUM: ACI 318-14 9.6.1.2.",
            "CRACK CONTROL BY BAR SPACING: ACI 318-14 TABLE 24.3.2.",
            wallCoverRef,
            baseCoverRef,
            baseCastAssumption
        )

        // The cover line names the face and the row. It gives the liquid face no cover, because the table
        // names none: the NOT ASSESSED row above says the liquid-face cover has no printed source, and these
        // two sentences have to agree.
        val baseCoverRecommendation = if (baseCastAgainstGround)
            "Min cover: 75mm to the base face cast against ground (ACI 318-14 Table 20.6.1.3.1, cast against and permanently in contact with ground); the liquid face has no cover row in that table"
        else
            "Min cover: 50mm to the base soffit (ACI 318-14 Table 20.6.1.3.1, exposed to weather or in contact with ground, Dia 18 through Dia 50); the liquid face has no cover row in that table"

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
                TankType.RECTANGULAR_GROUND -> "ACI 318-14: Ground Rectangular - Cantilever Wall"
                TankType.CIRCULAR_GROUND -> "ACI 318-14: Ground Circular - Hoop Tension"
                TankType.RECTANGULAR_ELEVATED -> "ACI 318-14: Elevated Rectangular - Cantilever"
                TankType.CIRCULAR_ELEVATED -> "ACI 318-14: Elevated Circular - Hoop Tension"
                TankType.RECTANGULAR_UNDERGROUND -> "ACI 318-14: Underground Rectangular"
                TankType.CIRCULAR_UNDERGROUND -> "ACI 318-14: Underground Circular"
                TankType.RECTANGULAR -> "ACI 318-14: Rectangular Tank - Cantilever"
                TankType.CIRCULAR -> "ACI 318-14: Circular Tank - Hoop Tension"
            },
            // coverMm is the wall cover the design used (the liquid face, 50); the base face cast against
            // ground takes its own and the sheet draws the base bars from baseCoverMm.
            coverMm = COVER_EXPOSED_DIA_18_TO_50,
            baseCoverMm = baseCover,
            recommendations = listOf(
                "Use water-stop joints at construction joints (ACI 318-14 7.3)",
                baseCoverRecommendation,
                "Cure concrete minimum 7 days with wet burlap",
                "Perform leak test before backfill (underground tanks)"
            ),
            safetyChecks = safetyChecks,
            warnings = warnList.map { it.display }, warningsEn = warnList.map { it.en },
            codeRefs = codeRefs
        )
    }

    /**
     * تصميم جدار مستطيل - طريقة الناتئ (Cantilever Wall)
     * M = γw × h³ / 6  (مع معامل تحميل 1.4F للسوائل)
     * ACI 318-14: Rn-ρ method مع f'c
     */
    private fun designRectangularWall(
        L: Double, B: Double, H: Double, hW: Double,
        fcPrime: Double, fy: Double, wallThickness: Double,
        warnList: MutableList<Warn>, codeNotes: MutableList<String>,
        safetyChecks: MutableList<TankSafetyCheck>
    ): ReinforcementResult {
        // The wall's tension steel is on the liquid face, which Table 20.6.1.3.1 has no row for: d takes the
        // larger of the table's two exposed-face values, and the cover that applies to the bar actually
        // selected is named in codeRefs.
        val d = wallThickness - COVER_EXPOSED_DIA_18_TO_50 - 10.0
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

        // الحد الأدنى الرأسي — Table 11.6.1 (printed) من المساحة الكلية b×t، وحد الانحناء 9.6.1.2 على b×d (الأكبر)
        val rhoMinVert = if (fy >= 420.0) 0.0012 else 0.0015
        val rhoMinFlex = max(0.25 * sqrt(fcPrime) / fy, 1.4 / fy)  // ACI 318-14 9.6.1.2
        val asMinVert = max(rhoMinVert * b * wallThickness, rhoMinFlex * b * d)
        val rhoFinal = rho.coerceIn(0.0, 0.025)
        var asRequired = max(rhoFinal * b * d, asMinVert)

        // اختيار السيخ العمودي
        val (barDiameter, spacing) = selectBarsSafeACI(asRequired)
        val barArea = PI * barDiameter * barDiameter / 4.0
        val barsPerMeter = ceil(1000.0 / spacing).toInt()
        val asProvided = (1000.0 / spacing) * barArea

        // التسليح الأفقي — Table 11.6.1 (printed): transverse 0.0020/0.0025 من المساحة الكلية
        val asHoriz = (if (fy >= 420.0) 0.0020 else 0.0025) * b * wallThickness
        val (hBarDia, hSpacing) = selectBarsSafeACI(asHoriz)
        val hBarArea = PI * hBarDia * hBarDia / 4.0
        val hBarsPerMeter = ceil(1000.0 / hSpacing).toInt()

        // فحص القص — ACI 318-14 Table 22.5.5.1 as printed in SBC 304-CR-18 Table 22.5.5.1,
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
            shearSafe, "ACI 318-14 Table 22.5.5.1 (as printed in SBC 304-CR-18, printed): Vc = least of (a)/(b)/(c), λ=1.0 normalweight; φ=0.75 (Table 21.2.1(b))"
        ))

        // ضبط الشقوق: fs من العزم غير المعامل (§24.3.2.1, printed) ثم حد التباعد
        // s <= min(380*(280/fs) - 2.5*cc, 300*(280/fs)) — Table 24.3.2 (printed)
        val jd = d * 0.875
        val serviceMoment = maxMoment / FLUID_LOAD_FACTOR
        val fs = serviceMoment * 1e6 / (asProvided * jd)  // N/mm²
        val cc = COVER_EXPOSED_DIA_18_TO_50
        val sMax = if (fs > 1.0) min(380.0 * (280.0 / fs) - 2.5 * cc, 300.0 * (280.0 / fs)) else 300.0
        val crackSafe = spacing <= sMax
        safetyChecks.add(TankSafetyCheck(
            "Crack Control (spacing)", spacing, sMax, "mm",
            crackSafe, "ACI 318-14 Table 24.3.2 (printed): s <= min(380(280/fs)-2.5cc, 300(280/fs)), fs unfactored (24.3.2.1,)"
        ))

        // فحص نسبة التسليح
        val rhoActual = asProvided / (b * wallThickness)
        val rhoMinGross = if (fy >= 420.0) 0.0012 else 0.0015
        // Printed as a percent, like the ECP twin of this row: the two numbers here are ratios, and the table
        // formats "%.2f", so they printed 0.00 / 0.00. The verdict still compares the ratios themselves.
        safetyChecks.add(TankSafetyCheck(
            "Wall Reinforcement Ratio", rhoActual * 100.0, rhoMinGross * 100.0, "%",
            rhoActual >= rhoMinGross, "SBC 304/ACI 318-14 Table 11.6.1 (printed): longitudinal min on gross area", direction = CheckDirection.MINIMUM
        ))

        val rhoActualD = asProvided / (b * d)
        safetyChecks.add(TankSafetyCheck(
            "Wall Flexural Minimum", rhoActualD * 100.0, rhoMinFlex * 100.0, "%",
            rhoActualD >= rhoMinFlex - 1e-9, "ACI 318-14 9.6.1.2 (as printed in SBC 304-CR-18): ρ >= max(0.25√f'c/fy, 1.4/fy) on b×d", direction = CheckDirection.MINIMUM
        ))

        codeNotes.add(CodeReference.ACI.TANK_HYDROSTATIC)
        codeNotes.add("ACI 318-14 (= SBC 304-CR-18): Water-Retaining Structure")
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
        // Same cover basis as the rectangular wall: the liquid face has no row in Table 20.6.1.3.1.
        val d = wallThickness - COVER_EXPOSED_DIA_18_TO_50 - 10.0
        val b = 1000.0

        // أقصى شد حلقي عند القاعدة
        val maxHoopTension = GAMMA_W * hW * radius * FLUID_LOAD_FACTOR

        // عزم الانحناء العمودي
        val maxMoment = GAMMA_W * hW * hW * hW / 15.0 * FLUID_LOAD_FACTOR

        // تصميم التسليح الحلقي: As = T / φ × fy
        var asHoopRequired = maxHoopTension * 1000.0 / (PHI_FLEXURE * fy)
        // Table 11.6.1 (printed): transverse minimum on gross area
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
        // fr = 0.62*sqrt(fc') — §19.2.3.1 (printed)
        val hoopTensionService = GAMMA_W * hW * radius  // kN/m, unfactored
        val hoopStress = hoopTensionService * 1000.0 / (1000.0 * wallThickness)  // MPa
        val fct = 0.62 * sqrt(fcPrime)
        val isCrackSafe = hoopStress <= fct

        safetyChecks.add(TankSafetyCheck(
            "Hoop Tension Stress (service)", hoopStress, fct, "MPa",
            isCrackSafe, "ACI 318-14 §19.2.3.1 (printed): service hoop stress vs fr = 0.62*sqrt(fc')"
        ))

        codeNotes.add("ACI 318-14: Circular Tank - Hoop Tension")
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
        isCircular: Boolean, isUnderground: Boolean, baseCover: Double,
        warnList: MutableList<Warn>, codeNotes: MutableList<String>,
        safetyChecks: MutableList<TankSafetyCheck>
    ): ReinforcementResult {
        val d = baseThickness - baseCover - 10.0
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
        // الحد الأدنى لبلاطة القاعدة — Table 7.6.1.1 (printed) من المساحة الكلية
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
        // §22.5.6.1 (printed): Vc = 0.17*sqrt(fc')*b*d
        val shearArm = (projection - d / 1000.0).coerceAtLeast(0.0)
        val baseVu = totalPressure * shearArm  // kN/m
        val baseVc = PHI_SHEAR * 0.17 * sqrt(fcPrime) * b * d / 1000.0  // kN/m
        val baseShearSafe = baseVu <= baseVc
        safetyChecks.add(TankSafetyCheck(
            "Base One-Way Shear", baseVu, baseVc, "kN/m",
            baseShearSafe, "ACI 318-14 §22.5.6.1 (printed): Vc = 0.17*sqrt(fc')*b*d at d from wall face"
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