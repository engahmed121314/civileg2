package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.calculations.base.FlatSlabDesign
import com.civileg.app.domain.calculations.base.WaffleSlabDesign
import com.civileg.app.domain.calculations.base.WaffleSlabDesign.WaffleSlabResult
import com.civileg.app.domain.calculations.base.WaffleSlabDesign.WaffleSlabInput
import com.civileg.app.domain.calculations.base.WaffleSlabDesign.RibDesignResult
import com.civileg.app.domain.calculations.base.WaffleSlabDesign.PunchingShearCheck
import com.civileg.app.domain.RebarResult
import com.civileg.app.domain.SafetyCheckItem
import com.civileg.app.domain.entities.LoadCombination
import com.civileg.app.domain.entities.CodeReference
import com.civileg.app.domain.entities.ShearReinforcementResult
import kotlin.math.*

/**
 * ECP 203 Waffle Slab Design Implementation
 *
 * References:
 *  - ECP 203-2025 6-2-2: ribbed slabs, which is what a waffle is (ribs in two directions, solid heads)
 *  - ECP 203-2025 §4-2-1-2: Flexural design
 *  - ECP 203-2025 §4-2-2: Shear limit state
 *  - ECP 203-2025 §4-3 with Table 4-10: deflection control
 *
 * Waffle slabs are two-way ribbed slabs with ribs in two directions and solid heads at columns.
 * Design includes:
 *  - Rib design (flexure, shear)
 *  - Solid head design (column heads)
 *  - Topping/slab design
 *  - Punching shear at column heads
 *  - Deflection check
 */
class ECPWaffleSlabDesign : WaffleSlabDesign {

    companion object {
        private const val RIB_COVER_MM = 20.0   // app's assumed cover for the rib layout
        private const val RIB_LINK_MM = 8.0      // app's assumed link dia for the rib layout
        private const val GAMMA_C = 1.5
        private const val GAMMA_S = 1.15
        // PHI_SHEAR لا تزال مستخدمة في القص الثاقب بالأسفل (طريقة ACI - تحتاج مراجعة منفصلة)
        private const val PHI_SHEAR = 0.75
        private const val EPSILON_CU = 0.003
        private const val ES = 200000.0
        private const val CONCRETE_UNIT_WEIGHT = 25.0
        private const val STEEL_UNIT_WEIGHT = 7850.0
        private const val MIN_RIB_WIDTH = 100.0
        private const val MIN_TOPPING = 50.0
        private const val MAX_RIB_SPACING = 600.0
        private const val COVER = 20.0
        private const val PI = 3.141592653589793
    }

