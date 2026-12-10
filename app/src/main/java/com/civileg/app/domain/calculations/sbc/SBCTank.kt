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
        // SBC 304-CR-18 Table 20.6.1.3.1 - Specified concrete cover for cast-in-place nonprestressed
        // concrete members. The rows, as printed: cast against and permanently in contact with ground,
        // all members and all bars, 75; exposed to weather or in contact with ground, Dia 18 through
        // Dia 50, 50, and Dia 16 bar, MW200 or MD200 wire and smaller, 40; not exposed to weather or in
        // contact with ground, slabs, joists and walls, 40 for Dia 40 and Dia 50 and 20 for Dia 36 bar
        // and smaller, and beams, columns, pedestals and tension ties, 40.
        // 75 belongs to the cast-against-ground row alone, and the table has no row for a face in
        // contact with liquid, so no liquid-face cover is taken from it.
        private const val COVER_CAST_AGAINST_GROUND = 75.0
        private const val COVER_EXPOSED_DIA_18_TO_50 = 50.0
        private const val COVER_EXPOSED_DIA_16_AND_SMALLER = 40.0
        private const val MIN_WALL_THICKNESS = 200.0
        private const val MIN_BASE_THICKNESS = 250.0
        private const val CRACK_WIDTH_LIMIT = 0.25
        // Table 11.6.1 (printed) cast-in-place walls, deformed bars <=16mm, fy>=420:
        // transverse (horizontal) 0.0020, longitudinal (vertical) 0.0012 of GROSS area;
        // fy<420 or bars >16mm: 0.0025 / 0.0015
        private const val FLUID_LOAD_FACTOR = 1.4
    }

    override fun calculateTank(
        length: Double, width: Double, height: Double,
        waterDepth: Double, fcu: Double, fy: Double, type: TankType,
        coverInputs: TankCoverInputs?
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
        // The exposure class and the environmental condition are not read on this page: its cover is a fixed value and no
        // SBC exposure table has been read, so the inputs are carried and ignored rather than mapped.
        if (coverInputs != null) {
            codeNotes.add("Exposure class and environmental condition are not used on the SBC tank page: its cover is not derived from an exposure class, and no SBC exposure table is read in this lane")
        }

        // Page scope: SBC 304-CR-18 1.4.8 excludes tanks and reservoirs from the code,
        // so no result on this page is a code tank design. The generic member checks below still run;
        // every tank-specific rule is NOT ASSESSED. This row keeps the page verdict off SAFE.
        safetyChecks.add(TankSafetyCheck(
            "Code Scope", 0.0, 0.0, "-",
            false,
            "NOT ASSESSED as a tank: SBC 304-CR-18 1.4.8 excludes tanks and reservoirs. The rows below are generic member checks, not a tank design; tank-specific rules (environmental min steel 0.20%, crack width 0.25 mm, fs limit min(0.6fy, 240), liquid-face cover, H/12 sizing) have no printed source in the supplied references",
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

        // 2. سمك الجدران والقاعدة
        val wallThickness = max(H / 12.0 * 1000, MIN_WALL_THICKNESS).let { ceil(it / 25.0) * 25.0 }
        val baseThickness = max(B / 10.0 * 1000, MIN_BASE_THICKNESS).let { ceil(it / 25.0) * 25.0 }

        // 3. الضغط الهيدروستاتيكي
        val maxPressure = GAMMA_W * hW

        // 4. نوع الخزان
        val isCircular = type in listOf(TankType.CIRCULAR, TankType.CIRCULAR_GROUND,
            TankType.CIRCULAR_ELEVATED, TankType.CIRCULAR_UNDERGROUND)
        val isUnderground = type in listOf(TankType.RECTANGULAR_UNDERGROUND, TankType.CIRCULAR_UNDERGROUND)
        // The base of every type except the two elevated ones sits on the ground and is cast against it,
        // so Table 20.6.1.3.1 gives 75 mm to that face, where the tension steel of a base under upward
        // water pressure lies. An elevated tank's base is a suspended slab: its soffit is exposed to
        // weather, the 50 mm / 40 mm row by bar diameter, and d takes the larger of the two.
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

        // 8. فحص الرفع
        var upliftFS = 0.0
        if (isUnderground) {
            val tankWeight = concreteVolume * CONCRETE_DENSITY
            val upliftForce = L * B * H * GAMMA_W
            upliftFS = tankWeight / upliftForce
            safetyChecks.add(TankSafetyCheck(
                "Uplift Safety Factor", upliftFS, 1.25, "-",
                upliftFS >= 1.25, "NOT ASSESSED: weight/buoyancy ratio computed (groundwater at the surface assumed); the 1.25 acceptance limit is an app value, not a located SBC 304 clause",
                notAssessed = true, direction = CheckDirection.MINIMUM
            ))
        }

        // isSafe = no SUPPORTED check failed; rows outside the sourced scope carry notAssessed and are not failures
        val isSafe = safetyChecks.none { !it.isSafe && !it.notAssessed }

        // Cover per face. The wall's d is taken to the liquid face, which the table has no row for; the
        // line names the cover used there and the cover that applies to the bar actually selected. The
        // base's bottom face is cast against ground on every type but the two elevated ones, and the
        // table gives that row 75 to all bars.
        val wallCoverForBar = if (wallDesignResult.barDiameter >= 18.0) COVER_EXPOSED_DIA_18_TO_50 else COVER_EXPOSED_DIA_16_AND_SMALLER
        val wallCoverRef = "WALL COVER: d IS TAKEN TO THE LIQUID FACE, WHICH SBC 304 TABLE 20.6.1.3.1 HAS NO ROW FOR; THE COVER USED IS 50 MM, THE TABLE'S EXPOSED-FACE VALUE FOR DIA 18 THROUGH DIA 50. THE FACE EXPOSED TO WEATHER OR IN CONTACT WITH GROUND TAKES ${wallCoverForBar.toInt()} MM TO THE DIA ${wallDesignResult.barDiameter.toInt()} BAR."
        val baseCoverForBar = if (baseDesignResult.barDiameter >= 18.0) COVER_EXPOSED_DIA_18_TO_50 else COVER_EXPOSED_DIA_16_AND_SMALLER
        val baseCoverRef = if (baseCastAgainstGround)
            "BASE COVER 75 MM TO THE FACE CAST AGAINST GROUND: SBC 304 TABLE 20.6.1.3.1 (CAST AGAINST AND PERMANENTLY IN CONTACT WITH GROUND, ALL MEMBERS, ALL BARS)."
        else
            "BASE COVER: THE SOFFIT IS EXPOSED TO WEATHER OR IN CONTACT WITH GROUND AND TAKES ${baseCoverForBar.toInt()} MM TO THE DIA ${baseDesignResult.barDiameter.toInt()} BAR BY SBC 304 TABLE 20.6.1.3.1; d USES 50 MM."
        // The 75 row needs the base to be cast against ground, and nothing in the print covers a base cast on
        // a blinding layer: SBC 304-CR-18 has no blinding, lean concrete, subgrade or mud mat provision, and
        // this copy is the CR edition, so it carries no commentary either. The page states the assumption so
        // the reader sees the app decided it, rather than finding it in a design that came out 25 mm short.
        val baseCastAssumption = if (baseCastAgainstGround)
            "BASE TAKEN AS CAST AGAINST GROUND: THE TABLE HAS NO ROW FOR A BASE CAST ON BLINDING AND THE PRINT CARRIES NO SUCH RULE, SO THE 75 MM ROW IS THIS APP'S ASSUMPTION, NOT A CODE REQUIREMENT."
        else null

        // What this run applied. SBC 304-CR-18 1.4.8 excludes tanks and reservoirs, so the list says that first and then
        // names the general member rules the numbers come from; it never claims a tank rule that does not exist.
        val codeRefs = listOfNotNull(
            "SBC 304-CR-18 1.4.8 EXCLUDES TANKS AND RESERVOIRS: THE CHECKS BELOW ARE GENERAL MEMBER CHECKS, NOT A TANK DESIGN.",
            "FLUID LOAD FACTOR 1.40: SBC 304-CR-18 5.3.7(a).",
            "WALL MINIMUM STEEL: SBC 304 TABLE 11.6.1 (LONGITUDINAL ON GROSS AREA).",
            "FLEXURAL MINIMUM: SBC 304-CR-18 9.6.1.2.",
            "CRACK CONTROL BY BAR SPACING: SBC 304 TABLE 24.3.2.",
            wallCoverRef,
            baseCoverRef,
            baseCastAssumption
        )

        // The cover line names the face and the row. It gives the liquid face no cover, because the table
        // names none: the NOT ASSESSED row above says the liquid-face cover has no printed source, and
        // these two sentences have to agree.
        val baseCoverRecommendation = if (baseCastAgainstGround)
            "Min cover: 75mm to the base face cast against ground (SBC 304 Table 20.6.1.3.1, cast against and permanently in contact with ground); the liquid face has no cover row in that table"
        else
            "Min cover: 50mm to the base soffit (SBC 304 Table 20.6.1.3.1, exposed to weather or in contact with ground, Dia 18 through Dia 50); the liquid face has no cover row in that table"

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
                TankType.RECTANGULAR_GROUND -> "SBC 304-CR-18 (generic member checks; tanks excluded by 1.4.8, NOT ASSESSED): Ground Rectangular - Cantilever Wall"
                TankType.CIRCULAR_GROUND -> "SBC 304-CR-18 (generic member checks; tanks excluded by 1.4.8, NOT ASSESSED): Ground Circular - Hoop Tension"
                TankType.RECTANGULAR_ELEVATED -> "SBC 304-CR-18 (generic member checks; tanks excluded by 1.4.8, NOT ASSESSED): Elevated Rectangular"
                TankType.CIRCULAR_ELEVATED -> "SBC 304-CR-18 (generic member checks; tanks excluded by 1.4.8, NOT ASSESSED): Elevated Circular"
                TankType.RECTANGULAR_UNDERGROUND -> "SBC 304-CR-18 (generic member checks; tanks excluded by 1.4.8, NOT ASSESSED): Underground Rectangular"
                TankType.CIRCULAR_UNDERGROUND -> "SBC 304-CR-18 (generic member checks; tanks excluded by 1.4.8, NOT ASSESSED): Underground Circular"
                TankType.RECTANGULAR -> "SBC 304-CR-18 (generic member checks; tanks excluded by 1.4.8, NOT ASSESSED): Rectangular Tank"
                TankType.CIRCULAR -> "SBC 304-CR-18 (generic member checks; tanks excluded by 1.4.8, NOT ASSESSED): Circular Tank"
            },
            // coverMm is the wall cover the design used (the liquid face, 50); the base face cast against
            // ground takes its own and the sheet draws the base bars from baseCoverMm.
            coverMm = COVER_EXPOSED_DIA_18_TO_50,
            baseCoverMm = baseCover,
            recommendations = listOf(
                "Use water-stop at all construction joints",
                baseCoverRecommendation,
                "Wet curing minimum 7 days",
                "Leak test required before backfill"
            ),
            safetyChecks = safetyChecks,
            warnings = warnList.map { it.display }, warningsEn = warnList.map { it.en },
            codeRefs = codeRefs
        )
    }

    private fun designRectangularWall(
        L: Double, B: Double, H: Double, hW: Double,
        fcPrime: Double, fy: Double, wallThickness: Double,
        warnList: MutableList<Warn>, codeNotes: MutableList<String>,
        safetyChecks: MutableList<TankSafetyCheck>
    ): ReinforcementResult {
        // The wall's tension steel is on the liquid face, and Table 20.6.1.3.1 has no liquid-face row.
        // d takes the larger of the table's two exposed-face values, so the cover used for strength is
        // never the smaller one; the cover that applies to the bar actually selected is named in codeRefs.
        val d = wallThickness - COVER_EXPOSED_DIA_18_TO_50 - 10.0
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
        val cc = COVER_EXPOSED_DIA_18_TO_50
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
        // Same cover basis as the rectangular wall: the liquid face has no row in Table 20.6.1.3.1.
        val d = wallThickness - COVER_EXPOSED_DIA_18_TO_50 - 10.0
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
        isCircular: Boolean, isUnderground: Boolean, baseCover: Double,
        warnList: MutableList<Warn>, codeNotes: MutableList<String>,
        safetyChecks: MutableList<TankSafetyCheck>
    ): ReinforcementResult {
        val d = baseThickness - baseCover - 10.0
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