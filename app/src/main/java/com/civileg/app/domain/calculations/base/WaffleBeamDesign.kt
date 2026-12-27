// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.base

import com.civileg.app.domain.SafetyCheckItem
import com.civileg.app.domain.calculations.base.WaffleSlabDesign.WaffleSlabInput
import com.civileg.app.domain.calculations.base.WaffleSlabDesign.WaffleSlabResult
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import com.civileg.app.domain.entities.CodeProvisions
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.CheckDirection

/**
 * Waffle slab carried on beams (the design reference case 1: designed as a two-way hollow-block slab without blocks,
 * steps). Not used for slabs carried directly on columns: the reference treats that case as a flat slab (ECP 203
 * 6-2-2-6-3) and checks the column head under 6-2-5-7, which is not implemented here. A drop panel is one permitted
 * way to enlarge the critical section there, not a requirement.
 *
 * Layout: X = solid part at each beam, n voids of e = S - bw between ribs of width bw: L = 2X + n e + (n-1) bw.
 * Trial layout uses the 0.25 m minimum in, not an accepted solid-zone design. No fabrication schedule is issued.
 * Concrete volume is the trial slab volume minus voids. The analysis uses a separate full-solid load envelope.
 */
object WaffleBeamLayout {
    const val MIN_SOLID_MM = 250.0

    data class Layout(val nx: Int, val ny: Int, val eMm: Double, val xxMm: Double, val xyMm: Double)

    /** n = floor((L - 2 X + bw) / (e + bw)); the final X comes out of L = 2X + n e + (n-1) bw. */
    fun layout(lxMm: Double, lyMm: Double, spacingMm: Double, ribWidthMm: Double, xReqMm: Double): Layout? {
        val e = spacingMm - ribWidthMm
        if (e <= 0.0) return null
        val nx = floor((lxMm - 2.0 * xReqMm + ribWidthMm) / (e + ribWidthMm)).toInt()
        val ny = floor((lyMm - 2.0 * xReqMm + ribWidthMm) / (e + ribWidthMm)).toInt()
        if (nx < 1 || ny < 1) return null
        return Layout(nx, ny, e, (lxMm - nx * e - (nx - 1) * ribWidthMm) / 2.0, (lyMm - ny * e - (ny - 1) * ribWidthMm) / 2.0)
    }


}

object WaffleBeamDesign {

    /**
     * Rib span used in the analysis: the entered centre-to-centre dimension, or the effective span of a clear span,
     * min(clear + h, 1.05 clear, centre-to-centre) of ECP 203 6-2-1-1-1(a). Null when a clear span is entered
     * without a support width, because the effective span cannot be established without it.
     */
    fun ribSpanMm(panelMm: Double, basis: WaffleSlabDesign.SpanBasis, supportWidthMm: Double, totalDepthMm: Double): Double? = when (basis) {
        WaffleSlabDesign.SpanBasis.CENTRE_TO_CENTRE -> panelMm
        WaffleSlabDesign.SpanBasis.CLEAR ->
            if (supportWidthMm > 0.0)
                com.civileg.app.domain.calculations.ecp.ECP2020JoistRules
                    .simpleRibEffectiveSpanMm(panelMm, totalDepthMm, supportWidthMm, supportWidthMm)
            else null
    }

