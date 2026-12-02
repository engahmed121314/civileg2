package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.entities.BarBondClass
import com.civileg.app.domain.calculations.base.HordiSlabDesign
import com.civileg.app.domain.calculations.base.HordiDeemedToSatisfy
import com.civileg.app.domain.calculations.base.SlabSupportCondition
import com.civileg.app.domain.calculations.base.DeflectionLoadingApplicability
import com.civileg.app.domain.entities.*
import kotlin.math.*

/**
 * تصميم البلاطة الهوردي (أعصاب اتجاه واحد) حسب SBC 304-CR-2018 — تطبيق مستقل وليس fallback لـ ACI
 *
 * المراجع (كل قيمة منسوبة لنص SBC 304-CR-2018 المطبوع؛ الترقيم القديم §6.4/§7.7 كان من إصدار سابق):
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
<<<<<<< HEAD
        // SBC 304-CR-2018 strength reduction factor (Table 21.2.1(a), printed)
=======
        // SBC 304 material safety factors

        // SBC 304 strength reduction factors
>>>>>>> origin/master
        private const val PHI_FLEXURE = 0.9

        // SBC 304 limits
<<<<<<< HEAD
        /** Keeps a number+unit run left-to-right inside an Arabic sentence (Unicode LTR isolate). */
        private fun ltr(s: String) = "\u2066" + s + "\u2069"

        private const val MIN_RIB_WIDTH = 100.0        // mm — SBC 304-CR-2018 9.8.1.2
        private const val MAX_CLEAR_RIB_SPACING = 750.0 // mm — SBC 304-CR-2018 9.8.1.4
        /** Joist row of Table 20.6.1.3.1: slabs, joists, walls, not exposed to
         * weather, Dia 36 and smaller. The engine has no exposure input, so the printed
         * not-exposed joist value is the reported minimum; weather exposure raises it to
         * 40/50 mm by bar diameter and cast-against-ground to 75 mm (same table). */
        private const val COVER_MIN_JOIST = 20.0        // mm
=======
        private const val MIN_RIB_WIDTH = 100.0        // mm — SBC 304 §6.4
        private const val MIN_TOPPING = 50.0            // mm — SBC (أعلى من ACI بسبب المناخ الحار)
        private const val MAX_RIB_SPACING = 700.0       // mm
        private const val MIN_REIN_RATIO = 0.002        // topping mesh legacy floor; rib min per 9.6.1.2 (see design body)
        private const val COVER_INTERIOR = 40.0         // mm — SBC 304 §7.7
        private const val COVER_CORROSIVE = 65.0        // mm — المناطق الساحلية
        private const val COVER_SEISMIC = 50.0          // mm — المناطق الزلزالية
>>>>>>> origin/master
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

        val warnings = mutableListOf<String>()
        val codeNotes = mutableListOf<String>()

        // ══════════════════════════════════════════════════════════════════
        // 1. SBC 304-specific checks
        // ══════════════════════════════════════════════════════════════════
        if (ribWidth < MIN_RIB_WIDTH) {
            warnings.add("SBC 304-CR-2018 9.8.1.2: عرض الضلع ${ltr("%.0f mm".format(ribWidth))} < ${ltr("%.0f mm".format(MIN_RIB_WIDTH))} (الحد الأدنى)")
        }
        // 9.8.1.4: the limit is on the CLEAR spacing between ribs, not the center-to-center pitch.
        val clearRibSpacing = ribSpacing - ribWidth
        if (clearRibSpacing > MAX_CLEAR_RIB_SPACING) {
            warnings.add("SBC 304-CR-2018 9.8.1.4: صافي التباعد بين الضلوع ${ltr("%.0f mm".format(clearRibSpacing))} > ${ltr("%.0f mm".format(MAX_CLEAR_RIB_SPACING))} (الحد الأقصى) — المقطع خارج حدود 9.8.1 ويُعامل كبلاطات وجسور وفق 9.8.1.8")
        }
        // 9.8.3.1/9.8.2.1.1: topping at least the greater of one-twelfth the clear rib
        // distance and 50 mm (other fillers/removable forms) or 40 mm (structural burned-clay/concrete
        // fillers). There is no filler-type input, so the removable-forms 50 mm governs.
        val minTopping = maxOf(50.0, clearRibSpacing / 12.0)
        if (toppingThickness < minTopping) {
            warnings.add("SBC 304-CR-2018 9.8.3.1: سماكة الـ topping ${ltr("%.0f mm".format(toppingThickness))} < الحد الأدنى ${ltr("%.1f mm".format(minTopping))} (الأكبر من 50 mm وصافي التباعد/12؛ 40 mm فقط مع قوالب بلوك إنشائية وفق 9.8.2.1.1)")
        }
        // SBC 304-CR-2018 9.8.1.3: rib overall depth <= 3.5 x minimum rib width; 9.8.1.8 routes
        // construction outside 9.8.1.1-4 to slab-and-beam design, so this stays a warning and the
        // Table 9.3.1.1 deemed l/h check below still governs as beams.
        if (totalThickness - toppingThickness > 3.5 * ribWidth) {
            warnings.add("SBC 304 9.8.1.3: عمق الضلع (${ltr("%.0f mm".format(totalThickness - toppingThickness))}) > ${ltr("3.5 × %.0f mm".format(ribWidth))} (3.5 × عرض الضلع) — يُعامل كبلاطات وجسور وفق 9.8.1.8")
        }

        // ══════════════════════════════════════════════════════════════════
        // 2. Material Properties (SBC 304)
        // ══════════════════════════════════════════════════════════════════
        // SBC 304 follows ACI 318: f'c = 0.8 × fcu (cube-to-cylinder); fy direct, no gamma factors
        val fc = 0.8 * fcu

        // Input contract: the caller-supplied cover drives the geometry. The Table 20.6.1.3.1
        // joist value is a reported minimum, not a substitute. (The old §7.7 citation and the
        // seismic-keyed 50 mm were the previous SBC edition's numbering; the 2018 text has no
        // seismic-specific cover.)
        if (coverMm < COVER_MIN_JOIST) {
            warnings.add("Supplied cover ${coverMm.toInt()} mm is below the SBC 304-CR-2018 Table 20.6.1.3.1 minimum ${COVER_MIN_JOIST.toInt()} mm for joists not exposed to weather — geometry uses the supplied cover; increase cover")
        }

        // Effective depth from the caller-supplied cover and main-bar diameter
        val ribHeight = totalThickness - toppingThickness
        val d = ribHeight - coverMm - mainBarDiaMm / 2.0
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
            warnings.add("SBC 304: Compression failure — increase depth or width")
            rhoBal * 0.9  // fallback to near-balanced
        }

