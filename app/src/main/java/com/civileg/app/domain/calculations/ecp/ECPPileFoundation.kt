package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.ColumnPosition
import com.civileg.app.domain.calculations.utils.PileCapStatics
import com.civileg.app.domain.*
import com.civileg.app.domain.entities.CodeReference
import com.civileg.app.domain.SoilType
import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.calculations.base.*
import kotlin.math.*

/**
 * Pile foundation design engine per Egyptian Code ECP 203.
 * Covers:
 *  - Single pile capacity (shaft friction + end bearing) for driven, bored, CFA, micropile
 *  - Pile cap design: punching shear, beam shear, flexure
 *  - Pile group efficiency and block failure (FHWA GEC-12 section 7.2.2)
 *  - Settlement (open foundation text Eq 6.92/6.96)
 *  - Negative skin friction
 *  - Lateral load capacity (FHWA GEC-9 section 6.5)
 *  - Pile structural reinforcement design
 *
 * References:
 *  - ECP 203 (clause unverified) (Pile Foundations)
 *  - ECP 203 4-2-4-3 (Punching Shear)
 *  - Geotechnical methods (PILE-02): the design reference (clay/sand capacity); FHWA GEC-12 7.2.2
 *    (group), GEC-9 6.5 (lateral), GEC-10 10.3.5.3 (rock socket); settlement Eq 6.92/6.96
 */
class ECPPileFoundation : PileFoundationDesign {

    companion object {
        // Material partial safety factors (ECP 203) - the flat values; the shaft design scales them by
        // the eccentricity brace of 3-2-1-2 case (ب) inside designPileReinforcement.
        private const val GAMMA_C = 1.5
        private const val GAMMA_S = 1.15
        private const val GAMMA_CONCRETE = 25.0       // kN/m³

        // ECP 203 minimum reinforcement ratios
        private const val MIN_LONGITUDINAL_RATIO = 0.005  // 0.5% for piles (app value; ECP 203 Table 4-8 is dev-length betas, not this)
        private const val MAX_LONGITUDINAL_RATIO = 0.04   // 4%

        // Bearing capacity factors — LITERATURE, not code (ECP 202 not available free):
        // Terzaghi static formula qu = c*Nc + gamma*Df*Nq + 0.5*gamma*B*Nr; for piles in
        // clay N*c = 9.0 for cu >= 100 kPa (O'Neill & Reese 1999, FHWA drilled-shaft manual,
        // reproduced in https://futureacademyedu.com/wp-content/uploads/2024/09/Foundation-engineering-1-10-08-2024.pdf Eq 15.11).
        // Nq is phi-dependent in the source; the fixed 40 below is an engine constant (flagged to lead).
        private const val Nc = 9.0
        private const val Nr = 0.0   // negligible for deep foundations

        // Settlement parameters
        private const val MAX_UNIT_SHAFT = 100.0  // kN/m2, the design reference

        // Pile-shaft cover: app value 75 mm, matching SBC 304-CR-18 Table 20.6.1.3.1 for concrete cast against ground.
        // ECP 203-2025 states no pile-shaft cover at all: its contents carries no piles design section, and the only
        // piles entry is under the seismic requirements, which sets tie spacing and a minimum diameter and no cover.
        // So this constant is an app value that names itself one; the old cite "Table 4-3" was removed as unverified.
        private const val PILE_COVER = 75.0   // mm

        // Minimum pile diameter per type (mm)
        private const val MIN_DIAMETER_MICROPILE = 150.0
        private const val MIN_DIAMETER_BORED = 450.0
        private const val MIN_DIAMETER_DRIVEN = 250.0

        // Steel density for weight calculation
        private const val STEEL_DENSITY = 7850.0  // kg/m³
        /** Assumed bar diameter (mm) separating the two reinforcement layers of a cap. */
        private const val LAYER_OFFSET = 25.0
    }

    // ══════════════════════════════════════════════════════════
    // MAIN DESIGN ENTRY POINT
    // ══════════════════════════════════════════════════════════

