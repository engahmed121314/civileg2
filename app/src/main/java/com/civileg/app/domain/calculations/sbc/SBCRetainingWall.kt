package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.calculations.base.*
import com.civileg.app.domain.entities.CodeReference
import com.civileg.app.domain.entities.DesignCode
import kotlin.math.*
import com.civileg.app.domain.entities.CheckDirection

/**
 * تصميم جدار الاستناد حسب الكود السعودي SBC 304 — مستقل بالكامل عن ACI
 *
 * فروقات SBC 304 عن ACI 318 في جدران الاستناد:
 * - معاملات أمان مختلفة: FS_OT ≥ 1.5 (SBC) مقابل FS_OT ≥ 2.0 (ACI)
 * - FS_Slide ≥ 1.5 (كلاهما متفق)
 * - الغطاء الخرساني أكبر: 50mm خارجي / 65mm شديد / 75mm ساحلي
 * - معاملات تحميل مختلفة: γD = 1.2, γL = 1.6, γLateral = 1.6
 * - اعتبارات البيئة المالحة والمناخ الحار السعودية
 * - زيادة ضغط الأرض الزلزالي (0.5×Ka) للمناطق الزلزالية
 * - ضغط الماء الجوفي معامل تحميل 1.6
 *
 * المراجع:
 * - SBC 304 البند 13 (القواعد والجدران الاستنادية)
 * - SBC 304 البند 21.2 (معاملات الاختزال)
 * - SBC 304 البند 20.6.1.3 (متطلبات عامة — غطاء خرساني)
 * - SBC 304 البند 18 (متطلبات زلزالية)
 */
class SBCRetainingWall : RetainingWallDesign {

    companion object {
        // ── SBC 304 معاملات الاختزال ──
        private const val PHI_FLEXURE = 0.9    // Table 21.2.2: tension-controlled
        private const val PHI_SHEAR = 0.75     // §9.3.4

        // ── SBC 304 معاملات التحميل ──
        private const val LF_DEAD = 1.4        // SBC 304 Table 5.3.1 eq (5.3.1b)
        private const val LF_LIVE = 1.7        // SBC 304 Table 5.3.1 eq (5.3.1b)
        private const val LF_LATERAL = 1.6     // §9.2 — ضغط الأرض

        // ── SBC 304 الغطاء الخرساني (§20.6.1.3.1 — أكثر تحفظاً من ACI) ──
        private const val COVER_EARTH = 75.0       // mm — تلامس التربة
        private const val COVER_INTERIOR = 40.0    // mm — داخلية
        private const val COVER_EXTERIOR = 50.0    // mm — خارجية

        // ── معاملات أمان الاستقرار ──
        // ملاحظة: SBC 304 كود خرسانة ولا يحدد معاملات اتزان الحوائط؛ القيم حسب المراجع
        // الجيوتقنية: رملي 1.5/1.5 - طيني (متماسك) 2.0/2.0
        // (قيم ممارسة جيوتقنية، ليست بند كود)
        private const val MIN_STEEL_RATIO = 0.002
        private const val OT_FS_GRANULAR = 1.5
        private const val SLIDE_FS_GRANULAR = 1.5
        private const val OT_FS_COHESIVE = 2.0
        private const val SLIDE_FS_COHESIVE = 2.0
    }