<<<<<<< HEAD
        // SBC 304-CR-2018 9.6.1.2: As,min = the greater of (a) 0.25*sqrt(f'c)/fy
        // and (b) 1.4/fy, times bw*d. The rib is a nonprestressed beam (Chapter 9 limits apply;
        // 9.8.1 does not exempt joists), so the one-way-slab ratio of Table 7.6.1.1 is not the rib
        // rule; and once leg (b) is present the legacy 0.002 can never govern (1.4/fy < 0.002 would
        // need fy > 700 MPa, beyond any bar grade the app offers).
        val rhoMin = max(0.25 * sqrt(fc) / fy, 1.4 / fy)
=======
        // Rib minimum steel — SBC 304 §9.6.1.2 (printed p.67): greater of 0.25*sqrt(fc')/fy and 1.4/fy
        val rhoMin = max(1.4 / fy, 0.25 * sqrt(fc) / fy)
>>>>>>> origin/master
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
            l.ok  // first diameter whose bars fit the rib width by SBC 304-CR 25.2.1/25.2.2
        } ?: 16.0

        val barArea = PI * barDiameter * barDiameter / 4.0
        val numBars = ceil(asRequired / barArea).toInt().coerceAtLeast(2)
        val asProvided = numBars * barArea

        // Bars by rib width: SBC 304-CR 2018 25.2.1 (clear spacing max(25, db, 4/3 dagg)) and 25.2.2 (25 mm between layers)
        val ribLayout = com.civileg.app.domain.calculations.beam.BeamBarLayout.layout(
            com.civileg.app.domain.calculations.beam.BeamBarLayout.Code.SBC_ACI, ribWidth, barDiameter.toInt(), numBars, coverMm, linkDiaMm)
        var ribLayoutOk = ribLayout.ok
        if (!ribLayout.ok) warnings.add(ribLayout.problem ?: "Bars do not fit the rib")

        // ══════════════════════════════════════════════════════════════════
        // 5. Shear Design per SBC 304 §4.3
        // ══════════════════════════════════════════════════════════════════
        // SHEAR NOT ASSESSED. The previous Vc = 0.24*sqrt(fcu)*b*d is the ECP-style form under an SBC label;
        // it is not sourced to SBC 304-CR-2018 text, and converting to the ACI form by analogy is also unsourced.
        // No shear capacity is reported until the SBC clause is read from the printed text.
        val Vc = Double.NaN
        val phiVc = Double.NaN
        val isShearSafe = true // not a pass: excluded from isSafe below and reported as a missing check
        warnings.add("Shear capacity NOT ASSESSED: SBC 304-CR-2018 shear strength formula not yet sourced to the printed text; design shear ${ltr(String.format("%.1f kN", designShear))} is unchecked")

        // ══════════════════════════════════════════════════════════════════
        // 6. Topping mesh — 9.8.1.7 routes slab-perpendicular reinforcement to 24.4:
        //    Table 24.4.3.2 ratio of GROSS topping area (0.0020 for fy < 420; for fy >= 420 the
        //    greater of 0.0018*420/fy and 0.0014); 24.4.3.3 spacing cap = the lesser of 4h and 300 mm.
        // ══════════════════════════════════════════════════════════════════