    override fun design(input: WaffleSlabInput): WaffleSlabResult {
        InputGuard.notNull("input", input)
        InputGuard.positive("fcu", input.fcu)
        InputGuard.positive("fy", input.fy)
        InputGuard.positive("lx", input.lx)
        InputGuard.positive("ly", input.ly)
        InputGuard.positive("ribHeight", input.ribHeight)
        InputGuard.positive("ribWidth", input.ribWidth)
        InputGuard.positive("ribSpacing", input.ribSpacing)
        InputGuard.positive("toppingThickness", input.toppingThickness)
        InputGuard.positive("clearCover", input.clearCover)
        require(input.clearCover < input.ribHeight) { "Clear cover must be less than rib height" }
        require(input.ribSpacing > input.ribWidth) { "Rib spacing must exceed rib width" }
        InputGuard.nonNegative("deadLoad", input.deadLoad)
        InputGuard.nonNegative("liveLoad", input.liveLoad)
        InputGuard.nonNegative("supportWidthMm", input.supportWidthMm)
        require(input.supportWidthMm < input.lx) { "Support width must be smaller than the span it supports" }
        if (input.supportCase == WaffleSlabDesign.SupportCase.UNSPECIFIED) return WaffleSlabDesign.refused("Select the support case explicitly: beams or columns")
        if (input.supportCase == WaffleSlabDesign.SupportCase.ON_COLUMNS) {
            // The refusal names what this page cannot do and what it still needs, and cites only clauses read at the
            // folio: 6-2-2-6-3 designs a waffle like a flat slab (Fig 6-7), and 6-2-5-7 is the column-head family - the
            // moment transfer of -1, the waiver of -2, the simplified shear of -3. It does not claim the reference
            // requires a thickened head: the code mentions the drop as an option ("including the drop, if any",
            // 6-2-5-4), which enlarges the critical section, and neither 6-2-2-6-3 nor 6-2-5-7 requires one.
            //
            // What the page does do for this case is the head check of 6-2-5-7-1 at an interior column. That check
            // takes the transferred moment to the critical section the column's position gives, so the position is
            // asked for rather than defaulted: an interior section designed for an edge column is unsafe. The two
            // positions whose moment-transfer geometry is not established from the print are refused in their own
            // words, because a design on a guessed distance is worse than a refusal.
            val placement = input.columnPlacement
                ?: return WaffleSlabDesign.refused(
                    com.civileg.app.utils.LocaleHelper.text(
                        "بلاطة محمولة مباشرة على الأعمدة: المرجع يعالج هذه الحالة كبلاطة مسطحة (كود 203 بند 6-2-2-6-3)، والصفحة تفحص رأس العمود طبقاً للبند 6-2-5-7-1 للعمود الداخلي ولا تنفذ تحليل البلاطة المسطحة. حدد موضع العمود - داخلي أو طرفي أو ركن - لأن الفحص يأخذ العزم المنقول إلى القطاع الحرج الذي يحدده الموضع. المرجع لا يشترط رأساً مكبّراً: السقوط اختياري طبقاً للبند 6-2-5-4",
                        "slab carried directly on columns: the reference treats this case as a flat slab (ECP 203 6-2-2-6-3), and the page performs the head check of 6-2-5-7-1 at an interior column but not the flat-slab analysis. Select where the column sits - interior, edge or corner - because the check takes the transferred moment to the critical section that position gives. The reference does not require a thickened head: the drop is an option under 6-2-5-4"
                    )
                )
            if (placement.position != com.civileg.app.domain.calculations.ColumnPosition.INTERIOR) {
                // The edge and corner heads need two things the page does not collect, and neither is a value the app
                // may guess: the distance from the column face to the free edge, which Fig 6-13's edge b0 is limited
                // by, and the load the column delivers, which ECP 203 6-2-5-7 takes as given. The refusal names
                // whichever are missing, so the next reader knows exactly which inputs the page still owes.
                val missing = buildList {
                    if (placement.offsetMm == null) {
                        add(com.civileg.app.utils.LocaleHelper.text(
                            "البعد من وجه العمود إلى الحافة الحرة، الذي يحده عرض الشريحة b0 في الشكل 6-13",
                            "the distance from the column face to the free edge, which Fig 6-13's strip width b0 is limited by"
                        ))
                    }
                    if (input.columnReactionKn == null) {
                        add(com.civileg.app.utils.LocaleHelper.text(
                            "الحمل التصميمي الذي يسلّمه العمود إلى الرأس، الذي يأخذه البند 6-2-5-7 معطىً ولا يشتقه التطبيق",
                            "the design load the column delivers to the head, which 6-2-5-7 takes as given and the app does not derive"
                        ))
                    }
                }
                if (missing.isNotEmpty()) {
                    return WaffleSlabDesign.refused(
                        com.civileg.app.utils.LocaleHelper.text(
                            "العمود الطرفي أو الركني: العزم القطبي للقطاع الطرفي مقروء من الطبعة (المعادلة 6-24أ مع C_AB من 6-24ب و C_CD من سلسلة أبعاد الشكل 6-15)، لكن الفحص يحتاج: " + missing.joinToString("، ") + ". لا يخمّن التطبيق أياً منهما، وفحص الرأس الطرفي نفسه غير منفَّذ بعد، فيبقى الرفض حتى يُدخلا ويُنفَّذ الفحص",
                            "edge and corner columns: the edge section's polar moment is read from the print (Eq 6-24a with C_AB from 6-24b and C_CD from Fig 6-15's dimension chain), but the check needs " + missing.joinToString("; ") + ". The app guesses neither, and the edge head check itself is not implemented yet, so the case stays refused until both are entered and the check exists"
                        )
                    )
                }
            }
        }
        return com.civileg.app.domain.calculations.base.WaffleBeamDesign.run(
            this, input
        )
    }

    // ════════════════════════════════════════════════════════════════════════════════════