    fun run(d: WaffleSlabDesign, input: WaffleSlabInput): WaffleSlabResult {
        val warnings = mutableListOf<String>()
        val notes = mutableListOf<String>()
        val checks = mutableListOf<SafetyCheckItem>()
        val spacing = input.ribSpacing
        val bw = input.ribWidth
        val e = spacing - bw
        if (e <= 0.0) return WaffleSlabDesign.refused("rib spacing ${spacing.toInt()} mm must exceed the rib width ${bw.toInt()} mm")

        // The support case is a statement about the case this page uses, so the family owns the words and
        // the page prints them; a change to the support table is read beside this line.
        notes.add(SupportConditionNote.WAFFLE_ON_BEAMS)

        // ── Loads ──
        val sw = 25.0 * (input.toppingThickness + input.ribHeight) / 1000.0
        // The pair comes from CodeProvisions, not from a local copy. This engine is the ECP waffle slab's: its only
        // caller is ECPWaffleSlabDesign, and SBCWaffleSlabDesign is an unassessed stub that forms no load at all. ECP
        // is 1.4D + 1.6L (ECP 203 3-2-1-1, Eq [3-1]).
        val gravity = CodeProvisions.forCode(DesignCode.ECP)
        val wu = gravity.loadFactorDead * (input.deadLoad + sw) + gravity.loadFactorLive * input.liveLoad
        notes.add("Self weight envelope (full solid slab, including all support concrete) = 25 (ts + h) = ${"%.2f".format(sw)} kN/m2 (the design reference); the entered dead load is the superimposed part (flooring etc.)")
        notes.add("Envelope scope: used for both rib directions in flexure and concrete-only shear. It is not the concrete takeoff and does not verify support-strip, anchorage or serviceability checks.")
        notes.add("Wu = " + String.format(java.util.Locale.US, "%.1f", gravity.loadFactorDead) +
            " x (DL + self weight) + " + String.format(java.util.Locale.US, "%.1f", gravity.loadFactorLive) +
            " x LL = " + String.format(java.util.Locale.US, "%.2f", wu) + " kN/m2 (ECP 203)")

        // ── Two-way sharing ──
        val aSpan = min(input.lx, input.ly)
        val bSpan = max(input.lx, input.ly)
        val r = bSpan / aSpan
        var shareX = 1.0
        var shareY = 1.0
        run {
            if (input.liveLoad > 5.0) return WaffleSlabDesign.refused("live load ${"%.1f".format(input.liveLoad)} kN/m2 > 5: ECP 203 sends this case to its Table 6-2(b), which has not yet been verified (the design reference gives Grashoff alpha = r^4/(1+r^4), not adopted without the code table)")
            if (r > 2.0) return WaffleSlabDesign.refused("long/short span ratio ${"%.2f".format(r)} > 2: the two-way coefficients (ECP 203 item 1, Table 6-2) do not apply")
            val (alpha, beta, src) = WaffleHeadCalc.loadShare(r, input.liveLoad)
            shareX = if (input.lx <= input.ly) alpha else beta
            shareY = if (input.lx <= input.ly) beta else alpha
            notes.add("Load share: r = ${"%.2f".format(r)}, alpha = ${"%.3f".format(alpha)} (ribs along the short span), beta = ${"%.3f".format(beta)} (ribs along the long span); Mu = share x wu x S x L^2/8, simply supported (the design reference): $src")
            notes.add("Table applicability: ECP 203 lists Table 6-2(a) for slabs on masonry walls and for ribbed slabs in two directions; the design reference uses the same values for hollow-block and waffle slabs on beams.")
        }

        // ── Rib span: asked, not assumed (ECP 203 6-2-1-1-1(a)) ──
        val totalDepthMm = input.ribHeight + input.toppingThickness
        val spanX = ribSpanMm(input.lx, input.spanBasis, input.supportWidthMm, totalDepthMm)
            ?: return WaffleSlabDesign.refused("clear span entered without a support width: the effective span of ECP 203 6-2-1-1-1(a) cannot be established, so no moment or shear is computed")
        val spanY = ribSpanMm(input.ly, input.spanBasis, input.supportWidthMm, totalDepthMm)
            ?: return WaffleSlabDesign.refused("clear span entered without a support width: the effective span of ECP 203 6-2-1-1-1(a) cannot be established, so no moment or shear is computed")
        notes.add(
            if (input.spanBasis == WaffleSlabDesign.SpanBasis.CENTRE_TO_CENTRE)
                "Rib span: the entered dimensions are centre-to-centre, so L = ${"%.0f".format(spanX)} / ${"%.0f".format(spanY)} mm. Enter a clear span together with its support width to have the effective span computed instead."
            else
                "Rib span: clear ${"%.0f".format(input.lx)} / ${"%.0f".format(input.ly)} mm on ${"%.0f".format(input.supportWidthMm)} mm supports gives the effective span min(clear + h, 1.05 clear, centre-to-centre) = ${"%.1f".format(spanX)} / ${"%.1f".format(spanY)} mm (ECP 203 6-2-1-1-1(a), h = ${"%.0f".format(totalDepthMm)} mm)"
        )

        // ── Ribs ──
        val ribX = d.designRib(input.fcu, input.fy, bw, input.ribHeight, spacing, spanX, shareX * wu, com.civileg.app.domain.entities.LoadCombination.DEAD_LIVE, input.clearCover, input.toppingThickness)
        val ribY = d.designRib(input.fcu, input.fy, bw, input.ribHeight, spacing, spanY, shareY * wu, com.civileg.app.domain.entities.LoadCombination.DEAD_LIVE, input.clearCover, input.toppingThickness)

        // ── Concrete-only shear eligibility, ECP 203 4-2-2-1-6(د)(2) ──
        // Half the stem (rib web) width, as printed: عرض الجذع.
        val shearLimitMm = com.civileg.app.domain.calculations.ecp.ECP2020JoistRules
            .concreteOnlyDepthLimitMm(input.toppingThickness, bw)
        val shearEligible = com.civileg.app.domain.calculations.ecp.ECP2020JoistRules
            .concreteOnlyGeometryEligible(input.ribHeight, input.toppingThickness, bw)
        if (!shearEligible) {
            notes.add("Concrete-only rib shear is not permitted here: h = ${"%.0f".format(input.ribHeight)} mm > limit ${"%.0f".format(shearLimitMm)} mm = max(250 mm, 2.5 ts = ${"%.0f".format(2.5 * input.toppingThickness)} mm, stem/2 = ${"%.0f".format(bw / 2.0)} mm) (ECP 203 4-2-2-1-6(d)(2)). Next step: design shear links for the ribs, or reduce the rib depth to ${"%.0f".format(shearLimitMm)} mm or less, or widen the rib web so that half of it reaches ${"%.0f".format(input.ribHeight)} mm. No links are designed on this page.")
        }
        warnings.addAll(ribY.warnings.map { "Ribs along Y: $it" })
        warnings.addAll(ribX.warnings)
        notes.addAll(ribX.codeNotes.map { "X: $it" })
        notes.addAll(ribY.codeNotes.map { "Y: $it" })
        notes.add("Rib flexure is computed on the ${"%.0f".format(bw)} mm rectangular web alone; the ${"%.0f".format(input.toppingThickness)} mm topping flange is ignored, which is conservative: a T-section would resist more than the printed capacity.")

        // ── Solid part and void layout (the design reference) ──
        val xReq = WaffleBeamLayout.MIN_SOLID_MM
        val lay = WaffleBeamLayout.layout(input.lx, input.ly, spacing, bw, xReq)
            ?: return WaffleSlabDesign.refused("no void fits between solid parts of ${"%.0f".format(xReq)} mm each side").copy(
                ribDesign = ribX, ribDesignY = ribY,
                safetyChecks = listOf(
                    SafetyCheckItem("Ribs along X: flexure", ribX.flexureUtilization, 1.0, "", ribX.flexureIsSafe),
                    SafetyCheckItem("Ribs along Y: flexure", ribY.flexureUtilization, 1.0, "", ribY.flexureIsSafe)))
        notes.add("Trial geometry only: minimum solid part 250 mm (the design reference), rounded up to fit whole voids. ${lay.nx} x ${lay.ny} voids of ${lay.eMm} mm; actual solid edges ${lay.xxMm} / ${lay.xyMm} mm. Solid-zone shear, support-strip steel and anchorage have not been designed. No overstressed rib is accepted by enlarging its solid part.")

        // ── Thickness ──
        val tTotal = input.ribHeight + input.toppingThickness
        // ECP 203 6-2-3 item 2, the waffle clause: topping at least max(e / 12, 50 mm). The hollow-block clause
        // 6-2-2-1 asks for e / 10 and does not govern this page.
        val tsMin = com.civileg.app.domain.calculations.ecp.ECP2020JoistRules.waffleToppingLimitMm(e)
        val tsOk = input.toppingThickness >= tsMin
        checks.add(SafetyCheckItem("Topping ts >= max(50, e/12) (ECP 203 6-2-3 item 2)", input.toppingThickness, tsMin, "mm", passed = tsOk, direction = CheckDirection.MINIMUM))
        if (!tsOk) warnings.add("Topping ${"%.0f".format(input.toppingThickness)} mm < max(50 mm, e/12 = ${"%.1f".format(e / 12.0)} mm) (ECP 203 6-2-3 item 2)")
        var thicknessOk = true
        run {
            val tMin = aSpan / 35.0
            thicknessOk = tTotal >= tMin
            checks.add(SafetyCheckItem("Thickness a/35 (deflection control)", tTotal, tMin, "mm", passed = thicknessOk, direction = CheckDirection.MINIMUM))
            // The rule the simply-supported waffle condition selects, printed from the support-condition family.
            val thicknessNote = SupportConditionNote.minimumThickness(
                DesignCode.ECP, SlabSupportCondition.SIMPLY_SUPPORTED, tTotal, tMin,
                "Thickness a/35", "ECP 203 Eq 6-6a", "WaffleBeamDesign")
            notes.add(thicknessNote.text)
            if (!thicknessOk) warnings.add(thicknessNote.text)
        }

        // ── Rib geometry, ECP 203 6-2-3 printed / ──
        // The printed limits are: rib spacing <= 1500 mm (item 1), topping >= max(e/12, 50 mm) (item 2), and
        // rib width >= max(t/4, 100 mm) (item 3). Item 2 is the topping row above, so only the two limits nothing
        // else checks get a row here, and only when they fail.
        val spacingLimitMm = com.civileg.app.domain.calculations.ecp.ECP2020JoistRules.waffleRibSpacingLimitMm()
        val ribWidthLimitMm = com.civileg.app.domain.calculations.ecp.ECP2020JoistRules.waffleRibWidthLimitMm(tTotal)
        var geometryOk = true
        if (input.ribSpacing > spacingLimitMm) {
            geometryOk = false
            checks.add(SafetyCheckItem("Rib spacing <= 1500 mm (ECP 203 6-2-3 item 1)", input.ribSpacing, spacingLimitMm, "mm", passed = false))
            warnings.add("Rib spacing ${"%.0f".format(input.ribSpacing)} mm > 1500 mm (ECP 203 6-2-3 item 1): reduce the rib spacing to 1500 mm or less, or design the slab as a solid or flat slab. The ribs are still designed at this spacing; the row is the code's geometry limit, not a strength check.")
        }
        if (bw < ribWidthLimitMm) {
            geometryOk = false
            checks.add(SafetyCheckItem("Rib width >= max(t/4, 100 mm) (ECP 203 6-2-3 item 3)", bw, ribWidthLimitMm, "mm", passed = false, direction = CheckDirection.MINIMUM))
            warnings.add("Rib width ${"%.0f".format(bw)} mm < max(t/4 = ${"%.1f".format(tTotal / 4.0)} mm, 100 mm) (ECP 203 6-2-3 item 3): widen the rib to ${"%.1f".format(ribWidthLimitMm)} mm or more, or reduce the slab thickness.")
        }
        notes.add("Rib geometry (ECP 203 6-2-3): spacing ${"%.0f".format(input.ribSpacing)} mm against 1500 mm (item 1); rib width ${"%.0f".format(bw)} mm against max(t/4 = ${"%.1f".format(tTotal / 4.0)} mm, 100 mm) (item 3); topping ${"%.0f".format(input.toppingThickness)} mm against max(e/12 = ${"%.1f".format(e / 12.0)} mm, 50 mm) (item 2, the row above). A limit gets a row only when it fails.")


        // ── Quantities ──
        val t = tTotal
        val concrete = (input.lx * input.ly * t - lay.nx * lay.ny * lay.eMm * lay.eMm * input.ribHeight) / 1e9
        notes.add("Concrete takeoff (geometry only): slab volume minus ${lay.nx} x ${lay.ny} voids = ${"%.3f".format(concrete)} m3. Loads use the full-solid thickness envelope, not the lighter volume average.")
        warnings.add("This page does not produce support-strip reinforcement, anchorage or fabrication lengths. BBS, steel BOQ and DXF are withheld. The listed checks apply only to simply supported internal ribs and thickness.")
        // Each row is named for what it carries. A row called "flexure and shear" carried flexure alone whenever
        // the shear gate was closed, so the rib row now says flexure, and a shear row exists only where a shear
        // capacity was actually computed.
        checks.add(0, SafetyCheckItem("Ribs along X: flexure", ribX.flexureUtilization, 1.0, "", passed = ribX.flexureIsSafe))
        checks.add(1, SafetyCheckItem("Ribs along Y: flexure", ribY.flexureUtilization, 1.0, "", passed = ribY.flexureIsSafe))
        // Eq 4-4 gives the ceiling for the web alone; the topping flange is not in the flexure model. A rib past that
        // ceiling carries its own row, with or without a bar layout: a layout that fits inside the web still fails the
        // flexure row, and the row that says why must be on the page. The name states what the ceiling is computed on.
        var insertAt = 2
        for ((axis, rib) in listOf("X" to ribX, "Y" to ribY)) {
            if (rib.momentLimitKnM.isFinite() && rib.momentKnM > rib.momentLimitKnM + 1e-9) {
                checks.add(insertAt++, SafetyCheckItem(
                    "Rib $axis: Mu <= Mumax, web alone, flange not counted (ECP 203 Eq 4-4, Table 4-1)",
                    rib.momentKnM, rib.momentLimitKnM, "kN.m", passed = false))
            }
        }
        for ((axis, rib) in listOf("X" to ribX, "Y" to ribY)) {
            if (rib.shearReinforcement.concreteShearCapacity.isFinite()) {
                checks.add(insertAt++, SafetyCheckItem(
                    "Rib $axis: shear (ECP 203 Eq 4-29)",
                    rib.shearReinforcement.utilizationRatio, 1.0, "", passed = rib.shearReinforcement.isSafe))
            }
        }
        if (!shearEligible) {
            checks.add(insertAt, SafetyCheckItem(
                "Rib shear: concrete-only design permitted, h <= max(250, 2.5 ts, stem width/2) (ECP 203 4-2-2-1-6(d)(2))",
                input.ribHeight, shearLimitMm, "mm", passed = false))
        }
        // ── Head punching with the transferred moment, ECP 203-2025 6-2-5-7-1 ──
        // Interior column only: the edge and corner sections are refused by the code design before this runs, because
        // their moment-transfer geometry is not established from the print. The moment transferred is the column-strip
        // negative moment the page's own empirical method already forms (0.45 M0, Eq 6-18 and Table 6-5), and the row
        // below names it as preliminary so a pass cannot read as a settled one.
        var headPunching: WaffleHeadCalc.HeadPunching? = null
        var punchingCheck: WaffleSlabDesign.PunchingShearCheck? = null
        val placement = input.columnPlacement
        if (input.supportCase == WaffleSlabDesign.SupportCase.ON_COLUMNS &&
            placement != null && placement.position == com.civileg.app.domain.calculations.ColumnPosition.INTERIOR
        ) {
            val headMm = if (input.solidHeadSize > 0.0) input.solidHeadSize else lay.xxMm
            val columnMm = if (input.columnWidth > 0.0) input.columnWidth else input.supportWidthMm
            if (headMm > 0.0 && columnMm > 0.0) {
                // The column reaction the punching check starts from: an interior column carries the panel around it,
                // so Ru = wu x Lx x Ly. Stated here because the page computes no reaction of its own, and the note
                // below prints the number it used.
                val ruKn = wu * (spanX / 1000.0) * (spanY / 1000.0)
                val headFlexure = WaffleHeadCalc.ecpHeadFlexure(
                    input.fcu, input.fy, input.lx, input.ly, columnMm, totalDepthMm, wu, input.deadLoad, input.liveLoad
                )
                val mfy = headFlexure.mNegColumnStripKnM
                val hp = WaffleHeadCalc.punchingInteriorWithTransfer(
                    fcu = input.fcu, headSizeMm = headMm, columnMm = columnMm,
                    ribSpacingMm = spacing, totalDepthMm = totalDepthMm, ruKn = ruKn, wuKnM2 = wu, momentKnM = mfy
                )
                headPunching = hp
                punchingCheck = WaffleSlabDesign.PunchingShearCheck(
                    vu = hp.totalStressMpa * (4.0 * columnMm + 4.0 * WaffleHeadCalc.effectiveDepth(totalDepthMm)) *
                        WaffleHeadCalc.effectiveDepth(totalDepthMm) / 1000.0,
                    vc = hp.capacityMpa * (4.0 * columnMm + 4.0 * WaffleHeadCalc.effectiveDepth(totalDepthMm)) *
                        WaffleHeadCalc.effectiveDepth(totalDepthMm) / 1000.0,
                    isSafe = hp.isSafe,
                    utilizationRatio = hp.utilizationRatio,
                    utilizationIsFailureMarker = !hp.utilizationRatio.isFinite()
                )
                checks.add(SafetyCheckItem(
                    "Head punching, transfer on 0.45 M0 (ECP empirical method, PRELIMINARY): vertical " +
                        "${"%.3f".format(hp.verticalStressMpa)} + transferred ${"%.3f".format(hp.transferredStressMpa)} " +
                        "= ${"%.3f".format(hp.totalStressMpa)} N/mm2",
                    hp.totalStressMpa, hp.capacityMpa, "N/mm2", passed = hp.isSafe))
                notes.add(
                    "Head punching (ECP 6-2-5-7-1, interior column): column reaction Ru = wu Lx Ly = " +
                        "${"%.1f".format(ruKn)} kN, the panel an interior column carries; vertical-load stress " +
                        "${"%.3f".format(hp.verticalStressMpa)} N/mm2 from Qup/(bo d) with bo = 4c + 4d = " +
                        "${"%.0f".format(4.0 * columnMm + 4.0 * WaffleHeadCalc.effectiveDepth(totalDepthMm))} mm; " +
                        "transferred stress ${"%.3f".format(hp.transferredStressMpa)} N/mm2 = M_fy gamma_q C_AB / J_cy with " +
                        "gamma_q = ${"%.4f".format(hp.transfer.gammaQ)}, C_AB = ${"%.0f".format(hp.transfer.armMm)} mm, " +
                        "J_cy = ${"%.4e".format(hp.transfer.jcMm4)} mm4; sum ${"%.3f".format(hp.totalStressMpa)} against " +
                        "a resistance of ${"%.3f".format(hp.capacityMpa)} N/mm2. The transferred moment is M_fy = " +
                        "${"%.1f".format(mfy)} kN.m, the column-strip negative moment of the page's own empirical method " +
                        "(0.45 M0), which is PRELIMINARY: the print's M1 is the unbalanced moment between adjacent panels, " +
                        "and a single panel does not form one. A pass on this row rests on that preliminary moment."
                )
            }
        }
        val safe = ribX.isSafe && ribY.isSafe && tsOk && thicknessOk && geometryOk
        // Demand over resistance only. Topping and thickness are minimum checks: their ratios are compliance, not demand,
        // and mixing them in made the page read exactly 100.0 percent whenever the topping sat on its minimum.
        val util = maxOf(ribX.utilizationRatio, ribY.utilizationRatio)
        if (!safe) warnings.add("⚠ Waffle slab is not accepted: a ECP 203 check failed")

        return WaffleSlabResult(
            isSafe = false, utilizationRatio = util, // real demand over resistance; a failure is carried by the status and the checks, never by a raised ratio
            warnings = warnings, codeNotes = notes, safetyChecks = checks,
            ribDesign = ribX, ribDesignY = ribY,
            concreteVolume = concrete, steelWeight = 0.0, cost = 0.0, assessed = false,
            voidsAlongX = lay.nx, voidsAlongY = lay.ny, voidSizeMm = lay.eMm, solidPartXMm = lay.xxMm, solidPartYMm = lay.xyMm,
            // The head and the column the design ran with, derived when the page does not enter them, so a drawing
            // reads a member instead of inventing one. The head is the solid part the trial layout produced - the
            // member the design actually assumes at each beam, and the note above already prints it - and the column
            // is the support width the page entered. An entered value wins over both.
            solidHeadSizeMm = if (input.solidHeadSize > 0.0) input.solidHeadSize else lay.xxMm,
            columnWidthMm = if (input.columnWidth > 0.0) input.columnWidth else input.supportWidthMm.coerceAtLeast(0.0),
            utilizationIsFailureMarker = !util.isFinite() || ribX.utilizationIsFailureMarker || ribY.utilizationIsFailureMarker,
            punchingShearCheck = punchingCheck,
            headPunching = headPunching
        )
    }
}
