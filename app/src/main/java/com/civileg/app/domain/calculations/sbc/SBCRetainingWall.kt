package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.calculations.base.*
import com.civileg.app.domain.entities.DesignCode
import kotlin.math.*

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
 * - SBC 304 البند 9.3 (معاملات الاختزال)
 * - SBC 304 البند 4 (متطلبات عامة — غطاء خرساني)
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

        // ── SBC 304 الغطاء الخرساني (§4 — أكثر تحفظاً من ACI) ──
        private const val COVER_EARTH = 75.0       // mm — تلامس التربة
        private const val COVER_INTERIOR = 40.0    // mm — داخلية
        private const val COVER_EXTERIOR = 50.0    // mm — خارجية
        private const val COVER_SEVERE = 65.0      // mm — شديد التآكل
        private const val COVER_COASTAL = 75.0     // mm — مناطق ساحلية

        // ── معاملات أمان الاستقرار ──
        // ملاحظة: SBC 304 كود خرسانة ولا يحدد معاملات اتزان الحوائط؛ القيم حسب المراجع
        // الجيوتقنية: رملي 1.5/1.5 - طيني (متماسك) 2.0/2.0
        // (قيم ممارسة جيوتقنية، ليست بند كود)
        private const val MIN_STEEL_RATIO = 0.002
        private const val OT_FS_GRANULAR = 1.5
        private const val SLIDE_FS_GRANULAR = 1.5
        private const val OT_FS_COHESIVE = 2.0
        private const val SLIDE_FS_COHESIVE = 2.0
        private const val BEARING_FS_LIMIT = 2.0   // SBC: 2.0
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

        // ── تحويل المقاومة: f'c = 0.8 × fcu — SBC 304 §4.1 ──
        val fc = 0.8 * fcu

        // ══════════════════════════════════════════════════════════════
        // 1. ضغط الأرض النشط — Rankine Theory
        // ══════════════════════════════════════════════════════════════
        val phiRad = Math.toRadians(phi)
        val Ka = tan(Math.PI / 4 - phiRad / 2).pow(2)

        // حساب ضغط التربة والماء
        val hSoil = if (zwt >= H) H else zwt
        val hWater = max(0.0, H - zwt)
        val gammaSub = gamma - 9.81  // وزن التربة المغمورة

        // قوى الأرض النشطة
        // Lateral pressure with a water table: the dry-zone triangle over hSoil, then below the table
        // the soil keeps pushing - a rectangle from the dry-zone pressure (Ka*gamma*hSoil) plus a
        // triangle at the buoyant unit weight (Ka*gammaSub) - and the hydrostatic triangle. Every
        // component's resultant takes its own lever arm; nothing uses H/3 unless the wall is dry.
        val paSoilDry = 0.5 * Ka * gamma * hSoil.pow(2)          // acts at hWater + hSoil/3
        val paSoilSubRect = Ka * gamma * hSoil * hWater          // acts at hWater/2
        val paSoilSubTri = 0.5 * Ka * gammaSub * hWater.pow(2)   // acts at hWater/3
        val paWater = 0.5 * 9.81 * hWater.pow(2)                 // acts at hWater/3
        val paSurcharge = Ka * q * H
        val totalPa = paSoilDry + paSoilSubRect + paSoilSubTri + paWater + paSurcharge

        // عزوم الانقلاب
        val momentOT = paSoilDry * (hWater + hSoil / 3.0) +
            paSoilSubRect * (hWater / 2.0) +
            (paSoilSubTri + paWater) * (hWater / 3.0) +
            paSurcharge * (H / 2.0)

        // ══════════════════════════════════════════════════════════════
        // 2. قوى المقاومة (أوزان المنشأ + التربة)
        // ══════════════════════════════════════════════════════════════
        // Below the water table each part keeps its buoyant unit weight (concrete 25 - 9.81, soil
        // gamma - 9.81) - the same effective-stress convention the pressure and passive terms use;
        // the lever arms do not move.
        val gammaCSub = 25.0 - 9.81
        val gammaSoilSub = gamma - 9.81
        val stemSub = minOf(H, hWater)
        val baseSub = minOf(tFooting, hWater)
        val heelSoilSub = minOf(H - tFooting, maxOf(0.0, hWater - tFooting))
        val stemW = 0.5 * (tBase + tTop) * (25.0 * (H - stemSub) + gammaCSub * stemSub)
        val baseW = B * (25.0 * (tFooting - baseSub) + gammaCSub * baseSub)
        val soilW = heel * (gamma * (H - tFooting - heelSoilSub) + gammaSoilSub * heelSoilSub)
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

        // ب) الانزلاق — FS ≥ 1.5 رملي / 2.0 طيني
        val Kp = tan(Math.PI / 4 + phiRad / 2).pow(2)
        val pp = 0.5 * gamma * tFooting.pow(2) * Kp
        val slideFS = (mu * totalW + pp * 0.5) / totalPa

        val otLimit = if (input.isCohesiveBackfill) OT_FS_COHESIVE else OT_FS_GRANULAR
        val slideLimit = if (input.isCohesiveBackfill) SLIDE_FS_COHESIVE else SLIDE_FS_GRANULAR
        val soilLabel = if (input.isCohesiveBackfill) "ردم طيني" else "ردم رملي"

        // ج) إجهاد التربة — SBC 304 §13.3
        val ecc = abs(B / 2.0 - (momentR - momentOT) / totalW)
        val maxBP = totalW / B * (1 + 6 * ecc / B)
        val minBP = max(0.0, totalW / B * (1 - 6 * ecc / B))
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

        // طريقة Rn-ρ — φ من SBC 304 جدول 21.2.2 (مطبوع ص.169)
        val Rn = MuStem / (PHI_FLEXURE * b * d * d)
        val rho = 0.85 * fc / fy * (1 - sqrt(max(0.0, 1 - 2 * Rn / (0.85 * fc))))
        val rhoMin = MIN_STEEL_RATIO
        val rhoMax = 0.025  // app cap; SBC 304 sets the tension-controlled limit εt ≥ 0.005 (Table 21.2.2), not 2.5%
        val rhoFinal = rho.coerceIn(rhoMin, rhoMax)
        val As = rhoFinal * b * d

        val (nBars, barDia) = RetainingWallDesign.selectBars(As)
        val AsProv = nBars * PI * (barDia / 2.0).pow(2)

        // تسليح توزيعي — SBC 304 §9.6.1
        val distAs = max(rhoMin * b * d * 0.25, 100.0)
        val distBars = RetainingWallDesign.selectBars(distAs)

        // فحص القص — SBC 304 §11
        val qu = VuStem * 1000 / (b * d)
        val phiVc = PHI_SHEAR * 0.17 * sqrt(fc) * b * d  // N
        val shearOk = VuStem * 1000 <= phiVc

        // Bearing pressure at distance x from the toe edge (this page's diagram is the linear
        // maxBP -> minBP interpolation over the base; minBP is already clamped at zero).
        fun bearingAt(x: Double): Double = maxBP + (minBP - maxBP) * x / B

        // Upward bearing resultant over [x0, x0 + len] and its moment about x0.
        // Returns (resultant kN/m, moment kNm/m).
        fun bearingResultant(x0: Double, len: Double): Pair<Double, Double> {
            if (len <= 0.0) return 0.0 to 0.0
            val p0 = bearingAt(x0)
            val p1 = bearingAt(x0 + len)
            return (p0 + p1) / 2.0 * len to (p0 * len * len / 6.0 + p1 * len * len / 3.0)
        }

        // ══════════════════════════════════════════════════════════════
        // 5. تصميم الإصبع (Toe) — SBC 304 §13
        // ══════════════════════════════════════════════════════════════
        // Design the toe on the FACTORED pressure: maxBP/minBP are service-level; lateral earth
        // pressure carries 1.6 (SBC 304 5.3.8, printed pp.30-31 / ACI 318-14 5.3.1(e)); dead carries
        // less, so LF_LATERAL is conservative for every component. Pre-fix demand was unfactored.
        // Net-moment sign decides the face: the upward bearing (kept on the page's established
        // trapezoid moment shape) against the toe's own weight; the RELIEVING side enters at
        // service (1.0). Upward governing = BOTTOM steel (the usual case).
        val toeSelf = tFooting * 25.0
        val toeUpMomentServ = max(0.0, maxBP * toe * toe / 2 - minBP * toe * toe / 6)
        val toeMomentBottom = LF_LATERAL * toeUpMomentServ - toeSelf * toe * toe / 2.0
        val toeMomentTop = LF_DEAD * toeSelf * toe * toe / 2.0 - toeUpMomentServ
        val toeSteelOnTop = toeMomentTop > toeMomentBottom
        val toeMu = max(0.0, max(toeMomentBottom, toeMomentTop)) * 1e6
        // One-way shear at d from the stem front face (SBC 304 22.5.5.1, concrete only):
        // the actual bearing diagram over the remaining toe length, either direction.
        val toeD = tFooting * 1000 - COVER_EARTH - 10.0
        val dToeM = toeD / 1000.0
        val toeShearSpan = max(0.0, toe - dToeM)
        val toeUpShearServ = bearingResultant(0.0, toeShearSpan).first
        val toeShear = max(0.0, max(
            LF_LATERAL * toeUpShearServ - toeSelf * toeShearSpan,
            LF_DEAD * toeSelf * toeShearSpan - toeUpShearServ
        ))
        val toeQu = toeShear * 1000.0 / (b * toeD)
        val toePhiVc = PHI_SHEAR * 0.17 * sqrt(fc)  // N/mm2, the phiVc/(b*d) stress shape
        val toeRn = toeMu / (PHI_FLEXURE * b * toeD * toeD)
        val toeRho = 0.85 * fc / fy * (1 - sqrt(max(0.0, 1 - 2 * toeRn / (0.85 * fc))))
        val toeAs = max(toeRho, rhoMin) * b * toeD
        val tb = RetainingWallDesign.selectBars(toeAs)

        // ══════════════════════════════════════════════════════════════
        // 6. تصميم الكعب (Heel) — SBC 304 §13
        // ══════════════════════════════════════════════════════════════
        // SBC 304 Table 5.3.1 eq (5.3.1b): 1.4.D + 1.7.L - the soil over the heel and the heel's
        // own weight are dead load and the surcharge is live load, so each part takes its own factor.
        // Net-moment sign decides the face: downward (soil + heel self-weight + surcharge) against
        // the upward bearing diagram under the heel, relieving side at service (1.0) as on the toe.
        // Downward governing = TOP steel (the usual heel case); upward = BOTTOM steel.
        val heelSoilLoad = (H - tFooting) * gamma
        val heelLoad = heelSoilLoad + q
        val heelSelf = tFooting * 25.0
        val heelDownFact = (heelSoilLoad + heelSelf) * LF_DEAD + q * LF_LIVE
        val heelDownServ = heelSoilLoad + heelSelf + q
        val heelUpMomentServ = bearingResultant(B - heel, heel).second
        val heelMomentTop = heelDownFact * heel * heel / 2.0 - heelUpMomentServ
        val heelMomentBottom = LF_LATERAL * heelUpMomentServ - heelDownServ * heel * heel / 2.0
        val heelSteelOnTop = heelMomentTop >= heelMomentBottom
        val heelMu = max(0.0, max(heelMomentTop, heelMomentBottom)) * 1e6  // N.mm
        // One-way shear at d from the stem back face (SBC 304 22.5.5.1), either direction.
        val heelD = tFooting * 1000 - COVER_EARTH - 10.0
        val dHeelM = heelD / 1000.0
        val heelShearSpan = max(0.0, heel - dHeelM)
        val heelUpShearServ = bearingResultant(B - heel, heelShearSpan).first
        val heelShear = max(0.0, max(
            heelDownFact * heelShearSpan - heelUpShearServ,
            LF_LATERAL * heelUpShearServ - heelDownServ * heelShearSpan
        ))
        val heelQu = heelShear * 1000.0 / (b * heelD)
        val heelRn = heelMu / (PHI_FLEXURE * b * heelD * heelD)
        val heelRho = 0.85 * fc / fy * (1 - sqrt(max(0.0, 1 - 2 * heelRn / (0.85 * fc))))
        val heelAs = max(heelRho, rhoMin) * b * heelD
        val hb = RetainingWallDesign.selectBars(heelAs)

        // ══════════════════════════════════════════════════════════════
        // 7. تجميع فحوصات الأمان — SBC 304
        // ══════════════════════════════════════════════════════════════
        val checks = listOf(
            WallSafetyCheck("OT FS", otFS >= otLimit, otFS, otLimit,
                "FS=${"%.2f".format(otFS)} >= $otLimit (${soilLabel}; geotechnical practice value, not a code value)"),
            WallSafetyCheck("Sliding FS", slideFS >= slideLimit, slideFS, slideLimit,
                "FS=${"%.2f".format(slideFS)} >= $slideLimit (${soilLabel}; geotechnical practice value, not a code value)"),
            WallSafetyCheck("Bearing", maxBP <= input.soilBearingCapacity, maxBP, input.soilBearingCapacity,
                "${"%.1f".format(maxBP)} <= ${"%.1f".format(input.soilBearingCapacity)} kN/m\u00B2"),
            WallSafetyCheck("Stem Flexure", AsProv >= As, AsProv, As,
                "\u03C1=${"%.4f".format(rhoFinal)} (min=${rhoMin})"),
            WallSafetyCheck("Shear", shearOk, qu, phiVc / (b * d),
                "Vu=${"%.0f".format(qu)} <= \u03C6Vc=${"%.0f".format(phiVc / (b * d))} N/mm\u00B2"),
            WallSafetyCheck("Toe One-Way Shear", toeQu <= toePhiVc, toeQu, toePhiVc,
                "Vu=${"%.2f".format(toeQu)} <= \u03C6Vc=${"%.2f".format(toePhiVc)} N/mm\u00B2 at d from the stem face (SBC 304 22.5.5.1)"),
            WallSafetyCheck("Heel One-Way Shear", heelQu <= toePhiVc, heelQu, toePhiVc,
                "Vu=${"%.2f".format(heelQu)} <= \u03C6Vc=${"%.2f".format(toePhiVc)} N/mm\u00B2 at d from the stem face (SBC 304 22.5.5.1)")
        )

        val isSafe = checks.all { it.isSafe }

        // ══════════════════════════════════════════════════════════════
        // 8. ملاحظات الكود السعودي
        // ══════════════════════════════════════════════════════════════
        val notes = mutableListOf(
            // The page's basis: SBC 304-CR-2018 covers the member design checks; the stability
            // method itself is geotechnical practice. (The ECP page additionally states that
            // code's verified absence of a retaining-wall method; we hold no printed page making
            // the equivalent negative claim for SBC 304, so none is written.)
            "Method: an app method built on geotechnical practice with SBC 304-CR-2018 member design checks.",
            "SBC 304-CR-2018: جدران الاستناد",
            "SBC 304 جدول 21.2.1 (ص 169): \u03C6f=${PHI_FLEXURE}, \u03C6v=${PHI_SHEAR}",
            "SBC 304 جدول 5.3.1 (ص 32): \u03B3D=${LF_DEAD}, \u03B3L=${LF_LIVE}, \u03B3Lat=${LF_LATERAL}",
            "f'c = 0.8\u00D7fcu = ${"%.0f".format(fc)} MPa",
            "Ka = ${"%.3f".format(Ka)} (Rankine)",
            "Cover = ${COVER_EARTH}mm (تلامس التربة — SBC §4)",
            "Min \u03C1 = ${MIN_STEEL_RATIO} (مناخ حار — متانة)",
            "FS_OT ≥ ${otLimit}, FS_Slide ≥ ${slideLimit} (${soilLabel}; geotechnical practice values, not code values)"
        )

        if (hWater > 0) {
            notes.add("منسوب الماء عند ${"%.1f".format(zwt)}m — ضغط جوفي مُضمَّن")
        }
        notes.add("Toe steel: ${if (toeSteelOnTop) "TOP" else "BOTTOM"} face (net moment ${if (toeSteelOnTop) "downward" else "upward bearing"} governs; relieving side at service load)")
        notes.add("Heel steel: ${if (heelSteelOnTop) "TOP" else "BOTTOM"} face (net moment ${if (heelSteelOnTop) "downward" else "upward bearing"} governs; relieving side at service load)")

        // SBC 304 §18: اعتبارات زلزالية
        if (otFS < 2.0) {
            notes.add("SBC 304 §18: ضع في الاعتبار زيادة ضغط الأرض الزلزالي (0.5\u00D7Ka) في المناطق الزلزالية")
        }

        // SBC 304 §4: اعتبارات البيئة المالحة
        notes.add("بيئة مالحة: غطاء ${COVER_EXTERIOR}mm خارجي / ${COVER_COASTAL}mm ساحلي")

        return RetainingWallResult(
            isSafe = isSafe,
            designCode = DesignCode.SBC,
            overturningFS = otFS,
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
            toeShear = toeShear,
            toeRebar = "${tb.first}\u03A6${tb.second}",
            toeAs = toeAs,
            toeAsFlexure = toeRho * b * toeD,
            heelMoment = heelMu / 1e6,
            heelShear = heelShear,
            toeSteelFace = if (toeSteelOnTop) "TOP" else "BOTTOM",
            heelSteelFace = if (heelSteelOnTop) "TOP" else "BOTTOM",
            heelRebar = "${hb.first}\u03A6${hb.second}",
            heelAs = heelAs,
            heelAsFlexure = heelRho * b * heelD,
            safetyChecks = checks,
            codeNotes = notes
        )
    }
}
