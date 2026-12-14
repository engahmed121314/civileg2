package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.calculations.Warn
import com.civileg.app.domain.calculations.warn
import com.civileg.app.domain.calculations.slab.SbcSolidSlab
import com.civileg.app.domain.calculations.sbc.SBCSlabCommon.f
import com.civileg.app.domain.entities.*
import kotlin.math.max
import kotlin.math.min

/**
 * Cantilever slab strip (balcony, canopy), SBC 304-CR-2018. Replaces the unreachable SBCAdvancedSlab.designCantileverSlab, which warned (not failed) on thickness with the
 * wrong limit (l/8), had a no-op balcony flag and an invented development-length formula.
 *
 * Strip of 1 m, cantilever length l (m), uniform factored load wu (kN/m2):
 *  Mu- = wu l^2/2 and Vu = wu l at the support face, shear taken at d from the face (22.5.6.1, 7.4.3.2 in ACI 318-14).
 *  Thickness: Table 7.3.1.1 cantilever l/10 x (0.4 + fy/700) (7.3.1.1.1). Below it the 24.2 deflection calculation is required and is NOT ASSESSED here (never reported as a pass).
 *  Steel: top bars with phi from strain (Table 21.2.2), strain >= 0.004 (7.3.3.1), As >= Table 7.6.1.1, spacing at most min(3h, 450) and Table 24.3.2; shrinkage and temperature steel
 *  perpendicular to the main bars (24.4.3.2, spacing at most min(4h, 300)).
 *  Anchorage: the top bars must develop their straight length ld (25.4.2.3, 25.4.2.1: at least 300 mm) in the back span beyond the support face. Available length is the back span entered;
 *  ld above it fails. Back span 0 (cantilever from a beam or wall of unknown width) leaves the anchorage NOT ASSESSED. The bars should also extend at least one cantilever length into the back span
 *  (engineering practice for the counter-moment, not an SBC clause): shorter is a warning.
 *  The back span slab itself must be designed for the support moment Mu-: not checked here and reported as a missing check.
 */
