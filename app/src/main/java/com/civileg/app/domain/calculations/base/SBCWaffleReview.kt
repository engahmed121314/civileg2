package com.civileg.app.domain.calculations.base

import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.calculations.utils.UtilizationDisplay
import com.civileg.app.domain.entities.*
import kotlin.math.max
import kotlin.math.min

/** SBC 304-CR-18 printed pages, supplied text. No panel analysis or fabricated reinforcement. */
object SBCWaffleReview {
    const val SBC_LABEL = "SBC 304-CR-18"
    const val ACI_LABEL = "ACI 318-14 evaluated from SBC 304-CR-18 text"

    /**
     * What the advanced page does and does not produce for a waffle's rib reinforcement.
     *
     * The page runs the geometry review, a rib shear check when Vu, Mu, d and As at one section are supplied, a
     * web-only section check when a moment, d and As are, and the topping temperature steel. It produces no rib bar
     * selection, detailing or schedule, because a rib demand of the page's own needs a two-way panel analysis - the
     * direct design method with the limitations of 8.10.2, or the equivalent frame method of 8.11 - and this page
     * performs neither. The clause numbers are the printed SBC 304-CR-18 text's own, and the same text the ACI
     * branch of this page is evaluated from.
     *
     * Both halves are named in one sentence, because the page can show a rib shear result beside this line: a
     * statement that named only the absence would leave a reader to reconcile the two. Stated rather than left out,
     * because a page with no rib-steel row reads as a page whose ribs need no steel.
     */
    const val RIB_NOT_DESIGNED_EN =
        "Rib reinforcement: the rib shear check runs on this page when Vu, Mu, d and As at one section are supplied, " +
            "and a web-only section check when a moment, d and As are, but no rib bar is selected, detailed or " +
            "scheduled here, because the rib moment needs a two-way panel analysis - the direct design method " +
            "within the limitations of SBC 304-CR-18 8.10.2, or the equivalent frame method of 8.11 - and this page " +
            "runs neither."
    const val RIB_NOT_DESIGNED_AR =
        "تسليح الأعصاب: يُنفَّذ في هذه الصفحة فحص قص العصب عند إدخال Vu وMu وd وAs عند مقطع واحد، ويُنفَّذ فحص مقطع " +
            "الساق وحده عند إدخال العزم وd وAs، لكن لا يُختار عصب حديد ولا يُفصَّل ولا يُجدول هنا، لأن حساب عزم العصب " +
            "يحتاج تحليلاً للبلاطة في الاتجاهين - طريقة التصميم المباشر بحدود البند 8.10.2 من SBC 304-CR-18 أو طريقة " +
            "الإطار المكافئ بالبند 8.11 - وهذه الصفحة لا تنفذ أياً منهما."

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
            require(eps.isFinite() && a.isFinite() && eps >= epsY && epsY < .005) { "Adopted section is outside yielded tensile-steel model; compression-controlled or non-yielding: the section flexure check does not cover it" }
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
                "Rib section flexure is checked only when the optional moment/d/As group is supplied; without it no rib flexure check runs on this path.",
                "Panel analysis, shear, punching and deflection need inputs this page does not have: direct design needs the multi-span/adjacency/offset/stiffness inputs of 8.10.2. No unsourced moment coefficients, head size, assumed bar diameter or L/10 thickness is used.",
                "If joist geometry limits fail, use a slabs-and-beams design (8.8.1.8); the partial section calculation is not approval of that system. Full design INCOMPLETE, or FAIL when a calculated check fails."
            )
        )
    }

    /**
     * 8.8.1.5 rib shear, on the inputs the page collects: Vu per metre of width at the same section as the analysis
     * moment, with the adopted d and As per rib. Nothing here is assumed: a missing input leaves the check NOT
     * ASSESSED and names what is missing, and the note says the 1.1 of 8.8.1.5 was taken and on what basis.
     */
    private fun ribShearCheck(slab: SlabType.Waffle, fcPrime: Double): Pair<ShearCheckResult, List<String>> {
        val vuPerM = slab.analysisShearKnPerM
        val muPerM = slab.analysisMomentKnMPerM
        val d = slab.adoptedEffectiveDepthMm
        val asMm2 = slab.adoptedSteelAreaMm2PerRib
        val missing = buildList {
            if (vuPerM == null) add("Vu")
            if (muPerM == null) add("Mu")
            if (d == null) add("d")
            if (asMm2 == null) add("As per rib")
        }
        if (missing.isNotEmpty()) {
            val tail = " Row (a) of Table 22.5.5.1 needs Vu and Mu together, and rho_w needs As and d."
            val reason = if (missing.size == 4)
                "The shear check needs Vu, Mu, d and As at one section from an analysis; none is supplied. 8.8.1.5 takes Vc as 1.1 times the 22.5 value." + tail
            else "The shear check needs Vu, Mu, d and As at one section; not supplied: " + missing.joinToString(", ") + "." + tail
            return ShearCheckResult(isSafe = false, assessed = false, notAssessedReason = reason) to emptyList()
        }
        val perRib = slab.ribSpacing / 1000.0
        val vuRib = vuPerM!! * perRib
        val muRib = muPerM!! * perRib
        val dMm = d!!
        val asPerRib = asMm2!!
        val c = SBCRibShear.capacity(fcPrime, slab.ribWidth, dMm, asPerRib, vuRib, muRib)
        val phiVc = SBCRibShear.SHEAR_PHI * c.vcKn
        val limit = SBCRibShear.sectionLimitKn(fcPrime, slab.ribWidth, dMm, c.vcKn)
        val util = UtilizationDisplay.demandOverCapacity(vuRib, phiVc)
        if (util == null) {
            val reason = "The shear check cannot be assessed without finite Vu and a positive finite phi Vc."
            return ShearCheckResult(
                appliedShear = vuRib, shearCapacity = phiVc, isSafe = false, assessed = false,
                notAssessedReason = reason, utilizationIsFailureMarker = true, utilizationMarkerCheck = reason
            ) to emptyList()
        }
        val capacityOk = vuRib <= phiVc + 1e-9
        val sectionOk = vuRib <= limit + 1e-9
        val warnings = buildList {
            if (!capacityOk) add("Vu ${f(vuRib)} kN per rib exceeds phi Vc ${f(phiVc)} kN: shear reinforcement is required by 22.5.10 and is not designed on this page, so the rib is not accepted")
            if (!sectionOk) add("Vu ${f(vuRib)} kN per rib exceeds the 22.5.1.2 section limit ${f(limit)} kN: the rib section must be enlarged, because no amount of shear reinforcement rescues a section past that limit")
        }
        val notes = listOf(
            "Rib shear, 8.8.1.5: Vc = 1.1 x least of Table 22.5.5.1 = 1.1 x ${f(c.vc22_5Kn)} = ${f(c.vcKn)} kN per rib. The 1.1 is taken here: 8.8.1.5 permits it, it does not require it, and it is taken because this is a two-way joist system of 8.8.1.1 (ribs plus a top slab spanning in two directions).",
            "Table 22.5.5.1 at the section: (a) ${f(c.aKn)} kN with Vu ${f(vuRib)} kN and Mu ${f(muRib)} kNm simultaneous, (b) ${f(c.bKn)} kN, (c) ${f(c.cKn)} kN; rho_w = As/(bw d) = ${f(asPerRib)}/(${f0(slab.ribWidth)} x ${f0(dMm)}) = ${"%.5f".format(c.rhoW)}. sqrt(f'c) = ${f(c.sqrtFcEntered)} MPa held to ${f(c.sqrtFcUsed)} MPa by 22.5.3.1; the 22.5.3.2 exception is not taken because it is conditioned on minimum web reinforcement to 9.6.3.3 or 9.6.4.2, and this page designs none.",
            "Section limit 22.5.1.2: phi (Vc + 0.66 sqrt(f'c) bw d) = 0.75 x (${f(c.vcKn)} + ${f(0.66 * c.sqrtFcEntered * slab.ribWidth * dMm / 1000.0)}) = ${f(limit)} kN against Vu ${f(vuRib)} kN. The 0.66 term takes sqrt(f'c) as entered, because 22.5.3.1 caps the value used in Vc, Vci and Vcw and this limit is not one of those; the two readings differ only above f'c = 68.9 MPa.",
            "phi = 0.75 for shear, Table 21.2.1 row (b). Demand and capacity are per rib: the entered Vu and Mu are per metre of width and multiplied by the ${f0(slab.ribSpacing)} mm rib spacing."
        )
        return ShearCheckResult(
            appliedShear = vuRib, shearCapacity = phiVc, isSafe = capacityOk && sectionOk,
            utilizationRatio = util, warnings = warnings, assessed = true
        ) to notes
    }

    private fun f(v: Double): String = "%.1f".format(v)
    private fun f0(v: Double): String = "%.0f".format(v)

    fun advanced(slab: SlabType.Waffle, fcPrime: Double, fy: Double, aci: Boolean = false): AdvancedSlabResult {
        val review = evaluate(slab, fcPrime, fy, aci)
        val ribShear = ribShearCheck(slab, fcPrime)
        val emptyBars = BarLayout(0.0, 0.0, BarDirection.BOTH, 0.0, 0)
        return AdvancedSlabResult(
            slabType = slab,
            flexureResult = SlabDesignResult(0.0, 0.0, 0.0, 0.0, 0.0, 0.0, false, 0.0,
                warnings = listOf("Checks produced here: geometry limits, topping temperature steel and, when supplied, rib section flexure. Panel analysis, detailing, quantities and fabrication are not produced on this path"), codeNotes = review.notes, assessedFailure = review.hasFailure),
            shearCheck = ribShear.first,
            deflectionCheck = DeflectionCheckResult(isSafe = false, message = "The deflection check needs a serviceability analysis; none is supplied"),
            punchingShearCheck = null,
            reinforcementLayout = ReinforcementLayout(emptyBars, emptyBars, null, emptyList()),
            concreteVolume = 0.0, formworkArea = 0.0, inventoryAnalysis = null, postTensionCalculations = null,
            // The rib statement leads, because it is the member this page is about: the geometry checks below it say
            // the section is acceptable, not that its steel was designed.
            warnings = listOf(RIB_NOT_DESIGNED_EN, "${review.assessment}: full panel design, detailing, quantities and fabrication are not issued"),
            codeNotes = review.notes + ribShear.second, waffleReview = review,
            // The result says on itself that it is not a complete assessment: panel analysis, shear, punching,
            // deflection, quantities and detailing are not produced on this path, so no consumer has to read a zero
            // or a sentence inside the notes to find that out.
            // "Shear" left this list when the rib shear check landed: the check runs, the shear reinforcement design
            // does not, and the sentence has to say which of the two it means.
            notAssessedReason = "تصميم اللوحة الكامل وتصميم تسليح القص والثقب والترخيم والكميات والتفصيل غير صادرة من هذا المسار",
            notAssessedReasonEn = "full panel design, shear reinforcement design, punching, deflection, quantities and detailing are not issued from this path"
        )
    }
}
