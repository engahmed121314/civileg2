package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.calculations.Warn
import com.civileg.app.domain.calculations.warn
import com.civileg.app.domain.calculations.sbc.SBCSlabCommon.f
import com.civileg.app.domain.calculations.slab.SbcSolidSlab
import com.civileg.app.domain.entities.*
import kotlin.math.min

/**
 * Precast plank, SBC 304-CR-2018 (ACI 318-14 numbering). Replaces the fabricated flat plate this kind used to return.
 *
 * What the page collects and what it does not decides what can be computed. It collects thickness, width, length, topping thickness and a prestress type; it collects
 * no strand area, no strand strength, no transfer strength and no bearing detail. So:
 *  - The plank is designed as a REINFORCED precast plank carrying the whole factored load: flexure with As,min and phi Mn, shear by 22.5.6.1. That design is complete
 *    on its own and is stated on the result. The entered prestress is NOT credited and NOT designed: crediting it needs Aps, fpu and f'ci, which the page does not ask for.
 *  - A cast-in-place topping is excluded from the resisting section (conservative) because composite action needs the interface horizontal shear check, which is not
 *    implemented. Reported as NOT ASSESSED with the reason.
 *  - Lifting and handling stresses (16.2.3, with the dynamic factors of the PCI Design Handbook), strand development (25.4.8.1), transfer stresses (24.5.3) and
 *    deflection (24.2) are NOT ASSESSED and the verdict stays incomplete.
 */