    override fun designPile(input: PileInput): PileDesignResult {
        // ── InputGuard (ADR-010) — ECP 203 ──
        InputGuard.notNull("input", input)
        InputGuard.positive("fcu", input.fcu)
        // The soil strength is what the capacity is computed from, and the page accepts either a cohesive strength or a
        // friction angle: a sand has cu = 0 by definition and a positive phi, so neither is required on its own. What is
        // required is that the design has one of them - with both at zero the capacity comes out zero and the page
        // printed a ratio against nothing. This refuses that input here, where it is read, rather than downstream.
        require(input.cu > 0.0 || input.phi > 0.0) {
            "No soil strength to design the pile on: the undrained strength cu is ${input.cu} and the friction angle " +
                "phi is ${input.phi}. Enter a cohesive strength greater than zero for a clay, or a friction angle " +
                "greater than zero for a sand, and design again."
        }
        InputGuard.positive("fy", input.fy)
        InputGuard.positive("pileDiameter", input.pileDiameter)
        InputGuard.positive("pileLength", input.pileLength)
        InputGuard.nonNegative("axialLoad", input.axialLoad)
        InputGuard.notNull("pileType", input.pileType)
        InputGuard.notNull("soilType", input.soilType)

        val warnings = mutableListOf<String>()
        // The kind of each line above, recorded where the line is written. See PileWarnings.
        val warningKinds = com.civileg.app.domain.PileWarnings(warnings)
        warningKinds.addAll(com.civileg.app.domain.pileSpacingWarnings(input), com.civileg.app.domain.PileWarningKind.BUILDING)  // PILE-SPACING-1: the design reference
        val codeNotes = mutableListOf<String>()

        // Validate minimum diameter
        val minDia = when (input.pileType) {
            PileType.MICROPILE -> MIN_DIAMETER_MICROPILE
            PileType.BORED -> MIN_DIAMETER_BORED
            PileType.DRIVEN -> MIN_DIAMETER_DRIVEN
            PileType.CFA -> MIN_DIAMETER_BORED
        }
        if (input.pileDiameter < minDia) {
            warningKinds.add("Pile diameter ${input.pileDiameter}mm < min ${minDia}mm for ${input.pileType.displayName}", com.civileg.app.domain.PileWarningKind.BUILDING)
        }

        // 1. Single pile capacity
        val capacityResult = calculatePileCapacity(input)

        // 2. Pile group efficiency
        val groupInput = PileGroupInput(
            numberOfPiles = input.numberOfPiles,
            pileDiameter = input.pileDiameter,
            spacing = input.spacing,
            pattern = input.pileGroupPattern,
            soilType = input.soilType,
            pileLength = input.pileLength,
            pileType = input.pileType,
            cu = input.cu,
            phi = input.phi,
            gammaSoil = input.gammaSoil,
            safetyFactor = input.effectiveSafetyFactor
        )
        val groupResult = checkGroupEfficiency(groupInput)

        // 3. Settlement
        val settlementResult = calculateSettlement(input)

        // 4. Pile cap design
        val capInput = PileCapInput(
            axialLoad = input.axialLoad,
            momentX = input.momentLoad,
            momentY = 0.0,
            lateralLoad = input.lateralLoad,
            numberOfPiles = input.numberOfPiles,
            pileDiameter = input.pileDiameter,
            pileSpacing = input.pileDiameter * input.spacing,
            columnWidth = input.columnWidth,
            columnLength = input.columnLength,
            fcu = input.fcu,
            fy = input.fy,
            cover = input.capConcreteCover,
            pileGroupPattern = input.pileGroupPattern,
            eccentricityX = input.eccentricityX,
            eccentricityY = input.eccentricityY
        )
        val capResult = designPileCap(capInput)

        // 5. Lateral capacity (FHWA GEC-9 6.5)
        val lateralResult = calculateLateralCapacity(input) as com.civileg.app.domain.calculations.base.LateralLoadResult
        // PILE-LAT-1: the method's conditions and where this page leaves them, printed with the result
        if (lateralResult.computed) warningKinds.add(com.civileg.app.domain.PILE_LATERAL_GEC9_METHOD_LIMITS, com.civileg.app.domain.PileWarningKind.EXPLANATION)

        // 6. Negative skin friction (PILE-NSF-3: the design uses the same basis object the page prints)
        val dragload = dragloadBasis(input)
        val negFriction = dragload?.totalKN ?: 0.0

        // 7. Structural pile reinforcement design
        // The design moment is the entered head moment per pile, or the bending moment at the APPLIED
        // lateral load when that is larger. It used to be lateralResult.maxBendingMoment, the moment at
        // the ULTIMATE lateral capacity - a failure-state quantity used as a service demand, and on a
        // default pile 143 times the applied-load moment. The applied-load form is the same limit-
        // equilibrium expression evaluated at Pt = H (see lateralClayMomentAtLoad / lateralSandMomentAtLoad).
        val headMomentPerPile = input.momentLoad / input.numberOfPiles
        val lateralDemandPerPileForMoment = input.lateralLoad / input.numberOfPiles
        val momentAtAppliedLateral = when (input.soilType) {
            SoilType.CLAY -> com.civileg.app.domain.PileGeotechSourced.lateralClayMomentAtLoad(
                input.pileDiameter / 1000.0, input.cu, headMomentPerPile, lateralDemandPerPileForMoment
            )
            SoilType.ROCK -> headMomentPerPile
            else -> com.civileg.app.domain.PileGeotechSourced.lateralSandMomentAtLoad(
                input.pileDiameter / 1000.0,
                com.civileg.app.domain.PileGeotechSourced.effectiveGamma(input.gammaSoil, input.waterTableDepth, input.pileLength),
                input.phi, headMomentPerPile, lateralDemandPerPileForMoment
            )
        }
        val maxMomentOnPile = kotlin.math.max(headMomentPerPile, momentAtAppliedLateral)
        // PILE-UTIL-1: calculateNegativeSkinFriction returns the dragload of ONE pile, so it is added per pile.
        // The old (axialLoad + negFriction) / numberOfPiles added a per-pile force to the group total and then
        // divided by n, understating the design axial force by (n - 1) x negFriction.
        // MS-1: the elastic distribution feeds every pile-level check, not only the cap. Service loads
        // (the axial check compares to the ALLOWABLE capacity), moment and eccentricity included:
        // R = P/n + Mx.y/Sum(y^2) + My.x/Sum(x^2), the same expression the cap uses at factored loads.
        val pileLayout = PileCapStatics.layout(input.numberOfPiles, input.pileDiameter * input.spacing, input.pileGroupPattern)
        val serviceMx = input.momentLoad + input.axialLoad * input.eccentricityY
        val serviceMy = input.axialLoad * input.eccentricityX
        val pileLoads = PileCapStatics.pileLoads(pileLayout, input.axialLoad, serviceMx, serviceMy)
        val govPile = pileLoads.maxIndex
        val govPileLoad = pileLoads.maxLoad
        val minPileLoad = pileLoads.minLoad
        val loadPerPile = input.axialLoad / input.numberOfPiles  // display only; never the verdict number
        val maxAxialOnPile = govPileLoad + negFriction
        val pileReinforcement = designPileReinforcement(input, maxAxialOnPile, maxMomentOnPile)
        codeNotes.add(
            "Governing pile (MS-1): pile ${govPile + 1} of ${input.numberOfPiles} at (%.2f, %.2f) m carries %.1f kN under the elastic distribution at service loads (moment and eccentricity included); the axial check, the concrete working-stress check and the shaft steel use this pile, not the average %.1f kN".format(
                pileLayout.piles[govPile].x / 1000.0, pileLayout.piles[govPile].y / 1000.0, govPileLoad, loadPerPile
            )
        )
        // The 0.5% floor is an app value (no ECP 203-2025 clause; the design-reference value is not
        // in the scan): when it governs, the page says so instead of reading like a code minimum.
        if (pileReinforcement.minRatioApplied) codeNotes.add(
            "Pile longitudinal minimum 0.5% of the gross section applied: an app value, not an ECP 203 clause"
        )
        // Seismic tie densification is not applied anywhere on this page; the exclusion is
        // stated where the user reads it, not only here.
        codeNotes.add(
            "Ties are uniform at the shown spacing; the seismic tie densification over five pile diameters (at least 2 m) below the cap underside is not applied on this page"
        )
        // The shaft material factors carry the 3-2-1-2 case (ب) eccentricity brace; the page says what
        // was applied and what it costs, as a code-required quantity increase, not a defect.
        if (pileReinforcement.gammaBrace > 1.0) {
            val costText = when {
                pileReinforcement.steelDemandIncreasePct != null ->
                    "That is +%.1f%% more shaft steel demand on this pile than the flat factors: a quantity and cost increase the code requires, not a defect.".format(pileReinforcement.steelDemandIncreasePct)
                pileReinforcement.minRatioApplied ->
                    "The minimum steel already governs this pile, so the provided bars do not move."
                else ->
                    "The shaft now needs steel above the minimum where the flat factors needed none."
            }
            codeNotes.add(
                "Shaft material factors raised for the low eccentricity: gamma_c = %.3f, gamma_s = %.3f (1.5 and 1.15 x the brace %.4f of ECP 203 3-2-1-2 case (b), Eq 3-16-a/b); the demand eccentricity is floored at e/t = 0.05 with t the pile diameter, and the shear factors stay flat. %s".format(
                    1.5 * pileReinforcement.gammaBrace, 1.15 * pileReinforcement.gammaBrace, pileReinforcement.gammaBrace, costText
                )
            )
        } else {
            codeNotes.add(
                "Shaft material factors flat at gamma_c = 1.5, gamma_s = 1.15: the eccentricity brace of ECP 203 3-2-1-2 case (b) (Eq 3-16-a/b) is 1.0 for this pile (e/t at least 0.5, or no axial load); the shear factors stay flat"
            )
        }

        // 8. Overall checks and utilisation (PILE-UTIL-1).
        // Every ratio below is demand / capacity for ONE pile. The old utilisation was
        // loadPerPile / ((groupCapacity - negFriction) / n): it took the PER-PILE negative skin friction
        // (929 kN for the default 2x2 case) off the GROUP total and then divided by n, which left 9.6 kN of
        // "capacity" per pile and printed UTIL 5235% on the pile page. Negative skin friction is a per-pile
        // dragload: it is added to the per-pile design load (the same treatment the pile shaft steel gets
        // above), and the capacity is the group efficiency times the single-pile allowable capacity.
        // PILE-02: the allowable per pile is the group capacity over the pile count, so the block-failure
        // limit (inside groupResult.groupCapacity) governs the axial check when it is the smaller value.
        val allowablePerPile = groupResult.groupCapacity / input.numberOfPiles
        val axialDemandPerPile = maxAxialOnPile
        val axialUtil = if (allowablePerPile > 0.0) axialDemandPerPile / allowablePerPile else 2.0
        // MS-1: a pile the distribution puts in tension is checked against the shaft-only allowable
        // (no end bearing in tension; the same shaft model the compression capacity uses).
        val allowableUpliftPerPile = capacityResult.shaftResistance / input.effectiveSafetyFactor
        val upliftUtil = if (minPileLoad < 0.0 && allowableUpliftPerPile > 0.0) -minPileLoad / allowableUpliftPerPile else 0.0
        if (minPileLoad < 0.0) warningKinds.add(
            "Pile ${pileLoads.minIndex + 1} is in tension under the applied moment: uplift demand %.1f kN against the shaft-only allowable %.1f kN (no end bearing in tension)".format(-minPileLoad, allowableUpliftPerPile),
            com.civileg.app.domain.PileWarningKind.BUILDING
    )
        // PILE-02: missing inputs are plain prompts and keep the page out of SAFE (no label, no fake number).
        val inputPrompts = com.civileg.app.domain.pileInputPrompts(input)
        warningKinds.addAll(inputPrompts, com.civileg.app.domain.PileWarningKind.NOT_ASSESSED)
        // PILE-SET-1: a settlement check that did not run is named once, with the reason, and keeps the page out of
        // SAFE. Without it a rock socket read SAFE with no settlement row and no note: green and silent.
        pileSettlementNotRunLine(settlementResult)?.let { warningKinds.add(it, com.civileg.app.domain.PileWarningKind.NOT_ASSESSED) }
        // PILE-CONC-1: the design reference, Qall(pile) = A_pile x F_co, F_co 4.0 N/mm2 (lower bound of 4.0 to 5.0)
        val concreteUtil = com.civileg.app.domain.pileConcreteWorkingUtil(input.pileDiameter, axialDemandPerPile)
        val settlementUtil = if (settlementResult.computed && settlementResult.allowableSettlement > 0.0)
            settlementResult.totalSettlement / settlementResult.allowableSettlement else 0.0
        // PILE-C2 (pile-02 form): the app's own rule, with no ECP cite. At spacing <= 3D this page treats
        // the cap as a stocky element; strut-and-tie is not implemented, so the cap ratios leave the
        // utilisation, the cap rows are omitted downstream, and SAFE stays out of reach. The plain note
        // says why, and says the threshold is the app's.
        val capModelNA = com.civileg.app.domain.pileCapNeedsStrutTie(input)
        if (capModelNA) {
            warningKinds.add(com.civileg.app.domain.PILE_CAP_STRUT_TIE_NOTE, com.civileg.app.domain.PileWarningKind.EXPLANATION)
            warningKinds.add(com.civileg.app.domain.PILE_CAP_APP_RULE_NOTE, com.civileg.app.domain.PileWarningKind.EXPLANATION)
        }
        val punchingUtil = if (capModelNA || capResult.punchingShearCapacity <= 0.0) 0.0 else
            capResult.punchingShearStress / capResult.punchingShearCapacity
        val beamShearUtil = if (capModelNA || capResult.beamShearCapacity <= 0.0) 0.0 else
            capResult.beamShearStress / capResult.beamShearCapacity
        val lateralDemandPerPile = input.lateralLoad / input.numberOfPiles
        val lateralUtil = if (lateralResult.computed && lateralResult.allowableLateralCapacity > 0.0)
            lateralDemandPerPile / lateralResult.allowableLateralCapacity else 0.0
        // A failed bar check has no continuous demand/capacity ratio (the provided area is always >= the
        // required one); it reports 100% so a steel failure can never sit under a passing utilisation figure.
        // The pile steel check has a real ratio when the demand exceeds the maximum: demand / maximum area.
        val steelUtil = if (pileReinforcement.isSafe) 0.0 else
            maxOf(1.0, pileReinforcement.requiredLongitudinalArea / (MAX_LONGITUDINAL_RATIO * Math.PI * input.pileDiameter * input.pileDiameter / 4.0))
        if (!pileReinforcement.isSafe) warningKinds.add(
            "Pile longitudinal steel: the demand is %.0f mm2 (%.2f%% of the gross section) against the maximum ratio of %.1f%%; the pile cannot be reinforced within the limit, increase the pile diameter or the concrete strength".format(
                pileReinforcement.requiredLongitudinalArea, 100.0 * pileReinforcement.requiredLongitudinalArea / (Math.PI * input.pileDiameter * input.pileDiameter / 4.0), MAX_LONGITUDINAL_RATIO * 100.0),
            com.civileg.app.domain.PileWarningKind.BUILDING
    )
        codeNotes.add("Pile longitudinal ratio limits: 0.5%% minimum and 4.0%% maximum of the gross section, both app values - the code gives no pile percentage. The minimum carries no located ECP 203 clause; the maximum is the app's rule borrowed from the column maximum (6-4-7 (ب)). The shaft is designed for the bending moment of %.1f kN.m per pile".format(maxMomentOnPile))

        val utilizationRatio = maxOf(axialUtil, upliftUtil, settlementUtil, punchingUtil, beamShearUtil, lateralUtil, steelUtil, concreteUtil)
        // PILE-02: every listed check must pass, no input prompt may be open, and the spacing must meet the
        // printed minimum (pileSpacingBlocksSafety) for SAFE; anything else is NOT SAFE.
        // PILE-SET-1: a settlement check that did not run keeps the page out of SAFE. When it ran, its pass/fail is
        // already inside utilizationRatio; this gate is for the case where there is no ratio to read.
        // PILE-CHK-3: pile punching gates the verdict. pilePunchingOk is false both when the check was refused (no closed
        // perimeter) and when a real number fails it, and true when no pile is in compression, where pilePunch is null and
        // there is nothing to check. Pile punching is in none of the ratios above, so this gate is the only thing between a
        // failed pile punching and a green verdict.
        val isSafe = settlementResult.computed && utilizationRatio <= 1.0 && inputPrompts.isEmpty() && !capModelNA &&
            pileReinforcement.isSafe && !capResult.flexureOverReinforced && capResult.pilePunchingOk &&
            !com.civileg.app.domain.pileSpacingBlocksSafety(input)
        // The guard above answers "may this read SAFE"; it cannot say whether a NO came from a failed check or from a
        // check nobody ran. The verdict splits the same terms into those two, so the page prints NOT SAFE only where
        // something failed, and the middle state where the app declined to assess. Pile punching stays on the failure
        // side because pilePunchingOk is false both for a real failure and for a refusal with no closed perimeter, and
        // the failure must not be softened by a word; the punching row itself says which of the two it was.
        val verdict = com.civileg.app.domain.calculations.base.pileVerdict(
            isSafe = isSafe,
            failedCheck = utilizationRatio > 1.0 || !pileReinforcement.isSafe || !capResult.pilePunchingOk ||
                capResult.flexureOverReinforced || com.civileg.app.domain.pileSpacingBlocksSafety(input),
            declinedCondition = !settlementResult.computed || inputPrompts.isNotEmpty() || capModelNA
        )
        if (capResult.flexureOverReinforced && !capModelNA) warningKinds.add(
            "Cap flexure: still over-reinforced at the 2500 mm thickness limit; the section cannot be reinforced within the singly-reinforced limit. No cap steel is issued - increase the cap thickness or the concrete strength.", com.civileg.app.domain.PileWarningKind.BUILDING)
        val governingCheck = listOf(
            "axial capacity (governing pile + dragload)" to axialUtil,
            "pile uplift (tension)" to upliftUtil,
            "settlement" to settlementUtil,
            "cap punching shear" to punchingUtil,
            "cap one-way shear" to beamShearUtil,
            "lateral load" to lateralUtil,
            "pile longitudinal steel" to steelUtil,
            "pile concrete working stress" to concreteUtil
        ).maxByOrNull { it.second }?.first ?: "none"

        codeNotes.add("Cap load factor: service load x 1.6 = upper bound of U = 1.40 D + 1.60 L (ECP 203 Eq [3-1], clause 3-3-1-1 (b), printed); the D/L split is not an input, so the exact factor (1.4 to 1.6, or 1.5 (D+L) when L <= 0.75 D, Eq [3-2]) is not applied")
        // PILE-LF-1 (PILE-02): wind and earthquake effects are entered inside the service loads. With them
        // included, every ECP 203-2025 combination of clause 3-3-1-1 stays at or below the 1.6 x service-load
        // upper bound the cap checks use: Eq [3-4] (wind) is 0.8(1.40 D + 1.6 L + 1.6 W), whose largest
        // coefficient is 1.28; Eq [3-5] (earthquake) is 1.12 D + a L + S with a <= 1.0, whose largest
        // coefficient is 1.12; both are also floored at Eq [3-1]. The wind and seismic load cases therefore
        // keep the same cap checks, conservatively (wind and earthquake are never combined, per the clause).
        codeNotes.add("Lateral bending moment from the limit-equilibrium equations of a short, rigid, free-head pile in uniform soil, evaluated at the applied lateral load (%.1f kN.m per pile); not verified for slender piles".format(momentAtAppliedLateral))
        codeNotes.add("Wind/seismic: W/E/S effects are entered inside the service loads; ECP 203 Eq [3-4] (max coefficient 1.28) and Eq [3-5] (max 1.12) stay below the 1.6 upper bound used here, so the cap checks are conservative for those load cases (clause 3-3-1-1, printed)")
        codeNotes.add(CodeReference.ECP.PILE_CAPACITY)
        codeNotes.add("ECP 203: Pile Foundation Design")
        codeNotes.add(
            "Utilisation " + String.format(java.util.Locale.US, "%.3f", utilizationRatio) +
                " (demand/capacity, one pile): governing check " + governingCheck +
                "; design axial " + String.format(java.util.Locale.US, "%.1f", axialDemandPerPile) + " kN = governing pile load " +
                String.format(java.util.Locale.US, "%.1f", govPileLoad) + " + dragload " +
                String.format(java.util.Locale.US, "%.1f", negFriction) + " kN per pile (average " +
                String.format(java.util.Locale.US, "%.1f", loadPerPile) + " kN shown for reference)"
        )
        codeNotes.add("Pile: ${input.pileType.displayName}, Ø${input.pileDiameter.toInt()}mm x ${input.pileLength}m")
        codeNotes.add("Soil: ${input.soilType.displayName}, FS=${input.effectiveSafetyFactor} (${input.loadCase})")
        codeNotes.add("Ultimate capacity: ${"%.1f".format(capacityResult.ultimateCapacity)} kN")
        codeNotes.add("Allowable capacity: ${"%.1f".format(capacityResult.allowableCapacity)} kN")
        codeNotes.add("Group efficiency: ${"%.2f".format(groupResult.efficiencyFactor)}")
        // The bar designation is not repeated here. The page prints it on its own row from pileReinforcement.barString,
        // and a designation at two places is read as two: the notes carry the clauses and the methods, the rows carry
        // the bars.
        codeNotes.add("Geotechnical rows and their sources (PILE-02): single-pile capacity in clay and sand from the design reference; group efficiency and block failure FHWA GEC-12 (NHI-16-009) section 7.2.2; lateral capacity FHWA GEC-9 (HIF-18-031) section 6.5 (short pile, free head, uniform soil); rock socket FHWA GEC-10 (NHI-18-024) section 10.3.5.3; settlement from the open foundation-engineering text (Eq 6.92 with the Fig 6.66 influence factor, group factor Eq 6.96). Pile-shaft cover 75 mm and 0.5% minimum longitudinal steel: app values (SBC 304 Table 20.6.1.3.1; no ECP 203 pile clause located)")
        if (negFriction > 0) {
            codeNotes.add("Negative skin friction: ${"%.1f".format(negFriction)} kN")
            // PILE-NSF-3: the page printed the dragload as a bare number, so a reader could not reproduce it.
            // The warning now carries the product and the basis of each factor. It is the only surface that
            // does: no drawing renderer prints DrawingResultSummary.codeNotes, so the sheet shows the dragload
            // only inside its axial row.
            dragload?.let { warningKinds.add(it.describe("Negative skin friction (dragload)"), com.civileg.app.domain.PileWarningKind.BUILDING) }
        } else {
            // PILE-NSF-6: a zero dragload that was decided is said out loud; a missing depth is a prompt.
            // One list only: the sheet prints warnings + codeNotes, so adding it to both would print it twice.
            settlingLayerDecisionNote(input)?.let { warningKinds.add(it, com.civileg.app.domain.PileWarningKind.EXPLANATION) }
        }

        return PileDesignResult(
            verdict = verdict,
            pileType = input.pileType.displayName,
            soilType = input.soilType.displayName,
            pileDiameterMm = input.pileDiameter,
            pileLengthM = input.pileLength,
            numberOfPiles = input.numberOfPiles,
            fcu = input.fcu,
            fy = input.fy,
            axialLoad = input.axialLoad,
            lateralLoad = input.lateralLoad,
            columnWidth = input.columnWidth,
            columnLength = input.columnLength,
            capacityResult = capacityResult,
            groupResult = groupResult,
            settlementResult = settlementResult,
            capResult = capResult,
            // The cover the cap was designed on, from the same input object the cap engine was handed.
            capCoverMm = capInput.cover,
            lateralCapacity = lateralResult.allowableLateralCapacity,
            lateralUtilizationRatio = lateralUtil,
            negativeSkinFriction = negFriction,
            pileReinforcement = pileReinforcement,
            isSafe = isSafe,
            utilizationRatio = utilizationRatio,
            governingPileLabel = "pile ${govPile + 1} of ${input.numberOfPiles} at (%.2f, %.2f) m".format(pileLayout.piles[govPile].x / 1000.0, pileLayout.piles[govPile].y / 1000.0),
            governingPileLoadKn = govPileLoad,
            governingPileUtilisation = axialUtil,
            upliftPileLoadKn = if (minPileLoad < 0.0) minPileLoad else 0.0,
            warnings = warnings,
            warningKinds = warningKinds.kinds(),
            pileSpacingMm = input.spacing * input.pileDiameter,
            pilePattern = input.pileGroupPattern,
            codeNotes = codeNotes
        )
    }