    override fun designRib(
        fcu: Double,
        fy: Double,
        ribWidth: Double,
        ribHeight: Double,
        ribSpacing: Double,
        clearSpan: Double,
        totalLoad: Double,
        loadCombination: LoadCombination,
        clearCover: Double,
        toppingThickness: Double
    ): WaffleSlabDesign.RibDesignResult {
        // ── InputGuard (ADR-010) — ECP 203 ──
        InputGuard.positive("fcu", fcu)
        InputGuard.positive("fy", fy)
        InputGuard.positive("ribWidth", ribWidth)
        InputGuard.positive("ribHeight", ribHeight)
        InputGuard.positive("ribSpacing", ribSpacing)
        InputGuard.positive("clearSpan", clearSpan)
        InputGuard.positive("clearCover", clearCover)
        require(clearCover < ribHeight) { "Clear cover must be less than rib height" }
        InputGuard.nonNegative("totalLoad", totalLoad)
        InputGuard.notNull("loadCombination", loadCombination)
        val warnings = mutableListOf<String>()
        val codeNotes = mutableListOf<String>()
        // Concrete-only shear is permitted only inside the depth limit of 4-2-2-1-6(د)(2).
        // The printed clause says half the stem width (عرض الجذع), whichever is larger: the stem is the rib web.
        val toppingMm = maxOf(toppingThickness, 0.0)
        val stemWidthMm = ribWidth
        val shearLimitMm = com.civileg.app.domain.calculations.ecp.ECP2020JoistRules
            .concreteOnlyDepthLimitMm(toppingMm, stemWidthMm)
        val shearEligible = com.civileg.app.domain.calculations.ecp.ECP2020JoistRules
            .concreteOnlyGeometryEligible(ribHeight, toppingMm, stemWidthMm)
        val shearInadmissible: String? = if (shearEligible) null else
            "Rib shear fails the concrete-only depth limit: ECP 203 4-2-2-1-6(د)(2) permits concrete-only shear design of a hollow slab rib only when the depth does not exceed max(250 mm, 2.5 x flange thickness, stem width/2) = ${"%.0f".format(shearLimitMm)} mm, and this rib is ${"%.0f".format(ribHeight)} mm. Next step: design shear links for the rib, or bring the rib depth to ${"%.0f".format(shearLimitMm)} mm or less, or widen the rib web so that half of it reaches ${"%.0f".format(ribHeight)} mm. None of these is designed on this page"
        val fc = fcu / GAMMA_C  // engine's own concrete strength for the rectangular block
        // totalLoad is the FACTORED area load in kN/m2 (design() factors it once); see WaffleRibCalc
        // ECP 203-2025 6-3-1-8: the flange the rib carries into flexure, capped at the rib spacing. A waffle's
        // perimeter is a solid zone rather than a rib, so every rib this page designs is an interior T section.
        val flangeMm = com.civileg.app.domain.calculations.ecp.ECP2025RibFlange
            .effectiveWidthMm(ribWidth, toppingMm, ribSpacing, clearSpan)
        codeNotes.add(com.civileg.app.domain.calculations.ecp.ECP2025RibFlange.note(ribWidth, toppingMm, flangeMm))
        return com.civileg.app.domain.calculations.base.WaffleRibCalc.design(
            com.civileg.app.domain.calculations.beam.BeamBarLayout.Code.ECP, com.civileg.app.domain.calculations.beam.BeamBarLayout.DIAMETERS, com.civileg.app.domain.calculations.base.WaffleRibCalc.ecpTFlex(fcu, fy, ribWidth, flangeMm, toppingMm),
            ribWidth, ribHeight, ribSpacing, clearSpan, totalLoad,
            clearCover, 0.0,
            { d, asCalc -> com.civileg.app.domain.calculations.ecp.ECP2020JoistRules.minimumFlexuralSteelMm2(fcu, fy, ribWidth, ribHeight, d, asCalc, true) },
            com.civileg.app.domain.calculations.base.WaffleRibCalc.Shear(
                { d, _, _, _ -> 0.16 * sqrt(fcu / GAMMA_C) * ribWidth * d / 1000.0 },
                1.0,
                "ECP 203 Eq 4-29: qcu = 0.16 sqrt(fcu/gc), concrete alone, no phi; QR = qcu bw d as the design reference",
                inadmissible = shearInadmissible
            ),
            "Rib shear is not computed: no sourced concrete-shear procedure is implemented for this code's ribs, so the rib cannot be accepted",
            warnings, codeNotes
        )
    }

    /** Not computed: no sourced waffle deflection procedure. Reports zero and not safe, never a pass. */
    override fun checkDeflection(
        span: Double, totalDepth: Double, ribWidth: Double, ribHeight: Double,
        fcu: Double, fy: Double, providedAs: Double, loadCombination: LoadCombination
    ): FlatSlabDesign.DeflectionResult {
        InputGuard.positive("span", span)
        return FlatSlabDesign.DeflectionResult(immediate = 0.0, longTerm = 0.0, allowable = 0.0, isSafe = false, ratio = 0.0)
    }

}