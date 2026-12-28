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
 * Two-way slab on line supports (beams or walls), SBC 304-CR-2018, from the entered thickness, spans, edge condition and loads.
 * lx is the short span, ly the long span (m). Drop panel and column capital belong to the Flat Slab page and are refused here.
 *
 *  - SIMPLY_SUPPORTED edges: SBC 304 prints no coefficients for a simply supported two-way panel. The solid slab page applies 8.2.1 (any procedure that satisfies equilibrium):
 *    the short strip carries the full load, Mx = wu lx^2/8, and the long direction gets As,min (Table 8.6.1.1). The same rule is used here so one panel gives one answer on both pages.
 *  - CONTINUOUS or FIXED edges (all four, as the page offers a single edge selection): direct design method 8.10, Mo = wu l2 ln^2/8 in each direction,
 *    interior panel or fully restrained edges: M- = 0.65 Mo, M+ = 0.35 Mo (8.10.4.2, ACI 318-14 numbering). The user asserts the 8.10.2 limits (three or more spans each way,
 *    similar spans, uniform load). Beam stiffness is not entered, so the strips use the no-beam shares of 8.10.5 (column strip 75 % of M-, 60 % of M+; width 0.25 min(l1,l2) each side),
 *    which is conservative for slabs on beams. The long-direction layer sits inside the short one: cover + short bar diameter.
 *  - ly/lx > 2: the slab acts one-way across the short span and is designed by the one-way engine.
 * Shear: 22.5.6.1 for the short span at the face, wu lx/2 (as the solid slab page). Spacing at most min(2h, 450) (8.7.2.2).
 */