    override fun designRetainingWall(input: RetainingWallInput): RetainingWallResult {
        // ── InputGuard: تحقق صارم قبل أي حساب (ADR-010) ──
        InputGuard.notNull("input", input)
        InputGuard.positive("wallHeight", input.wallHeight)
        InputGuard.positive("stemBaseThickness", input.stemBaseThickness)
        InputGuard.positive("stemTopThickness", input.stemTopThickness)
        InputGuard.positive("baseWidth", input.baseWidth)
        InputGuard.positive("baseThickness", input.baseThickness)
        InputGuard.positive("toeLength", input.toeLength)
        InputGuard.positive("heelLength", input.heelLength)
        InputGuard.positive("soilDensity", input.soilDensity)
        InputGuard.positive("frictionAngle", input.frictionAngle)
        InputGuard.positive("fcu", input.fcu)
        InputGuard.positive("fy", input.fy)
        InputGuard.positive("baseFrictionCoeff", input.baseFrictionCoeff)
        InputGuard.positive("soilBearingCapacity", input.soilBearingCapacity)
        InputGuard.nonNegative("surchargeLoad", input.surchargeLoad)

        val H = input.wallHeight
        val tBase = input.stemBaseThickness
        val tTop = input.stemTopThickness
        val B = input.baseWidth
        val tFooting = input.baseThickness
        val toe = input.toeLength
        val heel = input.heelLength
        val gamma = input.soilDensity
        val phi = input.frictionAngle
        val q = input.surchargeLoad
        val zwt = input.waterTableDepth
        val fcu = input.fcu
        val fy = input.fy
        val mu = input.baseFrictionCoeff

        // ── تحويل المقاومة: f'c = 0.8 × fcu — SBC 304 §4.2 ──
        val fc = 0.8 * fcu

        // ══════════════════════════════════════════════════════════════
        // 1. ضغط الأرض النشط — Rankine Theory
        // ══════════════════════════════════════════════════════════════
        val phiRad = Math.toRadians(phi)
        val Ka = tan(Math.PI / 4 - phiRad / 2).pow(2)

        // حساب ضغط التربة والماء
        // قوى الأرض النشطة: إجهاد فعال، كل مركبة بذراعها
        // Effective-stress active thrust, in the components that each carry their own lever arm. Above the water the
        // soil's own triangle; across the submerged height the constant pressure the soil above the water puts on it,
        // the submerged soil's effective triangle, and the water's triangle; plus the surcharge's rectangle. With the
        // water below the base every submerged term is zero and this reduces exactly to the dry expression it replaces,
        // so the dry case does not move.
        val hSoil = if (zwt >= H) H else zwt
        val hWater = max(0.0, H - zwt)
        val gammaSub = gamma - 9.81
        val paDryTriangle = 0.5 * Ka * gamma * hSoil.pow(2)
        val paSubmergedConstant = Ka * gamma * hSoil * hWater
        val paSubmergedTriangle = 0.5 * Ka * gammaSub * hWater.pow(2)
        val paWater = 0.5 * 9.81 * hWater.pow(2)
        val paSurcharge = Ka * q * H
        val totalPa = paDryTriangle + paSubmergedConstant + paSubmergedTriangle + paWater + paSurcharge
        val momentOT = paDryTriangle * (H - 2.0 * hSoil / 3.0) +
            paSubmergedConstant * (hWater / 2.0) +
            (paSubmergedTriangle + paWater) * (2.0 * hWater / 3.0) +
            paSurcharge * (H / 2.0)

        // ══════════════════════════════════════════════════════════════
        // 2. قوى المقاومة (أوزان المنشأ + التربة)
        // ══════════════════════════════════════════════════════════════
        val stemW = 0.5 * (tBase + tTop) * (H - tFooting) * 25.0
        val baseW = B * tFooting * 25.0
        // وزن تربة الكعب المغمورة بالوزن المغمور تحت منسوب الماء
        val submergedFill = max(0.0, H - max(zwt, tFooting))
        val soilW = heel * ((H - tFooting) - submergedFill) * gamma + heel * submergedFill * gammaSub
        val totalW = stemW + baseW + soilW

        // أذرع القوى من مقدمة القاعدة
        // Lever arms from the toe edge (same trapezoid-centroid fix as ECPRetainingWall):
        // stem x_c = (tBase^2 + tBase*tTop + tTop^2) / (3*(tBase + tTop)) from its vertical
        // front face at the toe junction; heel soil block spans [B - heel, B], centroid B - heel/2.
        val stemArm = toe + (tBase * tBase + tBase * tTop + tTop * tTop) / (3.0 * (tBase + tTop))
        val baseArm = B / 2.0
        val heelArm = B - heel / 2.0

        val momentR = stemW * stemArm + baseW * baseArm + soilW * heelArm

        // ══════════════════════════════════════════════════════════════
        // 3. فحوصات الاستقرار (معاملات جيوتقنية - ليست من SBC 304)
        // ══════════════════════════════════════════════════════════════

        // أ) الانقلاب — FS ≥ 1.5 رملي / 2.0 طيني
        val otFS = momentR / momentOT

        // ب) الانزلاق — FS ≥ 1.5 رملي / 2.0 طيني (SBC 303 7.4.1)
        // SBC 303 7.4.1: "Sliding stability shall be adequate without including passive pressure at the toe", and
        // 7.4.4 allows resisting-side pressure only where the wall has a key and the material keeps its resistance
        // through any probable change in water content and is not eroded or excavated. This engine designs no key, so
        // the resistance is base friction alone. The old term credited half of Rankine passive at the toe - a force
        // this code tells the check to leave out - which raised the factor of safety on every wall.
        val slideFS = mu * totalW / totalPa

        val otLimit = if (input.isCohesiveBackfill) OT_FS_COHESIVE else OT_FS_GRANULAR
        val slideLimit = if (input.isCohesiveBackfill) SLIDE_FS_COHESIVE else SLIDE_FS_GRANULAR
        val soilLabel = if (input.isCohesiveBackfill) "ردم طيني" else "ردم رملي"

        // ج) إجهاد التربة — SBC 304 §13.3
        val ecc = abs(B / 2.0 - (momentR - momentOT) / totalW)
        // Past the middle third the linear distribution stops applying: the resultant leaves the kern, part of the
        // base lifts, and the pressure is a triangle over 3*(B/2 - e). Without this branch maxBP kept the linear
        // expression, which understates the peak - by a quarter at e = B/3 - while minBP was clamped to zero.
        // A resultant outside the base has no bearing pressure: no distribution over the base can equilibrate it,
        // and the triangular arm (B/2 - e) is negative there. It used to be clamped at 0.01 m, which printed
        // 2W/0.03 - a stress that ignores the load and grows only with the wall's own weight, so every surcharge past
        // the point of overturning printed the same figure. Nothing is computed in that case: the row below carries
        // no number, because a smaller plausible stress would read as a design.
        val resultantOutsideBase = ecc >= B / 2.0
        val maxBP: Double
        val minBP: Double
        when {
            resultantOutsideBase -> {
                maxBP = 0.0
                minBP = 0.0
            }
            ecc <= B / 6.0 -> {
                maxBP = totalW / B * (1 + 6 * ecc / B)
                minBP = max(0.0, totalW / B * (1 - 6 * ecc / B))
            }
            else -> {
                maxBP = 2.0 * totalW / (3.0 * (B / 2.0 - ecc))
                minBP = 0.0
            }
        }
        val bearingFS = if (maxBP > 0) input.soilBearingCapacity / maxBP else 0.0

        // ══════════════════════════════════════════════════════════════
        // 4. تصميم الذراع (Stem) — SBC 304 §9 (انحناء + قص)
        // ══════════════════════════════════════════════════════════════
        val stemH = H - tFooting

        // عزم التصميم مع معاملات تحميل SBC
        // Mu = γ_Lateral × (Ka × γ × H³/6 + Ka × q × H²/2) × 1e6
        // Stem design (cantilever from base) — account for water table (same 3-branch model as the
        // ECP engine): dry unit weight above the table, submerged weight below, plus full
        // hydrostatic pressure on the submerged part. Pre-fix the stem used dry gamma for the whole
        // height and ignored hydrostatic pressure entirely.
        val zwtRelative = zwt - tFooting  // water table depth relative to stem top
        val stemMomentUnfactored: Double
        val stemShearUnfactored: Double
        if (zwtRelative <= 0) {
            // Water table at or above stem top: fully submerged
            val gammaEff = gamma - 9.81
            stemMomentUnfactored = (Ka * gammaEff * stemH.pow(3) / 6) +
                (9.81 * stemH.pow(3) / 3) +  // hydrostatic: 0.5*g*H^2 at 2H/3
                (Ka * q * stemH.pow(2) / 2)
            stemShearUnfactored = Ka * gammaEff * stemH.pow(2) / 2 +
                9.81 * stemH.pow(2) / 2 +
                Ka * q * stemH
        } else if (zwtRelative >= stemH) {
            // Water table below stem base: dry stem
            stemMomentUnfactored = (Ka * gamma * stemH.pow(3) / 6) + (Ka * q * stemH.pow(2) / 2)
            stemShearUnfactored = Ka * gamma * stemH.pow(2) / 2 + Ka * q * stemH
        } else {
            // Water table within stem height: partial submergence
            val hDry = zwtRelative
            val hSub = stemH - zwtRelative
            val gammaEff = gamma - 9.81

            // Dry portion (above water table)
            val momentDry = (Ka * gamma * hDry.pow(3) / 6) + (Ka * q * hDry.pow(2) / 2)
            val shearDry = Ka * gamma * hDry.pow(2) / 2 + Ka * q * hDry

            // Submerged portion (below water table): trapezoidal soil pressure + hydrostatic
            val paTop = Ka * gamma * hDry + Ka * q
            val paBase = Ka * gammaEff * hSub + paTop
            val momentSub = paTop * hSub * hSub / 2.0 + (paBase - paTop) * hSub * hSub / 3.0
            val shearSub = (paTop + paBase) / 2.0 * hSub
            val momentWater = 9.81 * hSub.pow(3) / 3
            val shearWater = 9.81 * hSub * hSub / 2.0

            stemMomentUnfactored = momentDry + momentSub + momentWater
            stemShearUnfactored = shearDry + shearSub + shearWater
        }
        val MuStem = LF_LATERAL * stemMomentUnfactored * 1e6  // N.mm
        val VuStem = LF_LATERAL * stemShearUnfactored  // kN

        val b = 1000.0  // mm — شريط بعرض 1m
        val d = tBase * 1000 - COVER_EARTH - 10.0

        // طريقة Rn-ρ — φ من SBC 304 جدول 21.2.2
        val Rn = MuStem / (PHI_FLEXURE * b * d * d)
        val rho = 0.85 * fc / fy * (1 - sqrt(max(0.0, 1 - 2 * Rn / (0.85 * fc))))
        val rhoMin = MIN_STEEL_RATIO
        val rhoMax = 0.025  // app cap; SBC 304 sets the tension-controlled limit εt ≥ 0.005 (Table 21.2.2), not 2.5%
        val rhoFinal = rho.coerceIn(rhoMin, rhoMax)
        val As = rhoFinal * b * d

        // The ceilings this member is held to, kept as values so the rows below print the number the selector used.
        val stemCeiling = FootingBarSpacingCeiling.ofWall(DesignCode.SBC, tBase * 1000.0)
        val distCeiling = FootingBarSpacingCeiling.ofWall(DesignCode.SBC, tTop * 1000.0)
        val baseCeiling = FootingBarSpacingCeiling.of(DesignCode.SBC, tFooting * 1000.0)
        val (nBars, barDia) = RetainingWallDesign.selectBars(As, stemCeiling.limitMm)
        val AsProv = nBars * PI * (barDia / 2.0).pow(2)

        // تسليح توزيعي — SBC 304 §9.6.1
        val distAs = max(rhoMin * b * d * 0.25, 100.0)
        val distBars = RetainingWallDesign.selectBars(distAs, distCeiling.limitMm)

        // فحص القص — SBC 304 §22.5
        val qu = VuStem * 1000 / (b * d)
        val phiVc = PHI_SHEAR * 0.17 * sqrt(fc) * b * d  // N
        val shearOk = VuStem * 1000 <= phiVc

        // ══════════════════════════════════════════════════════════════
        // 5. تصميم الإصبع (Toe) — SBC 304 §13
        // ══════════════════════════════════════════════════════════════
        // Design the toe on the FACTORED pressure: maxBP/minBP are service-level; lateral earth
        // pressure carries 1.6 (SBC 304 5.3.8 / ACI 318-14 5.3.1(e)); dead carries
        // less, so LF_LATERAL is conservative for every component. Pre-fix demand was unfactored.
        // The trapezoid adds its small-pressure term; the form this replaces subtracted it, which made a uniform
        // toe read q*toe^2/3 against a true q*toe^2/2.
        // Which end of the toe carries the peak: the resultant sits at (Mr - Mo)/W from the toe edge, so it is
        // toe-ward of the base centreline - and the peak is at the toe edge - while that distance is under B/2.
        val resultantFromToe = (momentR - momentOT) / totalW
        val toeMu = max(0.0, RetainingWallDesign.toeCantileverMoment(
            maxBP, minBP, toe, peakAtToeEdge = resultantFromToe <= B / 2.0
        )) * LF_LATERAL * 1e6
        val toeD = tFooting * 1000 - COVER_EARTH - 10.0
        val toeRn = toeMu / (PHI_FLEXURE * b * toeD * toeD)
        val toeRho = 0.85 * fc / fy * (1 - sqrt(max(0.0, 1 - 2 * toeRn / (0.85 * fc))))
        val toeAs = max(toeRho, rhoMin) * b * toeD
        val tb = RetainingWallDesign.selectBars(toeAs, baseCeiling.limitMm)

        // ══════════════════════════════════════════════════════════════
        // 6. تصميم الكعب (Heel) — SBC 304 §13
        // ══════════════════════════════════════════════════════════════
        // SBC 304: وزن التربة = حمل ميت → γD = 1.2
        // Combo D + L: the soil over the heel is dead load and the surcharge is live load, so
        // each part takes its own factor instead of multiplying the sum by LF_DEAD. (The 1.2/1.6
        // constants vs SBC Table 5.3.1's 1.4/1.7, are finding 20 - load-factor scope.)
        val heelSoilLoad = (H - tFooting) * gamma
        val heelLoad = heelSoilLoad + q
        val heelMu = (heelSoilLoad * LF_DEAD + q * LF_LIVE) * heel * heel / 2 * 1e6  // N.mm
        val heelD = tFooting * 1000 - COVER_EARTH - 10.0
        val heelRn = heelMu / (PHI_FLEXURE * b * heelD * heelD)
        val heelRho = 0.85 * fc / fy * (1 - sqrt(max(0.0, 1 - 2 * heelRn / (0.85 * fc))))
        val heelAs = max(heelRho, rhoMin) * b * heelD
        val hb = RetainingWallDesign.selectBars(heelAs, baseCeiling.limitMm)

        // ══════════════════════════════════════════════════════════════
        // 7. تجميع فحوصات الأمان — SBC 304
        // ══════════════════════════════════════════════════════════════
        val checks = listOf(
            WallSafetyCheck("OT FS", otFS >= otLimit, otFS, otLimit,
                "FS=${"%.2f".format(otFS)} >= $otLimit (${soilLabel}; SBC 303 7.4.2)", direction = CheckDirection.MINIMUM),
            WallSafetyCheck("Sliding FS", slideFS >= slideLimit, slideFS, slideLimit,
                "FS=${"%.2f".format(slideFS)} >= $slideLimit (${soilLabel}; SBC 303 7.4.1, passive at the toe excluded)", direction = CheckDirection.MINIMUM),
            if (resultantOutsideBase)
                WallSafetyCheck("Bearing", false, 0.0, input.soilBearingCapacity,
                    "No bearing pressure: the resultant falls ${"%.2f".format(ecc - B / 2.0)} m outside the base " +
                        "(e = ${"%.2f".format(ecc)} m against B/2 = ${"%.2f".format(B / 2.0)} m), so the wall overturns " +
                        "and no pressure distribution over the base can equilibrate it. Widen the base or reduce the " +
                        "surcharge, then re-run: the overturning row is the one that reports this.",
                    notAssessed = true)
            else
                WallSafetyCheck("Bearing", maxBP <= input.soilBearingCapacity, maxBP, input.soilBearingCapacity,
                    "${"%.1f".format(maxBP)} <= ${"%.1f".format(input.soilBearingCapacity)} kN/m\u00B2"),
            WallSafetyCheck("Stem Flexure", AsProv >= As, AsProv, As,
                "\u03C1=${"%.4f".format(rhoFinal)} (min=${rhoMin})"),
            WallSafetyCheck("Shear", shearOk, qu, phiVc / (b * d),
                "Vu=${"%.0f".format(qu)} <= \u03C6Vc=${"%.0f".format(phiVc / (b * d))} N/mm\u00B2"),
            // The ceiling each member's bars were spaced under, printed as the constraint it is. Not a check: there is
            // no demand to compare against a ceiling the design already satisfies, so these two rows carry no verdict
            // and stay out of every pass count.
            WallSafetyCheck("Max Bar Spacing", true, stemCeiling.limitMm, stemCeiling.limitMm,
                "Stem longitudinal bars: spacing capped at ${"%.0f".format(stemCeiling.limitMm)} mm, the lesser of 3h and " +
                    "450 mm; ${stemCeiling.governingTerm} governs (${stemCeiling.clause}).",
                informational = true),
            WallSafetyCheck("Max Bar Spacing (base)", true, baseCeiling.limitMm, baseCeiling.limitMm,
                "Toe and heel strips: spacing capped at ${"%.0f".format(baseCeiling.limitMm)} mm, the lesser of 3h and " +
                    "450 mm; ${baseCeiling.governingTerm} governs (${baseCeiling.clause}).",
                informational = true)
        )

        val isSafe = checks.all { it.isSafe }

        // ══════════════════════════════════════════════════════════════
        // 8. ملاحظات الكود السعودي
        // ══════════════════════════════════════════════════════════════
        val notes = mutableListOf(
            "SBC 304: جدران الاستناد",
            "SBC 304 جدول 21.2.1: \u03C6f=${PHI_FLEXURE}, \u03C6v=${PHI_SHEAR}",
            "SBC 304 جدول 5.3.1: \u03B3D=${LF_DEAD}, \u03B3L=${LF_LIVE}, \u03B3Lat=${LF_LATERAL}",
            "f'c = 0.8\u00D7fcu = ${"%.0f".format(fc)} MPa",
            "Ka = ${"%.3f".format(Ka)} (Rankine)",
            "Cover = ${COVER_EARTH}mm (تلامس التربة — SBC §20.6.1.3)",
            "Min \u03C1 = ${MIN_STEEL_RATIO} (مناخ حار — متانة)",
            "FS_OT ≥ ${otLimit} (SBC 303 7.4.2), FS_Slide ≥ ${slideLimit} (SBC 303 7.4.1)"
        )

        if (hWater > 0) {
            notes.add("منسوب الماء عند ${"%.1f".format(zwt)}m — ضغط جوفي مُضمَّن")
        }
        notes.add(CodeReference.SBC.RW_LATERAL_EARTH)
        notes.add(CodeReference.SBC.RW_STABILITY)
        notes.add(CodeReference.SBC.RW_TWO_LAYER)

        // SBC 304 §18: اعتبارات زلزالية
        if (otFS < 2.0) {
            notes.add("SBC 304 §18: ضع في الاعتبار زيادة ضغط الأرض الزلزالي (0.5\u00D7Ka) في المناطق الزلزالية")
        }

        // SBC 304 §19.3: اعتبارات البيئة المالحة
        // SBC 304-CR-18 Table 20.6.1.3.1 has two rows that apply to a retaining wall and no others: 75 mm
        // cast against and permanently in contact with ground, which is the earth face, and 50 mm exposed to weather
        // with Dia 18 through Dia 50 bars. There is no saline, severe or coastal row on that page - a note that printed
        // one was naming a condition the code does not have.
        notes.add("Cover, SBC 304 20.6.1.3.1: ${COVER_EARTH.toInt()} mm cast against ground (تلامس التربة); ${COVER_EXTERIOR.toInt()} mm exposed to weather, Dia 18 to Dia 50")

        return RetainingWallResult(
            isSafe = isSafe,
            designCode = DesignCode.SBC,
            overturningFS = otFS,
            waterTableDepthM = input.waterTableDepth,
            slidingFS = slideFS,
            bearingFS = bearingFS,
            maxBearingPressure = maxBP,
            minBearingPressure = minBP,
            stemMoment = MuStem / 1e6,
            stemShear = VuStem,
            stemMainRebar = RetainingWallDesign.formatRebar(nBars, barDia),
            stemMainRebarArea = AsProv,
            stemDistributionRebar = "${distBars.first}\u03A6${distBars.second}",
            toeMoment = toeMu / 1e6,
            toeShear = maxBP * toe * LF_LATERAL,
            toeRebar = "${tb.first}\u03A6${tb.second}",
            toeAs = toeAs,
            toeAsFlexure = toeRho * b * toeD,
            heelMoment = heelMu / 1e6,
            heelShear = (heelSoilLoad * LF_DEAD + q * LF_LIVE) * heel,
            heelRebar = "${hb.first}\u03A6${hb.second}",
            heelAs = heelAs,
            heelAsFlexure = heelRho * b * heelD,
            safetyChecks = checks,
            codeNotes = notes,
            paSoil = paDryTriangle + paSubmergedConstant + paSubmergedTriangle,
            paSurcharge = paSurcharge,
            paWater = paWater,
            paTotal = totalPa,
            surchargeKpa = q
        )
    }
}