    // ══════════════════════════════════════════════════════════
    // SINGLE PILE GEOTECHNICAL CAPACITY
    // ══════════════════════════════════════════════════════════

    override fun calculatePileCapacity(input: PileInput): PileCapacityResult {
        // ── InputGuard (ADR-010) — ECP 203 ──
        InputGuard.notNull("input", input)
        InputGuard.positive("fcu", input.fcu)
        InputGuard.positive("fy", input.fy)
        InputGuard.positive("pileDiameter", input.pileDiameter)
        InputGuard.positive("pileLength", input.pileLength)
        InputGuard.notNull("pileType", input.pileType)
        InputGuard.notNull("soilType", input.soilType)

        val D = input.pileDiameter / 1000.0  // m
        val L = input.pileLength             // m
        val perimeter = PI * D               // m
        val area = PI * D * D / 4.0          // m²

        // Effective length below scour depth
        val effectiveLength = kotlin.math.max(L - input.scourDepth, 1.0)

        // Shaft resistance and end bearing depend on soil type
        val (shaftResistance, endBearingResistance) = when (input.soilType) {
            com.civileg.app.domain.SoilType.CLAY -> calculateClayCapacity(
                input = input,
                D = D,
                L = effectiveLength,
                perimeter = perimeter,
                area = area
            )
            com.civileg.app.domain.SoilType.SAND -> calculateSandCapacity(
                input = input,
                D = D,
                L = effectiveLength,
                perimeter = perimeter,
                area = area
            )
            com.civileg.app.domain.SoilType.ROCK -> {
                // PILE-02: FHWA GEC-10 (NHI-18-024) section 10.3.5.3, "normal" rock socket:
                // side fSN = pa x sqrt(qu / pa) (Eq 10-21, C = 1.0), base qBN = 2.5 x qu (Eq 10-23);
                // the cu input is the rock qu; socket length is the entered embedment depth.
                com.civileg.app.domain.PileGeotechSourced.rockSocket(
                    D, input.embedmentDepth, input.cu, input.fcu
                )
            }
        }
        // PILE-02: the MIXED split and the 0.15/3 x cu rock formulas had no printed source; removed.

        val ultimateCapacity = shaftResistance + endBearingResistance
        val allowableCapacity = ultimateCapacity / input.effectiveSafetyFactor
        val utilizationRatio = input.axialLoad / (allowableCapacity * input.numberOfPiles)

        return PileCapacityResult(
            ultimateCapacity = ultimateCapacity,
            allowableCapacity = allowableCapacity,
            shaftResistance = shaftResistance,
            endBearingResistance = endBearingResistance,
            fs = input.effectiveSafetyFactor,
            utilizationRatio = utilizationRatio
        )
    }

