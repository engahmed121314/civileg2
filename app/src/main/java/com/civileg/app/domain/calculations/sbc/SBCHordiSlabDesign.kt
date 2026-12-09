package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.calculations.Warn

import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.entities.BarBondClass
import com.civileg.app.domain.calculations.base.HordiSlabDesign
import com.civileg.app.domain.calculations.base.HordiDeemedToSatisfy
import com.civileg.app.domain.calculations.base.SbcDeflectionMember
import com.civileg.app.domain.calculations.base.SlabDeflectionNotes
import com.civileg.app.domain.calculations.base.HordiEffectiveDepth
import com.civileg.app.domain.calculations.base.SlabSupportCondition
import com.civileg.app.domain.calculations.base.DeflectionLoadingApplicability
import com.civileg.app.domain.entities.*
import kotlin.math.*

/**
 * تصميم البلاطة الهوردي (أعصاب اتجاه واحد) حسب SBC 304-CR-2018 — تطبيق مستقل وليس fallback لـ ACI
 *
 * المراجع (كل قيمة منسوبة إلى SBC 304-CR-2018 ببندها أو جدولها أو معادلتها؛ الترقيم القديم §6.4/§7.7 كان من إصدار سابق):
 * - البند 9.8 (أنظمة الأعصاب باتجاه واحد): حدود المقطع 9.8.1.1–9.8.1.4، سماكة الغشاء 9.8.2.1.1/9.8.3.1
 * - البند 9.6.1.2: الحد الأدنى لتسليح انحناء الضلع (يُعامل كجسر غير مسبق الإجهاد)
 * - الجدول 9.3.1.1: التحقق المقبول من الترخيم l/h عبر HordiDeemedToSatisfy
 * - البند 22.2: كتلة الإجهاد المكافئة، β1 (الجدول 22.2.2.4.3)، εcu = 0.003 (22.2.2.1)
 * - الجدول 21.2.1: معاملات تخفيض المقاومة φ — لا يوجد في النص معاملات جزئية للمواد (γc/γs)
 * - الجدول 5.3.1: توافقيات الأحمال (1.4D + 1.7L)
 * - الجدول 20.6.1.3.1: الغطاء الخرساني، صف البلاطات والأعصاب والحوائط
 * - البند 24.4.3: تسليح الانكماش والحرارة لغشاء الضغط (عبر 9.8.1.7)
 * - البندان 25.2.1/25.2.2: توزيع الأسياخ داخل عرض الضلع
 */
class SBCHordiSlabDesign : HordiSlabDesign {

    companion object {
        // SBC 304-CR-2018 strength reduction factor (Table 21.2.1(a))
        private const val PHI_FLEXURE = 0.9
        /** Table 21.2.2, other transverse reinforcement: compression-controlled flexure. Used only when the computed strain state is not tension-controlled. */
        private const val PHI_COMPRESSION = 0.65
        /** Table 21.2.2: net tensile strain at and above which the section is tension-controlled. */
        private const val TENSION_CONTROLLED_STRAIN = 0.005
        /** Table 21.2.1(b), shear. */
        private const val PHI_SHEAR = 0.75
        /** 22.5.6.1 coefficient with Nu = 0. */
        private const val SHEAR_COEFF = 0.17
        /** 22.5.3.1 cap on sqrt(f'c), MPa. */
        private const val MAX_SQRT_FC = 8.3
        /** 9.8.1.5: Vc may be taken as 1.1 times the 22.5 value for joist construction. */
        private const val JOIST_SHEAR_FACTOR = 1.1

        // SBC 304 limits
        /** Keeps a number+unit run left-to-right inside an Arabic sentence (Unicode LTR isolate). */
        private fun ltr(s: String) = "\u2066" + s + "\u2069"

        private const val MIN_RIB_WIDTH = 100.0        // mm — SBC 304-CR-2018 9.8.1.2
        private const val MAX_CLEAR_RIB_SPACING = 750.0 // mm — SBC 304-CR-2018 9.8.1.4
        /** Joist row of Table 20.6.1.3.1: slabs, joists, walls, not exposed to
         * weather, Dia 36 and smaller. The engine has no exposure input, so the
         * not-exposed joist value is the reported minimum; weather exposure raises it to
         * 40/50 mm by bar diameter and cast-against-ground to 75 mm (same table). */
        private const val COVER_MIN_JOIST = 20.0        // mm
        private const val EPSILON_CU = 0.003
        private const val ES = 200000.0                 // MPa
    }