<<<<<<< HEAD
        val sTempRatio = if (fy < 420.0) 0.0020 else maxOf(0.0018 * 420.0 / fy, 0.0014)
        val toppingMinAs = sTempRatio * 1000.0 * toppingThickness  // mm²/m, gross-area basis
        val toppingBarDia = 8.0  // declared assumption: typical mesh bar; the code fixes the ratio, not the diameter
=======
        val toppingD = toppingThickness - coverMm - 4.0  // caller cover + half of assumed 8 mm mesh bar
        // Topping mesh min steel — SBC 304 Table 7.6.1.1 (printed p.48): ratio by fy of GROSS topping area
        val rhoMinTopping = if (fy < 420.0) 0.0020 else max(0.0018 * 420.0 / fy, 0.0014)
        val toppingMinAs = rhoMinTopping * 1000.0 * toppingThickness  // mm²/m
        val toppingBarDia = 8.0  // typical topping mesh
>>>>>>> origin/master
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
            warnings.add("Deflection not assessed: ${serv.summary}")
        } else if (!serv.safe) {
            warnings.add("Deflection deemed-to-satisfy FAILED: ${serv.summary} — increase depth or satisfy the calculated deflection limits of SBC 304 9.3.2")
        } else {
            codeNotes.add("Deflection deemed-to-satisfy PASS: ${serv.summary}")
        }
        codeNotes.add("f'c = 0.8 × fcu = ${String.format("%.1f", fc)} MPa (SBC 304/ACI conversion)")
<<<<<<< HEAD
        codeNotes.add("φ_flex = $PHI_FLEXURE (SBC 304-CR-2018 Table 21.2.1(a), printed); no material partial factors (γc/γs) exist in SBC 304-CR-2018")
=======
        codeNotes.add("phi per SBC 304 Table 21.2.1 (printed p.169): flexure $PHI_FLEXURE, shear $PHI_SHEAR")
>>>>>>> origin/master
        codeNotes.add("Rib: ${ribWidth.toInt()}×${ribHeight.toInt()}mm, d=${String.format("%.0f", d)}mm")
        codeNotes.add("Rib bar layout: ${ribLayout.sentence}")
        codeNotes.add("Main: ${numBars}Ø${barDiameter.toInt()} (${String.format("%.0f", asProvided)} mm²)")
        codeNotes.add("Topping: Ø${toppingBarDia.toInt()} @ ${toppingSpacing.toInt()}mm mesh (Table 24.4.3.2 ratio ${"%.4f".format(sTempRatio)} of gross area, printed; cap min(4h, 300) per 24.4.3.3)")
        codeNotes.add("ρ = ${String.format("%.4f", rhoFinal)}, ρ_min = ${String.format("%.4f", rhoMin)}, ρ_bal = ${String.format("%.4f", rhoBal)}")
        codeNotes.add("Shear: NOT ASSESSED (no sourced SBC 304-CR-2018 formula)")
        codeNotes.add("Flexure format: strength-reduction φ on the 22.2 stress block (β1 Table 22.2.2.4.3, εcu 0.003 per 22.2.2.1). Residual unverified assumption: φ = 0.90 is the tension-controlled value (21.2.2, printed); εt is not computed, so an over-reinforced rib is not derated")
        codeNotes.add("Cover = ${coverMm.toInt()}mm (caller input; SBC 304-CR-2018 Table 20.6.1.3.1 joist minimum ${COVER_MIN_JOIST.toInt()}mm${if (coverMm < COVER_MIN_JOIST) " — BELOW MINIMUM" else " satisfied"})")

        return SlabDesignResult(
            requiredReinforcement = asRequired,
            providedReinforcement = asProvided,
            barDiameter = barDiameter,
            barSpacing = if (numBars > 1) ribWidth / (numBars - 1) else ribWidth,
            minThickness = totalThickness,
            shearCapacity = Vc,
            isSafe = false, // shear is not assessed, so no SBC hordi result is a pass
            utilizationRatio = if (RnBal > 0) Rn / RnBal else 2.0,
            warnings = warnings,
            codeNotes = codeNotes,
            bondClassAssessed = false, // bar surface/bond not assessed by this engine
            barBondClass = barBondClass, // caller selection carried for traceability, NOT assessed
            serviceabilityAssessed = serv.assessed, // Table 9.3.1.1 deemed-to-satisfy performed
            assessedFailure = !(ribLayoutOk && discriminant > 0 && isShearSafe && rhoFinal <= rhoBal * 1.5) || (serv.evaluated && !serv.safe),
            utilizationIsFailureMarker = !(RnBal > 0), // the 2.0 fallback, no measured ratio
            utilizationMarkerCheck = if (!(RnBal > 0)) "balanced-section strength ratio not formed (SBC 304-CR-2018 balanced reinforcement, input outside the computed range)" else null
        )
    }
}
