package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.entities.RebarSubsets

import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.calculations.beam.BeamBarLayout
import com.civileg.app.domain.entities.BarBondClass
import com.civileg.app.domain.calculations.base.HordiSlabDesign
import com.civileg.app.domain.calculations.base.HordiEffectiveDepth
import com.civileg.app.domain.calculations.base.HordiDeemedToSatisfy
import com.civileg.app.domain.calculations.base.SlabSupportCondition
import com.civileg.app.domain.calculations.base.DeflectionLoadingApplicability
import com.civileg.app.domain.entities.*
import kotlin.math.*

/**
 * تصميم البلاطات الهوردي (Joist Construction) حسب ACI 318 Section 9.8
 */
class ACIJoistSlab : HordiSlabDesign {

    companion object {
        /** ACI 318M-14 22.5.5.1, nonprestressed member without axial force (Nu = 0). */
        private const val SHEAR_COEFF = 0.17
        /** 9.8.1.5: Vc may be taken as 1.1 times the value calculated in 22.5, for joist construction. */
        private const val JOIST_SHEAR_FACTOR = 1.1
        /** Table 21.2.1, row (b): strength reduction factor for shear. */
        private const val PHI_SHEAR = 0.75
        /** Table 21.2.1 row (a) through 21.2.2: strength reduction factor for tension-controlled flexure. */
        private const val PHI_FLEXURE = 0.9
        /** Table 21.2.2, other transverse reinforcement: strength reduction factor for compression-controlled flexure. */
        private const val PHI_COMPRESSION = 0.65
        /** Table 21.2.2: net tensile strain at and above which the section is tension-controlled. */
        private const val TENSION_CONTROLLED_STRAIN = 0.005
        /** 22.2.2.1: assumed maximum strain at the extreme compression fiber. */
        private const val EPSILON_CU = 0.003
        /** Steel modulus, MPa. */
        private const val ES = 200000.0
        /** 22.5.3.1 cap on the sqrt(f'c) used for one-way shear, MPa. */
        private const val MAX_SQRT_FC = 8.3
        /** Table 20.6.1.3.1: cover for a slab or joist not exposed to weather, Dia 36 bar and smaller. */
        private const val COVER_MIN_JOIST = 20.0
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
        // ── InputGuard: loud failures, no silent zeros (ADR-010) ──
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)
        InputGuard.positive("ribWidth", ribWidth)
        InputGuard.positive("ribSpacing", ribSpacing)
        InputGuard.positive("totalThickness", totalThickness)
        InputGuard.positive("toppingThickness", toppingThickness)
        InputGuard.positive("span", span)
        InputGuard.nonNegative("designMoment", designMoment)
        InputGuard.nonNegative("designShear", designShear)

        val fc = fcu * 0.8
        val b = ribSpacing
        val bw = ribWidth
        val h = totalThickness
        // Effective depth to the main-bar centre: the bars the layout places sit inside the link, so
        // the link is part of d. Leaving it out overstates d, which understates the required steel and
        // the shear capacity on every ACI rib. The convention itself is stated once, in
        // HordiEffectiveDepth, and read here, so this page and the SBC and ECP ribs cannot drift apart.
        val d = HordiEffectiveDepth.of(h, coverMm, linkDiaMm, mainBarDiaMm)

        // ACI 9.8.1.1 to 9.8.1.4 limits. 9.8.1.3 reads "Overall depth of ribs shall not exceed 3.5 times
        // the minimum width": overall depth is the full rib depth h, the sense the code uses in 9.3.1.1
        // ("overall beam depth h"), not the stem below the topping. 9.8.1.8 sends a rib outside these
        // limits to slab-and-beam design, so a rib that fails one is not joist construction.
        // toppingThickness is checked separately below, against 9.8.3.1.
        val geometryWarnings = mutableListOf<String>()
        if (bw < 100.0) {
            geometryWarnings.add("ACI 318 9.8.1.2: rib width ${bw.toInt()} mm < 100 mm minimum — outside joist construction, 9.8.1.8 requires slab-and-beam design")
        }
        if (h > 3.5 * bw) {
            geometryWarnings.add("ACI 318 9.8.1.3: overall rib depth ${h.toInt()} mm > 3.5 x rib width = ${(3.5 * bw).toInt()} mm — outside joist construction, 9.8.1.8 requires slab-and-beam design")
        }
        if ((ribSpacing - bw) > 750.0) {
            geometryWarnings.add("ACI 318 9.8.1.4: clear spacing between ribs ${(ribSpacing - bw).toInt()} mm > 750 mm — outside joist construction, 9.8.1.8 requires slab-and-beam design")
        }
        val isGeometrySafe = geometryWarnings.isEmpty()