    override fun designHordiSlab(
        fcu: Double,
        fy: Double,
        ribWidth: Double,
        ribSpacing: Double,
        totalThickness: Double,
        toppingThickness: Double,
        span: Double,
        designMoment: Double,
        designShear: Double,
        loadCombination: LoadCombination,
        coverMm: Double,
        linkDiaMm: Double,
        mainBarDiaMm: Double,
        barBondClass: BarBondClass,
        supportCondition: SlabSupportCondition,
        loadingApplicability: DeflectionLoadingApplicability
    ): SlabDesignResult {
        // ── InputGuard (ADR-010) — SBC 304-CR-2018 ──
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)
        InputGuard.positive("ribWidth", ribWidth)
        InputGuard.positive("ribSpacing", ribSpacing)
        InputGuard.positive("totalThickness", totalThickness)
        InputGuard.positive("toppingThickness", toppingThickness)
        InputGuard.positive("span", span)
        InputGuard.nonNegative("designMoment", designMoment)
        InputGuard.nonNegative("designShear", designShear)
        InputGuard.notNull("loadCombination", loadCombination)

        val warnList = mutableListOf<Warn>()
        val missingInputWarnings = mutableListOf<String>()
        val codeNotes = mutableListOf<String>()

        // ══════════════════════════════════════════════════════════════════
        // 1. SBC 304-specific checks
        // ══════════════════════════════════════════════════════════════════
        if (ribWidth < MIN_RIB_WIDTH) {
            warnList += Warn("SBC 304-CR-2018 9.8.1.2: عرض الضلع ${ltr("%.0f mm".format(ribWidth))} < ${ltr("%.0f mm".format(MIN_RIB_WIDTH))} (الحد الأدنى)", "SBC 304-CR-2018 9.8.1.2: rib width ${"%.0f mm".format(ribWidth)} < ${"%.0f mm".format(MIN_RIB_WIDTH)} (minimum)")
        }
        // 9.8.1.4: the limit is on the CLEAR spacing between ribs, not the center-to-center pitch.
        val clearRibSpacing = ribSpacing - ribWidth
        if (clearRibSpacing > MAX_CLEAR_RIB_SPACING) {
            warnList += Warn("SBC 304-CR-2018 9.8.1.4: صافي التباعد بين الضلوع ${ltr("%.0f mm".format(clearRibSpacing))} > ${ltr("%.0f mm".format(MAX_CLEAR_RIB_SPACING))} (الحد الأقصى) — المقطع خارج حدود 9.8.1 ويُعامل كبلاطات وجسور وفق 9.8.1.8", "SBC 304-CR-2018 9.8.1.4: clear rib spacing ${"%.0f mm".format(clearRibSpacing)} > ${"%.0f mm".format(MAX_CLEAR_RIB_SPACING)} (maximum) - the section is outside the 9.8.1 limits and is treated as slabs and beams per 9.8.1.8")
        }
        // 9.8.3.1/9.8.2.1.1: topping at least the greater of one-twelfth the clear rib
        // distance and 50 mm (other fillers/removable forms) or 40 mm (structural burned-clay/concrete
        // fillers). There is no filler-type input, so the removable-forms 50 mm governs.
        val minTopping = maxOf(50.0, clearRibSpacing / 12.0)
        // A code minimum binds the verdict (9.8.3.1): a member with a thinner slab over the ribs is not
        // the joist construction the clause describes, so the page cannot report it SAFE with the
        // shortfall sitting in the warning list. The ACI rib applies the same rule to the same case.
        val toppingOk = toppingThickness >= minTopping
        if (!toppingOk) {
            warnList += Warn("SBC 304-CR-2018 9.8.3.1: سماكة الـ topping ${ltr("%.0f mm".format(toppingThickness))} < الحد الأدنى ${ltr("%.1f mm".format(minTopping))} (الأكبر من 50 mm وصافي التباعد/12؛ 40 mm فقط مع قوالب بلوك إنشائية وفق 9.8.2.1.1)", "SBC 304-CR-2018 9.8.3.1: topping thickness ${"%.0f mm".format(toppingThickness)} < minimum ${"%.1f mm".format(minTopping)} (the greater of 50 mm and clear spacing/12; 40 mm only with structural block forms per 9.8.2.1.1)")
        }
        // SBC 304-CR-2018 9.8.1.3: "Overall depth of ribs shall not exceed 3.5 times the minimum width".
        // Overall depth is the full rib depth h, the sense the code uses in 9.3.1.1 ("overall beam depth
        // h"), not the stem below the topping.
        if (totalThickness > 3.5 * ribWidth) {
            warnList += Warn("SBC 304 9.8.1.3: العمق الكلي للضلع (${ltr("%.0f mm".format(totalThickness))}) > ${ltr("3.5 × %.0f mm".format(ribWidth))} (3.5 × عرض الضلع) — يُعامل كبلاطات وجسور وفق 9.8.1.8", "SBC 304 9.8.1.3: overall rib depth (${"%.0f mm".format(totalThickness)}) > ${"3.5 x %.0f mm".format(ribWidth)} (3.5 x rib width) - treated as slabs and beams per 9.8.1.8")
        }
        // 9.8.1.2, 9.8.1.3 and 9.8.1.4 are the joist-construction limits, so they gate the verdict:
        // 9.8.1.8 sends a member outside them to slab-and-beam design, which is a different design and
        // not something this page can report as SAFE. A warning beside a pass is read as a pass. The
        // 9.8.3.1 topping minimum stays a warning (separate clause, and the ACI path carries no topping
        // check at all).
        val isGeometrySafe = ribWidth >= MIN_RIB_WIDTH &&
                             totalThickness <= 3.5 * ribWidth &&
                             clearRibSpacing <= MAX_CLEAR_RIB_SPACING

