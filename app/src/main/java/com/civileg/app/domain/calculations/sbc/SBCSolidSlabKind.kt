package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.calculations.Warn
import com.civileg.app.domain.calculations.fsT
import com.civileg.app.domain.calculations.warn
import com.civileg.app.domain.calculations.sbc.SBCSlabCommon.f
import com.civileg.app.domain.calculations.slab.SbcSolidSlab
import com.civileg.app.domain.entities.*
import kotlin.math.max
import kotlin.math.min

/**
 * Solid slab on the SBC advanced page. It used to return designFlatPlate with a fabricated 300 mm column, so the user's
 * spans and supports were replaced by a flat plate on a column he never entered.
 *
 * It now goes through the same engine the main slab page uses for SBC: [SbcSolidSlab.strip] (SBC 304-CR-2018 / ACI 318-14
 * numbering, f'c as entered). The main page's SBC solid path is 8.2.1 for a simply supported panel: the short-direction strip
 * carries the whole factored load (wu lx^2 / 8) and the long direction gets the Table 7.6.1.1 minimum. A panel with
 * ly > 2 lx is designed one-way, as the main page does. 8.10 direct design needs column-supported continuous panels, so a
 * simply supported solid slab is not routed there.
 *
 * Deflection stays NOT ASSESSED (24.2 not implemented) and the Table 7.3.1.1 minimum thickness is reported, not accepted.
 */
