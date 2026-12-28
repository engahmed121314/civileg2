package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.calculations.Warn
import com.civileg.app.domain.calculations.warn
import com.civileg.app.domain.calculations.slab.SbcSolidSlab
import com.civileg.app.domain.entities.*
import com.civileg.app.domain.calculations.sbc.SBCSlabCommon.f
import kotlin.math.max
import kotlin.math.min

/**
 * One-way solid slab strip, SBC 304-CR-2018. Every number comes from the user's inputs: thickness, span, width, end condition, loads, fy, f'c.
 *
 * Analysis (strip of 1 m, span l in mm, wu in kN/m2):
 *  - SIMPLY_SUPPORTED: M+ = wu l^2/8, Vu = wu l/2.
 *  - FIXED (both ends): M- = wu l^2/12, M+ = wu l^2/24, Vu = wu l/2 (elastic fixed-end moments).
 *  - CONTINUOUS: envelope of Table 6.5.2 (ACI 318-14 numbering) for a span of a continuous slab: M+ = wu ln^2/14, M- = wu ln^2/10, Vu = 1.15 wu ln/2.
 *    ln is taken equal to the span entered (support widths are not entered), which is conservative.
 * Design: Table 7.3.1.1 thickness, Table 7.6.1.1 / 24.4.3.2 minimum steel, 7.7.2.3 and Table 24.3.2 spacing, Table 21.2.2 phi with strain >= 0.004 (7.3.3.1),
 * shear 22.5.6.1 at d from the support face (7.4.3.2, ACI 318-14), secondary steel 24.4.3.2 with spacing at most min(4h, 300) (24.4.3.3).
 */
internal object SBCOneWaySlab {

    /**
     * Which page asked for this strip design.
     *
     * The two-way page delegates to this engine when a panel acts one-way (ly > 2 lx), so a CONTINUOUS two-way panel
     * was taking Table 6.5.2's coefficients through a door built for a one-way member. That is the same defect one
     * layer down, and this patch does not settle it: it makes the inheritance explicit, so no number reaches a page
     * without a note saying which basis produced it. Whether a two-way strip may use these coefficients at all, and on
     * what printed conditions, is a separate open question.
     */
    enum class Basis { ONE_WAY_PAGE, TWO_WAY_STRIP }