        // ══════════════════════════════════════════════════════════════════
        // 2. Material Properties (SBC 304)
        // ══════════════════════════════════════════════════════════════════
        // SBC 304 follows ACI 318: f'c = 0.8 × fcu (cube-to-cylinder)
        val fc = 0.8 * fcu

        // Input contract: the caller-supplied cover drives the geometry. The Table 20.6.1.3.1
        // joist value is a reported minimum, not a substitute. (The old §7.7 citation and the
        // seismic-keyed 50 mm were the previous SBC edition's numbering; the 2018 text has no
        // seismic-specific cover.)
        // A code minimum binds the verdict, not only the warning list: a member whose cover is below
        // Table 20.6.1.3.1 does not comply with the code, so the page cannot report it SAFE with the
        // shortfall sitting beside the pass.
        val coverOk = coverMm >= COVER_MIN_JOIST
        if (!coverOk) {
            warnLtr(warnList, "Supplied cover ${coverMm.toInt()} mm is below the SBC 304-CR-2018 Table 20.6.1.3.1 minimum ${COVER_MIN_JOIST.toInt()} mm for joists not exposed to weather — geometry uses the supplied cover; increase cover")
        }

        // Effective depth: the one convention every rib page in this app reads, stated in
        // HordiEffectiveDepth and not written out again here. It is measured from the compression
        // face, which for a rib with a structural topping is the TOP of the topping, down to the centre
        // of the main bars, which sit inside the link: d = h - cover - link - bar/2.
        // This page used to read d = (h - topping) - cover - bar/2, i.e. from the underside of the
        // topping and without the link, so its d was a different physical depth from the one the ACI
        // and ECP ribs print under the same symbol. The topping offset was conservative (it removed
        // the whole topping thickness from d); the missing link was unconservative (8 mm). The net on
        // any section is therefore d(new) - d(old) = toppingThickness - linkDiaMm, which is positive
        // whenever the topping is thicker than the link - always, on a compliant section.
        val ribHeight = totalThickness - toppingThickness
        val d = HordiEffectiveDepth.of(totalThickness, coverMm, linkDiaMm, mainBarDiaMm)
        val b = ribWidth

        // ══════════════════════════════════════════════════════════════════
        // 3. Flexural Design — Rn-ρ method per SBC 304 §4.2
        // ══════════════════════════════════════════════════════════════════
        val Mu = designMoment * 1e6  // N.mm per rib
        val Rn = if (d > 0 && b > 0) Mu / (PHI_FLEXURE * b * d * d) else 0.0

        // β1 factor per SBC 304
        val beta1 = when {
            fc <= 28.0 -> 0.85
            fc >= 55.0 -> 0.65
            else -> 0.85 - 0.05 * (fc - 28.0) / 7.0
        }

