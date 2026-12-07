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
 * - الغطاء الخرساني (SBC 304-CR-18 جدول 20.6.1.3.1، مطبوع ص.165): 75 مم للصب على التربة وملامستها
 *   الدائمة (وهو ما يُستخدم هنا)، و50 مم للمكشوف للجو أو الملامس للتربة بسيخ Dia 18 حتى Dia 50،
 *   و40 مم للكمرات والأعمدة غير المكشوفة وبسيخ Dia 16 وأصغر في صف المكشوف، و20 مم للبلاطات
 *   والجوائز غير المكشوفة بسيخ Dia 36 وأصغر. الجدول لا يحمل بيئة «مالحة» ولا «شديدة التآكل» ولا
 *   «ساحلية» ولا قيمة 65 مم؛ وتصنيف البيئة في الجدولين 19.3.1.1 و19.3.2.1 (مطبوع ص.155 و156)
 *   يضبط نسبة الماء/الأسمنت والمقاومة الدنيا ونوع الأسمنت، ولا يضبط الغطاء.
 * - معاملات تحميل مختلفة: γD = 1.2, γL = 1.6, γLateral = 1.6
 * - اعتبارات البيئة المالحة والمناخ الحار السعودية
 * - زيادة ضغط الأرض الزلزالي (0.5×Ka) للمناطق الزلزالية
 * - ضغط الماء الجوفي معامل تحميل 1.6
 *
 * المراجع:
 * - SBC 304 البند 13 (القواعد والجدران الاستنادية)
 * - SBC 304 البند 9.3 (معاملات الاختزال)
 * - SBC 304 البند 20.6.1.3.1 وجدوله (مطبوع ص.165) — الغطاء الخرساني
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

        // ── SBC 304 الغطاء الخرساني (جدول 20.6.1.3.1، مطبوع ص.165) ──
        // Table 20.6.1.3.1, printed 165. 75 mm: cast against and permanently in contact with ground,
        // all members and all reinforcement. 50 mm: exposed to weather or in contact with ground with
        // Dia 18 through Dia 50 bars (40 mm in that row for Dia 16 and smaller). 40 mm: beams,
        // columns, pedestals and tension ties not exposed to weather. No saline, severe or coastal
        // row and no 65 mm in the table.
        private const val COVER_EARTH = 75.0       // mm — cast against ground, Table 20.6.1.3.1
        private const val COVER_INTERIOR = 40.0    // mm — not exposed to weather, beams/columns
        private const val COVER_EXTERIOR = 50.0    // mm — exposed to weather, Dia 18 through Dia 50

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
        val paSoil = 0.5 * Ka * gamma * hSoil.pow(2)
        val paWater = 0.5 * 9.81 * hWater.pow(2)
        val paSurcharge = Ka * q * H
        val totalPa = paSoil + paWater + paSurcharge
        val paArm = H / 3.0

        // عزوم الانقلاب
        val momentOT = paSoil * paArm + paWater * (hWater / 3.0 + hSoil) + paSurcharge * (H / 2.0)

        // ══════════════════════════════════════════════════════════════
        // 2. قوى المقاومة (أوزان المنشأ + التربة)
        // ══════════════════════════════════════════════════════════════
        val stemW = 0.5 * (tBase + tTop) * H * 25.0
        val baseW = B * tFooting * 25.0
        val soilW = heel * (H - tFooting) * gamma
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

        // ══════════════════════════════════════════════════════════════
        // 5. تصميم الإصبع (Toe) — SBC 304 §13
        // ══════════════════════════════════════════════════════════════
        // Design the toe on the FACTORED pressure: maxBP/minBP are service-level; lateral earth
        // pressure carries 1.6 (SBC 304 5.3.8, printed pp.30-31 / ACI 318-14 5.3.1(e)); dead carries
        // less, so LF_LATERAL is conservative for every component. Pre-fix demand was unfactored.
        val toeMu = max(0.0, (maxBP * toe * toe / 2 - minBP * toe * toe / 6)) * LF_LATERAL * 1e6
        val toeD = tFooting * 1000 - COVER_EARTH - 10.0
        val toeRn = toeMu / (PHI_FLEXURE * b * toeD * toeD)
        val toeRho = 0.85 * fc / fy * (1 - sqrt(max(0.0, 1 - 2 * toeRn / (0.85 * fc))))
        val toeAs = max(toeRho, rhoMin) * b * toeD
        val tb = RetainingWallDesign.selectBars(toeAs)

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
        val hb = RetainingWallDesign.selectBars(heelAs)

        // ══════════════════════════════════════════════════════════════
        // 7. تجميع فحوصات الأمان — SBC 304
        // ══════════════════════════════════════════════════════════════
        val checks = listOf(
            WallSafetyCheck("OT FS", otFS >= otLimit, otFS, otLimit,
                "FS=${"%.2f".format(otFS)} >= $otLimit (${soilLabel}; geotechnical practice value, not a code value)", direction = CheckDirection.MINIMUM),
            WallSafetyCheck("Sliding FS", slideFS >= slideLimit, slideFS, slideLimit,
                "FS=${"%.2f".format(slideFS)} >= $slideLimit (${soilLabel}; geotechnical practice value, not a code value)", direction = CheckDirection.MINIMUM),
            WallSafetyCheck("Bearing", maxBP <= input.soilBearingCapacity, maxBP, input.soilBearingCapacity,
                "${"%.1f".format(maxBP)} <= ${"%.1f".format(input.soilBearingCapacity)} kN/m\u00B2"),
            WallSafetyCheck("Stem Flexure", AsProv >= As, AsProv, As,
                "\u03C1=${"%.4f".format(rhoFinal)} (min=${rhoMin})"),
            WallSafetyCheck("Shear", shearOk, qu, phiVc / (b * d),
                "Vu=${"%.0f".format(qu)} <= \u03C6Vc=${"%.0f".format(phiVc / (b * d))} N/mm\u00B2")
        )

        val isSafe = checks.all { it.isSafe }

        // ══════════════════════════════════════════════════════════════
        // 8. ملاحظات الكود السعودي
        // ══════════════════════════════════════════════════════════════
        val notes = mutableListOf(
            "SBC 304-CR-2018: جدران الاستناد",
            "SBC 304 جدول 21.2.1 (ص 169): \u03C6f=${PHI_FLEXURE}, \u03C6v=${PHI_SHEAR}",
            "SBC 304 جدول 5.3.1 (ص 32): \u03B3D=${LF_DEAD}, \u03B3L=${LF_LIVE}, \u03B3Lat=${LF_LATERAL}",
            "f'c = 0.8\u00D7fcu = ${"%.0f".format(fc)} MPa",
            "Ka = ${"%.3f".format(Ka)} (Rankine)",
            "Cover = ${COVER_EARTH}mm (cast against and permanently in contact with ground — SBC 304-CR-18 Table 20.6.1.3.1, printed 165)",
            "Min \u03C1 = ${MIN_STEEL_RATIO} (مناخ حار — متانة)",
            "FS_OT ≥ ${otLimit}, FS_Slide ≥ ${slideLimit} (${soilLabel}; geotechnical practice values, not code values)"
        )

        if (hWater > 0) {
            notes.add("منسوب الماء عند ${"%.1f".format(zwt)}m — ضغط جوفي مُضمَّن")
        }
        notes.add(CodeReference.SBC.RW_LATERAL_EARTH)
        notes.add(CodeReference.SBC.RW_STABILITY)

        // SBC 304 §18: اعتبارات زلزالية
        if (otFS < 2.0) {
            notes.add("SBC 304 §18: ضع في الاعتبار زيادة ضغط الأرض الزلزالي (0.5\u00D7Ka) في المناطق الزلزالية")
        }

        // SBC 304 §4: اعتبارات البيئة المالحة
        notes.add("Cover by exposure (Table 20.6.1.3.1, printed 165): ${COVER_EARTH.toInt()} mm cast against ground, ${COVER_EXTERIOR.toInt()} mm exposed to weather with Dia 18 to Dia 50 bars, ${COVER_INTERIOR.toInt()} mm not exposed. The table has no saline or coastal cover value")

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
            codeNotes = notes
        )
    }
}