    /**
     * Unit adhesion on the shaft in clay (kN/m2).
     * DRIVEN (displacement) concrete pile: the design reference printed, table 4-4,
     * timber/concrete rows, maximum adhesion Ca against cohesion c, linear between the table points.
     * Other pile types: alpha * c (BORED alpha 0.35; CFA 0.7 and micropile 0.4 are app values, no
     * source), never above 100 kN/m2.
     */
    internal fun clayUnitAdhesion(pileType: PileType, cu: Double): Double =
        com.civileg.app.domain.BookPileGeotech.clayUnitAdhesion(pileType, cu)

    private fun calculateClayCapacity(
        input: PileInput,
        D: Double, L: Double,
        perimeter: Double, area: Double
    ): Pair<Double, Double> = com.civileg.app.domain.BookPileGeotech.clay(input, D, L)

    /**
     * Sand capacity per the design reference:
     *  - shaft: Fs = K_HC * sigma' * tan(delta), delta = 3/4 phi, sigma' = effective stress at the
     *    middle of the pile length, K_HC table 4-6 (PileType.kHc); Qs = Fs * perimeter * L
     *  - tip: qb = q * Nq, q = effective stress at the tip, Nq from table 4-5
     *    (phi' 25/30/35/40 -> Nq 15/30/75/150, linear between), phi' = (phi + 40)/2 driven, phi - 3 bored
     * App values (not in the book): CFA and micropile use the bored phi' rule. PILE-02: the phi' clamps
     * and the embedment factor had no printed source and are removed; a phi' outside 25 to 40 gives no
     * end bearing and a plain input prompt.
     */
    private fun calculateSandCapacity(
        input: PileInput,
        D: Double, L: Double,
        perimeter: Double, area: Double
    ): Pair<Double, Double> = com.civileg.app.domain.BookPileGeotech.sand(input, D, L)

    internal fun nqTable45(phiPrime: Double): Double? = com.civileg.app.domain.BookPileGeotech.nqTable45(phiPrime)

    // ══════════════════════════════════════════════════════════
    // PILE CAP DESIGN (ECP 203 (clause unverified))
    // ══════════════════════════════════════════════════════════