internal object SBCTwoWaySlab {
    fun design(slab: SlabType.TwoWay, fc: Double, fy: Double, dead: Double, live: Double, combo: LoadCombination, cover: Double): AdvancedSlabResult {
        InputGuard.positive("f'c", fc)
        InputGuard.positive("fy", fy)
        InputGuard.positive("thickness", slab.thickness)
        InputGuard.positive("shortSpan", slab.shortSpan)
        InputGuard.positive("longSpan", slab.longSpan)
        InputGuard.nonNegative("deadLoad", dead)
        InputGuard.nonNegative("liveLoad", live)
        val edge = slab.supportConditions.edgeA
        val edges = listOf(slab.supportConditions.edgeA, slab.supportConditions.edgeB, slab.supportConditions.edgeC, slab.supportConditions.edgeD)
        require(edges.none { it == EdgeCondition.FREE }) {
            "Two-way slab: a FREE edge is not a supported edge, use the Cantilever kind or the One-Way kind / حافة حرة: استخدم الكابولي أو بلاطة اتجاه واحد"
        }
        require(edges.all { it == edge }) { "Two-way slab: the four edges must share one condition on this page / الأطراف الأربعة بنفس الحالة" }
        require(!slab.dropPanel && !slab.columnCapital) {
            "Two-way slab on line supports has no drop panel or column capital: use the Flat Slab page / لا إسقاط ولا تاج: استخدم صفحة الفلات سلاب"
        }

        val lx = min(slab.shortSpan, slab.longSpan)
        val ly = max(slab.shortSpan, slab.longSpan)
        if (ly > 2.0 * lx) {
            val one = SBCOneWaySlab.design(
                SlabType.OneWay(slab.thickness, lx, ly, edge), fc, fy, dead, live, combo, cover,
                // The strip's coefficients come from this page's method, not from a one-way member's conditions, and
                // the strip's own note says so. Nothing else about this call changes.
                basis = SBCOneWaySlab.Basis.TWO_WAY_STRIP
            )
            val noteEn = "ly/lx = ${f(ly / lx, 2)} > 2: the panel acts one-way across the short span and was designed as a one-way strip (the long direction carries As,min only)"
            val noteAr = "ly/lx = ${f(ly / lx, 2)} > 2: تعمل البلاطة باتجاه واحد على البحر القصير وقد صُممت كشريط باتجاه واحد (الاتجاه الطويل يحمل As,min فقط)"
            // The note joins the pair list on both sides, so the two projections stay index-parallel and the English sheet
            // does not fall back to the Arabic side of the list it was appended to.
            val oneEn = one.warningsEn.orEmpty().takeIf { it.size == one.warnings.size } ?: List(one.warnings.size) { WARNINGS_EN_UNAVAILABLE }
            return one.copy(
                slabType = slab,
                warnings = one.warnings + noteAr,
                warningsEn = oneEn + noteEn,
                codeNotes = one.codeNotes + noteEn
            )
        }

        val h = slab.thickness
        val ld = SBCSlabCommon.loads(dead, live, combo)
        val wu = ld.wu
        val maxS = SbcSolidSlab.maxSpacingTwoWay(h)
        val simple = edge == EdgeCondition.SIMPLY_SUPPORTED
        val strips = mutableListOf<SBCSlabCommon.Strip>()
        val notes = mutableListOf<String>()
        notes.add("SBC 304 two-way slab on line supports; every value comes from the entered inputs")
        notes.add(ld.text)

        val shortPos: SBCSlabCommon.Strip
        var shortNeg: SBCSlabCommon.Strip? = null
        var shortMidPos: SBCSlabCommon.Strip? = null
        var shortMidNeg: SBCSlabCommon.Strip? = null
        val longPos: SBCSlabCommon.Strip
        var longNeg: SBCSlabCommon.Strip? = null
        var longMidPos: SBCSlabCommon.Strip? = null
        var longMidNeg: SBCSlabCommon.Strip? = null
        val wcs = 0.5 * lx
        val wmsShort = ly - wcs
        val wmsLong = lx - wcs

        if (simple) {
            val mx = wu * lx * lx / 8.0
            shortPos = SBCSlabCommon.designStrip("Short strip (positive)", "الشريط القصير (موجب)", mx, fc, fy, h, cover, maxS)
            longPos = SBCSlabCommon.designStrip("Long strip (minimum steel)", "الشريط الطويل (حد أدنى)", 0.0, fc, fy, h, cover + shortPos.bar, maxS)
            strips.add(shortPos); strips.add(longPos)
            notes.add("Simply supported panel, 8.2.1: " + com.civileg.app.domain.calculations.base.SupportConditionNote.Analysis.SIMPLY_SUPPORTED_TWO_WAY_STRIP.sentence +
                "; Mx = wu lx^2/8 = ${f(mx, 2)} kN.m/m, long direction As,min = ${f(SbcSolidSlab.asMin(fy, h), 0)} mm2/m (Table 8.6.1.1), as on the solid slab page")
        } else {
            val mo1 = wu * ly * lx * lx / 8.0
            val mo2 = wu * lx * ly * ly / 8.0
            notes.add("Direct design method 8.10 (edges ${edge.name}): Mo,short = wu ly lx^2/8 = ${f(mo1, 1)} kN.m, Mo,long = wu lx ly^2/8 = ${f(mo2, 1)} kN.m; M- = 0.65 Mo, M+ = 0.35 Mo (8.10.4.2); the 8.10.2 limits (three or more spans, similar spans, uniform load) are the user's assertion")
            notes.add("Strips: no beam stiffness is entered, so the no-beam shares of 8.10.5 apply: column strip 75 % of M-, 60 % of M+, width ${f(wcs, 2)} m (0.25 min(l1,l2) each side); conservative for slabs on beams")
            shortPos = SBCSlabCommon.designStrip("Short column strip (positive)", "شريط العمود القصير (موجب)", 0.60 * 0.35 * mo1 / wcs, fc, fy, h, cover, maxS)
            shortNeg = SBCSlabCommon.designStrip("Short column strip (support)", "شريط العمود القصير (ركيزة)", 0.75 * 0.65 * mo1 / wcs, fc, fy, h, cover, maxS)
            shortMidPos = SBCSlabCommon.designStrip("Short middle strip (positive)", "الشريط الأوسط القصير (موجب)", 0.40 * 0.35 * mo1 / wmsShort, fc, fy, h, cover, maxS)
            shortMidNeg = SBCSlabCommon.designStrip("Short middle strip (support)", "الشريط الأوسط القصير (ركيزة)", 0.25 * 0.65 * mo1 / wmsShort, fc, fy, h, cover, maxS)
            val inner = cover + max(shortPos.bar, shortNeg.bar)
            longPos = SBCSlabCommon.designStrip("Long column strip (positive)", "شريط العمود الطويل (موجب)", 0.60 * 0.35 * mo2 / wcs, fc, fy, h, inner, maxS)
            longNeg = SBCSlabCommon.designStrip("Long column strip (support)", "شريط العمود الطويل (ركيزة)", 0.75 * 0.65 * mo2 / wcs, fc, fy, h, inner, maxS)
            longMidPos = SBCSlabCommon.designStrip("Long middle strip (positive)", "الشريط الأوسط الطويل (موجب)", 0.40 * 0.35 * mo2 / wmsLong, fc, fy, h, inner, maxS)
            longMidNeg = SBCSlabCommon.designStrip("Long middle strip (support)", "الشريط الأوسط الطويل (ركيزة)", 0.25 * 0.65 * mo2 / wmsLong, fc, fy, h, inner, maxS)
            listOfNotNull(shortPos, shortNeg, shortMidPos, shortMidNeg, longPos, longNeg, longMidPos, longMidNeg).forEach { strips.add(it) }
        }
        strips.forEach { notes.add("${it.label}: Mu = ${f(it.muKnm, 2)} kN.m/m, " + (if (it.ok) "Ø${f(it.bar, 0)}@${f(it.spacing, 0)} mm, As,req ${f(it.asReq, 0)} mm2/m, d ${f(it.d, 1)} mm, phi ${f(it.phi, 3)}, strain ${f(it.epsT, 4)}" else "FAILED")) }

        val failures = mutableListOf<Warn>()
        strips.filter { !it.ok }.forEach { failures.add(it.failure ?: Warn("${it.labelAr} لم ينجح", "${it.label} failed")) }
        val dShear = shortPos.d
        val phiVc = SbcSolidSlab.phiVc(fc, dShear)
        val vu = wu * lx / 2.0
        val shearFail = vu > phiVc + 1e-9
        if (shearFail) warn(failures,
            "القص: Vu ${f(vu)} kN/m يتجاوز phi Vc ${f(phiVc)} kN/m (22.5.6.1، جدول 21.2.1): زِد السمك",
            "Shear: Vu ${f(vu)} kN/m exceeds phi Vc ${f(phiVc)} kN/m (22.5.6.1, Table 21.2.1): increase the thickness")

        val warnings = mutableListOf<Warn>()
        SBCSlabCommon.selfWeightWarning(dead, h)?.let { warnings.add(it) }
        val deflNote = com.civileg.app.domain.calculations.base.DeflectionNote.notImplemented(
            DesignCode.SBC, true,
            "Table 8.3.1.2 needs the beam stiffness ratio alpha_fm and 8.3.2 a calculated deflection per 24.2.2; neither is implemented, so serviceability is not assessed",
            "SBCTwoWaySlab.design",
            ar = "الترخيم: جدول 8.3.1.2 يحتاج نسبة جساءة الكمرات alpha_fm، والبند 8.3.2 يحتاج حساب ترخيم وفق البند 24.2.2؛ لا هذا ولا ذاك منفَّذ، فالخدمة غير محسوبة")
        warn(warnings, deflNote.textAr, deflNote.text)
        notes.add("Spacing at most min(2h, 450) = ${f(maxS, 0)} mm (8.7.2.2). Shear 22.5.6.1 at the face with Vu = wu lx/2. Cover ${f(cover, 0)} mm. f'c = ${f(fc, 1)} MPa as entered")

        val asSec = SbcSolidSlab.asMin(fy, h)
        // The card must report the strip that governs the section, not the short-span positive strip by default: a support strip usually needs more steel,
        // and a headline that understates the governing steel is the defect this replaces. The full strip table stays in the notes.
        val governing = strips.filter { it.ok }.maxByOrNull { it.asReq } ?: shortPos
        notes.add(0, "Governing strip: ${governing.label}, Mu = ${f(governing.muKnm, 2)} kN.m/m, As,req ${f(governing.asReq, 0)} mm2/m. The flexure card reports this strip; every strip is listed below")
        val flexure = SBCSlabCommon.flexureResult(
            governing, phiVc, vu, 0.0, false, false, failures, warnings, notes,
            Triple(longPos.bar, longPos.spacing, longPos.asProv), longPos.asReq
        )
        val lxMm = lx * 1000.0
        val lyMm = ly * 1000.0
        fun bl(s: SBCSlabCommon.Strip?, dir: BarDirection, lenMm: Double, widthM: Double) =
            if (s != null && s.ok) SBCSlabCommon.bars(s.bar, s.spacing, dir, lenMm, widthM * 1000.0) else BarLayout(0.0, 0.0, dir, 0.0, 0)
        val extra = listOfNotNull(
            shortMidPos?.let { bl(it, BarDirection.SHORT, lxMm, wmsShort) },
            longNeg?.let { bl(it, BarDirection.LONG, lyMm / 3.0 + 300.0, wcs) },
            longMidPos?.let { bl(it, BarDirection.LONG, lyMm, wmsLong) },
            shortMidNeg?.let { bl(it, BarDirection.SHORT, lxMm / 3.0 + 300.0, wmsShort) },
            longMidNeg?.let { bl(it, BarDirection.LONG, lyMm / 3.0 + 300.0, wmsLong) }
        )
        val shortWidth = if (simple) ly else wcs
        val deflection = DeflectionCheckResult(
            isSafe = true,
            message = deflNote.line(),
            recommendation = "Calculate the deflection per 24.2"
        )
        return AdvancedSlabResult(
            slabType = slab,
            flexureResult = flexure,
            shearCheck = SBCSlabCommon.shearResult(vu, phiVc, dShear, shearFail),
            deflectionCheck = deflection,
            punchingShearCheck = null,
            reinforcementLayout = ReinforcementLayout(
                topBars = bl(shortNeg, BarDirection.SHORT, lxMm / 3.0 + 300.0, wcs),
                bottomBars = bl(shortPos, BarDirection.SHORT, lxMm, shortWidth),
                distributionBars = bl(longPos, BarDirection.LONG, lyMm, if (simple) lx else wcs),
                additionalBars = extra
            ),
            concreteVolume = lx * ly * h / 1000.0,
            formworkArea = lx * ly,
            inventoryAnalysis = null,
            postTensionCalculations = null,
            warnings = flexure.warnings,
            warningsEn = flexure.warningsEn,
            codeNotes = notes
        )
    }
}