        // Table 20.6.1.3.1: specified cover for a slab or joist not exposed to weather, bar Dia 36 and
        // smaller, is 20 mm. A code minimum binds the verdict, not only the warning list: a member below
        // it does not comply with the code, so the page cannot report it SAFE with the shortfall beside
        // the pass.
        val coverWarnings = mutableListOf<String>()
        val coverOk = coverMm >= COVER_MIN_JOIST
        if (!coverOk) {
            coverWarnings.add("Cover ${coverMm.toInt()} mm is below the ACI 318 Table 20.6.1.3.1 minimum of ${COVER_MIN_JOIST.toInt()} mm for a slab or joist not exposed to weather — increase cover")
        }

        // 9.8.3.1: with removable forms, or with fillers that do not comply with 9.8.2.1, the slab over
        // the ribs is at least the greater of one-twelfth the clear distance between ribs and 50 mm.
        // This page takes no credit for filler shells (9.8.2.1.2 is not modelled) and the filler material
        // and its strength are not inputs, so 9.8.2.1 cannot be established and 9.8.3.1 governs.
        // 9.8.2.1.1 would allow 40 mm with permanent burned clay or concrete tile fillers of unit
        // compressive strength at least f'c; the page does not assume that case.
        val clearBetweenRibs = ribSpacing - ribWidth
        val minTopping = maxOf(50.0, clearBetweenRibs / 12.0)
        val toppingWarnings = mutableListOf<String>()
        val toppingOk = toppingThickness >= minTopping
        if (!toppingOk) {
            toppingWarnings.add("ACI 318 9.8.3.1: slab over the ribs ${toppingThickness.toInt()} mm is below the minimum ${String.format("%.1f", minTopping)} mm (greater of 1/12 the clear distance between ribs and 50 mm); this page designs the 9.8.3 case — no filler-shell credit and no filler-type input, so the 40 mm allowance of 9.8.2.1.1 with permanent structural fillers is not assumed")
        }

        // ── Bar surface — ACI 318M-14 20.2.1.4, R20.2.1.4 and 20.2.2.4 ──
        // The surface is an input the engine cannot derive, and the code does say what it requires:
        // 20.2.2.4 sends flexural reinforcement to Table 20.2.2.4a, which lists deformed bars, deformed
        // wire and welded deformed bar mats; plain bars have no entry there, and R20.2.1.4 states that
        // plain bars are permitted only for spiral reinforcement used as transverse reinforcement for
        // columns, transverse reinforcement for shear and torsion, or confining reinforcement for
        // splices. So a declared deformed surface is an assessed check that passes, a declared plain
        // surface is an assessed check that fails, and an undeclared surface is a missing input that
        // keeps the result INCOMPLETE instead of capping it silently.
        val bondAssessed = barBondClass != BarBondClass.UNKNOWN
        val bondOk = barBondClass == BarBondClass.DEFORMED
        val bondWarnings = mutableListOf<String>()
        val bondMissingInput = mutableListOf<String>()
        if (!bondAssessed) {
            val w = "Bar surface/bond class not declared — declare deformed or plain bars. ACI 318 20.2.2.4 sends flexural reinforcement to Table 20.2.2.4a, whose entries are all deformed, and R20.2.1.4 permits plain bars only for spiral reinforcement, so the surface decides whether this rib complies"
            bondWarnings.add(w)
            bondMissingInput.add(w)
        } else if (!bondOk) {
            bondWarnings.add("Plain bars are not a permitted type of flexural reinforcement (ACI 318 20.2.1.4 with R20.2.1.4: plain bars are permitted only for spiral reinforcement, and 20.2.2.4 sends flexural reinforcement to the deformed types of Table 20.2.2.4a) — specify deformed bars")
        }

        // Flexure Design — the steel is sized at the tension-controlled factor and the factor is then
        // verified from the computed strain state below (21.2.2), never left assumed.
        val phi = PHI_FLEXURE
        val Rn = (designMoment * 1e6) / (phi * b * d * d)
        val m = fy / (0.85 * fc)
        val rho = if (m > 0) (1.0 / m) * (1 - sqrt(max(0.0, 1 - 2 * m * Rn / fy))) else 0.0
        val astRaw = rho * b * d
        // C-33: ACI 318M-14 9.6.1.2 (SBC 304-CR-2018 twin): As,min = greater of
        // 0.25*sqrt(fc')/fy and 1.4/fy, times bw*d of the rib web. The 4/3-relief of
        // 9.6.1.3 is not applied (conservative).
        val asMin = max(0.25 * sqrt(fc) / fy, 1.4 / fy) * bw * d
        val minGoverns = asMin > astRaw
        val astRequired = max(astRaw, asMin)