    override fun designPileCap(input: PileCapInput): PileCapResult {
        // ── InputGuard (ADR-010) — ECP 203 ──
        InputGuard.notNull("input", input)
        InputGuard.positive("fcu", input.fcu)
        InputGuard.positive("fy", input.fy)
        InputGuard.positive("pileDiameter", input.pileDiameter)
        InputGuard.positive("pileSpacing", input.pileSpacing)
        InputGuard.nonNegative("axialLoad", input.axialLoad)

        // One list, and it is the one PileCapResult carries and the page prints. The cap's failure sentences used
        // to go into a second local list that was never returned, so a cap that failed a check printed red rows
        // and no sentence saying which check failed or by how much.
        val notes = mutableListOf<String>()
        // The kinds of the lines above, recorded where they are written and carried on the cap result beside them.
        val capWarningKinds = com.civileg.app.domain.PileWarnings(notes)

        val n = input.numberOfPiles
        val Dp = input.pileDiameter
        val spacing = input.pileSpacing
        val colW = input.columnWidth
        val colL = input.columnLength

        // 1. Cap dimensions from the real pile positions (x along the cap width, y along the cap length)
        val layout = PileCapStatics.layout(n, spacing, input.pileGroupPattern)
        val edgeDist = (Dp / 2.0 + 100.0).coerceAtLeast(200.0)  // min 200mm edge (app value)
        val capWidth = ceil((layout.extentX + Dp + 2 * edgeDist) / 50.0) * 50.0
        val capLength = ceil((layout.extentY + Dp + 2 * edgeDist) / 50.0) * 50.0

        // 2. Cap thickness (CAP-THICK-1): start at max(spacing/3, 400 mm, the smaller column dimension)
        // and iterate +50 mm until punching (Eq 4-44/4-46) and one-way shear (Eq 4-29) pass; capped at
        // 2500 mm, where the checks stay false and the result fails honestly. The 400 mm floor and the
        // smaller-column-dimension tail are ECP 203-2025 6-7-1 item 5: 300 mm for
        // footings, 400 mm for caps, and not less than the smaller column dimension in both cases,
        // and so as to satisfy the one-way and punching shear requirements of 4-2-4-2 and 4-2-4-3.
        // spacing/3 above that floor stays an app starting value.
        val minThickness = maxOf(spacing / 3.0, 400.0, minOf(colW, colL))
        val startThickness = ceil(minThickness / 50.0) * 50.0

        // 3. Pile reactions with eccentricity: R = P/n + Mx*y/Sum(y^2) + My*x/Sum(x^2), from the pile coordinates.
        // PileCapInput loads are service (the geotech path compares them to the ALLOWABLE capacity); the checks below
        // are ULS (design strengths), so factor with max(gD, gL) = 1.6 (ECP 203 load factors; no D/L split in PileInput).
        val lf = 1.6  // upper bound of U = 1.40 D + 1.60 L, ECP 203 Eq [3-1], printed (no D/L split in PileInput)
        val pu = input.axialLoad * lf
        // momentX/momentY are moments ABOUT the X and Y axes; an eccentricity in x gives a moment about Y (and the reverse).
        val totalMx = input.momentX * lf + pu * input.eccentricityY
        val totalMy = input.momentY * lf + pu * input.eccentricityX
        val reactions = PileCapStatics.reactions(layout, pu, totalMx, totalMy)
        layout.note?.let { capWarningKinds.add(it, com.civileg.app.domain.PileWarningKind.BUILDING) }
        if (PileCapStatics.hasUplift(reactions)) capWarningKinds.add("A pile reaction is negative (uplift); it is left out of the section moments and shears", com.civileg.app.domain.PileWarningKind.BUILDING)
        capWarningKinds.add("Loads are service loads factored by $lf, the upper bound of 1.4D + 1.6L (no dead/live split is input)", com.civileg.app.domain.PileWarningKind.EXPLANATION)
        capWarningKinds.add("Deep-beam (strut-and-tie) model: ECP 203 6-7-2-4 permits a pile cap to be designed by a strut-and-tie (space-truss) model (6-7-2-4-1, 6-7-2-4-3); where pile centres are more than 3 pile diameters apart the main tie steel is spread over 1.5 pile diameters about each pile axis (6-7-2-4-2). This page does not implement strut-and-tie, so it applies an app rule of its own, with no ECP cite: " +
            (if (spacing > 3.0 * Dp) "the spacing here is %.1f diameters, above 3, so the beam-shear and flexure checks below apply".format(spacing / Dp)
             else "the spacing here is %.1f diameters, 3 or less, so the cap rows are left out of the verdict and this page does not design the cap in that case".format(spacing / Dp)), com.civileg.app.domain.PileWarningKind.EXPLANATION)
        capWarningKinds.add("Column punching assumes an interior column; pile punching uses the equivalent square of each pile and the cap outline", com.civileg.app.domain.PileWarningKind.EXPLANATION)
        capWarningKinds.add("One-way (beam) shear is taken at d/2 from the column face (ECP 203 6-7-3-2 and Fig 6-3-26) with the pile reaction rule of 6-7-3-4 (Fig 6-3-26, case c): a pile counts in full at half a diameter or more outside the section, not at all at half a diameter or more inside, linear between; the punching deduction applies the same fringe rule over the critical section of 6-7-3-3; capacity from the one-way family 4-27 to 4-30 (Eq 4-29)", com.civileg.app.domain.PileWarningKind.EXPLANATION)

        // ECP 203-2025 Eq 4-29 (printed 4-19): qcu = 0.16 sqrt(fcu/gc) (thickness-independent)
        val qcu = ECP2025ConcreteShear.oneWayQcu(input.fcu, GAMMA_C)  // MPa

        // Thickness iteration (CAP-THICK-1): punching and one-way shear both gain from a deeper cap.
        val maxCapThickness = 2500.0
        var capThickness = startThickness
        var d = 0.0
        var bo = 0.0
        var Vpunch = 0.0
        var punchingStress = 0.0
        var punchingCapacity = 0.0
        var punchingOk = false
        var beamShearStress = 0.0
        var beamShearOk = false
        var pilePunch: PileCapStatics.PilePunch? = null
        var flexOver = false
        var capFlexKx = 0.0
        var capFlexKy = 0.0
        while (true) {
            d = capThickness - input.cover - 10.0  // effective depth

            // 4. Punching shear check (ECP 203-2025 Eq 4-44, critical perimeter d/2 from the column face)
            // Net force = column load minus the reactions of the piles whose centres lie inside the critical
            // perimeter, with the half-diameter fringe rule of 6-7-2-3-4 (Fig 6-34) applied
            // per axis and linearly, the same rule the one-way section uses - not a binary in/out.
            bo = 2.0 * (colW + colL) + 4.0 * d  // mm
            val inside = PileCapStatics.reactionInsideFringed(layout, reactions, colW / 2.0 + d / 2.0, colL / 2.0 + d / 2.0, Dp)
            Vpunch = (pu - inside).coerceAtLeast(0.0)  // kN
            punchingStress = (Vpunch * 1000.0) / (bo * d)  // MPa
            // ECP 203-2025 Eq 4-46 a/b/c (PDF); interior column assumed
            punchingCapacity = ECP2025ConcreteShear.punchingQcup(input.fcu, d, bo, colW, colL)  // MPa
            punchingOk = punchingStress <= punchingCapacity

            // 5. One-way (beam) shear at d/2 from each column face: ECP 203-2025 6-7-2-3-2 and Fig 6-33-a
            //  put the pile-cap one-way section at d/2; the pile reaction rule of 6-7-2-3-4
            // (Fig 6-34) counts a pile in full at half a diameter or more outside the section,
            // not at all at half a diameter or more inside, linear between. Section across the full cap
            // length for shear along x, across the full cap width for shear along y.
            val vuX = PileCapStatics.sectionShear(layout, reactions, PileCapStatics.Axis.X, colW / 2.0 + d / 2.0, Dp)
            val vuY = PileCapStatics.sectionShear(layout, reactions, PileCapStatics.Axis.Y, colL / 2.0 + d / 2.0, Dp)
            beamShearStress = kotlin.math.max(vuX * 1000.0 / (capLength * d), vuY * 1000.0 / (capWidth * d))
            beamShearOk = beamShearStress <= qcu

            // Pile punching: governing pile through the cap, section d/2 from the pile, Eq 4-46 as for the column.
            val aEq = Dp * sqrt(PI) / 2.0
            // ECP 203 4-2-4-3 gives the section for a loaded area that is not rectangular as the loaded area's own
            // longer and shorter dimensions, so a circular pile enters as its diameter. ACI and SBC keep the
            // equal-area square, which is their own rule, and pass no loaded side.
            pilePunch = PileCapStatics.pilePunching(layout, reactions, Dp, d, capWidth, capLength, loadedSideMm = Dp) { perim, sides ->
                ECP2025ConcreteShear.punchingQcup(
                    input.fcu, d, perim, aEq, aEq,
                    when (sides) { 0 -> ColumnPosition.INTERIOR; 1 -> ColumnPosition.EDGE; else -> ColumnPosition.CORNER }
                )
            }
            val pileOk = pilePunch?.ok ?: true

            // Flexure limit (Eq 4-4 / Table 4-1): a section over the singly-reinforced limit needs more depth.
            val muXk = PileCapStatics.faceMoment(layout, reactions, PileCapStatics.Axis.X, colW / 2.0)
            val muYk = PileCapStatics.faceMoment(layout, reactions, PileCapStatics.Axis.Y, colL / 2.0)
            val xLower = muXk >= muYk
            val dXk = if (xLower) d else d - LAYER_OFFSET
            val dYk = if (xLower) d - LAYER_OFFSET else d
            val kBal = ECP2025Flexure.kLimit(input.fy)
            capFlexKx = muXk * 1e6 / (input.fcu * capLength * dXk * dXk)
            capFlexKy = muYk * 1e6 / (input.fcu * capWidth * dYk * dYk)
            flexOver = capFlexKx > kBal || capFlexKy > kBal

            // A refused pile punching cannot be cleared by thickness, so the loop ends where the refusal starts instead of
            // spending the rest of the search on an answer that does not exist and reporting the last number it tried.
            if ((punchingOk && beamShearOk && pileOk && !flexOver) || pilePunch?.refusal != null || capThickness >= maxCapThickness) break
            capThickness += 50.0
        }
        capWarningKinds.add("Cap thickness satisfies ECP 203 6-7-1 item 5: not less than 400 mm and not less than the smaller column dimension (%.0f mm)".format(minOf(colW, colL)), com.civileg.app.domain.PileWarningKind.EXPLANATION)

        if (!punchingOk) {
            capWarningKinds.add("Punching shear ${"%.2f".format(punchingStress)} > ${"%.2f".format(punchingCapacity)} MPa", com.civileg.app.domain.PileWarningKind.BUILDING)
        }
        pilePunch?.refusal?.let { capWarningKinds.add(it, com.civileg.app.domain.PileWarningKind.BUILDING) }
        pilePunch?.let { pp -> if (pp.refusal == null && !pp.ok) capWarningKinds.add("Pile punching ${"%.2f".format(pp.stressMpa)} > ${"%.2f".format(pp.capacityMpa)} MPa (ECP 203 4-2-4-3)", com.civileg.app.domain.PileWarningKind.BUILDING) }
        if (!beamShearOk) {
            capWarningKinds.add("Beam shear ${"%.2f".format(beamShearStress)} > ${"%.2f".format(qcu)} MPa", com.civileg.app.domain.PileWarningKind.BUILDING)
        }

        // 6. Flexure at the column faces: reactions of the piles outside the face times their lever arms.
        // Bars along X resist Mu_x (spread over the cap length), bars along Y resist Mu_y (spread over the cap width).
        val Mu_x = PileCapStatics.faceMoment(layout, reactions, PileCapStatics.Axis.X, colW / 2.0)  // kN.m
        val Mu_y = PileCapStatics.faceMoment(layout, reactions, PileCapStatics.Axis.Y, colL / 2.0)
        // The direction with the larger moment sits in the lower layer; the other one sits one bar higher.
        val xIsLower = Mu_x >= Mu_y
        val dX = if (xIsLower) d else d - LAYER_OFFSET
        val dY = if (xIsLower) d - LAYER_OFFSET else d
        capWarningKinds.add("Second reinforcement layer assumed ${LAYER_OFFSET.toInt()} mm above the first (bar diameter not known before selection)", com.civileg.app.domain.PileWarningKind.EXPLANATION)
        // Over the limit at the thickness cap: no steel number (a clamped lever arm would print a design
        // that does not exist); the warning gives the K values and the verdict fails.
        val noSteel = RebarDetail(bars = 0, diameter = 0, spacing = 0, area = 0.0, requiredArea = 0.0, ratio = 0.0)
        val reinfX = if (flexOver) noSteel else designCapReinforcement(input.fcu, input.fy, Mu_x, capLength, dX, capThickness, capWarningKinds, "X")
        val reinfY = if (flexOver) noSteel else designCapReinforcement(input.fcu, input.fy, Mu_y, capWidth, dY, capThickness, capWarningKinds, "Y")

        // 6b. Top mat (5b): ECP 203-2025 requires top shrinkage and temperature steel in every isolated
        // pile cap (6-7-2-2-6) and points to 6-7-4 for the amount: at least 0.15% of the actual concrete
        // section for high-strength steel, 0.25% for ordinary steel, and at least five 10 mm bars per metre
        // each way, bars at most 200 mm apart. At the 400 mm minimum thickness the ratio arm is 0.6 mm2/mm
        // against the floor's 0.3927, so the floor is dormant for any cap this page can design; it stays in
        // the code because it is the clause minimum, and a future thinner member would bind on it.
        val topReinfX = designCapTopSteel(capLength, capThickness, input.fcu, input.fy)
        val topReinfY = designCapTopSteel(capWidth, capThickness, input.fcu, input.fy)
        capWarningKinds.add("Top shrinkage and temperature steel: ECP 203 6-7-2-2-6 requires it in isolated pile caps and points to 6-7-4, whose minimum is 0.15% of the actual concrete section for high-strength steel (0.25% for ordinary steel) and at least five 10 mm bars per metre each way; the bars here are not more than 200 mm apart", com.civileg.app.domain.PileWarningKind.EXPLANATION)
        if (flexOver) capWarningKinds.add("Cap flexure: K = %.3f / %.3f (x / y) exceeds K_bal = %.3f at the 2500 mm limit; the section cannot be reinforced within the singly-reinforced limit".format(capFlexKx, capFlexKy, ECP2025Flexure.kLimit(input.fy)), com.civileg.app.domain.PileWarningKind.BUILDING)

        // Use the larger reinforcement as flexural
        val flexuralReinf = if (reinfX.requiredArea >= reinfY.requiredArea) reinfX else reinfY

        // 7. Punching shear reinforcement (if needed)
        val punchingReinf = if (!punchingOk) {
            val vpExcess = (punchingStress - punchingCapacity) * bo * d / 1000.0  // kN
            // ECP 203-2025 4-2-2-1-6 item (هـ): the stirrup yield stress is not taken above 420 N/mm2, so the
            // link area uses min(fy, 420). The flexural steel keeps the entered fy (this cap is for links only).
            val fyLinks = kotlin.math.min(input.fy, 420.0)
            val asvRequired = vpExcess * 1000.0 / (fyLinks / GAMMA_S * d)  // mm²
            if (input.fy > 420.0) capWarningKinds.add(
                "Punching links: the stirrup yield stress is capped at 420 N/mm2 (ECP 203 4-2-2-1-6 item (e)); the entered fy = %.0f N/mm2 still sizes the flexural steel".format(input.fy)
            , com.civileg.app.domain.PileWarningKind.EXPLANATION)
            val linksDia = selectLinksDiameter(asvRequired)
            val linksArea = PI * linksDia * linksDia / 4.0
            val nLinks = kotlin.math.max(4, ceil(asvRequired / linksArea).toInt())
            val linksSpacing = 75  // mm (close spacing for punching)
            RebarDetail(
                bars = nLinks,
                diameter = linksDia,
                spacing = linksSpacing,
                area = nLinks * linksArea,
                requiredArea = asvRequired,
                ratio = (nLinks * linksArea) / max(asvRequired, 1.0)
            )
        } else null

        // 8. Quantities
        val concreteVolume = capWidth * capLength * capThickness / 1e9  // m³
        val topX = topReinfX
        val topY = topReinfY
        val totalRebarLength = (reinfX.bars * capWidth + reinfY.bars * capLength +
                topX.bars * capWidth + topY.bars * capLength +
                (reinfX.bars + reinfY.bars + topX.bars + topY.bars) * 50 * 2) / 1000.0  // m approx
        val rebarDia = kotlin.math.max(kotlin.math.max(reinfX.diameter, reinfY.diameter), kotlin.math.max(topX.diameter, topY.diameter))
        val rebarAreaM = PI * (rebarDia.toDouble() / 1000.0).pow(2) / 4.0
        val steelWeight = totalRebarLength * rebarAreaM * STEEL_DENSITY

        return PileCapResult(
            capWidth = capWidth,
            capLength = capLength,
            capThickness = capThickness,
            punchingShearOk = punchingOk,
            punchingShearStress = punchingStress,
            punchingShearCapacity = punchingCapacity,
            beamShearOk = beamShearOk,
            beamShearStress = beamShearStress,
            beamShearCapacity = qcu,
            flexuralReinforcement = flexuralReinf,
            punchingReinforcement = punchingReinf,
            concreteVolume = concreteVolume,
            steelWeight = steelWeight,
            reinforcementAlongX = reinfX,
            reinforcementAlongY = reinfY,
            notes = notes,
            warningKinds = capWarningKinds.kinds(),
            pilePunchingOk = pilePunch?.refusal == null && (pilePunch?.ok ?: true),
            pilePunchingStress = if (pilePunch?.refusal == null) pilePunch?.stressMpa ?: 0.0 else 0.0,
            pilePunchingCapacity = if (pilePunch?.refusal == null) pilePunch?.capacityMpa ?: 0.0 else 0.0,
            pilePunchingRefusal = pilePunch?.refusal,
            flexureOverReinforced = flexOver,
            topReinforcementAlongX = topReinfX,
            topReinforcementAlongY = topReinfY
        )
    }