        // Balanced reinforcement ratio
        val epsilonY = fy / ES
        val rhoBal = 0.85 * beta1 * (fc / fy) * (EPSILON_CU / (EPSILON_CU + epsilonY))
        val RnBal = rhoBal * fy * (1.0 - 0.5 * rhoBal * fy / (0.85 * fc))

        // Solve for ρ
        val discriminant = 1.0 - 2.0 * Rn / (0.85 * fc)
        val rho = if (discriminant > 0) {
            (0.85 * fc / fy) * (1.0 - sqrt(discriminant))
        } else {
            warnLtr(warnList, "SBC 304: Compression failure — increase depth or width")
            rhoBal * 0.9  // fallback to near-balanced
        }

        // SBC 304-CR-2018 9.6.1.2: As,min = the greater of (a) 0.25*sqrt(f'c)/fy
        // and (b) 1.4/fy, times bw*d. The rib is a nonprestressed beam (Chapter 9 limits apply;
        // 9.8.1 does not exempt joists), so the one-way-slab ratio of Table 7.6.1.1 is not the rib
        // rule; and once leg (b) is present the legacy 0.002 can never govern (1.4/fy < 0.002 would
        // need fy > 700 MPa, beyond any bar grade the app offers).
        val rhoMin = max(0.25 * sqrt(fc) / fy, 1.4 / fy)
        val rhoFinal = max(rho, rhoMin)
        val asRequired = rhoFinal * b * d

        // ══════════════════════════════════════════════════════════════════
        // 4. Bar Selection (Saudi market sizes: 12, 14, 16, 20, 25, 32)
        // ══════════════════════════════════════════════════════════════════
        val availableBars = listOf(12.0, 14.0, 16.0, 20.0, 25.0, 32.0)
        val barDiameter = availableBars.firstOrNull { dia ->
            val area = PI * dia * dia / 4.0
            val numBars = ceil(asRequired / area).toInt()
            val l = com.civileg.app.domain.calculations.beam.BeamBarLayout.layout(
                com.civileg.app.domain.calculations.beam.BeamBarLayout.Code.SBC_ACI, ribWidth, dia.toInt(), numBars.coerceAtLeast(2), coverMm, linkDiaMm)
            // A rib carries one layer: d above is measured to a single layer's centre, so an
            // arrangement that needs a second row would be checked against a depth the section does
            // not have. A larger diameter is tried instead, and the ACI rib takes the same rule.
            l.ok && l.rows.size == 1  // fits the rib width by SBC 304-CR 25.2.1/25.2.2, in one layer
        } ?: 16.0

        val bondAssessed = barBondClass != BarBondClass.UNKNOWN
        val barArea = PI * barDiameter * barDiameter / 4.0
        val numBars = ceil(asRequired / barArea).toInt().coerceAtLeast(2)
        val asProvided = numBars * barArea

        // Bars by rib width: SBC 304-CR 2018 25.2.1 (clear spacing max(25, db, 4/3 dagg)) and 25.2.2 (25 mm between layers)
        val ribLayout = com.civileg.app.domain.calculations.beam.BeamBarLayout.layout(
            com.civileg.app.domain.calculations.beam.BeamBarLayout.Code.SBC_ACI, ribWidth, barDiameter.toInt(), numBars, coverMm, linkDiaMm)
        // The one-layer rule is a failed check and not only a note: the flexure and shear rows above
        // were computed with a single-layer d.
        val oneLayerProblem = "Main bars need ${ribLayout.rows.size} rows (${ribLayout.rows.joinToString(" + ")}) at ${ribLayout.perRow} per row, and this page measures the effective depth to a single layer: a rib carries one layer - increase the rib width or use a larger diameter"
        val ribLayoutOk = ribLayout.ok && ribLayout.rows.size == 1
        if (!ribLayout.ok) warnLtr(warnList, ribLayout.problem ?: "Bars do not fit the rib")
        else if (ribLayout.rows.size > 1) warnLtr(warnList, oneLayerProblem)