    fun design(slab: SlabType.OneWay, fc: Double, fy: Double, dead: Double, live: Double, combo: LoadCombination, cover: Double, basis: Basis = Basis.ONE_WAY_PAGE): AdvancedSlabResult {
        InputGuard.positive("f'c", fc)
        InputGuard.positive("fy", fy)
        InputGuard.positive("thickness", slab.thickness)
        InputGuard.positive("span", slab.span)
        InputGuard.positive("width", slab.width)
        InputGuard.nonNegative("deadLoad", dead)
        InputGuard.nonNegative("liveLoad", live)
        require(slab.endCondition != EdgeCondition.FREE) {
            "One-way slab: a FREE end makes the slab a cantilever, use the Cantilever kind / نهاية حرة تعني كابولي: استخدم نوع الكابولي"
        }

        val h = slab.thickness
        val spanMm = slab.span * 1000.0
        val widthMm = slab.width * 1000.0
        val l = slab.span
        val ld = SBCSlabCommon.loads(dead, live, combo)
        val wu = ld.wu

        // SBC 304-CR-18 6.5.1: the Table 6.5.2 coefficients are permitted only for a continuous member satisfying (a)
        // to (e). Two of the five are true by construction on this page and say so rather than being checked: it
        // models one uniform section, which is (a), and it takes a single wu, which is (b). (c) is arithmetic the page
        // already holds, and it is a LOAD condition and not a span/depth one: the code's own notation defines D as the
        // effect of service dead load and L as the effect of service live load, so L <= 3D is the entered service live
        // load against three times the entered service dead load. (d) and (e) are not on the page at all, so they are
        // inputs with no default: unstated refuses the table instead of assuming a continuous member.
        val liveWithinThreeDead = live <= 3.0 * dead + 1e-9
        val tableRefusals = buildList {
            if (!liveWithinThreeDead) add(
                "(c) L <= 3D fails: the service live load ${f(live)} kN/m2 is more than three times the service dead load ${f(dead)} kN/m2 (SBC 304 notation: D is the effect of service dead load, L of service live load)"
            )
            if (slab.atLeastTwoSpans != true) add("(d) at least two spans is not stated for this member")
            if (slab.adjacentSpansWithin20Percent != true) add("(e) adjacent spans within 20 per cent is not stated for this member")
        }
        // The two-way page keeps the coefficients it has always used: refusing there would delete a two-way design on
        // the strength of a condition nobody has established applies to it, which is a different decision from this one.
        val tablePermitted = tableRefusals.isEmpty() || basis == Basis.TWO_WAY_STRIP
        val basisText = when (basis) {
            Basis.ONE_WAY_PAGE -> "Basis: the one-way page, with SBC 304 6.5.1's conditions settled above"
            Basis.TWO_WAY_STRIP -> "Basis: the two-way page's one-way strip, which applies the Table 6.5.2 envelope on the two-way page's own method. SBC 304 6.5.1's conditions are NOT settled for it - the two-way page supplies no span count and no adjacent-span ratio - so the coefficients are printed on that basis and not because the conditions were shown to hold. Whether a two-way strip may use them at all is an open question and no number here is a finding about it"
        }
        val conditionsText = if (basis == Basis.TWO_WAY_STRIP)
            "SBC 304 6.5.1's five conditions are not settled for this strip (see the basis line)"
        else buildString {
            // The conditions sentence reads the state it describes. It used to be fixed text, so a note that refused the
            // table on (c) also printed "(c) checked" beside it, and one that refused on (d) and (e) printed them as
            // "asserted by the user" - two statements about the same condition in one note, and the false one read as a
            // clean bill. Each item now says what this member's own state is, in the refusal's own words.
            append("SBC 304 6.5.1 conditions: (a) prismatic, true by construction - the page models one uniform section; ")
            append("(b) uniformly distributed, true by construction - the page takes one wu; ")
            append("(c) L <= 3D, checked, ")
            append(if (liveWithinThreeDead) "passes" else "fails")
            append(" - service live ${f(live)} against 3 x service dead ${f(3.0 * dead)} kN/m2, D being the effect of service dead load in the code's notation; ")
            append("(d) at least two spans, ")
            append(if (slab.atLeastTwoSpans == true) "asserted by the user" else "NOT stated for this member")
            append("; (e) adjacent spans within 20 per cent, ")
            append(if (slab.adjacentSpansWithin20Percent == true) "asserted by the user" else "NOT stated for this member")
        }
        val (mPos, mNeg, vFace, denom, condText) = when (slab.endCondition) {
            EdgeCondition.SIMPLY_SUPPORTED -> Analysis(wu * l * l / 8.0, 0.0, wu * l / 2.0, 20.0, "simply supported: M+ = wu l^2/8")
            EdgeCondition.FIXED -> Analysis(wu * l * l / 24.0, wu * l * l / 12.0, wu * l / 2.0, 28.0, "both ends fixed: M- = wu l^2/12, M+ = wu l^2/24 (Table 7.3.1.1 both ends continuous)")
            else -> if (tablePermitted) Analysis(wu * l * l / 14.0, wu * l * l / 10.0, 1.15 * wu * l / 2.0, 24.0,
                "continuous span, envelope of Table 6.5.2: M+ = wu ln^2/14, M- = wu ln^2/10, Vu = 1.15 wu ln/2 (one end continuous, l/24). $conditionsText")
            else Analysis(wu * l * l / 8.0, 0.0, wu * l / 2.0, 20.0,
                "single span, M+ = wu l^2/8, no support moment: Table 6.5.2 is refused for this member because " + tableRefusals.joinToString("; ") + ". $conditionsText")
        }

        val maxSpacing = min(SbcSolidSlab.maxSpacingOneWay(h), SbcSolidSlab.crackSpacingLimit(fy, cover))
        val pos = SBCSlabCommon.designStrip("Positive strip", "الشريط الموجب", mPos, fc, fy, h, cover, maxSpacing)
        val neg = if (mNeg > 0.0) SBCSlabCommon.designStrip("Support (top) strip", "شريط الركيزة (أعلى)", mNeg, fc, fy, h, cover, maxSpacing) else null

        val failures = mutableListOf<Warn>()
        val warnings = mutableListOf<Warn>()
        // The refused table is said out loud, and it is a warning and not a silent fallback: the reader has to learn
        // that the number in front of them is the single-span one and why the coefficients were not entitled to be used.
        if (basis == Basis.ONE_WAY_PAGE && slab.endCondition != EdgeCondition.SIMPLY_SUPPORTED && slab.endCondition != EdgeCondition.FIXED && tableRefusals.isNotEmpty()) {
            warn(warnings,
                "جدول 6.5.2 مرفوض لهذا العنصر: " + tableRefusals.joinToString("؛ ") + " (SBC 304 6.5.1): التحليل معتمد على بحر واحد M+ = wu l^2/8",
                "Table 6.5.2 is refused for this member: " + tableRefusals.joinToString("; ") + " (SBC 304 6.5.1). The analysis is the single-span one, M+ = wu l^2/8, with no support moment")
        }
        if (!pos.ok) failures.add(pos.failure ?: Warn("الشريط الموجب لم ينجح", "Positive strip failed"))
        if (neg != null && !neg.ok) failures.add(neg.failure ?: Warn("شريط الركيزة لم ينجح", "Support strip failed"))

        val dShear = min(pos.d, neg?.d ?: pos.d)
        val phiVc = SbcSolidSlab.phiVc(fc, dShear)
        val vu = max(vFace - wu * dShear / 1000.0, 0.0)
        val shearFail = vu > phiVc + 1e-9
        if (shearFail) warn(failures,
            "القص: Vu ${f(vu)} kN/m على مسافة d من وجه الركيزة يتجاوز phi Vc ${f(phiVc)} kN/m (22.5.6.1، جدول 21.2.1): زِد السمك",
            "Shear: Vu ${f(vu)} kN/m at d from the support face exceeds phi Vc ${f(phiVc)} kN/m (22.5.6.1, Table 21.2.1): increase the thickness")

        val asSec = SbcSolidSlab.asMin(fy, h)
        val sec = SBCSlabCommon.distribution(asSec, min(4.0 * h, 300.0))

        // SBC 304-CR-18 7.3.1.1.1 multiplies the table's expression by (0.4 + fy/700) (inside SBCSlabCommon.hMin);
        // ECP 203-2025 Table 4-10 note ب divides its Ln/t values by the same factor. Both meet at fy 420, where
        // the factor is 1.00, so a test at 420 cannot tell the two operations apart.
        val hMin = SBCSlabCommon.hMin(spanMm, denom, fy)
        val serviceOk = h >= hMin
        val deflNote = com.civileg.app.domain.calculations.base.DeflectionNote.thickness(
            DesignCode.SBC, false, h, hMin, "Table 7.3.1.1 l/${f(denom, 0)} x (0.4 + fy/700)", "SBCOneWaySlab.design")
        if (!serviceOk) warn(warnings, deflNote.textAr, deflNote.text)
        val applicability = com.civileg.app.domain.calculations.base.DeflectionNote.sbcApplicabilityUnconfirmed("SBCOneWaySlab.design")
        warn(warnings, applicability.textAr, applicability.text)
        SBCSlabCommon.selfWeightWarning(dead, h)?.let { warnings.add(it) }

        val topLen = neg?.let { spanMm / 3.0 + SBCSlabCommon.developmentLength(fc, fy, it.bar, cover, it.spacing, true, h) } ?: 0.0
        val notes = buildList {
            add("SBC 304 one-way slab strip, 1 m wide, all values from the entered inputs (no default geometry)")
            add(ld.text)
            add("Analysis, $condText")
            add(basisText)
            add("Mu+ = ${f(mPos, 2)} kN.m/m" + (if (neg != null) ", Mu- = ${f(mNeg, 2)} kN.m/m" else "") + ", Vu at the face = ${f(vFace, 1)} kN/m, at d = ${f(vu, 1)} kN/m")
            add("Positive strip: Ø${f(pos.bar, 0)}@${f(pos.spacing, 0)} mm, d = ${f(pos.d, 1)} mm, phi = ${f(pos.phi, 3)}, net tensile strain ${f(pos.epsT, 4)}; As,min ${f(SbcSolidSlab.asMin(fy, h), 0)} mm2/m (Table 7.6.1.1)")
            if (neg != null) add("Support strip (top): Ø${f(neg.bar, 0)}@${f(neg.spacing, 0)} mm, As,req ${f(neg.asReq, 0)} mm2/m, extends l/3 into the span plus ld, an app rule that exceeds SBC 304 7.7.3.8.4 (one-third of the support bars embedded beyond the point of inflection at least the greatest of d, 12db and ln/16), bar length ${f(topLen, 0)} mm")
            add("Bar spacing at most min(3h, 450) (7.7.2.3) and the Table 24.3.2 crack-control limit with fs = 2/3 fy: ${f(maxSpacing, 0)} mm")
            add("Secondary steel As,min ${f(asSec, 0)} mm2/m, Ø${f(sec.first, 0)}@${f(sec.second, 0)} mm, spacing at most min(4h, 300) (24.4.3.2, 24.4.3.3)")
            add("Cover ${f(cover, 0)} mm. f'c = ${f(fc, 1)} MPa is the cylinder strength as entered; hot-climate multipliers are not applied (no SBC clause located)")
            add("Deflection: Table 7.3.1.1 minimum h = ${f(hMin, 0)} mm (l/${f(denom, 0)} x (0.4 + fy/700)), provided ${f(h, 0)} mm")
        }

        val flexure = SBCSlabCommon.flexureResult(pos, phiVc, vu, hMin, serviceOk, false, failures, warnings, notes, sec, asSec)
        return AdvancedSlabResult(
            slabType = slab,
            flexureResult = flexure,
            shearCheck = SBCSlabCommon.shearResult(vu, phiVc, dShear, shearFail),
            deflectionCheck = SBCSlabCommon.deflectionResult(deflNote, h, hMin),
            punchingShearCheck = null,
            reinforcementLayout = ReinforcementLayout(
                topBars = if (neg != null) SBCSlabCommon.bars(neg.bar, neg.spacing, BarDirection.SHORT, topLen, widthMm) else BarLayout(0.0, 0.0, BarDirection.SHORT, 0.0, 0),
                bottomBars = SBCSlabCommon.bars(pos.bar, pos.spacing, BarDirection.SHORT, spanMm, widthMm),
                distributionBars = SBCSlabCommon.bars(sec.first, sec.second, BarDirection.LONG, widthMm, spanMm),
                additionalBars = emptyList()
            ),
            concreteVolume = slab.span * slab.width * h / 1000.0,
            formworkArea = slab.span * slab.width,
            inventoryAnalysis = null,
            postTensionCalculations = null,
            warnings = flexure.warnings,
            warningsEn = flexure.warningsEn,
            codeNotes = notes
        )
    }

    private data class Analysis(val mPos: Double, val mNeg: Double, val v: Double, val denom: Double, val text: String)
}