internal object SBCPrecastSlab {
    fun design(slab: SlabType.Precast, fc: Double, fy: Double, dead: Double, live: Double, combo: LoadCombination, cover: Double): AdvancedSlabResult {
        InputGuard.positive("f'c", fc)
        InputGuard.positive("fy", fy)
        InputGuard.positive("thickness", slab.thickness)
        InputGuard.positive("width", slab.width)
        InputGuard.positive("length", slab.length)
        InputGuard.nonNegative("toppingThickness", slab.toppingThickness)
        InputGuard.nonNegative("deadLoad", dead)
        InputGuard.nonNegative("liveLoad", live)

        val h = slab.thickness
        val span = slab.length                     // m, the plank spans its length between bearings
        val lMm = span * 1000.0
        val ld = SBCSlabCommon.loads(dead, live, combo)
        val wu = ld.wu

        val failures = mutableListOf<Warn>()
        val warnings = mutableListOf<Warn>()
        val notes = mutableListOf<String>()
        notes.add("SBC 304-CR-2018 (ACI 318-14 numbering) precast plank, 1 m strip, span ${f(span, 2)} m, width ${f(slab.width, 2)} m, h = ${f(h, 0)} mm")
        notes.add(ld.text)
        notes.add("Designed as a reinforced precast plank for the whole factored load. The entered prestress (${slab.prestressType.displayName}) is not credited and not designed: the page collects no strand area, strand strength or transfer strength")
        warn(warnings,
            "السبق الإجهادي غير محسوب: هذا تصميم بلاطة مسلحة، فالنتيجة لا تصف عنصرًا مسبق الإجهاد ولا تُقرأ كذلك",
            "Prestress is not credited: this is the reinforced-plank design, so the result does not describe a prestressed member and must not be read as one")

        if (slab.toppingThickness > 0.0) {
            warn(warnings,
                "الطبقة العلوية ${f(slab.toppingThickness, 0)} مم مستبعدة من مقطع المقاومة: قص السطح البيني الأفقي ومتطلب خشونة السطح غير منفَّذين، فالتصرف المركب غير محسوب",
                "Topping ${f(slab.toppingThickness, 0)} mm is excluded from the resisting section: the composite interface horizontal shear and the surface roughness requirement are not implemented (PCI Design Handbook), so composite action is NOT ASSESSED")
            warn(warnings,
                "الطبقة العلوية ${f(slab.toppingThickness, 0)} مم تُحسب حملًا مضافًا فقط، وليست جزءًا من المقطع",
                "The ${f(slab.toppingThickness, 0)} mm topping is treated as superimposed load only, not as part of the section")
        }

        val mu = wu * span * span / 8.0
        val maxSpacing = min(3.0 * h, 450.0)
        val main = SBCSlabCommon.designStrip("Positive strip", "الشريط الموجب", mu, fc, fy, h, cover, maxSpacing)
        if (!main.ok) failures.add(main.failure ?: Warn("الشريط الموجب: لم يوجد مقطع", "Positive strip: no section found"))
        val asMin = SbcSolidSlab.asMin(fy, h)
        val sec = SBCSlabCommon.distribution(asMin, min(4.0 * h, 300.0))

        val d = if (main.d > 0.0) main.d else h - cover - 5.0
        val phiVc = SbcSolidSlab.phiVc(fc, d)
        val vu = maxOf(wu * span / 2.0 - wu * d / 1000.0, 0.0)
        val shearFail = vu > phiVc
        if (shearFail) warn(failures,
            "القص: Vu ${f(vu)} kN/m على مسافة d من وجه الركيزة يتجاوز phi Vc ${f(phiVc)} kN/m (22.5.6.1، جدول 21.2.1): زِد السمك",
            "Shear: Vu ${f(vu)} kN/m at d from the bearing face exceeds phi Vc ${f(phiVc)} kN/m (22.5.6.1, Table 21.2.1): increase the thickness")

        val hMin = SbcSolidSlab.hMinOneWaySimple(lMm, fy)
        // 7.3.1.1 covers solid NONPRESTRESSED slabs, so the table value is printed as a reference and does not
        // govern a precast plank; 24.2 is not implemented on this page either way, so no check is returned.
        val deflection = SBCSlabCommon.deflectionResult(
            false, h, hMin,
            "h = ${f(h, 0)} mm against the Table 7.3.1.1 value l/20 x (0.4 + fy/700) = ${f(hMin, 0)} mm is a reference only, because 7.3.1.1 covers solid nonprestressed slabs and does not govern a precast plank",
            notCalculatedTail = "and this page has no 24.2 calculation"
        )
        warn(warnings,
            "الترخيم: غير محسوب (لا يوجد حساب 24.2 بهذه الصفحة). جدول 7.3.1.1 يعطي حدًا أدنى للسمك ${f(hMin, 0)} مم للبحر ${f(span, 2)} م مقابل سمك مُدخل ${f(h, 0)} مم، لكن الجدول للبلاطات المصمتة غير السابقة الإجهاد فلا يحكم بلاطة سابقة الصب",
            "Deflection: not calculated (this page has no 24.2 calculation). Table 7.3.1.1 gives a minimum thickness of ${f(hMin, 0)} mm for the ${f(span, 2)} m span against the ${f(h, 0)} mm provided, but that table is for solid nonprestressed slabs and does not govern a precast plank")
        warn(warnings,
            "الرفع والمناولة: الإجهادات عند فك الشدات والنصب (16.2.3 مع معاملات PCI) غير محسوبة؛ بلاطة سابقة الصب قد يحكمها هذا",
            "Lifting and handling: the stresses at stripping and erection (16.2.3, with the PCI Design Handbook dynamic factors) are NOT ASSESSED; a precast plank can be governed by them")
        warn(warnings,
            "تماسك الأوتار (25.4.8.1) والإجهادات عند النقل (24.5.3) غير محسوبة: لا مساحة أوتار ولا مقاومة نقل مُدخلة",
            "Strand development (25.4.8.1) and the stresses at transfer (24.5.3) are NOT ASSESSED: no strand data and no transfer strength are entered")

        SBCSlabCommon.selfWeightWarning(dead, h + slab.toppingThickness)?.let { warnings.add(it) }

        val flexure = SBCSlabCommon.flexureResult(
            main, phiVc, vu, h, false, false, failures, warnings, notes, sec, asMin
        )
        return AdvancedSlabResult(
            slabType = slab,
            flexureResult = flexure,
            shearCheck = SBCSlabCommon.shearResult(vu, phiVc, d, shearFail),
            deflectionCheck = deflection,
            punchingShearCheck = null,
            reinforcementLayout = ReinforcementLayout(
                topBars = BarLayout(0.0, 0.0, BarDirection.SHORT, 0.0, 0),
                bottomBars = SBCSlabCommon.bars(main.bar, main.spacing, BarDirection.SHORT, lMm, 1000.0),
                distributionBars = SBCSlabCommon.bars(sec.first, sec.second, BarDirection.LONG, lMm, 1000.0),
                additionalBars = emptyList()
            ),
            concreteVolume = span * slab.width * h / 1000.0 + span * slab.width * slab.toppingThickness / 1000.0,
            formworkArea = span * slab.width,
            inventoryAnalysis = null,
            postTensionCalculations = null,
            warnings = flexure.warnings,
            warningsEn = flexure.warningsEn,
            codeNotes = notes
        )
    }
}