        // ── φ from the strain state — SBC 304-CR-2018 21.2.2 and Table 21.2.2 ──
        // The steel above was sized with φ = 0.90, which Table 21.2.1(a) allows only while the section is
        // tension-controlled. εt is computed here from the provided steel instead of assumed:
        // a = As fy / (0.85 f'c b), c = a / β1, εt = 0.003 (d − c) / c, εty = fy/Es (21.2.2.1).
        // Table 21.2.2, other transverse reinforcement: φ = 0.90 at εt ≥ 0.005, φ = 0.65 at εt ≤ εty,
        // and φ = 0.65 + 0.25 (εt − εty)/(0.005 − εty) between, so an over-reinforced rib is derated
        // rather than reported at the tension-controlled value.
        val aCompression = if (0.85 * fc * b > 0) asProvided * fy / (0.85 * fc * b) else 0.0
        val neutralAxisDepth = if (beta1 > 0) aCompression / beta1 else 0.0
        val epsilonT = if (neutralAxisDepth > 0) EPSILON_CU * (d - neutralAxisDepth) / neutralAxisDepth else Double.POSITIVE_INFINITY
        val phiFlexure = when {
            epsilonT >= TENSION_CONTROLLED_STRAIN -> PHI_FLEXURE
            epsilonT <= epsilonY -> PHI_COMPRESSION
            else -> PHI_COMPRESSION + (PHI_FLEXURE - PHI_COMPRESSION) * (epsilonT - epsilonY) / (TENSION_CONTROLLED_STRAIN - epsilonY)
        }
        val phiMnFlexure = phiFlexure * asProvided * fy * (d - aCompression / 2.0) / 1e6 // kN.m
        val isFlexureSafe = phiMnFlexure >= designMoment
        if (!isFlexureSafe) {
            warnLtr(warnList, "Flexure: φMn = ${ltr(String.format("%.1f kN.m", phiMnFlexure))} < Mu = ${ltr(String.format("%.1f kN.m", designMoment))} at φ = ${String.format("%.2f", phiFlexure)}, εt = ${String.format("%.5f", epsilonT)} (21.2.2); enlarge the rib or reduce the bar size")
        }

        // ══════════════════════════════════════════════════════════════════
        // 5. Shear Design per SBC 304 §4.3
        // ══════════════════════════════════════════════════════════════════
        // Vc = 0.17*lambda*sqrt(f'c)*bw*d: clause 22.5.6.1 with Nu = 0 (the no-axial Vc is not given in
        // 22.5.5.1, which gives only the upper limit), sqrt(f'c) <= 8.3 MPa per 22.5.3.1, lambda = 1.0 (normal
        // weight, 19.2.4), x1.1 for joist construction per 9.8.1.5, phi 0.75 per Table 21.2.1(b).
        // 22.5.3.2 lifts the 8.3 MPa cap for a member having minimum web reinforcement to 9.6.3.3 or 9.6.4.2
        // (for joists the second is the torsional minimum, the same two terms). This page designs no web
        // reinforcement - the shear warning below says so - so it does not know Av provided and cannot show that
        // a joist qualifies. The cap is therefore applied to every joist, which is the conservative reading, not
        // a general one; using the exemption here would need a provided stirrup spacing input first.
        val vcRaw = SHEAR_COEFF * min(sqrt(fc), MAX_SQRT_FC) * b * d / 1000.0 // kN
        val Vc = vcRaw * JOIST_SHEAR_FACTOR
        val phiVc = PHI_SHEAR * Vc
        val isShearSafe = designShear <= phiVc
        if (!isShearSafe) {
            warnLtr(warnList, "Shear: design shear ${ltr(String.format("%.1f kN", designShear))} exceeds phi*Vc = ${ltr(String.format("%.1f kN", phiVc))} (22.5.6.1 with Nu = 0, 9.8.1.5); shear reinforcement design is outside this page, enlarge the rib")
        }

        // ══════════════════════════════════════════════════════════════════
        // 6. Topping mesh — 9.8.1.7 routes slab-perpendicular reinforcement to 24.4:
        //    Table 24.4.3.2 ratio of GROSS topping area (0.0020 for fy < 420; for fy >= 420 the
        //    greater of 0.0018*420/fy and 0.0014); 24.4.3.3 spacing cap = the lesser of 4h and 300 mm.
        // ══════════════════════════════════════════════════════════════════
        val sTempRatio = if (fy < 420.0) 0.0020 else maxOf(0.0018 * 420.0 / fy, 0.0014)
        val toppingMinAs = sTempRatio * 1000.0 * toppingThickness  // mm²/m, gross-area basis
        val toppingBarDia = 8.0  // declared assumption: typical mesh bar; the code fixes the ratio, not the diameter
        val toppingBarArea = PI * toppingBarDia * toppingBarDia / 4.0
        val toppingBarsPerM = ceil(toppingMinAs / toppingBarArea).toInt().coerceAtLeast(1)
        val toppingSpacing = floor(1000.0 / toppingBarsPerM).coerceAtMost(minOf(4.0 * toppingThickness, 300.0))