internal object SBCCantileverSlab {
    fun design(
        h: Double, cantileverM: Double, backSpanM: Double, widthM: Double,
        fc: Double, fy: Double, dead: Double, live: Double, combo: LoadCombination, cover: Double
    ): AdvancedSlabResult {
        InputGuard.positive("f'c", fc)
        InputGuard.positive("fy", fy)
        InputGuard.positive("thickness", h)
        InputGuard.positive("cantileverLength", cantileverM)
        InputGuard.nonNegative("backSpan", backSpanM)
        InputGuard.positive("width", widthM)
        InputGuard.nonNegative("deadLoad", dead)
        InputGuard.nonNegative("liveLoad", live)

        val ld = SBCSlabCommon.loads(dead, live, combo)
        val wu = ld.wu
        val lMm = cantileverM * 1000.0
        val backMm = backSpanM * 1000.0
        val widthMm = widthM * 1000.0
        val mu = wu * cantileverM * cantileverM / 2.0
        val vFace = wu * cantileverM

        val maxSpacing = min(SbcSolidSlab.maxSpacingOneWay(h), SbcSolidSlab.crackSpacingLimit(fy, cover))
        val top = SBCSlabCommon.designStrip("Top strip at the support", "الشريط الأعلى عند الركيزة", mu, fc, fy, h, cover, maxSpacing)
        val failures = mutableListOf<Warn>()
        val warnings = mutableListOf<Warn>()
        if (!top.ok) failures.add(top.failure ?: Warn("الشريط الأعلى لم ينجح", "Top strip failed"))

        val phiVc = SbcSolidSlab.phiVc(fc, top.d)
        val vu = max(vFace - wu * top.d / 1000.0, 0.0)
        val shearFail = vu > phiVc + 1e-9
        if (shearFail) warn(failures,
            "القص: Vu ${f(vu)} kN/m على مسافة d من وجه الركيزة يتجاوز phi Vc ${f(phiVc)} kN/m (22.5.6.1، جدول 21.2.1): زِد السمك",
            "Shear: Vu ${f(vu)} kN/m at d from the support face exceeds phi Vc ${f(phiVc)} kN/m (22.5.6.1, Table 21.2.1): increase the thickness")

        val asSec = SbcSolidSlab.asMin(fy, h)
        val sec = SBCSlabCommon.distribution(asSec, min(4.0 * h, 300.0))

        val hMin = SBCSlabCommon.hMin(lMm, 10.0, fy)
        val serviceOk = h >= hMin
        // 7.3.2 requires the deflection calculation for a one-way member and 24.2 defines it; the note
        // names both, so a reader is not sent to 24.2 as though it were the clause that required the check.
        if (!serviceOk) warn(warnings,
            "الترخيم: h ${f(h, 0)} مم أقل من جدول 7.3.1.1 l/10 × (0.4 + fy/700) = ${f(hMin, 0)} مم، فحساب الترخيم المطلوب بموجب 7.3.2 والمحدد في 24.2 غير منفَّذ هنا",
            "Deflection: h ${f(h, 0)} mm is below Table 7.3.1.1 l/10 x (0.4 + fy/700) = ${f(hMin, 0)} mm, so the deflection calculation required by 7.3.2 and defined in 24.2 is not implemented here")
        warn(warnings,
            "جدول 7.3.1.1 ينطبق فقط على بلاطة لا تحمل أو تتصل بإنشاءات يضرها الترخيم الكبير (واجهة البلكونة أو التشطيبات من هذا النوع)؛ الصفحة لا تسأل عن ذلك، فقبول الترخيم يبقى غير مؤكد",
            "Table 7.3.1.1 applies only to a slab that does not support or attach to construction likely to be damaged by large deflections (a balcony facade or finishes are such construction); this page does not ask, so the deflection acceptance stays unconfirmed")
        warn(warnings,
            "البحر الخلفي: البلاطة خلف الركيزة يجب أن تُصمَّم للعزم السالب Mu- = ${f(mu, 2)} kN.m/m ولرد فعل الركيزة؛ هذا الفحص ليس جزءًا من هذا الشريط",
            "Back span: the slab behind the support must be designed for the negative moment Mu- = ${f(mu, 2)} kN.m/m and the support reaction; that check is not part of this strip")

        // Anchorage of the top bars in the back span
        val ldReq = SBCSlabCommon.developmentLength(fc, fy, top.bar, cover, top.spacing, true, h)
        val anchorage: String
        var embed = ldReq
        if (backSpanM <= 0.0) {
            warn(warnings,
                "التثبيت: لا بحر خلفي مُدخل، فطول التماسك المستقيم ld = ${f(ldReq, 0)} مم (25.4.2.3) داخل الركيزة غير محسوب",
                "Anchorage: no back span entered, so the straight development length ld = ${f(ldReq, 0)} mm (25.4.2.3) in the support is NOT ASSESSED")
            anchorage = "NOT ASSESSED (back span 0): ld = ${f(ldReq, 0)} mm"
        } else if (ldReq > backMm + 1e-9) {
            warn(failures,
                "التثبيت: الطول المستقيم ld = ${f(ldReq, 0)} مم (25.4.2.3) يتجاوز البحر الخلفي ${f(backMm, 0)} مم: أطِل البحر الخلفي أو استخدم أقطارًا أصغر أو خطافًا قياسيًا",
                "Anchorage: straight ld = ${f(ldReq, 0)} mm (25.4.2.3) exceeds the back span ${f(backMm, 0)} mm: lengthen the back span, use smaller bars or a standard hook")
            anchorage = "FAILS: ld ${f(ldReq, 0)} mm > back span ${f(backMm, 0)} mm"
        } else {
            embed = min(max(ldReq, lMm), backMm)
            anchorage = "OK: ld = ${f(ldReq, 0)} mm <= back span ${f(backMm, 0)} mm; bars extend ${f(embed, 0)} mm into the back span"
            if (embed < lMm - 1e-9) warn(warnings,
                "تنفيذ: حديد الأعلى يمتد ${f(embed, 0)} مم داخل البحر الخلفي، أقل من طول البروز ${f(lMm, 0)} مم (البحر الخلفي أقصر من البروز)",
                "Practice: top bars extend ${f(embed, 0)} mm into the back span, less than the cantilever length ${f(lMm, 0)} mm (the back span is shorter than the cantilever)")
        }
        SBCSlabCommon.selfWeightWarning(dead, h)?.let { warnings.add(it) }

        val topLen = lMm - cover + embed
        val notes = buildList {
            add("SBC 304-CR-2018 cantilever slab strip, 1 m wide, all values from the entered inputs")
            add(ld.text)
            add("Mu- = wu l^2/2 = ${f(mu, 2)} kN.m/m, Vu at the face = wu l = ${f(vFace, 1)} kN/m, at d = ${f(vu, 1)} kN/m")
            add("Top bars: Ø${f(top.bar, 0)}@${f(top.spacing, 0)} mm, As,req ${f(top.asReq, 0)} mm2/m, d ${f(top.d, 1)} mm, phi ${f(top.phi, 3)}, net tensile strain ${f(top.epsT, 4)}; spacing at most ${f(maxSpacing, 0)} mm (7.7.2.3, Table 24.3.2)")
            add("Shrinkage and temperature steel, perpendicular: As,min ${f(asSec, 0)} mm2/m, Ø${f(sec.first, 0)}@${f(sec.second, 0)} mm (24.4.3.2, 24.4.3.3), placed under the top bars")
            add("Anchorage in the back span (25.4.2.3, ld at least 300 mm, 25.4.2.1): $anchorage")
            add("Thickness: Table 7.3.1.1 cantilever l/10 x (0.4 + fy/700) = ${f(hMin, 0)} mm, provided ${f(h, 0)} mm. No bottom flexural steel is required for a cantilever; the bottom of the slab carries no designed bars here")
            add("f'c = ${f(fc, 1)} MPa as entered; hot-climate multipliers are not applied (no SBC clause located)")
        }

        val flexure = SBCSlabCommon.flexureResult(top, phiVc, vu, hMin, serviceOk, false, failures, warnings, notes, sec, asSec)
        val carrier = SlabType.OneWay(h, cantileverM, widthM, EdgeCondition.FREE)
        return AdvancedSlabResult(
            slabType = carrier,
            flexureResult = flexure,
            shearCheck = SBCSlabCommon.shearResult(vu, phiVc, top.d, shearFail),
            deflectionCheck = SBCSlabCommon.deflectionResult(serviceOk, h, hMin, "h ${f(h, 0)} mm vs ${f(hMin, 0)} mm (Table 7.3.1.1 cantilever l/10 x (0.4 + fy/700))"),
            punchingShearCheck = null,
            reinforcementLayout = ReinforcementLayout(
                topBars = SBCSlabCommon.bars(top.bar, top.spacing, BarDirection.SHORT, topLen, widthMm),
                bottomBars = BarLayout(0.0, 0.0, BarDirection.SHORT, 0.0, 0),
                distributionBars = SBCSlabCommon.bars(sec.first, sec.second, BarDirection.LONG, widthMm, lMm),
                additionalBars = emptyList()
            ),
            concreteVolume = cantileverM * widthM * h / 1000.0,
            formworkArea = cantileverM * widthM,
            inventoryAnalysis = null,
            postTensionCalculations = null,
            warnings = flexure.warnings,
            warningsEn = flexure.warningsEn,
            codeNotes = notes
        )
    }
}
