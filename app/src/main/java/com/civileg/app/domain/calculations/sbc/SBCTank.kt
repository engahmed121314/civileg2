package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.calculations.base.TankWallMoment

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
        private const val FLUID_LOAD_FACTOR = 1.4

        /**
         * Table 11.6.1 (printed 88): the minimum ratios for a cast-in-place wall with deformed bars, longitudinal first
         * and transverse second, on the gross area.
         *
         * The table's row is chosen by bar size AND fy, not by fy alone. A 16 mm or smaller bar at fy >= 420 takes
         * 0.0012 / 0.0020; every other cast-in-place deformed row - a bar above 16 mm at any fy, or any bar below
         * fy 420 - takes 0.0015 / 0.0025. The table also carries the condition that the in-plane Vu is not above
         * 0.5 phi Vc, which a tank wall with no in-plane shear meets.
         */
        fun table1161(fy: Double, barDiaMm: Double): Pair<Double, Double> =
            if (barDiaMm <= 16.0 && fy >= 420.0) 0.0012 to 0.0020 else 0.0015 to 0.0025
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
            "NOT ASSESSED as a tank: SBC 304 1.4.8 excludes tanks and reservoirs. The rows below are generic member checks, not a tank design; tank-specific rules (environmental min steel 0.20%, crack width 0.25 mm, fs limit min(0.6fy, 240), liquid-face cover, H/12 sizing) have no printed source in the supplied references",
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

        // The clause and table lines this run actually applied, in this engine's own wording: the sheet prints these
        // (base/TankDesign.kt TankSheetClauses) instead of a list kept beside the page, which said the minimum steel was
        // an app value while the design applies Table 11.6.1 and Table 7.6.1.1.
        val sheetRefs = mutableListOf<String>()
        sheetRefs += "FLUID LOAD FACTOR 1.40: SBC 304 5.3.7(a)."
        sheetRefs += "WALL MIN STEEL: SBC 304 TABLE 11.6.1 ON GROSS AREA."
        sheetRefs += "BASE SLAB MIN STEEL: SBC 304 TABLE 7.6.1.1."
        sheetRefs += "CRACK CONTROL: SBC 304 TABLE 24.3.2, fs UNFACTORED PER 24.3.2.1."
        sheetRefs += "SHEAR: SBC 304 22.5.5.1 AND 22.5.6.1, PHI = 0.75."
        if (isCircular) sheetRefs += "HOOP CRACKING: SBC 304 19.2.3.1, fr = 0.62 x sqrt(fc')."
        if (isCircular) sheetRefs += TankRingTension.basis(hW, min(L, B), wallThickness / 1000.0)
        sheetRefs += "COVER ${MIN_COVER.toInt()} mm EVERY FACE IS AN APP CONSTANT: NO SBC 304 LIQUID-FACE COVER IS LOCATED."
        sheetRefs += "SCOPE: SBC 304 1.4.8 EXCLUDES TANKS AND RESERVOIRS - THESE ARE GENERIC MEMBER CHECKS, NOT A TANK DESIGN."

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
            // The circular wall's moment is the printed table's coefficient on gamma x h^3, the same lookup the wall was
            // designed on, so the reported moment and the designed one cannot differ.
            maxMomentWall = if (isCircular) {
                (TankWallMoment.coefficient(
                    TankWallMoment.parameter(hW, min(L, B), wallThickness / 1000.0)
                ) ?: 0.0) * GAMMA_W * hW * hW * hW * FLUID_LOAD_FACTOR
            } else GAMMA_W * hW * hW * hW / 6.0 * FLUID_LOAD_FACTOR,
            maxMomentBase = { val baseSelfWeight = baseThickness / 1000.0 * CONCRETE_DENSITY; val waterPressureOnBase = GAMMA_W * hW * FLUID_LOAD_FACTOR; val totalPressure = waterPressureOnBase + baseSelfWeight; val projection = if (isCircular) min(L, B) / 2.0 else min(L, B) / 2.0 - wallThickness / 2000.0; totalPressure * projection * projection / 2.0 }(),
            maxShearWall = GAMMA_W * hW * hW / 2.0 * FLUID_LOAD_FACTOR,
            factorOfSafetyUplift = upliftFS,
            structuralSystem = when (type) {
                TankType.RECTANGULAR_GROUND -> "SBC 304 (generic member checks; tanks excluded by 1.4.8, NOT ASSESSED): Ground Rectangular - Cantilever Wall"
                TankType.CIRCULAR_GROUND -> "SBC 304 (generic member checks; tanks excluded by 1.4.8, NOT ASSESSED): Ground Circular - Hoop Tension"
                TankType.RECTANGULAR_ELEVATED -> "SBC 304 (generic member checks; tanks excluded by 1.4.8, NOT ASSESSED): Elevated Rectangular"
                TankType.CIRCULAR_ELEVATED -> "SBC 304 (generic member checks; tanks excluded by 1.4.8, NOT ASSESSED): Elevated Circular"
                TankType.RECTANGULAR_UNDERGROUND -> "SBC 304 (generic member checks; tanks excluded by 1.4.8, NOT ASSESSED): Underground Rectangular"
                TankType.CIRCULAR_UNDERGROUND -> "SBC 304 (generic member checks; tanks excluded by 1.4.8, NOT ASSESSED): Underground Circular"
                TankType.RECTANGULAR -> "SBC 304 (generic member checks; tanks excluded by 1.4.8, NOT ASSESSED): Rectangular Tank"
                TankType.CIRCULAR -> "SBC 304 (generic member checks; tanks excluded by 1.4.8, NOT ASSESSED): Circular Tank"
            },
            recommendations = listOf(
                "Use water-stop at all construction joints",
                "Min cover: 50mm (water face)",
                "Wet curing minimum 7 days",
                "Leak test required before backfill"
            ),
            safetyChecks = safetyChecks,
            warnings = warnList.map { it.display }, warningsEn = warnList.map { it.en },
            coverMm = MIN_COVER,
            waterDepthMm = hW * 1000.0,
            codeRefs = sheetRefs,
            // The row the hoop tension was read from, so the page and the report print it beside the tension itself.
            ringTensionParameter = if (isCircular) TankRingTension.parameter(hW, min(L, B), wallThickness / 1000.0) else 0.0,
            ringTensionCoefficient = if (isCircular) {
                TankRingTension.coefficient(TankRingTension.parameter(hW, min(L, B), wallThickness / 1000.0)) ?: 0.0
            } else 0.0,
            ringTensionHeight = if (isCircular) {
                TankRingTension.governingHeight(TankRingTension.parameter(hW, min(L, B), wallThickness / 1000.0)) ?: 0.0
            } else 0.0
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

        // Working (unfactored) fluid moments, with the 1.4F factor applied only where the factored value is the one
        // wanted - the shape ECPTank.designRectangularWall already uses. The crack check below then reads a service
        // moment that was never factored, instead of dividing the factored one back out: a second load entering
        // maxMoment (self weight, soil) would make that division silently under-recover the service moment, and fs and
        // the spacing limit the user reads follow it.
        val maxMoment = GAMMA_W * hW * hW * hW / 6.0
        val maxShear = GAMMA_W * hW * hW / 2.0
        val Mu = maxMoment * FLUID_LOAD_FACTOR
        val Vu = maxShear * FLUID_LOAD_FACTOR

        // Rn-ρ method. The flexural factor is the strain's, not a constant (Table 21.2.2, printed 169): the section is
        // sized at the tension-controlled end, the factor is re-read from the strain the chosen steel gives, and where
        // that factor is lower the section is sized again at it. The loop is capped so a section that will not settle
        // reports the strain it ended on instead of spinning; the strain and the factor the design ends on are printed.
        val Mu_Nmm = Mu * 1e6
        val rhoMinFlex = max(0.25 * sqrt(fcPrime) / fy, 1.4 / fy)  // SBC 304-CR-18 9.6.1.2
        var phiFlex = PHI_FLEXURE
        var epsT = 0.005
        var row = table1161(fy, 17.0)
        var barDiameter = 0.0
        var spacing = 0.0
        var asProvided = 0.0
        var asRequired = 0.0
        var overReinforced = false
        for (pass in 0 until 4) {
            val rn = Mu_Nmm / (phiFlex * b * d * d)
            val disc = 1.0 - 2.0 * rn / (0.85 * fcPrime)
            val rho = if (disc > 0) {
                (0.85 * fcPrime / fy) * (1.0 - sqrt(disc))
            } else {
                overReinforced = true
                0.025
            }
            // Table 11.6.1 (printed 88): the row is chosen by the bars themselves, so the bars are chosen against the
            // heavier row first, the row the chosen bars fall in is applied, and where that lightens the requirement the
            // bars are chosen again. A lighter requirement cannot produce a larger bar, so two passes settle it.
            row = table1161(fy, 17.0)
            var asMinVert = max(row.first * b * wallThickness, rhoMinFlex * b * d)
            asRequired = max(rho.coerceIn(0.0, 0.025) * b * d, asMinVert)
            var chosen = selectBarsSafeSBC(asRequired)
            if (chosen.first <= 16.0 && fy >= 420.0) {
                row = table1161(fy, chosen.first)
                asMinVert = max(row.first * b * wallThickness, rhoMinFlex * b * d)
                asRequired = max(rho.coerceIn(0.0, 0.025) * b * d, asMinVert)
                chosen = selectBarsSafeSBC(asRequired)
            }
            barDiameter = chosen.first
            spacing = chosen.second
            asProvided = (1000.0 / spacing) * (PI * barDiameter * barDiameter / 4.0)
            val pair = SbcPhi.flexureFor(asProvided, b, d, fy, fcPrime)
            epsT = pair.second
            if (pair.first >= phiFlex - 1e-9) break
            phiFlex = pair.first
        }
        if (overReinforced) warnEn(warnList, "SBC 304: Compression failure - increase wall thickness")
        val barsPerMeter = ceil(1000.0 / spacing).toInt()

        // Horizontal, on the same printed row, chosen by its own bars.
        var hRow = table1161(fy, 17.0)
        var asHoriz = hRow.second * b * wallThickness
        var hChosen = selectBarsSafeSBC(asHoriz)
        if (hChosen.first <= 16.0 && fy >= 420.0) {
            hRow = table1161(fy, hChosen.first)
            asHoriz = hRow.second * b * wallThickness
            hChosen = selectBarsSafeSBC(asHoriz)
        }
        val hBarDia = hChosen.first
        val hSpacing = hChosen.second
        val hBarArea = PI * hBarDia * hBarDia / 4.0
        val hBarsPerMeter = ceil(1000.0 / hSpacing).toInt()

        // فحص القص — SBC 304-CR-18 Table 22.5.5.1, nonprestressed, no axial load:
        // Vc = least of (a) (0.16λ√f'c + 17ρw·Vu·d/Mu)·bw·d, (b) (0.16λ√f'c + 17ρw)·bw·d, (c) 0.29λ√f'c·bw·d; λ = 1.0 normalweight.
        // The 0.17√f'c form this replaces is printed in this edition only for members WITH axial load (Table 22.5.6.1).
        val lambda = 1.0  // normalweight concrete
        val rhoW = asProvided / (b * d)
        val vuDOverMu = Vu * (d / 1000.0) / Mu  // Mu simultaneous with Vu at the section (table footnote [1])
        val vcA = (0.16 * lambda * sqrt(fcPrime) + 17.0 * rhoW * vuDOverMu) * b * d / 1000.0
        val vcB = (0.16 * lambda * sqrt(fcPrime) + 17.0 * rhoW) * b * d / 1000.0
        val vcC = 0.29 * lambda * sqrt(fcPrime) * b * d / 1000.0
        val Vc = PHI_SHEAR * minOf(vcA, vcB, vcC)
        val shearSafe = Vu <= Vc
        safetyChecks.add(TankSafetyCheck(
            "Wall Shear", Vu, Vc, "kN/m",
            shearSafe, "SBC 304 Table 22.5.5.1: Vc = least of (a)/(b)/(c), λ=1.0 normalweight; φ=0.75 (Table 21.2.1(b), printed)"
        ))

        // ضبط الشقوق حسب SBC 304: إجهاد الحديد عند الخدمة (عزم غير مضروب في المعامل —
        // §24.3.2.1 printed) ثم حد التباعد من Table 24.3.2 (printed):
        // s <= min(380*(280/fs) - 2.5*cc, 300*(280/fs))
        val jd = d * 0.875
        val fs = maxMoment * 1e6 / (asProvided * jd)  // the working moment: never factored, so nothing has to recover it
        val cc = MIN_COVER
        val sMax = if (fs > 1.0) min(380.0 * (280.0 / fs) - 2.5 * cc, 300.0 * (280.0 / fs)) else 300.0
        val crackSafe = spacing <= sMax
        safetyChecks.add(TankSafetyCheck(
            "Crack Control (spacing)", spacing, sMax, "mm",
            crackSafe, "SBC 304 Table 24.3.2 (printed): s <= min(380(280/fs)-2.5cc, 300(280/fs)), fs from unfactored moment (24.3.2.1, printed)"
        ))

        val rhoActual = asProvided / (b * wallThickness)
        // The row the vertical bars actually fall in, which is what the table asks them to meet.
        val rhoMinGross = row.first
        // Printed as a percent, like the ECP twin of this row: the two numbers here are ratios, and the table
        // formats "%.2f", so they printed 0.00 / 0.00. The verdict still compares the ratios themselves.
        safetyChecks.add(TankSafetyCheck(
            "Wall Reinforcement Ratio", rhoActual * 100.0, rhoMinGross * 100.0, "%",
            rhoActual >= rhoMinGross, "SBC 304 Table 11.6.1 (printed): longitudinal min on gross area", direction = CheckDirection.MINIMUM
        ))

        val rhoActualD = asProvided / (b * d)
        safetyChecks.add(TankSafetyCheck(
            "Wall Flexural Minimum", rhoActualD * 100.0, rhoMinFlex * 100.0, "%",
            rhoActualD >= rhoMinFlex - 1e-9, "SBC 304 9.6.1.2: ρ >= max(0.25√f'c/fy, 1.4/fy) on b×d", direction = CheckDirection.MINIMUM
        ))

        codeNotes.add(CodeReference.SBC.TANK_HYDROSTATIC)
        codeNotes.add(String.format("SBC 304: f'c=%.1f MPa (0.8×fcu)", fcPrime))
        codeNotes.add(SbcPhi.basis(epsT, fy))
        codeNotes.addAll(TankSheetBarLine.notes("VERTICAL", barsPerMeter, barDiameter.toInt(), spacing.toInt()))
        codeNotes.addAll(TankSheetBarLine.notes("HORIZONTAL", hBarsPerMeter, hBarDia.toInt(), hSpacing.toInt()))

        return ReinforcementResult(
            astRequired = asRequired,
            astProvided = asProvided,
            barDiameter = barDiameter,
            numberOfBars = barsPerMeter,
            tiesDiameter = hBarDia,
            tiesSpacing = hSpacing,
            isSafe = shearSafe && crackSafe && rhoActual >= row.first - 1e-9 && rhoActualD >= rhoMinFlex - 1e-9,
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

        // The hoop tension is the printed ring-tension table's: coefficient x w x H x R, read against H2/(D t) at every
        // printed height and taken at its largest, then factored 1.4 per 5.3.7(a). The table's heights run from the free
        // top, 0.0H, to 0.9H; the base, 1.0H, is not one of its columns and the chapter's own worked example carries the
        // base coefficient as 0.000, so no tension is taken at the base. Outside the printed range nothing is estimated.
        val ringParameter = TankRingTension.parameter(hW, 2.0 * radius, wallThickness / 1000.0)
        val ringCoefficient = TankRingTension.coefficient(ringParameter)
        if (ringCoefficient == null) {
            val basis = TankRingTension.basis(hW, 2.0 * radius, wallThickness / 1000.0)
            warnList.add(Warn(
                "شد الحلقة غير محسوب: النسبة H²/(D t) خارج الجدول المطبوع، وحديد الحلقات يقوم على الحد الأدنى وحده. $basis",
                "The hoop tension is not computed: H2/(D t) is outside the printed table, so the hoop steel rests on the " +
                    "minimum alone. $basis"
            ))
        }
        val maxHoopTension = (ringCoefficient ?: 0.0) * GAMMA_W * hW * radius * FLUID_LOAD_FACTOR
        // The vertical moment's coefficient is the printed table's, read against H2/(D t) at 1.0H (TankWallMoment, which
        // states that a value between two printed rows is a linear interpolation). Outside the printed range it is not
        // estimated: the moment is not computed and the warning says why.
        val momentCoefficient = TankWallMoment.coefficient(
            TankWallMoment.parameter(hW, 2.0 * radius, wallThickness / 1000.0)
        )
        if (momentCoefficient == null) {
            val basis = TankWallMoment.basis(hW, 2.0 * radius, wallThickness / 1000.0)
            warnList.add(Warn(
                "عزم الحائط الرأسي غير محسوب: النسبة H²/(D t) خارج الجدول المطبوع، والتسليح الرأسي يقوم على الحد الأدنى وحده. $basis",
                "The wall vertical moment is not computed: H2/(D t) is outside the printed table, so the vertical steel " +
                    "rests on the minimum alone. $basis"
            ))
        }
        val maxMoment = (momentCoefficient ?: 0.0) * GAMMA_W * hW * hW * hW * FLUID_LOAD_FACTOR

        // تسليح حلقي
        var asHoopRequired = maxHoopTension * 1000.0 / (PHI_FLEXURE * fy)
        // Table 11.6.1 (printed 88), the same row rule as the rectangular wall: the transverse minimum is chosen by the
        // hoop bar's own size and fy, not by fy alone.
        var hoopRow = table1161(fy, 17.0)
        var asMin = hoopRow.second * b * wallThickness
        asHoopRequired = max(asHoopRequired, asMin)

        // تسليح عمودي (Rn-ρ)
        val Mu_Nmm = maxMoment * 1e6
        val Rn = Mu_Nmm / (PHI_FLEXURE * b * d * d)
        val disc = 1.0 - 2.0 * Rn / (0.85 * fcPrime)
        val rhoVert = if (disc > 0) (0.85 * fcPrime / fy) * (1.0 - sqrt(disc)) else 0.0
        // The vertical minimum is the printed table's longitudinal column for the vertical bars themselves, not a
        // fraction of the transverse one.
        var vertRow = table1161(fy, 17.0)
        var asVerticalRequired = max(rhoVert * b * d, vertRow.first * b * wallThickness)

        // اختيار الأسياخ (أقطار سوقية)
        var hoopChosen = selectBarsSafeSBC(asHoopRequired)
        if (hoopChosen.first <= 16.0 && fy >= 420.0) {
            hoopRow = table1161(fy, hoopChosen.first)
            asMin = hoopRow.second * b * wallThickness
            asHoopRequired = max(maxHoopTension * 1000.0 / (PHI_FLEXURE * fy), asMin)
            hoopChosen = selectBarsSafeSBC(asHoopRequired)
        }
        val hoopBarDia = hoopChosen.first
        val hoopSpacing = hoopChosen.second
        val hoopBarArea = PI * hoopBarDia * hoopBarDia / 4.0
        val hoopBarsPerMeter = ceil(1000.0 / hoopSpacing).toInt()

        var vertChosen = selectBarsSafeSBC(asVerticalRequired)
        if (vertChosen.first <= 16.0 && fy >= 420.0) {
            vertRow = table1161(fy, vertChosen.first)
            asVerticalRequired = max(rhoVert * b * d, vertRow.first * b * wallThickness)
            vertChosen = selectBarsSafeSBC(asVerticalRequired)
        }
        val vertBarDia = vertChosen.first
        val vertSpacing = vertChosen.second
        val vertBarArea = PI * vertBarDia * vertBarDia / 4.0
        val vertBarsPerMeter = ceil(1000.0 / vertSpacing).toInt()

        // فحص الشق: إجهاد شد خدمي (غير مضروب في معامل التحميل) على الخرسانة الكلية
        // مقابل مقاومة الشد fr = 0.62*sqrt(fc') — SBC 304 §19.2.3.1 (printed)
        // The same row, unfactored: the service tension is the table's coefficient on w H R, not w H R itself.
        val hoopTensionService = (ringCoefficient ?: 0.0) * GAMMA_W * hW * radius  // kN/m, unfactored
        val hoopStress = hoopTensionService * 1000.0 / (1000.0 * wallThickness)  // MPa
        val fct = 0.62 * sqrt(fcPrime)
        val isCrackSafe = hoopStress <= fct

        safetyChecks.add(TankSafetyCheck(
            "Hoop Tension Stress (service)", hoopStress, fct, "MPa",
            isCrackSafe, "SBC 304 §19.2.3.1 (printed): service hoop stress vs fr = 0.62*sqrt(fc')"
        ))

        codeNotes.add("SBC 304: Circular Tank - Hoop Tension")
        codeNotes.addAll(TankSheetBarLine.notes("HOOP", hoopBarsPerMeter, hoopBarDia.toInt(), hoopSpacing.toInt()))
        codeNotes.addAll(TankSheetBarLine.notes("VERTICAL", vertBarsPerMeter, vertBarDia.toInt(), vertSpacing.toInt()))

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

        // Rn-ρ method, with the flexural factor read from the strain the chosen steel gives (Table 21.2.2, printed 169):
        // sized at the tension-controlled end, then re-sized at the factor the section actually earns.
        val Mu_Nmm = maxMoment * 1e6
        // الحد الأدنى لبلاطة القاعدة — Table 7.6.1.1 (printed) من المساحة الكلية
        val rhoMinBase = if (fy < 420.0) 0.0020 else max(0.0018 * 420.0 / fy, 0.0014)
        val asMinBase = rhoMinBase * b * baseThickness
        var phiFlex = PHI_FLEXURE
        var epsT = 0.005
        var asRequired = 0.0
        var barDiameter = 0.0
        var spacing = 0.0
        var asProvided = 0.0
        for (pass in 0 until 4) {
            val rn = Mu_Nmm / (phiFlex * b * d * d)
            val disc = 1.0 - 2.0 * rn / (0.85 * fcPrime)
            val rho = if (disc > 0) (0.85 * fcPrime / fy) * (1.0 - sqrt(disc)) else 0.0
            asRequired = max(rho.coerceIn(0.0, 0.025) * b * d, asMinBase)
            val chosen = selectBarsSafeSBC(asRequired)
            barDiameter = chosen.first
            spacing = chosen.second
            asProvided = (1000.0 / spacing) * (PI * barDiameter * barDiameter / 4.0)
            val pair = SbcPhi.flexureFor(asProvided, b, d, fy, fcPrime)
            epsT = pair.second
            if (pair.first >= phiFlex - 1e-9) break
            phiFlex = pair.first
        }
        val barArea = PI * barDiameter * barDiameter / 4.0
        val barsPerMeter = ceil(1000.0 / spacing).toInt()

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

        codeNotes.add(SbcPhi.basis(epsT, fy))
        codeNotes.addAll(TankSheetBarLine.notes("BASE, EACH WAY", barsPerMeter, barDiameter.toInt(), spacing.toInt()))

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