    /**
     * 5b top mat: the 6-7-4 minimum of 0.15% of the actual concrete section for high-strength steel
     * (0.25% for ordinary steel) and at least five 10 mm bars per metre each way, bars at most 200 mm
     * apart; required in isolated pile caps by ECP 203-2025 6-7-2-2-6, which points to 6-7-4.
     */
    private fun designCapTopSteel(width: Double, t: Double, fcu: Double, fy: Double): RebarDetail {
        // ECP 203-2025 6-7-4: 0.25% of the actual concrete section for ordinary mild steel; for
        // high-strength deformed steel 0.15% at fcu <= 30 N/mm2, 0.18% at fcu >= 40, and linear between - and at
        // least five 10 mm bars per metre each way (392.70 mm2/m). This read 0.0025/0.0015 flat with no fcu term,
        // so a cap on 45 MPa concrete got the 30 MPa ratio and came out 20 per cent light on the ratio arm. The
        // ratio now comes from the one object that holds the clause's steps; the bar floor stays 10 mm here, which
        // is this clause's bar and not item 2's 12 mm one. At the 400 mm minimum thickness the ratio arm is 0.6
        // mm2/mm against the floor's 0.3927, so the floor is dormant for any cap the page can design.
        val ratio = ECP2025FootingRules.minSteelSectionRatio(fcu, fy)
        val asReq = maxOf(ratio * width * t, 5.0 * PI * 100.0 / 4.0 * width / 1000.0)
        var barDia = 25.0
        for (cand in listOf(12.0, 14.0, 16.0, 18.0, 20.0, 22.0, 25.0)) {
            val a1 = PI * cand * cand / 4.0
            val nb = ceil(asReq / a1).toInt().coerceAtLeast(2)
            if (width / nb >= 100.0) { barDia = cand; break }
        }
        val barArea = PI * barDia * barDia / 4.0
        val nBars = ceil(asReq / barArea).toInt().coerceAtLeast(2)
        val spacing = floor(width / nBars).toInt().coerceAtMost(200)
        val actualBars = kotlin.math.max(nBars, ceil(width / spacing.coerceAtLeast(1)).toInt())
        val asProvided = actualBars * barArea
        return RebarDetail(
            bars = actualBars,
            diameter = barDia.toInt(),
            spacing = spacing,
            area = asProvided,
            requiredArea = asReq,
            ratio = asProvided / max(asReq, 1.0)
        )
    }

    private fun designCapReinforcement(
        fcu: Double, fy: Double,
        moment: Double, width: Double, d: Double, t: Double,
        warningKinds: com.civileg.app.domain.PileWarnings, label: String
    ): RebarDetail {
        val Mu = moment * 1e6  // N.mm, total over the section width
        val b = width          // mm, the full section the moment acts on (it was a fixed 1000 mm before)

        // K = Mu / (fcu * b * d²); K_bal from strain compatibility as in the footing engines
        val K = Mu / (fcu * b * d * d)
        val K_bal = ECP2025Flexure.kLimit(fy)  // Eq 4-4 / Table 4-1
        if (K > K_bal) {
            warningKinds.add("Cap $label: K=${"%.3f".format(K)} > K_bal=${"%.3f".format(K_bal)}; increase the cap thickness", com.civileg.app.domain.PileWarningKind.BUILDING)
        }

        // z = d * (0.5 + sqrt(0.25 - K/0.893))
        val z = ECP2025Flexure.leverArm(K, d)

        // As = Mu / (fy/gamma_s * z)
        val asRequired = Mu / (fy / GAMMA_S * z)
        // 5a: minimum tension steel per ECP 203-2025 6-7-1 item 2, on the full section b*t: 0.25% mild
        // (fy <= 240), 0.15% high-grade at fcu <= 30, 0.18% at fcu >= 40 (linear between), and at least
        // 5 x 12 mm bars per metre (ECP2025FootingRules.minSteelMm2). 6-7-4 gives similar ratios for
        // slabs on grade; it is not where this comes from. Was 0.15% of b*d, an app value.
        val asMin = ECP2025FootingRules.minSteelMm2(fcu, fy, b, t)
        val asFinal = kotlin.math.max(asRequired, asMin)

        // Smallest diameter that fits at >= 100 mm spacing across the width; spacing capped at 250 mm
        var barDia = 32.0
        for (cand in listOf(12.0, 14.0, 16.0, 18.0, 20.0, 22.0, 25.0, 28.0, 32.0)) {
            val a1 = PI * cand * cand / 4.0
            val nb = ceil(asFinal / a1).toInt().coerceAtLeast(2)
            if (width / nb >= 100.0) { barDia = cand; break }
        }
        val barArea = PI * barDia * barDia / 4.0
        val nBars = ceil(asFinal / barArea).toInt().coerceAtLeast(2)
        val spacing = floor(width / nBars).toInt().coerceAtMost(250)
        val actualBars = kotlin.math.max(nBars, ceil(width / spacing.coerceAtLeast(1)).toInt())
        val asProvided = actualBars * barArea

        return RebarDetail(
            bars = actualBars,
            diameter = barDia.toInt(),
            spacing = spacing,
            area = asProvided,
            requiredArea = asFinal,
            ratio = asProvided / max(asFinal, 1.0)
        )
    }

