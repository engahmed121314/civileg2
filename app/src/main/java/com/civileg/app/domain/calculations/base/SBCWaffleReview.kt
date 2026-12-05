package com.civileg.app.domain.calculations.base

import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.entities.*
import kotlin.math.max
import kotlin.math.min

/** SBC 304-CR-18 printed pages, supplied text. No panel analysis or fabricated reinforcement. */
object SBCWaffleReview {
    const val SBC_LABEL = "SBC 304-CR-18"
    const val ACI_LABEL = "ACI 318-14 evaluated from SBC 304-CR-18 text"

    fun evaluate(slab: SlabType.Waffle, fcPrime: Double, fy: Double, aci: Boolean = false): WaffleCodeReview {
        InputGuard.positive("f'c (cylinder MPa)", fcPrime)
        InputGuard.positive("fy", fy)
        InputGuard.positive("total thickness", slab.totalThickness)
        InputGuard.positive("rib width", slab.ribWidth)
        InputGuard.positive("rib depth below topping", slab.ribDepth)
        InputGuard.positive("rib spacing c/c", slab.ribSpacing)
        InputGuard.positive("short span", slab.shortSpan)
        InputGuard.positive("long span", slab.longSpan)
        require((3.5 * slab.ribWidth).isFinite()) { "Geometry magnitude outside supported numeric range" }
        require(slab.ribSpacing > slab.ribWidth) { "Rib spacing c/c must exceed rib width" }
        require(slab.ribDepth < slab.totalThickness) { "Rib depth below topping must be less than total thickness" }
        val clear = slab.ribSpacing - slab.ribWidth
        val topping = slab.totalThickness - slab.ribDepth
        val toppingMin = max(50.0, clear / 12.0)
        val checks = listOf(
            WaffleReviewCheck("Rib width >= 100 mm", slab.ribWidth, 100.0, "mm", slab.ribWidth >= 100.0, "8.8.1.2"),
            WaffleReviewCheck("Overall rib depth <= 3.5 bw", slab.totalThickness, 3.5 * slab.ribWidth, "mm", slab.totalThickness <= 3.5 * slab.ribWidth, "8.8.1.3"),
            WaffleReviewCheck("Clear rib spacing <= 750 mm", clear, 750.0, "mm", clear <= 750.0, "8.8.1.4"),
            WaffleReviewCheck("Topping over removable forms >= max(clear/12, 50 mm)", topping, toppingMin, "mm", topping >= toppingMin, "8.8.3.1")
        )
        val rho = if (fy < 420.0) .0020 else max(.0018 * 420.0 / fy, .0014)
        val sectionInputs = listOf(slab.analysisMomentKnMPerM, slab.adoptedEffectiveDepthMm, slab.adoptedSteelAreaMm2PerRib)
        require(sectionInputs.all { it == null } || sectionInputs.all { it != null }) { "Optional section group requires positive moment kNm/m, effective depth d mm and adopted As mm2 per rib together, or all blank" }
        val section = slab.analysisMomentKnMPerM?.let { moment ->
            val d = slab.adoptedEffectiveDepthMm!!
            val steel = slab.adoptedSteelAreaMm2PerRib!!
            InputGuard.positive("analysis positive moment (kNm/m)", moment)
            InputGuard.positive("adopted effective depth d", d)
            InputGuard.positive("adopted As per rib", steel)
            require(d < slab.totalThickness) { "Effective depth d must be inside total slab depth" }
            require(fcPrime >= 17.0) { "Section model requires f'c >= 17 MPa (Table 22.2.2.4.3)" }
            // Rectangular web only. Require yielded tensile steel; no compression steel/axial force.
            val beta = when { fcPrime <= 28.0 -> .85; fcPrime >= 55.0 -> .65; else -> .85 - .05 * (fcPrime - 28.0) / 7.0 }
            val a = steel * fy / (.85 * fcPrime * slab.ribWidth)
            val c = a / beta
            val eps = .003 * (d - c) / c
            val epsY = fy / 200000.0
            require(eps.isFinite() && a.isFinite() && eps >= epsY && epsY < .005) { "Adopted section is outside the yielded tensile-steel model, so the compression-controlled/non-yielding section did not run" }
            val phi = if (eps >= .005) .90 else .65 + .25 * (eps - epsY) / (.005 - epsY)
            val capacity = phi * steel * fy * (d - a / 2.0) / 1e6
            val demand = moment * slab.ribSpacing / 1000.0
            require(capacity.isFinite() && demand.isFinite()) { "Section input magnitude is outside the supported numeric range" }
            WaffleSectionReview(demand, d, steel, beta, a, c, eps, phi, capacity, demand <= capacity && eps >= .004)
        }
        return WaffleCodeReview(
            if (aci) ACI_LABEL else SBC_LABEL, checks, rho * 1000.0 * topping, min(4.0 * topping, 300.0), section,
            listOf(
                "f'c is entered cylinder strength directly; no cube conversion. Geometry applies to monolithic, regular, nonprestressed two-way ribs and removable forms (8.8.1.1 / 8.8.3.1).",
                "Temperature steel is a lower bound, NOT topping flexural design: 8.8.1.7; Table 24.4.3.2, spacing 24.4.3.3. No mesh or fabrication schedule is selected.",
                "Positive-moment section, if supplied: Mu per rib = entered factored kNm/m x spacing in m. Web-only rectangular section, ignoring beneficial flange; adopted As and d are engineer inputs, not selected bars. 22.2.1 / 22.2.2; beta1 Table 22.2.2.4.3; strain-based phi Tables 21.2.1/21.2.2; epsilon_t >= .004 (8.3.3.1); Es 20.2.2.2.",
                "Negative moment, axial force, compression steel, non-yielding tensile steel and d outside total depth are out of scope. This section check does not assess minimum bar area, bar fit, spacing, cover, anchorage or integrity (8.8.1.6).",
                "Without the optional moment/d/As group, rib flexure did not run. Panel analysis, shear, punching and deflection did not run in any case. Direct design needs the missing multi-span/adjacency/offset/stiffness inputs of 8.10.2. No unsourced moment coefficients, head size, assumed bar diameter or L/10 thickness is used.",
                "If joist geometry limits fail, use a slabs-and-beams design (8.8.1.8); the partial section calculation is not approval of that system. Full design INCOMPLETE, or FAIL when a calculated check fails."
            )
        )
    }

