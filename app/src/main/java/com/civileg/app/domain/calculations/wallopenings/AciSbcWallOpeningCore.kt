package com.civileg.app.domain.calculations.wallopenings

import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.calculations.Warn
import com.civileg.app.domain.calculations.warn
import com.civileg.app.domain.calculations.base.WallOpeningDesign
import com.civileg.app.domain.calculations.exposure.CoverOutcome
import com.civileg.app.domain.calculations.exposure.WallCoverRule
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Shared ACI 318M / SBC 304 engine for a wall opening lintel.
 *
 * The two codes print the same clause numbering (SBC 304-CR is adopted from
 * ACI 318 with amendments); the one amendment that changes a number used
 * here is the lintel shear equation, selected per lane by [Lane.sbcShear].
 *
 * Every equation cites its clause or table number together with the code it comes
 * from (ACI 318M metric, or SBC 304). [Lane] holds those strings, so a
 * message never carries the same number twice:
 *  - phi = 0.90 flexure (tension-controlled), 0.75 shear: Table 21.2.1 ..... ACI / SBC
 *  - Tension-controlled boundary et >= ety + 0.003: Table 21.2.2;
 *    ety = fy/Es (21.2.2.1); Es = 200,000 MPa (20.2.2.2) ................. ACI / SBC
 *  - Stress block 0.85fc': 22.2.2.4.1; beta1: Table 22.2.2.4.3 ........... ACI / SBC
 *  - As,min beam: 9.6.1.2 ............................................... ACI / SBC
 *  - Shear critical section at d from support face: 9.4.3.2 ............. ACI / SBC
 *  - Vc (ACI): 0.17*lambda*sqrt(fc')*bw*d, 22.5.5.1 .................... ACI
 *  - Vc (SBC): detailed Table 22.5.5.1, least of rows (a)-(c) ........... SBC
 *    (SBC 22.5.5.1, prints the check form "Vu <= phi(Vc + 0.66*sqrt(fc')*bw*d)"
 *     and does NOT print the 0.17 equation; the 0.17 form is never used on the SBC lane.)
 *  - Vs = Av*fyt*d/s: 22.5.10.5.3 ...................................... ACI / SBC
 *  - Av,min/s: Table 9.6.3.3 ........................................... ACI / SBC
 *  - Stirrup max spacing: Table 9.7.6.2.2 .............................. ACI / SBC
 *  - Deep-beam screen (clear span <= 4h): 9.9.1.1 ...................... ACI / SBC
 *  - Deep beams by strut-and-tie (Chapter 23): 9.9.1.3 ................. ACI / SBC
 *  - Deep-beam dimensional limit Vu <= phi*0.83*sqrt(fc')*bw*d: 9.9.2.1  ACI / SBC
 *  - Deep-beam distributed reinforcement 0.0025 each way: 9.9.3.1 ...... ACI / SBC
 *  - Deep-beam spacing <= min(d/5, 300): 9.9.4.3 ....................... ACI / SBC
 *  - Opening trim bars: drawn on the sheet as a detailing note only. The print does carry an opening
 *    rule, at clause 6-5-3-7, and that clause is titled for concrete walls deemed unreinforced: each
 *    side of the opening takes half the steel the opening interrupts in that direction, and those
 *    walls hold 0.30 per cent mild or 0.20 per cent high-grade each way. This page designs a
 *    reinforced wall whose mesh comes from the table its steps cite, so the rule is scoped to a wall
 *    it does not design: no trim check, no clause number and no verdict are carried here.
 *  - Two layers required for walls thicker than 250 mm: 11.7.2.3 ....... ACI / SBC
 *  - Wall minimum ratios: Table 11.6.1 (condition: 11.6.1) ............. ACI / SBC
 *  - Wall bar spacing <= min(3h, 450): 11.7.2.1 / 11.7.3.1 ............. ACI / SBC
 *  - lambda = 1.0 normalweight: Table 19.2.4.2 ......................... ACI / SBC
 *
 * Analysis model (NOT a code provision, stated to the user in codeNotes):
 * the lintel is the wall strip above the opening, simply supported on the
 * wall piers, span L = min(pier center-to-center, clear span + d), uniform
 * factored load w (kN/m) whose factored basis the user confirms on screen.
 *
 * fc' note: the strength input is treated as the cylinder strength fc'
 * directly. No cube-to-cylinder conversion is applied on these lanes.
 *
 * Deleted unsourced legacy rules (no code basis, removed not repaired):
 * allowable-stress factors 0.40/0.42 of fcu, sill steel = 0.6 x header steel,
 * the 1.6 stress-concentration factor, "0.25% of lost concrete area" rules,
 * and the fixed t-60/t-50 effective depths.
 *
 * Verdict is tri-state (WallOpeningDesign.Status): PASS only when every
 * flexure/shear check passes and the user confirmed the factored load basis;
 * FAIL for a real failed check (it outranks any other description of the result);
 * the third state covers the deep-beam strut-and-tie case and an unconfirmed load.
 */
internal class AciSbcWallOpeningCore(private val lane: Lane) {

    internal data class Lane(
        val codeName: String,
        /** true = SBC lane: Vc from Table 22.5.5.1; false = ACI lane: 0.17 equation. */
        val sbcShear: Boolean,
        val pPhi: String,               // Table 21.2.1
        val pTensionControlled: String, // Table 21.2.2
        val pEs: String,                // 20.2.2.2
        val pStressBlock: String,       // 22.2.2.4.1
        val pBeta1: String,             // Table 22.2.2.4.3
        val pAsMin: String,             // 9.6.1.2
        val pShearSection: String,      // 9.4.3.2
        val pVc: String,                // 22.5.5.1 / Table 22.5.5.1
        val pVs: String,                // 22.5.10.5.3
        val pAvMin: String,             // Table 9.6.3.3
        val pSmax: String,              // Table 9.7.6.2.2
        val pDeepScreen: String,        // 9.9.1.1
        val pDeepLimit: String,         // 9.9.2.1
        val pDeepReinf: String,         // 9.9.3.1
        val pDeepSpacing: String,       // 9.9.4.3
        val pTwoLayers: String,         // 11.7.2.3
        val pWallMin: String,           // Table 11.6.1
        val pWallSpacing: String,       // 11.7.2.1 / 11.7.3.1
        val pLambda: String             // Table 19.2.4.2
    )

    companion object {
        private const val PHI_FLEX = 0.90    // Table 21.2.1, tension-controlled
        private const val PHI_SHEAR = 0.75   // Table 21.2.1
        private const val ES_MPA = 200_000.0 // 20.2.2.2
        private const val LAMBDA = 1.0       // Table 19.2.4.2, normalweight
        private val BAR_DIAS = doubleArrayOf(12.0, 14.0, 16.0, 18.0, 20.0, 22.0, 25.0)
        private val STIRRUP_DIAS = doubleArrayOf(8.0, 10.0, 12.0)
        private const val MAX_BARS_ONE_LAYER = 4           // detailing choice, not a code rule
        private const val MIN_PRACTICAL_STIRRUP_S = 100.0  // detailing choice, not a code rule

        private fun area(dia: Double) = PI * dia * dia / 4.0

        /** beta1 per Table 22.2.2.4.3 (ACI / SBC). */
        internal fun beta1(fc: Double): Double = when {
            fc <= 28.0 -> 0.85
            fc >= 55.0 -> 0.65
            else -> 0.85 - 0.05 * (fc - 28.0) / 7.0
        }

        private val EMPTY = WallOpeningDesign.ReinforcementResult(0.0, 0, 0.0, 0.0, 0.0, true)
    }

    private data class Trial(
        val stirrupDia: Double,
        val barDia: Double,
        val d: Double,
        val spanMm: Double,             // analysis-model span L
        val mu: Double,                 // kN.m
        val asReq: Double,
        val asDesign: Double,
        val bars: WallOpeningDesign.ReinforcementResult,
        val vuKn: Double,
        val vcN: Double,
        val stirrupLegs: Int,
        val stirrupS: Double,
        val vsProvN: Double,
        val phiVnN: Double,
        val phiMnKNm: Double,
        val ok: Boolean,
        val notes: List<Warn>
    )

    fun design(inputs: WallOpeningDesign.Inputs): WallOpeningDesign.Result {
        InputGuard.notNull("inputs", inputs)
        InputGuard.positive("wallHeightMm", inputs.wallHeightMm)
        InputGuard.positive("wallThicknessMm", inputs.wallThicknessMm)
        InputGuard.positive("openingWidthMm", inputs.openingWidthMm)
        InputGuard.positive("openingHeightMm", inputs.openingHeightMm)
        InputGuard.nonNegative("openingFromBaseMm", inputs.openingFromBaseMm)
        InputGuard.positive("wallLengthMm", inputs.wallLengthMm)
        InputGuard.positive("fcu", inputs.fcu)   // treated as fc' (cylinder) on this lane; see codeNotes
        InputGuard.positive("fy", inputs.fy)
        InputGuard.nonNegative("loadAboveOpeningKNm", inputs.loadAboveOpeningKNm)
        InputGuard.nonNegative("coverMm", inputs.coverMm)
        InputGuard.require(
            inputs.openingWidthMm < inputs.wallLengthMm,
            "Opening width must be less than wall length / يجب أن يكون عرض الفتحة أقل من طول الحائط"
        )
        InputGuard.require(
            inputs.openingFromBaseMm + inputs.openingHeightMm < inputs.wallHeightMm,
            "Opening must fit within wall height / يجب أن تقع الفتحة بالكامل داخل ارتفاع الحائط"
        )
        val offset = inputs.openingOffsetFromLeftMm
            ?: ((inputs.wallLengthMm - inputs.openingWidthMm) / 2.0)
        InputGuard.require(
            offset >= 0.0 && offset + inputs.openingWidthMm <= inputs.wallLengthMm,
            "Opening must fit within wall length / يجب أن تقع الفتحة داخل طول الحائط"
        )

        val warnList = mutableListOf<Warn>()
        val steps = mutableListOf<String>()
        val codeNotes = mutableListOf<String>()

        val b = inputs.wallThicknessMm
        val fc = inputs.fcu   // cylinder strength fc' for this lane
        val fy = inputs.fy
        val cover = inputs.coverMm
        val clear = inputs.openingWidthMm
        val w = inputs.loadAboveOpeningKNm
        val h = inputs.wallHeightMm - inputs.openingFromBaseMm - inputs.openingHeightMm
        val pierLeft = offset
        val pierRight = inputs.wallLengthMm - offset - clear
        val cToC = clear + pierLeft / 2.0 + pierRight / 2.0
        steps.add("Lintel: strip of wall above the opening, h = ${fmt(inputs.wallHeightMm)} - ${fmt(inputs.openingFromBaseMm)} - ${fmt(inputs.openingHeightMm)} = ${fmt(h)} mm, bw = wall thickness = ${fmt(b)} mm")
        steps.add("Clear span Ln = opening width = ${fmt(clear)} mm; piers ${fmt(pierLeft)} / ${fmt(pierRight)} mm; factored load w = ${fmt1(w)} kN/m")

        // Deep-beam screen: 9.9.1.1(a), clear span <= 4h.
        val deep = clear <= 4.0 * h

        // ── trial loop (BEAM mode only): pick stirrup + bottom bar diameter ──
        var chosen: Trial? = null
        var firstOk: Trial? = null
        var firstFailing: Trial? = null
        var last: Trial? = null
        if (!deep) {
            loop@ for (sd in STIRRUP_DIAS) {
                for (bd in BAR_DIAS) {
                    val tr = evaluate(sd, bd, h, b, fc, fy, cover, w, clear, cToC)
                    last = tr
                    if (tr.d <= 0.0) continue
                    if (tr.ok) {
                        if (firstOk == null) firstOk = tr
                        if (tr.bars.numberOfBars <= MAX_BARS_ONE_LAYER && tr.stirrupS >= MIN_PRACTICAL_STIRRUP_S) {
                            chosen = tr
                            break@loop
                        }
                    } else if (firstFailing == null) firstFailing = tr
                }
            }
        }
        val tr = chosen ?: firstOk ?: firstFailing ?: last
        // Effective depth for the deep-beam checks uses the smallest stirrup/bar trial.
        val d = tr?.d ?: (h - cover - STIRRUP_DIAS[0] - BAR_DIAS[0] / 2.0)
        // The depth the smallest bars could form. It is the one the refusal quotes, because a trial's depth depends on
        // which bars the loop happened to try, and on a refused section the number that matters is the one that proves
        // no arrangement fits.
        val dSmallest = h - cover - STIRRUP_DIAS[0] - BAR_DIAS[0] / 2.0
        val noSection = dSmallest <= 0.0

        val status: WallOpeningDesign.Status
        var util = 0.0
        if (noSection) {
            // The refusal names every input that formed the depth and the depth itself, in both languages: the reader
            // has the numbers in front of them rather than a verdict with nothing to act on. It is the same sentence
            // the ECP lane prints for the same case.
            warn(warnList,
                "ارتفاع العتب فوق الفتحة h = ${fmt(h)} مم لا يكفي الغطاء والكانة والسيخ: بالغطاء ${fmt(cover)} مم وأصغر كانة Φ${STIRRUP_DIAS[0].toInt()} وأصغر سيخ Φ${BAR_DIAS[0].toInt()} يكون العمق الفعال d = h − الغطاء − قطر الكانة − نصف قطر السيخ = ${fmt(dSmallest)} مم، وهو ليس موجباً. ارفع الفتحة أو زد ارتفاع الحائط؛ ولا يُعرض تصميم للعتب.",
                "Lintel depth above the opening h = ${fmt(h)} mm does not fit the cover, the stirrup and the bars: with cover ${fmt(cover)} mm, the smallest stirrup Φ${STIRRUP_DIAS[0].toInt()} and the smallest bar Φ${BAR_DIAS[0].toInt()}, the effective depth is d = h - cover - stirrup diameter - half the bar diameter = ${fmt(dSmallest)} mm, which is not positive. Raise the opening or increase the wall height; no lintel design is reported.")
            status = WallOpeningDesign.Status.FAIL
        } else if (deep) {
            // STRUT_AND_TIE mode: 9.9.1.3 sends deep beams to Chapter 23, not implemented here.
            val vuKn = w * clear / 2000.0   // reaction at the pier face, analysis model
            val limitN = PHI_SHEAR * 0.83 * sqrt(fc) * b * d
            steps.add("Deep-beam screen (${lane.pDeepScreen}): Ln = ${fmt(clear)} mm <= 4h = ${fmt(4.0 * h)} mm -> deep beam")
            steps.add("Dimensional limit (${lane.pDeepLimit}): Vu = ${fmt1(vuKn)} kN <= phi*0.83*sqrt(fc')*bw*d = ${fmt1(limitN / 1000.0)} kN (phi = 0.75, ${lane.pPhi})")
            status = if (vuKn * 1000.0 > limitN) {
                val vuMsg = "Vu = ${fmt1(vuKn)} kN exceeds phi*0.83*sqrt(fc')*bw*d = ${fmt1(limitN / 1000.0)} kN (${lane.pDeepLimit}): increase wall thickness, lintel depth or fc'."
                val vuMsgAr = "Vu = ${fmt1(vuKn)} ك.ن يتجاوز phi*0.83*sqrt(fc')*bw*d = ${fmt1(limitN / 1000.0)} ك.ن (${lane.pDeepLimit}): زد سمك الحائط أو ارتفاع العتب أو fc'."
                warnList.add(0, Warn(vuMsgAr, vuMsg))
                WallOpeningDesign.Status.FAIL
            } else {
                WallOpeningDesign.Status.NOT_ASSESSED
            }
            val deepMsg = "Lintel is a deep beam (${lane.pDeepScreen}): design by strut-and-tie per 9.9.1.3 / Chapter 23 is required and is not implemented here. The 9.9.2.1 dimensional check still applies and can FAIL."
            val deepMsgAr = "العتب كمرة عميقة (${lane.pDeepScreen}): التصميم بطريقة strut-and-tie وفق 9.9.1.3 / الفصل 23 مطلوب وغير منفَّذ هنا. تحقق الأبعاد 9.9.2.1 يبقى سارياً ويمكن أن يفشل."
            warnList.add(if (status == WallOpeningDesign.Status.FAIL) 1 else 0, Warn(deepMsgAr, deepMsg))
            util = if (limitN > 0.0) vuKn * 1000.0 / limitN else Double.POSITIVE_INFINITY
        } else {
            tr!!
            steps.add("Analysis model (not a code provision): simply supported span L = min(c/c piers = ${fmt1(cToC)}, Ln + d = ${fmt1(clear + d)}) = ${fmt1(tr.spanMm)} mm; Mu = w*L^2/8 = ${fmt1(w)} x ${"%.2f".format(tr.spanMm / 1000.0)}^2/8 = ${"%.2f".format(tr.mu)} kN.m")
            steps.add("d = ${fmt(h)} - ${fmt(cover)} - ${fmt(tr.stirrupDia)} - ${fmt(tr.barDia)}/2 = ${fmt1(tr.d)} mm")
            steps.add("Bottom bars: ${tr.bars.numberOfBars}T${tr.barDia.toInt()} = ${fmt1(tr.bars.areaProvidedMm2)} mm2 (required ${fmt1(tr.asDesign)} mm2 incl. As,min ${lane.pAsMin})")
            steps.add("Shear at the support face (9.4.3.1; the 9.4.3.2 d-section is not taken, see the note): Vu = ${fmt1(tr.vuKn)} kN; Vc = ${fmt1(tr.vcN / 1000.0)} kN (${lane.pVc}); stirrups T${tr.stirrupDia.toInt()} x ${tr.stirrupLegs} legs @ ${fmt(tr.stirrupS)} mm (Vs = ${fmt1(tr.vsProvN / 1000.0)} kN, ${lane.pVs}; Av,min ${lane.pAvMin}; s,max ${lane.pSmax}) -> phi*Vn = ${fmt1(tr.phiVnN / 1000.0)} kN")
            tr.notes.forEach { warnList += it }
            var st = if (tr.ok) WallOpeningDesign.Status.PASS else WallOpeningDesign.Status.FAIL
            if (st == WallOpeningDesign.Status.PASS && !inputs.loadBasisConfirmed) {
                st = WallOpeningDesign.Status.NOT_ASSESSED
                warn(warnList,
                    "التحققات الإنشائية ناجحة، لكن الحكم بالأمان موقوف: أكّد أن الحمل المُدخل حمل خطي نهائي (ultimate) شاملاً الوزن الذاتي.",
                    "Structural checks pass, but the safety verdict is suspended: confirm that the entered load is the factored (ultimate) linear load including self-weight.")
            }
            status = st
            // Utilization is demand against capacity, and only that. The bar-area term that stood here compared
            // the required area with the provided one - and the app picks the smallest bar that meets the required
            // area, so that ratio is 1.0 by construction on every passing design. It printed one hundred per cent on
            // walls with the moment at a third of capacity, which reads as a design at its limit when it is nowhere near.
            util = max(tr.mu / max(tr.phiMnKNm, 1e-9), tr.vuKn * 1000.0 / max(tr.phiVnN, 1e-9))
        }

        // ── wall mesh rows ────────────────────────────────────────────────
        val twoLayers = b > 250.0                       // 11.7.2.3
        val layers = if (twoLayers) 2 else 1
        val vDia = 10.0                                  // detailing choice
        val hDia = 8.0                                   // detailing choice
        val rhoV: Double
        val rhoH: Double
        val meshCap: Double
        val meshRef: String
        if (deep) {
            rhoV = 0.0025; rhoH = 0.0025                // 9.9.3.1
            meshCap = min(d / 5.0, 300.0)               // 9.9.4.3
            meshRef = "${lane.pDeepReinf} / ${lane.pDeepSpacing}"
        } else {
            // Table 11.6.1, the 16 mm-or-smaller rows: this page draws T10 vertical and T8 horizontal, so the bar
            // size is fixed by construction and fy alone picks the row. The selection itself lives in
            // SbcWallMinMesh, shared with the wall page, so the two cannot drift apart.
            val minRow = com.civileg.app.domain.calculations.sbc.SbcWallMinMesh.row(fy, maxOf(vDia, hDia))
            rhoV = minRow.rhoL; rhoH = minRow.rhoT
            meshCap = min(3.0 * b, 450.0)               // 11.7.2.1 / 11.7.3.1
            meshRef = lane.pWallMin
        }
        val asVFace = rhoV * b * 1000.0 / layers
        val asHFace = rhoH * b * 1000.0 / layers
        val vSpacing = min(meshCap, floorTo5(area(vDia) * 1000.0 / asVFace))
        val hSpacing = min(meshCap, floorTo5(area(hDia) * 1000.0 / asHFace))
        steps.add("Wall mesh ($meshRef): vertical ${fmt1(rhoV * 100)}% = ${fmt(asVFace)} mm2/m per face -> T${vDia.toInt()}@${fmt(vSpacing)}; horizontal ${fmt1(rhoH * 100)}% = ${fmt(asHFace)} mm2/m per face -> T${hDia.toInt()}@${fmt(hSpacing)}")

        // ── opening trim bars: a detailing note, not a check ──────────────────────────────────────────
        // The trim rule is printed, at clause 6-5-3-7, and it is scoped to concrete walls deemed
        // unreinforced: half the steel the opening interrupts each side, and 0.30 per cent mild or
        // 0.20 per cent high-grade each way for those walls. This page designs a reinforced wall whose
        // mesh comes from the table its steps cite, so the clause does not reach it. (6-2-5-10 is the
        // flat-slab openings clause: it governs position and moment redistribution, not trim bars.)
        // The bars stay because the drawing shows what a detailer draws; nothing here checks them,
        // nothing is required of them, and no verdict depends on them.
        val trimBars = 2
        val trim = WallOpeningDesign.ReinforcementResult(
            barDiameterMm = 16.0,
            numberOfBars = trimBars,
            spacingMm = 0.0,
            areaProvidedMm2 = trimBars * area(16.0),
            areaRequiredMm2 = 0.0,          // no clause requires a bar here, so no required area is claimed
            isSafe = true
        )
        codeNotes.add("Opening trim: ${trimBars}T16 each side are drawn on the sheet as a detailing note. No clause checked them and no verdict depends on them.")

        codeNotes.add("${lane.codeName}: the strength input on this screen is the cylinder strength fc' (MPa); no cube-to-cylinder conversion is applied on this lane.")
        codeNotes.add("Analysis model (not a code provision): simply supported lintel strip over the opening, span L = min(pier c/c, Ln + d), uniform factored load; the user confirms the factored load basis on screen.")
        codeNotes.add("lambda = 1.0 (normalweight concrete), ${lane.pLambda}. phi = 0.90 flexure / 0.75 shear, ${lane.pPhi}.")
        if (lane.sbcShear) {
            codeNotes.add("SBC 22.5.5.1 as printed: \"Vu <= phi(Vc + 0.66*sqrt(fc')*bw*d)\"; the 0.17*sqrt(fc') equation is not printed in SBC 304 and is not used. Vc here is computed by the detailed Table 22.5.5.1, least of rows (a)-(c).")
        }
        if (!deep) {
            codeNotes.add("Wall mesh minima from ${lane.pWallMin}, whose condition (in-plane Vu <= 0.5*phi*Vc, clause 11.6.1) is not computed here; the ratios shown are the table minimums.")
        }
        codeNotes.add("Detailing choices, not code requirements: stirrup legs = 2, bar/mesh diameters (T8-T25, mesh T10/T8), up to $MAX_BARS_ONE_LAYER bottom bars in one layer, stirrup spacing not under ${fmt(MIN_PRACTICAL_STIRRUP_S)} mm.")
        codeNotes.add("No sill formula exists in ${lane.codeName} for this configuration; the sill row is omitted rather than invented.")

        val designed = !deep && !noSection && tr != null
        // The section's shear ceiling, for the banner: how close the section is to needing to be enlarged. Deep
        // lintels: 9.9.2.1 caps Vn at 0.83 sqrt(f'c) bw d. Ordinary: 22.5.1.2 caps Vs at 0.66 sqrt(f'c) bw d, so the
        // ceiling is phi (Vc + 0.66 sqrt(f'c) b d). Neither is the designed phi Vn, which follows the demand.
        val shearCeilingMpa = tr?.let { t ->
            if (deep) PHI_SHEAR * 0.83 * sqrt(fc)
            else PHI_SHEAR * (t.vcN + 0.66 * sqrt(fc) * b * d) / (b * d)
        } ?: Double.NaN
        val detail = WallOpeningDesign.LintelDetail(
            depthMm = h,
            // The depth as computed, not clamped: on a refused section it is the number that could not be formed, and
            // a zero here printed as a plausible depth beside a design that was never produced. On a refused section it
            // is the smallest bars' depth, the same figure the refusal quotes, so the row and its reason agree; a trial's
            // depth there would be an artefact of which bars the loop tried first.
            effectiveDepthMm = if (noSection) dSmallest else d,
            spanMm = tr?.spanMm ?: 0.0,
            clearSpanMm = clear,
            spanToDepth = if (d > 0.0 && tr != null) tr.spanMm / d else 0.0,
            mode = if (noSection) "NO_SECTION" else if (deep) "STRUT_AND_TIE" else "BEAM",
            designMomentKNm = tr?.mu ?: 0.0,
            designShearKN = tr?.vuKn ?: (w * clear / 2000.0),
            shearStressMpa = if (d > 0.0) (tr?.vuKn ?: (w * clear / 2000.0)) * 1000.0 / (b * d) else 0.0,
            shearStressLimitMpa = if (d > 0.0) {
                if (deep) PHI_SHEAR * 0.83 * sqrt(fc) else (tr?.phiVnN ?: 0.0) / (b * d)
            } else 0.0,
            stirrupDiaMm = if (designed) tr!!.stirrupDia else 0.0,
            stirrupLegs = if (designed) tr!!.stirrupLegs else 0,
            stirrupSpacingMm = if (designed) tr!!.stirrupS else 0.0,
            verticalMeshDiaMm = vDia,
            verticalMeshSpacingMm = vSpacing,
            horizontalMeshDiaMm = hDia,
            horizontalMeshSpacingMm = hSpacing,
            openingOffsetLeftMm = offset,
            coverMm = cover,
            utilization = util,
            flexureCapacityKNm = tr?.phiMnKNm ?: Double.NaN,
            shearCeilingMpa = shearCeilingMpa
        )

        // ── concrete cover: the minimum the printed table gives this member ────────────────────────────────
        // The page takes the cover as an input. This is the check that the input is a cover the code allows, and
        // the minimum is read from the table's own rows (WallCoverRule), never from a number carried here. A cover
        // below it is a FAIL and not a warning: a warning on a sheet reads as advice, and the detail as drawn does
        // not meet the code. An exposure the engineer has not entered refuses the check with that reason, because
        // the mildest row is a fabricated default.
        val largestBarMm = maxOf(vDia, hDia, tr?.barDia ?: 0.0)
        val coverRead = inputs.exposure?.let { WallCoverRule.cover(it, largestBarMm) }
        val finalStatus: WallOpeningDesign.Status = when {
            status == WallOpeningDesign.Status.FAIL -> status
            coverRead == null -> {
                warn(warnList,
                    "لم يُحدد تعرض سطح الحائط، فلا يمكن قراءة الحد الأدنى للغطاء من جدول \u200e20.6.1.3.1\u200e. اختر التعرض: داخلي، أو معرض للجو، أو ملامس للتربة، أو مصبوب على التربة.",
                    "The wall's surface exposure was not entered, so no minimum cover can be read from Table 20.6.1.3.1. Select the exposure: interior, exposed to weather, in contact with ground, or cast against ground.")
                WallOpeningDesign.Status.NOT_ASSESSED
            }
            coverRead is CoverOutcome.Refused -> {
                warn(warnList, coverRead.reasonAr, coverRead.reasonEn)
                WallOpeningDesign.Status.NOT_ASSESSED
            }
            coverRead is CoverOutcome.Cover && cover + 1e-9 < coverRead.mm -> {
                warn(warnList,
                    "الغطاء المدخل ${fmt(cover)} مم أقل من الحد الأدنى ${fmt(coverRead.mm)} مم (جدول \u200e20.6.1.3.1\u200e، ${coverRead.governingRow}).",
                    "The entered cover ${fmt(cover)} mm is below the minimum ${fmt(coverRead.mm)} mm (Table 20.6.1.3.1, ${coverRead.governingRow}).")
                WallOpeningDesign.Status.FAIL
            }
            coverRead is CoverOutcome.Cover -> {
                codeNotes.add("الغطاء ${fmt(cover)} مم لا يقل عن الحد الأدنى ${fmt(coverRead.mm)} مم (جدول \u200e20.6.1.3.1\u200e، ${coverRead.governingRow}).")
                codeNotes.add("Cover ${fmt(cover)} mm is not less than the minimum ${fmt(coverRead.mm)} mm (Table 20.6.1.3.1, ${coverRead.governingRow}).")
                status
            }
            else -> status
        }

        val vRes = WallOpeningDesign.ReinforcementResult(
            barDiameterMm = vDia,
            numberOfBars = ceil(1000.0 / vSpacing).toInt(),
            spacingMm = vSpacing,
            areaProvidedMm2 = area(vDia) * 1000.0 / vSpacing,
            areaRequiredMm2 = asVFace,
            isSafe = area(vDia) * 1000.0 / vSpacing >= asVFace
        )

        return WallOpeningDesign.Result(
            openingReinforcement = trim,
            headerBeamReinforcement = if (designed) tr!!.bars else EMPTY,
            sillReinforcement = EMPTY,
            verticalReinforcementEachSide = vRes,
            maxStressMpa = 0.0,
            status = finalStatus,
            warnings = warnList.map { it.display },
            warningsEn = warnList.map { it.en },
            codeNotes = codeNotes,
            calculationSteps = steps,
            // The English twin, set from the same list rather than left null: the report reads
            // calculationStepsEn.ifEmpty { calculationSteps }, so a null twin leaves the card and the sheet fed by
            // different fields, and the day these steps are written in Arabic the English PDF would get Arabic.
            calculationStepsEn = steps,
            lintel = detail
        )
    }

    private fun evaluate(
        sd: Double, bd: Double, h: Double, b: Double, fc: Double, fy: Double, cover: Double,
        w: Double, clear: Double, cToC: Double
    ): Trial {
        val d = h - cover - sd - bd / 2.0
        val notes = mutableListOf<Warn>()
        if (d <= 0.0) {
            return Trial(sd, bd, d, 0.0, 0.0, 0.0, 0.0, EMPTY, 0.0, 0.0, 0, 0.0, 0.0, 0.0, 0.0, false, notes)
        }
        val l = min(cToC, clear + d)                    // analysis-model span
        val lM = l / 1000.0
        val lnM = clear / 1000.0
        val mu = w * lM * lM / 8.0                      // kN.m
        val muN = mu * 1e6

        // ── flexure: rectangular stress block (22.2.2.4.1), phi = 0.90 (Table 21.2.1) ──
        var ok = true
        val disc = d * d - 2.0 * (muN / PHI_FLEX) / (0.85 * fc * b)
        val asReq: Double
        if (disc <= 0.0) {
            asReq = Double.POSITIVE_INFINITY
            ok = false
            warn(notes,
                "Mu/phi يتجاوز سعة كتلة الضغط للقطاع (${lane.pStressBlock}): زد ارتفاع العتب أو سمك الحائط أو fc'.",
                "Mu/phi exceeds the compression-block capacity of the section (${lane.pStressBlock}): increase lintel depth, wall thickness or fc'.")
        } else {
            val a = d - sqrt(disc)
            asReq = 0.85 * fc * b * a / fy
            // tension-controlled boundary: et >= ety + 0.003 (Table 21.2.2; ety = fy/Es, 21.2.2.1)
            val c = a / beta1(fc)
            val et = 0.003 * (d - c) / c
            val boundary = fy / ES_MPA + 0.003
            if (et < boundary) {
                ok = false
                warn(notes,
                    "القطاع ليس محكوماً بالشد (et = ${"%.4f".format(et)} < ${"%.4f".format(boundary)}، ${lane.pTensionControlled}): لا يصح phi = 0.90؛ زد ارتفاع العتب.",
                    "Section is not tension-controlled (et = ${"%.4f".format(et)} < ${"%.4f".format(boundary)}, ${lane.pTensionControlled}): phi = 0.90 is not valid; increase lintel depth.")
            }
        }
        val asMin = max(0.25 * sqrt(fc) / fy, 1.4 / fy) * b * d     // 9.6.1.2
        val asDesign = if (asReq.isInfinite()) asMin else max(asReq, asMin)
        val barArea = area(bd)
        val n = max(2, ceil(asDesign / barArea).toInt())
        val provided = n * barArea
        val bars = WallOpeningDesign.ReinforcementResult(
            barDiameterMm = bd,
            numberOfBars = n,
            spacingMm = b / n,
            areaProvidedMm2 = provided,
            areaRequiredMm2 = asDesign,
            isSafe = provided >= asDesign && !asReq.isInfinite()
        )

        // ── shear at the support face ───────────────────────────────────────
        // 9.4.3.1 lets a beam built integrally with its supports take Vu at the face. 9.4.3.2 permits the section at d
        // from the face only where all three of its conditions hold: the support reaction, in the direction of the
        // applied shear, introduces compression into the end region; loads are applied at or near the top surface; and no
        // concentrated load occurs between the face and that section. This page establishes the second and third but has
        // no input for the first, so the permission is not taken and the demand is the one at the face. It used to take
        // d unconditionally.
        val vuKn = w * lnM / 2.0
        val vcN: Double
        if (lane.sbcShear) {
            // Vc: detailed Table 22.5.5.1 (SBC), least of rows (a), (b), (c).
            val rhoW = provided / (b * d)
            val z = (lM - lnM) / 2.0 + d / 1000.0
            val mSec = w * z * (lM - z) / 2.0
            val vdOverM = if (mSec > 0.0) vuKn * (d / 1000.0) / mSec else 0.0
            val termA = (0.16 * LAMBDA * sqrt(fc) + 17.0 * rhoW * vdOverM) * b * d
            val termB = (0.16 * LAMBDA * sqrt(fc) + 17.0 * rhoW) * b * d
            val termC = 0.29 * LAMBDA * sqrt(fc) * b * d
            vcN = min(termA, min(termB, termC))
        } else {
            vcN = 0.17 * LAMBDA * sqrt(fc) * b * d      // 22.5.5.1 (ACI)
        }
        // Yield used for the shear reinforcement, capped at 420 MPa: SBC 304 22.5.3.3 sends the
        // fy and fyt used to calculate Vs to the limits in 20.2.2.4, and Table 20.2.2.4a gives 420 for
        // a deformed bar under Shear - the 550 there is welded wire reinforcement only, and the table has no row for
        // bent bars. The flexural steel above keeps the entered fy; only the Vs and Av,min terms take the cap.
        val fyt = minOf(fy, 420.0)
        val vsReqN = vuKn * 1000.0 / PHI_SHEAR - vcN
        val avPerSReq = if (vsReqN > 0.0) vsReqN / (fyt * d) else 0.0
        val avPerSMin = max(0.062 * sqrt(fc) * b / fyt, 0.35 * b / fyt)   // Table 9.6.3.3
        val avPerS = max(avPerSReq, avPerSMin)
        val legs = 2                                                     // detailing choice
        val sCalc = legs * area(sd) / avPerS
        val sMax = if (vsReqN <= 0.33 * sqrt(fc) * b * d) min(d / 2.0, 600.0) else min(d / 4.0, 300.0) // Table 9.7.6.2.2
        val s = max(floorTo5(min(sCalc, sMax)), 25.0)
        val vsProvN = legs * area(sd) * fyt * d / s                      // 22.5.10.5.3
        val phiVnN = PHI_SHEAR * (vcN + vsProvN)
        if (vuKn * 1000.0 > phiVnN) {
            ok = false
            warn(notes,
                "القص Vu = ${fmt1(vuKn)} ك.ن يتجاوز phi*Vn = ${fmt1(phiVnN / 1000.0)} ك.ن (${lane.pVc} / ${lane.pVs}): زد سمك الحائط أو ارتفاع العتب أو fc'.",
                "Shear Vu = ${fmt1(vuKn)} kN exceeds phi*Vn = ${fmt1(phiVnN / 1000.0)} kN (${lane.pVc} / ${lane.pVs}): increase wall thickness, lintel depth or fc'.")
        }

        val aProv = provided * fy / (0.85 * fc * b)
        val phiMnKNm = PHI_FLEX * provided * fy * (d - aProv / 2.0) / 1e6

        return Trial(sd, bd, d, l, mu, if (asReq.isInfinite()) asMin else asReq, asDesign, bars,
            vuKn, vcN, legs, s, vsProvN, phiVnN, phiMnKNm, ok && bars.isSafe, notes)
    }

    private fun floorTo5(x: Double) = floor(x / 5.0) * 5.0
    private fun fmt(x: Double) = "%.0f".format(x)
    private fun fmt1(x: Double) = "%.1f".format(x)
}