    /**
     * Parse pile group pattern string like "2x2", "3x3", "2x3".
     */
    private fun parsePattern(pattern: String, totalPiles: Int): Pair<Int, Int> {
        return try {
            val parts = pattern.lowercase().split("x")
            if (parts.size == 2) {
                val cols = parts[0].trim().toInt().coerceAtLeast(1)
                val rows = parts[1].trim().toInt().coerceAtLeast(1)
                Pair(cols, rows)
            } else {
                // Infer pattern from number of piles
                when {
                    totalPiles <= 1 -> Pair(1, 1)
                    totalPiles <= 2 -> Pair(2, 1)
                    totalPiles <= 4 -> Pair(2, 2)
                    totalPiles <= 6 -> Pair(3, 2)
                    totalPiles <= 9 -> Pair(3, 3)
                    else -> Pair(4, 4)
                }
            }
        } catch (e: Exception) {
            Pair(2, 2)
        }
    }

    /**
     * Count piles beyond the shear critical section.
     */
    private fun countPilesBeyondShearSpan(
        nCols: Int, nRows: Int,
        spacing: Double, shearSpan: Double, direction: Char
    ): Int {
        if (shearSpan <= 0) return 0
        val dim = if (direction == 'x') nCols else nRows
        return kotlin.math.max(0, dim / 2)
    }

    // ══════════════════════════════════════════════════════════
    // SETTLEMENT (PILE-02: Eq 6.92 + Fig 6.66, group factor Eq 6.96)
    // ══════════════════════════════════════════════════════════

    override fun calculateSettlement(input: PileInput): PileSettlementResult {
        // ── InputGuard (ADR-010) — ECP 203 ──
        InputGuard.notNull("input", input)
        InputGuard.positive("pileDiameter", input.pileDiameter)
        InputGuard.positive("pileLength", input.pileLength)
        InputGuard.nonNegative("axialLoad", input.axialLoad)

        // PILE-02: rock sockets have no settlement row (the Fig 6.66 influence chart is for friction
        // piles in soil); a missing Es or allowable-settlement input is a plain prompt, not a number.
        if (input.soilType == SoilType.ROCK ||
            input.soilModulusEsMpa <= 0.0 || input.allowableSettlementMm <= 0.0) {
            return PileSettlementResult(
                immediateSettlement = 0.0, consolidationSettlement = 0.0, totalSettlement = 0.0,
                allowableSettlement = input.allowableSettlementMm, isOk = false, computed = false,
                notComputedReason = pileSettlementNotComputedReason(input)
            )
        }

        // PILE-AXIAL-1: the single-pile formula takes the load of ONE pile (service load).
        val qw = input.axialLoad / input.numberOfPiles  // kN per pile
        val D = input.pileDiameter / 1000.0             // m
        val L = input.pileLength                        // m
        val esKpa = input.soilModulusEsMpa * 1000.0
        // Pile concrete modulus Ec = 4400 sqrt(fcu) MPa (ECP 203 4-1-1-1, the repo's ECP formula), in kPa.
        val epKpa = 4400.0 * kotlin.math.sqrt(input.fcu) * 1000.0
        val single = com.civileg.app.domain.PileGeotechSourced.singlePileSettlementMm(qw, esKpa, epKpa, D, L)
        // Group settlement = Rs x single, Rs = n^0.5 (Eq 6.96, Phi = 0.5)
        val total = single * com.civileg.app.domain.PileGeotechSourced.groupSettlementFactor(input.numberOfPiles)

        return PileSettlementResult(
            immediateSettlement = single,
            consolidationSettlement = 0.0,
            totalSettlement = total,
            allowableSettlement = input.allowableSettlementMm,
            isOk = total <= input.allowableSettlementMm,
            computed = true
        )
    }

    // ══════════════════════════════════════════════════════════
    // PILE GROUP EFFICIENCY (PILE-02: FHWA GEC-12 7.2.2)
    // ══════════════════════════════════════════════════════════

    override fun checkGroupEfficiency(input: PileGroupInput): PileGroupResult {
        // ── InputGuard (ADR-010) — ECP 203 ──
        InputGuard.notNull("input", input)
        InputGuard.positive("pileDiameter", input.pileDiameter)
        InputGuard.positive("pileLength", input.pileLength)
        InputGuard.notNull("soilType", input.soilType)

        val n = input.numberOfPiles
        val D = input.pileDiameter / 1000.0
        val spacing = D * input.spacing  // actual spacing in m
        val (nCols, nRows) = parsePattern(input.pattern, n)

        // PILE-02: FHWA GEC-12 (NHI-16-009) section 7.2.2.2 (see the shared module for the case table).
        val efficiency = com.civileg.app.domain.PileGeotechSourced.groupEfficiency(
            input.soilType, input.pileType, input.cu, input.spacing
        )

        // Single pile capacity from the user's soil inputs (PILE-GROUP-EFF-1).
        val singleUltimate = calculatePileCapacity(
            PileInput(
                pileType = input.pileType,
                pileDiameter = input.pileDiameter,
                pileLength = input.pileLength,
                numberOfPiles = 1,
                spacing = input.spacing,
                axialLoad = 0.0,
                lateralLoad = 0.0,
                momentLoad = 0.0,
                soilType = input.soilType,
                cu = input.cu,
                phi = input.phi,
                gammaSoil = input.gammaSoil,
                safetyFactor = input.safetyFactor
            )
        ).ultimateCapacity

        // PILE-02: clay groups also pass the block-failure check, GEC-12 Eq 7-36/7-37 (7.2.2.3).
        val totalPilesCount = nCols * nRows
        var groupUltimate = efficiency * totalPilesCount * singleUltimate
        if (input.soilType == com.civileg.app.domain.SoilType.CLAY && totalPilesCount > 1) {
            val block = com.civileg.app.domain.PileGeotechSourced.blockFailureCapacityKn(
                nRows, nCols, D, spacing, input.pileLength, input.cu
            )
            groupUltimate = minOf(groupUltimate, block)
        }
        val individualCapacity = singleUltimate / input.safetyFactor
        val groupCapacity = groupUltimate / input.safetyFactor

        return PileGroupResult(
            efficiencyFactor = if (totalPilesCount * individualCapacity > 0.0)
                groupCapacity / (totalPilesCount * individualCapacity) else 1.0,
            groupCapacity = groupCapacity,
            individualCapacity = individualCapacity,
            spacing = spacing * 1000.0,  // mm
            numberOfPiles = totalPilesCount,
            pattern = input.pattern
        )
    }

    // ══════════════════════════════════════════════════════════
    // LATERAL LOAD CAPACITY (PILE-02: FHWA GEC-9 6.5)
    // ══════════════════════════════════════════════════════════

    override fun calculateLateralCapacity(input: PileInput): LateralLoadResult {
        // ── InputGuard (ADR-010) — ECP 203 ──
        InputGuard.notNull("input", input)
        InputGuard.positive("pileDiameter", input.pileDiameter)
        InputGuard.positive("pileLength", input.pileLength)
        InputGuard.nonNegative("lateralLoad", input.lateralLoad)

        // PILE-02: FHWA GEC-9 (HIF-18-031) section 6.5, short pile with a free head in uniform soil
        // (limit-equilibrium method). No lateral row for rock sockets. Mt is the head moment of ONE pile.
        if (input.soilType == com.civileg.app.domain.SoilType.ROCK) {
            return LateralLoadResult(0.0, 0.0, 0.0, 0.0, 0.0, computed = false)
        }
        val Bb = input.pileDiameter / 1000.0  // m
        val L = input.pileLength              // m
        val mt = input.momentLoad / input.numberOfPiles  // kN.m per pile
        val (hu, mmax) = when (input.soilType) {
            com.civileg.app.domain.SoilType.CLAY ->
                com.civileg.app.domain.PileGeotechSourced.lateralClay(Bb, L, input.cu, mt)
            else ->
                com.civileg.app.domain.PileGeotechSourced.lateralSand(
                    Bb, L,
                    com.civileg.app.domain.PileGeotechSourced.effectiveGamma(
                        input.gammaSoil, input.waterTableDepth, L
                    ),
                    input.phi, mt
                )
        }
        // PILE-LF-1: the allowable lateral capacity uses the load-case factor of safety, like the axial one.
        val ha = hu / input.effectiveSafetyFactor
        return LateralLoadResult(
            ultimateLateralCapacity = hu,
            allowableLateralCapacity = ha,
            maxBendingMoment = mmax,
            depthToFixity = 0.0,
            deflectionAtHead = 0.0,
            computed = true
        )
    }

    // ══════════════════════════════════════════════════════════
    // NEGATIVE SKIN FRICTION
    // ══════════════════════════════════════════════════════════

    override fun calculateNegativeSkinFriction(input: PileInput): Double {
        // ── InputGuard (ADR-010) — ECP 203 ──
        InputGuard.notNull("input", input)
        InputGuard.positive("pileDiameter", input.pileDiameter)
        InputGuard.positive("pileLength", input.pileLength)
        return dragloadBasis(input)?.totalKN ?: 0.0
    }