        // ══════════════════════════════════════════════════════════════════
        // 7. Code Notes & Results
        // ══════════════════════════════════════════════════════════════════
        codeNotes.add(CodeReference.SBC.SLAB_ONE_WAY)
        codeNotes.add("SBC 304-CR-2018 §9.8: one-way joist (hordi) design (independent SBC implementation)")

        // ── Serviceability — Table 9.3.1.1 deemed-to-satisfy l/h (joist per §9.8.1) ──
        val serv = HordiDeemedToSatisfy.sbc(span, totalThickness, fy, supportCondition, loadingApplicability)
        if (!serv.evaluated) {
            val w = SlabDeflectionNotes.sbcNotCalculated(
                "deflection not calculated: ${serv.summary}",
                missingInput = "the support condition and loading",
                member = SbcDeflectionMember.BEAM
            ).text
            warnLtr(warnList, w)
            missingInputWarnings.add(w)
        } else if (!serv.safe) {
            warnLtr(warnList, SlabDeflectionNotes.sbcNotCalculated(
                "the beam table does not cover this rib (${serv.summary}), so the deflection is not calculated; increase the depth or calculate the deflection",
                missingInput = "the calculated deflection",
                member = SbcDeflectionMember.BEAM
            ).text)
        } else {
            // The beam table applied to a rib is an approximation, not a clause that exempts a joist, so this is not a pass.
            codeNotes.add(SlabDeflectionNotes.sbcNotCalculated(
                "deflection not calculated: the beam table gives l/h within its limit (${serv.summary}), but SBC 304 states no deemed-to-satisfy table for joists, so nothing is exempted; calculate the deflection to verify",
                missingInput = "the calculated deflection",
                member = SbcDeflectionMember.BEAM
            ).text)
        }
        codeNotes.add("f'c = 0.8 × fcu = ${String.format("%.1f", fc)} MPa (SBC 304/ACI conversion)")
        codeNotes.add("φ_flex = ${String.format("%.2f", phiFlexure)} at εt = ${String.format("%.5f", epsilonT)} (Table 21.2.2 strain state, εty = fy/Es per 21.2.2.1, computed from the provided steel); no material partial factors (γc/γs) exist in SBC 304-CR-2018")
        codeNotes.add("Rib: ${ribWidth.toInt()}×${ribHeight.toInt()}mm stem under the topping, d = ${String.format("%.1f", d)}mm from the top of the topping to the main-bar centre (${HordiEffectiveDepth.CONVENTION})")
        codeNotes.add("Rib bar layout: ${ribLayout.sentence}")
        codeNotes.add("Main: ${numBars}Ø${barDiameter.toInt()} (${String.format("%.0f", asProvided)} mm²)")
        codeNotes.add("Topping: Ø${toppingBarDia.toInt()} @ ${toppingSpacing.toInt()}mm mesh (Table 24.4.3.2 ratio ${"%.4f".format(sTempRatio)} of gross area; cap min(4h, 300) per 24.4.3.3)")
        codeNotes.add("ρ = ${String.format("%.4f", rhoFinal)}, ρ_min = ${String.format("%.4f", rhoMin)}, ρ_bal = ${String.format("%.4f", rhoBal)}")
        codeNotes.add("Shear: Vc = 0.17 λ √f'c bw d = ${String.format("%.1f", vcRaw)} kN (22.5.6.1 with Nu = 0, no-axial Vc is not given in 22.5.5.1; √f'c capped at 8.3 MPa per 22.5.3.1, the 22.5.3.2 minimum web reinforcement exception is not designed on this page), x1.1 (9.8.1.5) = ${String.format("%.1f", Vc)} kN, φ 0.75 (Table 21.2.1), φVc = ${String.format("%.1f", phiVc)} kN vs Vu ${String.format("%.1f", designShear)} kN")
        codeNotes.add("Flexure format: strength-reduction φ on the 22.2 stress block (β1 Table 22.2.2.4.3, εcu 0.003 per 22.2.2.1). φMn = ${String.format("%.1f", phiMnFlexure)} kN.m against Mu = ${String.format("%.1f", designMoment)} kN.m")
        codeNotes.add("Cover = ${coverMm.toInt()}mm (caller input; SBC 304-CR-2018 Table 20.6.1.3.1 joist minimum ${COVER_MIN_JOIST.toInt()}mm${if (coverMm < COVER_MIN_JOIST) " — BELOW MINIMUM" else " satisfied"})")
        codeNotes.add("Slab over ribs: designed to the 9.8.3 case (removable forms, or fillers not meeting 9.8.2.1) — no filler-shell credit is taken and the filler type and its strength are not inputs, so the 40 mm allowance of 9.8.2.1.1 for permanent burned clay or concrete tile fillers is not assumed; minimum ${String.format("%.1f", minTopping)} mm, provided ${toppingThickness.toInt()} mm")