internal object SBCSolidSlabKind {
    fun design(slab: SlabType.Solid, fc: Double, fy: Double, dead: Double, live: Double, combo: LoadCombination, cover: Double): AdvancedSlabResult {
        InputGuard.positive("f'c", fc)
        InputGuard.positive("fy", fy)
        InputGuard.positive("thickness", slab.thickness)
        InputGuard.positive("shortSpan", slab.shortSpan)
        InputGuard.positive("longSpan", slab.longSpan)
        InputGuard.nonNegative("deadLoad", dead)
        InputGuard.nonNegative("liveLoad", live)

        val h = slab.thickness
        val lx = min(slab.shortSpan, slab.longSpan)
        val ly = max(slab.shortSpan, slab.longSpan)
        val lxMm = lx * 1000.0
        val ld = SBCSlabCommon.loads(dead, live, combo)
        val wu = ld.wu
        val mu = wu * lx * lx / 8.0
        val vu = wu * lx / 2.0
        val twoWay = ly <= 2.0 * lx

        val failures = mutableListOf<Warn>()
        val warnings = mutableListOf<Warn>()
        val notes = mutableListOf<String>()
        notes.add("SBC 304-CR-2018 solid slab, ${if (twoWay) "two-way simply supported panel" else "one-way strip"}: short span ${f(lx, 2)} m, long span ${f(ly, 2)} m, h = ${f(h, 0)} mm")
        notes.add(ld.text)
        notes.add(if (twoWay) "8.2.1 (no SBC coefficient table for a simply supported two-way panel): the short strip carries the whole load, Mu = wu lx^2/8 = ${f(mu, 2)} kN.m/m; the long direction gets the Table 7.6.1.1 minimum" else "One-way (ly/lx = ${f(ly / lx, 2)} > 2): Mu = wu lx^2/8 = ${f(mu, 2)} kN.m/m, Vu = wu lx/2 = ${f(vu, 2)} kN/m")
        notes.add("Same engine as the main slab page for SBC (SbcSolidSlab): f'c = ${f(fc, 1)} MPa as entered, no cube conversion. Cover ${f(cover, 0)} mm")

        val mainLabel = if (twoWay) "Short strip" else "Slab strip"
        val mainLabelAr = if (twoWay) "الشريط القصير" else "شريط البلاطة"
        val main = SbcSolidSlab.strip(mu, vu, fc, fy, h, lxMm, cover, 10.0, mainLabel, mainLabelAr)
        val secondary = if (twoWay) SbcSolidSlab.strip(0.0, 0.0, fc, fy, h, ly * 1000.0, cover, 10.0, "Long strip (minimum steel)", "الشريط الطويل (حد أدنى للحديد)") else null
        val mainEn = main.warningsEn.orEmpty().takeIf { it.size == main.warnings.size } ?: main.warnings
        main.warnings.forEachIndexed { i, w -> if (!main.isSafe) failures.add(Warn(w, mainEn[i])) else warn(warnings, w, mainEn[i]) }
        secondary?.let { sec ->
            val secEn = sec.warningsEn.orEmpty().takeIf { it.size == sec.warnings.size } ?: sec.warnings
            sec.warnings.forEachIndexed { i, w -> warn(warnings, w, secEn[i]) }
        }
        notes.addAll(main.codeNotes)
        secondary?.codeNotes?.forEach { notes.add(it) }

        val shearFail = vu > main.shearCapacity + 1e-9
        if (shearFail && failures.none { it.en.contains("phi Vc") }) warn(failures,
            "القص: Vu ${f(vu)} kN/m يتجاوز phi Vc ${f(main.shearCapacity)} kN/m (22.5.6.1، جدول 21.2.1): زِد السمك",
            "Shear: Vu ${f(vu)} kN/m exceeds phi Vc ${f(main.shearCapacity)} kN/m (22.5.6.1, Table 21.2.1): increase the thickness")

        val hMin = SbcSolidSlab.hMinOneWaySimple(lxMm, fy)
        warn(warnings,
            "الترخيم: 24.2 غير منفَّذ؛ يُذكر الحد الأدنى للسمك من جدول 7.3.1.1 (${f(hMin, 0)} مم) وليس ترخيمًا",
            "Deflection: 24.2 is not implemented; the Table 7.3.1.1 minimum thickness ${f(hMin, 0)} mm is reported, not a deflection")
        SBCSlabCommon.selfWeightWarning(dead, h)?.let { warnings.add(it) }

        val d = if (main.barDiameter > 0.0) h - cover - main.barDiameter / 2.0 else h - cover - 5.0
        val secAs = secondary?.requiredReinforcement ?: SbcSolidSlab.asMin(fy, h)
        val secBar = SBCSlabCommon.distribution(secAs, if (twoWay) SbcSolidSlab.maxSpacingTwoWay(h) else min(4.0 * h, 300.0))

        return AdvancedSlabResult(
            slabType = slab,
            flexureResult = main.copy(
                serviceabilityAssessed = false,
                serviceabilityCodeAcceptance = false,
                assessedFailure = failures.isNotEmpty(),
                failedCheckReasons = failures.map { it.en },
                secondaryReinforcement = secAs,
                secondaryBarDiameter = secBar.first,
                secondaryBarSpacing = secBar.second,
                minThickness = h
            ),
            shearCheck = ShearCheckResult(
                appliedShear = vu,
                shearCapacity = main.shearCapacity,
                isSafe = !shearFail,
                utilizationRatio = if (main.shearCapacity > 0.0) vu / main.shearCapacity else 0.0,
                criticalSection = d,
                criticalPerimeter = 1000.0
            ),
            deflectionCheck = DeflectionCheckResult(
                isSafe = true,
                message = fsT(
                    "يلزم حساب الترخيم لهذا العنصر (SBC 304-CR-18 24.2)؛ جدول 7.3.1.1: أدنى h = ${f(hMin, 0)} mm، والمنفذ ${f(h, 0)} mm",
                    "Deflection by calculation is required for this member (SBC 304-CR-18 24.2); Table 7.3.1.1 minimum h = ${f(hMin, 0)} mm, provided ${f(h, 0)} mm"
                ),
                recommendation = fsT(
                    "احسب الترخيم وفق 24.2، أو زد السماكة إلى ${f(hMin, 0)} mm",
                    "Calculate the deflection to 24.2, or increase the thickness to ${f(hMin, 0)} mm"
                ),
                assessed = false,
                notAssessedReason = "Table 7.3.1.1 gives a minimum h of ${f(hMin, 0)} mm and the member is ${f(h, 0)} mm, so the thickness table does not cover it and the deflection has to be calculated to 24.2",
                notAssessedReasonAr = "جدول 7.3.1.1 يعطي أدنى h = ${f(hMin, 0)} mm والعنصر ${f(h, 0)} mm، أي أن جدول السماكات لا يغطيه ويلزم حساب الترخيم وفق 24.2"
            ),
            punchingShearCheck = null,
            reinforcementLayout = ReinforcementLayout(
                topBars = BarLayout(0.0, 0.0, BarDirection.SHORT, 0.0, 0),
                bottomBars = SBCSlabCommon.bars(main.barDiameter, main.barSpacing, BarDirection.SHORT, lxMm, 1000.0),
                distributionBars = SBCSlabCommon.bars(secBar.first, secBar.second, BarDirection.LONG, ly * 1000.0, 1000.0),
                additionalBars = emptyList()
            ),
            concreteVolume = lx * ly * h / 1000.0,
            formworkArea = lx * ly,
            inventoryAnalysis = null,
            postTensionCalculations = null,
            warnings = main.warnings + warnings.map { it.display },
            warningsEn = (main.warningsEn.orEmpty().takeIf { it.size == main.warnings.size } ?: main.warnings) + warnings.map { it.en },
            codeNotes = notes
        )
    }
}