        // Real bar selection — the layout comes from BeamBarLayout so that the rule "at least two
        // bars per row" and the clear-spacing rule live in one place for every code. That helper
        // declares the 2-per-row limit an app rule and cites no clause for it, because neither SBC
        // 304-CR 2018 nor ACI 318M-14 states a minimum bar count.
        // ACI 318M-14 25.2.1 sets the clear spacing in a layer: the greatest of 25 mm, db and
        // 4/3 dagg. The page collects no aggregate size, so the helper's 20 mm default applies, the
        // same assumption the SBC rib already makes. A rib is one layer here — the effective depth
        // above is measured to a single layer — so an arrangement that needs a second row is not
        // taken and a larger diameter is tried instead.
        val barDias = RebarSubsets.BARS_12_TO_25.diameters
        var chosenDia = 0.0
        var chosenCount = 0
        var asProvided = 0.0
        var layoutProblem: String? = null
        val fitWarnings = mutableListOf<String>()
        outer@ for (dia in barDias) {
            val areaBar = PI * dia * dia / 4
            val count = ceil(astRequired / areaBar - 1e-9).toInt().coerceAtLeast(BeamBarLayout.MIN_BARS_PER_ROW)
            val l = BeamBarLayout.layout(BeamBarLayout.Code.SBC_ACI, bw, dia.toInt(), count, coverMm, linkDiaMm)
            if (l.ok && l.rows.size == 1) {
                chosenDia = dia; chosenCount = count; asProvided = count * areaBar
                break@outer
            }
            if (l.problem != null) layoutProblem = l.problem
        }
        if (chosenCount == 0) {
            fitWarnings.add(layoutProblem
                ?: "No bar arrangement fits rib width ${bw.toInt()} mm for As,req = ${astRequired.toInt()} mm2/rib in one layer - widen the rib or reduce spacing")
        }
        // ── φ from the strain state — ACI 318M-14 21.2.2 and Table 21.2.2 ──
        // The steel above is sized with φ = 0.90, which Table 21.2.1 row (a) allows only while the section
        // is tension-controlled (it prints "0.65 to 0.90 in accordance with 21.2.2"). εt is computed here
        // from the provided steel instead of assumed: a = As fy / (0.85 f'c b), c = a / β1 with β1 from
        // 22.2.2.4.3, εt = 0.003 (d − c) / c, εty = fy / Es (21.2.2.1).
        // Table 21.2.2, other transverse reinforcement: φ = 0.90 at εt >= 0.005, φ = 0.65 at εt <= εty, and
        // φ = 0.65 + 0.25 (εt − εty)/(0.005 − εty) between, so a rib reinforced past the tension-controlled
        // limit is derated instead of being reported at the tension-controlled value.
        val flexureWarnings = mutableListOf<String>()
        val beta1 = when {
            fc <= 28.0 -> 0.85
            fc >= 55.0 -> 0.65
            else -> 0.85 - 0.05 * (fc - 28.0) / 7.0
        }
        val epsilonY = fy / ES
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
            flexureWarnings.add("Flexure: φMn = ${String.format("%.1f", phiMnFlexure)} kN.m < Mu = ${String.format("%.1f", designMoment)} kN.m at φ = ${String.format("%.2f", phiFlexure)}, εt = ${String.format("%.5f", epsilonT)} (21.2.2); enlarge the rib or reduce the bar size")
        }

        // ── Shear — ACI 318M-14 22.5.5.1 for a nonprestressed member without axial force ──
        // Vc = 0.17 λ √f'c bw d with λ = 1.0 for normal-weight concrete (19.2.4). The joist factor is
        // 9.8.1.5: "Vc shall be permitted to be taken as 1.1 times the value calculated in 22.5."
        // φ = 0.75 for shear, Table 21.2.1 row (b). 22.5.3.1 caps the √f'c used for one-way shear at
        // 8.3 MPa (f'c 69 MPa) unless 22.5.3.2 minimum web reinforcement (9.6.3.3 or 9.6.4.2) is present;
        // this page designs no shear reinforcement, so the cap is applied here. 22.5.1.3 routes a
        // nonprestressed member's Vc to 22.5.5, 22.5.6 or 22.5.7,
        // and Nu = 0 puts this rib in 22.5.5. d is the depth from the compression face (top of topping)
        // to the tension steel, the same d the flexure above uses.
        val lambda = 1.0
        val vcRaw = SHEAR_COEFF * lambda * min(sqrt(fc), MAX_SQRT_FC) * bw * d / 1000.0 // kN
        val vcJoist = vcRaw * JOIST_SHEAR_FACTOR
        val phiVc = PHI_SHEAR * vcJoist
        val isShearSafe = designShear <= phiVc
        val shearWarnings = mutableListOf<String>()
        if (!isShearSafe) {
            shearWarnings.add("Shear: design shear ${String.format("%.1f", designShear)} kN exceeds φVc = ${String.format("%.1f", phiVc)} kN (ACI 318 22.5.5.1 at Nu = 0 with the 9.8.1.5 joist factor); shear reinforcement is not designed on this page — enlarge the rib")
        }

        // ── Serviceability — ACI 318M-14 Table 9.3.1.1 deemed-to-satisfy l/h ──
        // (supplied bilingual ACI translation; TOC provenance
        // matched to the official ACI 318M-14 preview per independent recovery check)
        val serv = HordiDeemedToSatisfy.aci(span, h, fy, supportCondition, loadingApplicability, bw, ribSpacing - bw)
        val servNotes = mutableListOf<String>()
        val servWarnings = mutableListOf<String>()
        // The deflection family's note. ACI 318M-14 9.3.2 is the clause this engine already cited from the
        // supplied translation; it is passed through as the site's own citation, not chosen here.
        val servSite = "ACIJoistSlab.design"
        val servNote = when {
            !serv.evaluated -> com.civileg.app.domain.calculations.base.DeflectionNote.missingInput(
                DesignCode.ACI, false, "the deflection check needs the support condition and loading: " + serv.summary, servSite,
                extraClauses = listOf("ACI 318 9.3.1.1"))
            serv.openItem != null -> com.civileg.app.domain.calculations.base.DeflectionNote.missingInput(
                DesignCode.ACI, false, serv.summary, servSite,
                extraClauses = listOf("ACI 318 24.2.1", "ACI 318 24.2.2"))
            !serv.safe -> com.civileg.app.domain.calculations.base.DeflectionNote.notImplemented(
                DesignCode.ACI, false, serv.summary + "; the joist fails the geometry of 9.8, 9.8.1.8 designs it as slabs and beams where Table 9.3.1.1 applies, and its ratio is not met, so the calculated deflection limits of ACI 318 9.3.2 have to be satisfied", servSite,
                extraClauses = listOf("ACI 318 9.3.2"))
            else -> com.civileg.app.domain.calculations.base.DeflectionNote.exempt(
                DesignCode.ACI, false, serv.summary, serv.summaryAr, servSite, extraClauses = listOf("ACI 318 9.8"))
        }
        if (!serv.evaluated) {
            servWarnings.add("Deflection check needs the support condition and loading: " + servNote.text)
        } else if (serv.openItem != null) {
            servNotes.add(servNote.text)
        } else if (!serv.safe) {
            servWarnings.add("Deflection deemed-to-satisfy FAILED: " + servNote.text)
        } else {
            // The summary says what was checked - the 9.8 geometry for a joist that satisfies it, or the span/depth
            // table on the 9.8.1.8 route - so the note is the summary itself. A PASS prefix over a geometry sentence
            // would name a check this engine did not make, and it would read differently from the SBC caller.
            servNotes.add(servNote.text)
        }

        val isSafe = isGeometrySafe && coverOk && toppingOk && bondOk && asProvided >= astRequired && isFlexureSafe && isShearSafe && serv.assessed && serv.safe

        // Named failures: this engine's own sentences for the checks that failed, so a FAIL always
        // says what failed. Built from the same booleans as assessedFailure below, never from the
        // combined warning list, so a reason cannot be lost by also being a missing-input sentence.
        val failedCheckReasons = buildList {
            if (!isGeometrySafe) addAll(geometryWarnings)
            if (!coverOk) addAll(coverWarnings)
            if (!toppingOk) addAll(toppingWarnings)
            if (bondAssessed && !bondOk) addAll(bondWarnings)
            if (asProvided < astRequired) addAll(fitWarnings)
            if (!isFlexureSafe) addAll(flexureWarnings)
            if (!isShearSafe) addAll(shearWarnings)
            if (serv.failed) addAll(servWarnings)
        }

        return SlabDesignResult(
            requiredReinforcement = astRequired,
            providedReinforcement = asProvided,
            barDiameter = chosenDia,
            barSpacing = ribSpacing,
            minThickness = h,
            shearCapacity = phiVc,
            isSafe = isSafe,
            utilizationRatio = if (asProvided > 0) astRequired / asProvided else 2.0, // flexure: required over provided area
            // asProvided = 0 means no bar arrangement fits the rib, so the 2.0 above is a placeholder: there is no
            // provided area to divide by. The check name is the warning this page already prints for that case.
            utilizationIsFailureMarker = asProvided <= 0.0,
            utilizationMarkerCheck = if (asProvided <= 0.0) fitWarnings.firstOrNull() else null,
            warnings = geometryWarnings + coverWarnings + toppingWarnings + bondWarnings + fitWarnings + flexureWarnings + shearWarnings + servWarnings,
            missingInputWarnings = bondMissingInput + (if (!serv.evaluated) servWarnings else emptyList<String>()),
            codeNotes = listOf(
                "Effective depth d = h - coverMm - linkDiaMm - mainBarDiaMm/2 = h - ${HordiEffectiveDepth.deduction(coverMm, linkDiaMm, mainBarDiaMm).toInt()} mm: ${HordiEffectiveDepth.CONVENTION}",
                "As,min (ACI 318 9.6.1.2) = ${asMin.toInt()} mm2/rib ${if (minGoverns) "GOVERNS" else "(flexure governs)"}",
                "Flexure: φ = ${String.format("%.2f", phiFlexure)} at εt = ${String.format("%.5f", epsilonT)} (Table 21.2.2 strain state, εty = fy/Es per 21.2.2.1), φMn = ${String.format("%.1f", phiMnFlexure)} kN.m against Mu = ${String.format("%.1f", designMoment)} kN.m",
                if (chosenCount > 0) "Bars: $chosenCount x phi${chosenDia.toInt()} per rib = ${asProvided.toInt()} mm2 (req ${astRequired.toInt()})" else "Bars: none fit (see warnings)",
                "Shear: Vc = 0.17 λ √f'c bw d = ${String.format("%.1f", vcRaw)} kN (ACI 318 22.5.5.1 at Nu = 0, λ = 1.0), x1.1 joist factor (9.8.1.5) = ${String.format("%.1f", vcJoist)} kN, φ 0.75 (Table 21.2.1) → φVc = ${String.format("%.1f", phiVc)} kN against Vu = ${String.format("%.1f", designShear)} kN; √f'c capped at 8.3 MPa per 22.5.3.1 (the 22.5.3.2 minimum web reinforcement exception is not designed on this page)",
                "Slab over ribs: designed to the 9.8.3 case (removable forms or fillers not meeting 9.8.2.1) — no filler-shell credit is taken and the filler type and strength are not inputs, so the 40 mm allowance of 9.8.2.1.1 for permanent burned clay or concrete tile fillers is not assumed; minimum ${String.format("%.1f", minTopping)} mm, provided ${toppingThickness.toInt()} mm",
                "Scope: flexure (9.6.1.2 minimum steel, real bar selection inside the rib), one-way shear (22.5.5.1 at Nu = 0 with the 9.8.1.5 joist factor), the 9.3.1.1 deemed-to-satisfy deflection and the bar surface against 20.2.2.4 / 20.2.1.4. Anchorage and detailing are outside this engine.",
                when (barBondClass) {
                    BarBondClass.DEFORMED -> "Bar surface declared by caller: DEFORMED — the deformed bars, deformed wire and welded deformed bar mats of ACI 318 Table 20.2.2.4a are the permitted flexural reinforcement of 20.2.2.4"
                    BarBondClass.PLAIN -> "Bar surface declared by caller: PLAIN — not permitted as flexural reinforcement, because ACI 318 R20.2.1.4 permits plain bars only for spiral reinforcement"
                    BarBondClass.UNKNOWN -> "Bar surface not declared: the surface check did not run, so this result is INCOMPLETE on that input — neither accepted nor failed"
                }
            ) + servNotes,
            bondClassAssessed = bondAssessed, // 20.2.2.4 / 20.2.1.4: the declared surface is the check
            barBondClass = barBondClass, // the caller's selection, now assessed against 20.2.2.4
            // True only when the deflection check itself was assessed; a passing geometry is not one.
            serviceabilityAssessed = serv.assessed,
            serviceabilityCodeAcceptance = serv.assessed, // false here: the beam table applied to a joist is not a code acceptance
            assessedFailure = !isGeometrySafe || !coverOk || !toppingOk || (bondAssessed && !bondOk) || asProvided < astRequired || !isFlexureSafe || !isShearSafe || serv.failed,
            failedCheckReasons = failedCheckReasons
        )
    }
}