        // Named failures, from the same booleans that set assessedFailure below, so a FAIL always says
        // what failed and never depends on which warnings happen to be listed as missing inputs.
        val failedCheckReasons = buildList {
            if (!isGeometrySafe) add("Joist geometry outside the SBC 304-CR-2018 §9.8.1 limits (rib width, overall depth against 3.5 x width, clear spacing)")
            if (!coverOk) add("Cover below the SBC 304-CR-2018 Table 20.6.1.3.1 joist minimum")
            if (!toppingOk) add("Slab over the ribs below the SBC 304-CR-2018 §9.8.3.1 minimum")
            if (!ribLayoutOk) add(ribLayout.problem ?: oneLayerProblem)
            if (!(discriminant > 0)) add("No reinforcement ratio exists for this demand (Rn outside the singly reinforced range)")
            if (!isShearSafe) add("Shear capacity insufficient, SBC 304-CR-2018 22.5.6.1 with the 9.8.1.5 joist factor")
            if (!isFlexureSafe) add("Flexural capacity insufficient, SBC 304-CR-2018 21.2.2")
            if (rhoFinal > rhoBal * 1.5) add("Reinforcement ratio above 1.5 times the balanced ratio")
        }

        return SlabDesignResult(
            requiredReinforcement = asRequired,
            providedReinforcement = asProvided,
            // the mesh as designed: the bar area over the spacing actually adopted, per metre of width
            toppingMeshAreaPerMetre = toppingBarArea * 1000.0 / toppingSpacing,
            barDiameter = barDiameter,
            barSpacing = if (numBars > 1) ribWidth / (numBars - 1) else ribWidth,
            minThickness = totalThickness,
            shearCapacity = phiVc,
            // isSafe answers one question: did every check that ran pass? The deflection is carried by
            // serviceabilityAssessed/serviceabilityCodeAcceptance and by assessedFailure, which the verdict reads.
            isSafe = isGeometrySafe && coverOk && toppingOk && isShearSafe && isFlexureSafe && ribLayoutOk && discriminant > 0 && rhoFinal <= rhoBal * 1.5 && bondAssessed && !(serv.assessed && !serv.safe),
            utilizationRatio = if (RnBal > 0) Rn / RnBal else 2.0,
            warnings = warnList.map { it.display }, warningsEn = warnList.map { it.en },
            missingInputWarnings = missingInputWarnings,
            codeNotes = codeNotes,
            bondClassAssessed = bondAssessed,
            barBondClass = barBondClass, // caller selection carried for traceability
            serviceabilityAssessed = serv.evaluated, // the l/h ratio was computed
            serviceabilityCodeAcceptance = serv.assessed, // false here: the beam table applied to a joist is not a code acceptance
            assessedFailure = !(isGeometrySafe && coverOk && toppingOk && ribLayoutOk && discriminant > 0 && isShearSafe && isFlexureSafe && rhoFinal <= rhoBal * 1.5) || (serv.evaluated && !serv.safe),
            failedCheckReasons = failedCheckReasons,
            utilizationIsFailureMarker = !(RnBal > 0), // the 2.0 fallback, no measured ratio
            utilizationMarkerCheck = if (!(RnBal > 0)) "balanced-section strength ratio not formed (SBC 304-CR-2018 balanced reinforcement, input outside the computed range)" else null
        )
    }
}

/** An English warning; the invisible direction marks that keep numbers left-to-right on the screen are dropped from the English twin. */
private fun warnLtr(list: MutableList<Warn>, text: String) { list += Warn(text, text.replace("\u2066", "").replace("\u2069", "")) }