    /**
     * PILE-NSF-3: the dragload of one pile and the sentence that explains it come from the same three
     * factors, so the page cannot print a product its own calculation does not use.
     *
     * Depth: the shaft above the tip, pile length less the embedment into the bearing layer. That is an app
     * assumption and not a soil property: the page has no settling-layer input, so the whole shaft above the
     * tip is taken as settling soil, and the printed note says so.
     * Unit friction: clay uses the same adhesion factor and the same cap as the positive shaft resistance;
     * sand uses 0.3 K_HC sigma' (the design reference).
     */
    private fun dragloadBasis(input: PileInput): DragloadBasis? {
        if (input.soilType == SoilType.ROCK) return null

        // PILE-NSF-5: the depth is entered on the page. It is not assumed here, and an empty field is not a
        // depth of zero: with no depth there is no dragload, and pileInputPrompts asks for it in words.
        val depthM = dragloadDepthM(input) ?: return null
        if (depthM <= 0.0) return null

        val D = input.pileDiameter / 1000.0
        val perimeter = PI * D

        val sigmaV = dragloadMidDepthEffectiveStress(input, depthM)

        // Unit negative skin friction (kN/m2).
        // PILE-NSF-1: clay used K * sigmaV * 0.5 under the comment "delta = 0.5 * cu approach". That 0.5 is not
        // an angle and not an adhesion: it is a multiplier on the effective stress, and for the default cu = 50 kPa
        // it gave 36.5 kPa of negative unit friction against the pile's own POSITIVE unit shaft resistance of
        // alpha * cu = 25 kPa. The same soil-pile interface cannot carry more load in reverse than forward.
        // Clay uses adhesion alpha * cu with the same adhesion factor as the positive shaft resistance; sand
        // keeps the beta method, 0.3 K_HC sigma' (PILE-NSF-2). PILE-NSF-3 carries the basis to the page.
        val nsfStress = when (input.soilType) {
            SoilType.CLAY -> clayUnitAdhesion(input.pileType, input.cu)
            SoilType.SAND -> 0.3 * input.pileType.kHc * sigmaV
            SoilType.ROCK -> 0.0
        }

        val unitBasis = if (input.soilType == SoilType.CLAY) {
            clayDragloadUnitFrictionBasis(input.pileType, input.cu)
        } else {
            sandDragloadUnitFrictionBasis(input, depthM, sigmaV)
        }

        return DragloadBasis(
            unitFrictionKPa = nsfStress,
            perimeterM = perimeter,
            depthM = depthM,
            unitFrictionBasis = unitBasis,
            depthBasis = dragloadDepthBasis(input, depthM),
            methodBasis = "No ECP 203 clause for negative skin friction is cited in this app; the unit friction follows the design reference."
        )
    }

    // ══════════════════════════════════════════════════════════
    // PILE STRUCTURAL REINFORCEMENT DESIGN (ECP 203)
    // ══════════════════════════════════════════════════════════

    override fun designPileReinforcement(
        input: PileInput,
        axialLoad: Double,  // kN per pile
        moment: Double      // kN.m per pile
    ): PileReinforcementResult {
        // ── InputGuard (ADR-010) — ECP 203 ──
        InputGuard.notNull("input", input)
        InputGuard.positive("fcu", input.fcu)
        InputGuard.positive("fy", input.fy)
        InputGuard.positive("pileDiameter", input.pileDiameter)
        InputGuard.nonNegative("axialLoad", axialLoad)
        InputGuard.nonNegative("moment", moment)
        val D = input.pileDiameter  // mm
        val d = D - PILE_COVER - 20.0  // effective depth (mm), assuming 20mm bar + cover
        val Ag = PI * D * D / 4.0    // gross area mm²
        val fcu = input.fcu
        val fy = input.fyp

        // Convert to N and N.mm. Loads are service (geotech path compares to ALLOWABLE); factor with max(1.4, 1.6).
        // GAMMA_C is the concrete MATERIAL factor (used below); it is not the load factor.
        val lf = 1.6
        val Nu = axialLoad * 1000.0 * lf  // factored axial load, N
        val Mu = moment * 1e6 * lf         // factored moment, N.mm

        // ECP 203-2025 3-2-1-2 case (ب), Eq 3-16-a/b: under axial load with bending the material
        // factors grow as the eccentricity shrinks (a compression-dominated section is governed by
        // the concrete, so the factors rise toward the pure-axial values):
        //   gamma_c = 1.5  x max(7/6 - (e/t)/3, 1)
        //   gamma_s = 1.15 x max(7/6 - (e/t)/3, 1)
        // The demand eccentricity e = max(Mu, Pu x e_min)/Pu is used as entered: the demand moment is
        // the conservative choice. e/t is floored at 0.05 (the minimum eccentricity), Pu = 0 keeps the
        // flat factors, and t is the bending-direction dimension (the pile diameter here). The shear
        // factors are left flat.
        val gammaBrace = if (Nu > 0) {
            val eOverT = maxOf(abs(Mu) / Nu / D, 0.05)
            maxOf(7.0 / 6.0 - eOverT / 3.0, 1.0)
        } else 1.0
        val gammaC = GAMMA_C * gammaBrace
        val gammaS = GAMMA_S * gammaBrace

        // Check if the section is compression-controlled or tension-controlled
        // Using simplified interaction approach per ECP 203

        // Required area of longitudinal reinforcement
        // For combined axial + bending (simplified column approach)
        // As = (Nu * e - 0.45 * fcu * Ag * (D/2 - d')) / (fy/gamma_s * (d - d'))
        // where d' = cover + bar/2
        val dPrime = PILE_COVER + 10.0  // mm

        // Concrete contribution
        val concreteCapacity = 0.45 * fcu * Ag / gammaC  // N

        // Required steel area
        val leverArm = (d - dPrime).coerceAtLeast(50.0)  // mm
        val steelDemand = (abs(Mu) - concreteCapacity * leverArm / 2.0).coerceAtLeast(0.0)
        val asRequired = steelDemand / (fy / gammaS * leverArm)

        // The same demand under the flat factors, so the page can say what the brace costs in steel.
        val steelDemandFlat = (abs(Mu) - 0.45 * fcu * Ag / GAMMA_C * leverArm / 2.0).coerceAtLeast(0.0)
        val asRequiredFlat = steelDemandFlat / (fy / GAMMA_S * leverArm)
        val steelDemandIncreasePct = if (gammaBrace > 1.0 && asRequiredFlat > 0.0)
            (asRequired - asRequiredFlat) / asRequiredFlat * 100.0 else null

        // Minimum reinforcement: app value 0.5% Ag (not a located ECP clause)
        val asMin = MIN_LONGITUDINAL_RATIO * Ag

        // Maximum reinforcement: 4% of the gross section, the app's rule borrowed from the column maximum (6-4-7 (ب))
        val asMax = MAX_LONGITUDINAL_RATIO * Ag

        // Final area
        // The required area is the demand (floored at the minimum), never clamped to the maximum: a pile that
        // needs more than the maximum ratio reports its demand and fails.
        val asFinal = maxOf(asRequired, asMin)

        // Select longitudinal bars (minimum 6 for piles per ECP 203)
        val barDia = selectPileBarDiameter(asFinal, D)
        val barArea = PI * barDia * barDia / 4.0
        val nBars = kotlin.math.max(6, ceil(asFinal / barArea).toInt())
        val asProvided = nBars * barArea

        // Ties/spirals (ECP 203 (clause unverified))
        // Ties diameter >= max(6mm, longitudinal/4)
        val tiesDia = kotlin.math.max(8.0, barDia / 4).toInt().coerceAtLeast(8)
        // Ties spacing <= min(16*barDia, 48*tiesDia, 0.75*D)
        val tiesSpacing = minOf(
            (16 * barDia).toInt(),
            48 * tiesDia,
            (0.75 * D).toInt()
        ).coerceAtLeast(100)

        val ratio = asProvided / Ag
        val isSafe = asProvided >= asMin && asFinal <= asMax && ratio <= MAX_LONGITUDINAL_RATIO

        return PileReinforcementResult(
            longitudinalBars = nBars,
            longitudinalDiameter = barDia.toInt(),
            longitudinalArea = asProvided,
            requiredLongitudinalArea = asFinal,
            tiesDiameter = tiesDia,
            tiesSpacing = tiesSpacing,
            isSafe = isSafe,
            ratio = ratio,
            minRatioApplied = asRequired < asMin,
            gammaBrace = gammaBrace,
            steelDemandIncreasePct = steelDemandIncreasePct
        )
    }

    // ══════════════════════════════════════════════════════════
    // HELPER METHODS
    // ══════════════════════════════════════════════════════════

    /**
     * Select bar diameter for pile cap reinforcement.
     */
    private fun selectBarDiameter(asRequired: Double): Double {
        val availableBars = listOf(12.0, 14.0, 16.0, 18.0, 20.0, 22.0, 25.0)
        return availableBars.firstOrNull { dia ->
            val area = PI * dia * dia / 4
            val barsPerMeter = ceil(asRequired / area).toInt()
            barsPerMeter in 4..20
        } ?: 16.0
    }

    /**
     * Select bar diameter for pile longitudinal reinforcement.
     */
    private fun selectPileBarDiameter(asRequired: Double, pileDia: Double): Double {
        val availableBars = listOf(16.0, 18.0, 20.0, 22.0, 25.0, 28.0, 32.0)
        val maxBars = (pileDia - 2 * PILE_COVER) / (3.0 * availableBars.first())  // min 3x bar spacing
        return availableBars.firstOrNull { dia ->
            val area = PI * dia * dia / 4
            val barsNeeded = ceil(asRequired / area).toInt().coerceAtLeast(6)
            barsNeeded <= maxBars
        } ?: 20.0
    }

    /**
     * Select links diameter for punching shear reinforcement.
     */
    private fun selectLinksDiameter(asvRequired: Double): Int {
        val available = listOf(8, 10, 12, 14, 16)
        return available.firstOrNull { dia ->
            val area = PI * dia * dia / 4.0
            area * 4 >= asvRequired  // minimum 4 legs
        } ?: 10
    }
}