    fun advanced(slab: SlabType.Waffle, fcPrime: Double, fy: Double, aci: Boolean = false): AdvancedSlabResult {
        val review = evaluate(slab, fcPrime, fy, aci)
        val emptyBars = BarLayout(0.0, 0.0, BarDirection.BOTH, 0.0, 0)
        return AdvancedSlabResult(
            slabType = slab,
            flexureResult = SlabDesignResult(0.0, 0.0, 0.0, 0.0, 0.0, 0.0, false, 0.0,
                warnings = listOf("Full waffle design did not run"), codeNotes = review.notes, assessedFailure = review.hasFailure),
            shearCheck = ShearCheckResult(isSafe = false, assessed = false, notAssessedReason = "No simultaneous section Mu/Vu from analysis, so this check did not run"),
            deflectionCheck = DeflectionCheckResult(isSafe = false, message = "Serviceability did not run: no serviceability analysis was supplied"),
            punchingShearCheck = null,
            reinforcementLayout = ReinforcementLayout(emptyBars, emptyBars, null, emptyList()),
            concreteVolume = 0.0, formworkArea = 0.0, inventoryAnalysis = null, postTensionCalculations = null,
            // A reader gets a sentence, not the review's stored assessment token: "INCOMPLETE: ..." told a
            // person nothing about what had actually been checked.
            warnings = listOf(
                if (review.hasFailure)
                    "A geometry or section check failed; the full panel design, detailing, quantities and fabrication are not issued"
                else
                    "No calculated check failed; the full panel design, detailing, quantities and fabrication are not issued"
            ),
            codeNotes = review.notes, waffleReview = review
        )
    }
}
