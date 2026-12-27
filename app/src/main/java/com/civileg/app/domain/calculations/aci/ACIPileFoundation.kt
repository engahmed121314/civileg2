// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.calculations.utils.PileCapStatics
import com.civileg.app.domain.*
import com.civileg.app.domain.SoilType
import com.civileg.app.domain.calculations.InputGuard
import com.civileg.app.domain.calculations.base.*
import com.civileg.app.domain.entities.CodeReference
import kotlin.math.*

/**
 * ACI 318 Pile Foundation Design Implementation.
 *
 * References:
 *  - ACI 318 Chapter 13: Foundations (deep foundations §13.4)
 *  - ACI 318 §21.2.1: Strength reduction factors (φ flexure 0.9, shear 0.75, tied compression 0.65)
 *  - ACI 318 §22.5: One-way shear (Vc = 0.17·λ·√f'c·b·d)
 *  - ACI 318 §22.6.5: Two-way (punching) shear
 *  - ACI 318 §5.3.1: Load combinations (1.4D, 1.2D+1.6L governing)
 *  - Geotechnical methods (PILE-02): the design reference (clay/sand capacity); FHWA GEC-12
 *    (NHI-16-009) 7.2.2 group efficiency and block failure; FHWA GEC-9 (HIF-18-031) 6.5 lateral;
 *    FHWA GEC-10 (NHI-18-024) 10.3.5.3 rock socket; settlement per the open foundation text Eq 6.92/6.96
 *
 * Key ACI differences from ECP/SBC:
 *  - Uses f'c as entered (the input is the design cylinder strength)
 *  - Strength reduction: φ_flexure = 0.9, φ_shear = 0.75, φ_tied = 0.65
 *  - Load factors: 1.2DL + 1.6L governing (also checks 1.4DL)
 *  - Geotechnical alpha/beta methods are soil-mechanics (code-independent) — same as SBC/ECP
 *  - Minimum pile reinforcement per SBC 304-CR-2018 10.6.1.1 (column minimum, about 1%)
 *
 * ADR-010: كل معامل موثق ببنده. لا حذف — ملف جديد توسعي.
 */
class ACIPileFoundation : PileFoundationDesign {

    companion object {
        // ACI 318 strength reduction factors §21.2.1
        private const val PHI_FLEXURE = 0.9
        private const val PHI_SHEAR = 0.75
        private const val PHI_TIED = 0.65
        private const val PHI_SPIRAL = 0.75

        // ACI 318 §5.3.1 load combinations
        private const val LF_DL_ALONE = 1.4
        private const val LF_DL = 1.2
        private const val LF_LL = 1.6
        /** Assumed bar diameter (mm) separating the two reinforcement layers of a cap. */
        private const val LAYER_OFFSET = 25.0

        // Concrete properties
        private const val CONCRETE_UNIT_WEIGHT = 24.0  // kN/m³ (ACI normal-weight)
        private const val STEEL_UNIT_WEIGHT = 7850.0   // kg/m³
        private const val MIN_REIN_RATIO = 0.01        // 1% min for piles (ACI 10.6)
        private const val MAX_REIN_RATIO = 0.08        // 8% max (ACI 10.6.1)
        private const val MIN_TIE_SPACING = 150.0      // mm
        private const val MAX_TIE_SPACING = 300.0      // mm

        // Available bar diameters (mm)
        private val BAR_DIAMETERS = listOf(12.0, 14.0, 16.0, 18.0, 20.0, 22.0, 25.0, 28.0, 32.0)
    }

    // ══════════════════════════════════════════════════════════════
    // 1. MAIN ENTRY POINT
    // ══════════════════════════════════════════════════════════════

    override fun designPile(input: PileInput): PileDesignResult {
        // Rule 1.4: loud failures — validate before any maths
        InputGuard.positive("pileDiameter", input.pileDiameter)
        InputGuard.positive("pileLength", input.pileLength)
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
        InputGuard.positive("safetyFactor", input.effectiveSafetyFactor)
        InputGuard.positive("numberOfPiles", input.numberOfPiles)
        InputGuard.nonNegative("axialLoad", input.axialLoad)
        InputGuard.nonNegative("lateralLoad", input.lateralLoad)
        InputGuard.nonNegative("momentLoad", input.momentLoad)

        val warnings = mutableListOf<String>()
        warnings.addAll(com.civileg.app.domain.pileSpacingWarnings(input))  // PILE-SPACING-1: the design reference
        val codeNotes = mutableListOf<String>()

        val fc = input.fcu  // f'c used as entered
        codeNotes.add("ACI 318 Chapter 13: Deep Foundation Design")
        codeNotes.add(CodeReference.ACI.PILE_CAPACITY)
        // The engine uses the typed number as f'c. The field is labelled f'c under ACI, so no conversion happens and the
        // note states the basis it used instead of printing a conversion that never took place.
        codeNotes.add("f'c = %.1f MPa (cylinder strength, taken as entered) | ${CodeReference.ACI.FOOTING_REINFORCEMENT}".format(fc))
        codeNotes.add("φ_flex = $PHI_FLEXURE, φ_shear = $PHI_SHEAR, φ_tied = $PHI_TIED (ACI 318 §21.2.1)")
        codeNotes.add("Load combos: 1.2D+1.6L governing, 1.4D checked (ACI 318 §5.3.1)")
        codeNotes.add("Pile Type: ${input.pileType.displayName}, Soil: ${input.soilType.displayName}")
        codeNotes.add("Geotechnical rows and their sources (PILE-02): single-pile capacity in clay and sand from the design reference; group efficiency and block failure FHWA GEC-12 (NHI-16-009) section 7.2.2; lateral capacity FHWA GEC-9 (HIF-18-031) section 6.5 (short pile, free head, uniform soil); rock socket FHWA GEC-10 (NHI-18-024) section 10.3.5.3; settlement from the open foundation-engineering text (Eq 6.92 with the Fig 6.66 influence factor, group factor Eq 6.96). Cover = input (SBC 304 Table 20.6.1.3.1: 75 mm cast against ground)")

        // ── 1. Geotechnical capacity ──────────────────────────────
        val capacity = calculatePileCapacity(input)
        codeNotes.add(String.format(
            "Qu = %.0f kN (Qs = %.0f, Qb = %.0f), Qa = %.0f kN (FS = %.1f)",
            capacity.ultimateCapacity, capacity.shaftResistance,
            capacity.endBearingResistance, capacity.allowableCapacity, capacity.fs
        ))

        // ── 2. Settlement ─────────────────────────────────────────
        val settlement = calculateSettlement(input)
        if (settlement.computed) {
            codeNotes.add(String.format(
                "Settlement: single pile = %.1f mm, group = %.1f mm (allowable = %.0f mm) → %s",
                settlement.immediateSettlement, settlement.totalSettlement,
                settlement.allowableSettlement, if (settlement.isOk) "OK" else "FAIL"
            ))
        }

        // ── 3. Group efficiency ───────────────────────────────────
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
        codeNotes.add(String.format(
            "Group efficiency η = %.2f (FHWA GEC-12 7.2.2; cap assumed not in firm contact with the ground), group capacity = %.0f kN (%s)",
            groupResult.efficiencyFactor, groupResult.groupCapacity, groupResult.pattern
        ))

        // ── 4. Lateral capacity (per pile; no lateral row for rock sockets) ──
        val lateralResult = calculateLateralCapacity(input)
        val lateralDemandPerPile = input.lateralLoad / input.numberOfPiles
        val lateralOk = !lateralResult.computed || lateralDemandPerPile <= lateralResult.allowableLateralCapacity
        if (lateralResult.computed) {
            // PILE-LAT-1: the method's conditions and where this page leaves them, printed with the result
            warnings.add(com.civileg.app.domain.PILE_LATERAL_GEC9_METHOD_LIMITS)
            codeNotes.add(String.format(
                "Lateral: Hu = %.0f kN, Ha = %.0f kN per pile, M_max = %.1f kN.m (demand %.0f kN per pile) → %s",
                lateralResult.ultimateLateralCapacity, lateralResult.allowableLateralCapacity,
                lateralResult.maxBendingMoment, lateralDemandPerPile,
                if (lateralOk) "OK" else "FAIL"
            ))
        }

        // ── 5. Negative skin friction (PILE-NSF-3: the page prints the basis with the number) ─────
        val dragload = dragloadBasis(input)
        val negSkinFriction = dragload?.totalKN ?: 0.0
        if (negSkinFriction > 0) {
            codeNotes.add(String.format(
                "Negative skin friction = %.0f kN (over the settling-layer depth entered)", negSkinFriction
            ))
            // The old warning read "reduces net capacity", which is not what this engine does: the dragload
            // is added to the per-pile design load below. The note now says what the code does, and with what.
            dragload?.let { warnings.add(it.describe("Negative skin friction (dragload)")) }
        } else {
            // PILE-NSF-6: a zero dragload that was decided is said out loud; a missing depth is a prompt.
            // One list only: the sheet prints warnings + codeNotes, so adding it to both would print it twice.
            settlingLayerDecisionNote(input)?.let { warnings.add(it) }
        }

        // MS-1: the elastic distribution feeds every pile-level check, not only the cap. Service
        // loads (the axial check compares to the ALLOWABLE capacity), moment and eccentricity included:
        // R = P/n + Mx.y/Sum(y^2) + My.x/Sum(x^2), the same expression the cap uses at factored loads.
        val pileLayout = PileCapStatics.layout(input.numberOfPiles, input.pileDiameter * input.spacing, input.pileGroupPattern)
        val serviceMx = input.momentLoad + input.axialLoad * input.eccentricityY
        val serviceMy = input.axialLoad * input.eccentricityX
        val pileLoads = PileCapStatics.pileLoads(pileLayout, input.axialLoad, serviceMx, serviceMy)
        val govPile = pileLoads.maxIndex
        val govPileLoad = pileLoads.maxLoad
        val minPileLoad = pileLoads.minLoad
        val loadPerPileDisplay = input.axialLoad / input.numberOfPiles  // display only; never the verdict number

        // ── 6. Pile structural reinforcement ──────────────────────
        // MS-1: the shaft steel is designed for the governing pile (edge load + dragload, per-pile
        // moment), not the group total the old call passed.
        val pileReinf = designPileReinforcement(input, govPileLoad + negSkinFriction, input.momentLoad / input.numberOfPiles)
        codeNotes.add(String.format("Pile reinforcement (ACI 10.6): %s", pileReinf.barString))
        if (!pileReinf.isSafe) {
            warnings.add("Pile structural capacity insufficient — increase diameter or reinforcement")
        }

        // ── 7. Pile cap design ────────────────────────────────────
        val capInput = PileCapInput(
            axialLoad = input.axialLoad,
            momentX = input.momentLoad,
            momentY = 0.0,
            lateralLoad = input.lateralLoad,
            numberOfPiles = input.numberOfPiles,
            pileDiameter = input.pileDiameter,
            pileSpacing = input.spacing * input.pileDiameter,
            columnWidth = input.columnWidth,
            columnLength = input.columnLength,
            fcu = input.fcu,
            fy = input.fy,
            cover = input.capConcreteCover,
            pileGroupPattern = input.pileGroupPattern
        )
        val capResult = designPileCap(capInput)
        codeNotes.add(String.format(
            "Pile cap (ACI 13.2/22.6): %.0f × %.0f × %.0f mm, concrete = %.2f m³, steel = %.0f kg",
            capResult.capWidth, capResult.capLength, capResult.capThickness,
            capResult.concreteVolume, capResult.steelWeight
        ))
        if (!capResult.punchingShearOk) warnings.add("Pile cap punching shear FAIL (ACI 22.6.5)")
        if (!capResult.beamShearOk) warnings.add("Pile cap beam shear FAIL (ACI 22.5.5)")
        // PILE-CHK-3: a numeric pile punching failure is stated with the cap warnings, the same way the ECP page states it,
        // so both codes surface it instead of leaving it to one row on the screen.
        if (capResult.pilePunchingRefusal == null && !capResult.pilePunchingOk) warnings.add(
            "Pile punching %.2f > %.2f MPa (ACI 318 22.6.4.1)".format(capResult.pilePunchingStress, capResult.pilePunchingCapacity))

        // ── 8. Overall safety ─────────────────────────────────────
        // PILE-AXIAL-1: capacity.allowableCapacity is the allowable capacity of ONE pile and input.axialLoad is
        // the TOTAL load on the cap. The old code compared them directly (netCapacity >= input.axialLoad),
        // divided the total by the per-pile net capacity for the utilisation, and clamped the result to 2.0,
        // so a cap that was 2x or 20x overstressed both read 200%. Every ratio below is demand/capacity for
        // one pile, the dragload is added to the per-pile load, and the utilisation is the largest named
        // ratio with no clamp.
        val loadPerPile = loadPerPileDisplay
        // PILE-02: the allowable per pile is the group capacity over the pile count, so the block-failure
        // limit (inside groupResult.groupCapacity) governs the axial check when it is the smaller value.
        val allowablePerPile = groupResult.groupCapacity / input.numberOfPiles
        val axialDemandPerPile = govPileLoad + negSkinFriction
        val axialUtil = if (allowablePerPile > 0.0) axialDemandPerPile / allowablePerPile else 2.0
        // MS-1: a pile the distribution puts in tension is checked against the shaft-only allowable
        // (no end bearing in tension; the same shaft model the compression capacity uses).
        val allowableUpliftPerPile = capacity.shaftResistance / input.effectiveSafetyFactor
        val upliftUtil = if (minPileLoad < 0.0 && allowableUpliftPerPile > 0.0) -minPileLoad / allowableUpliftPerPile else 0.0
        if (minPileLoad < 0.0) warnings.add(
            "Pile ${pileLoads.minIndex + 1} is in tension under the applied moment: uplift demand %.1f kN against the shaft-only allowable %.1f kN (no end bearing in tension)".format(-minPileLoad, allowableUpliftPerPile)
        )
        // PILE-CONC-1: the design reference, Qall(pile) = A_pile x F_co, F_co 4.0 N/mm2 (lower bound of 4.0 to 5.0)
        val concreteUtil = com.civileg.app.domain.pileConcreteWorkingUtil(input.pileDiameter, axialDemandPerPile)
        val axialOk = axialUtil <= 1.0
        // PILE-02: missing inputs are plain prompts and keep the page out of SAFE (no label, no fake number).
        val inputPrompts = com.civileg.app.domain.pileInputPrompts(input)
        warnings.addAll(inputPrompts)
        // PILE-SET-1: a settlement check that did not run is named once, with the reason, and keeps the page out of
        // SAFE. Without it a rock socket read SAFE with no settlement row and no note: green and silent.
        pileSettlementNotRunLine(settlement)?.let { warnings.add(it) }
        val lateralUtilRatio = if (lateralResult.computed && lateralResult.allowableLateralCapacity > 0) {
            lateralDemandPerPile / lateralResult.allowableLateralCapacity
        } else 0.0
        val settlementUtil = if (settlement.computed && settlement.allowableSettlement > 0.0)
            settlement.totalSettlement / settlement.allowableSettlement else 0.0
        // PILE-C2 (pile-02 form): the app's own rule, with no ECP cite. At spacing <= 3D this page treats
        // the cap as a stocky element; strut-and-tie is not implemented, so the cap ratios leave the
        // utilisation, the cap rows are omitted downstream, and SAFE stays out of reach. The plain note
        // says why, and says the threshold is the app's.
        val capModelNA = com.civileg.app.domain.pileCapNeedsStrutTie(input)
        // PILE-C2 (pile-02 form): this page prints no ECP clause - only the code-neutral app-rule note.
        if (capModelNA) warnings.add(com.civileg.app.domain.PILE_CAP_APP_RULE_NOTE)
        val punchingUtil = if (capModelNA || capResult.punchingShearCapacity <= 0.0) 0.0 else
            capResult.punchingShearStress / capResult.punchingShearCapacity
        val beamShearUtil = if (capModelNA || capResult.beamShearCapacity <= 0.0) 0.0 else
            capResult.beamShearStress / capResult.beamShearCapacity
        val steelUtil = if (pileReinf.isSafe) 0.0 else 1.0
        val governingCheck = listOf(
            "axial capacity (governing pile + dragload)" to axialUtil,
            "pile uplift (tension)" to upliftUtil,
            "settlement" to settlementUtil,
            "cap punching shear" to punchingUtil,
            "cap one-way shear" to beamShearUtil,
            "lateral load" to lateralUtilRatio,
            "pile longitudinal steel" to steelUtil,
            "pile concrete working stress" to concreteUtil
        ).maxByOrNull { it.second }?.first ?: "none"
        val maxUtil = maxOf(axialUtil, upliftUtil, settlementUtil, punchingUtil, beamShearUtil, lateralUtilRatio, steelUtil, concreteUtil)
        codeNotes.add(
            "Governing pile (MS-1): pile ${govPile + 1} of ${input.numberOfPiles} at (%.2f, %.2f) m carries %.1f kN under the elastic distribution at service loads (moment and eccentricity included); the axial check, the concrete working-stress check and the shaft steel use this pile, not the average %.1f kN".format(
                pileLayout.piles[govPile].x / 1000.0, pileLayout.piles[govPile].y / 1000.0, govPileLoad, loadPerPile
            )
        )
        // ACI 318-14 22.6.5 (punching) and 22.5.5 (one-way): cap checks are checks like the rest.
        // PILE-02: spacing below the printed minimum keeps the page out of SAFE (the warning text stays).
        // PILE-CHK-3: pile punching gates the verdict, refused or numerically failed, and is a pass when no pile is in
        // compression (pilePunch is null, capacity 0).
        val overallSafe = axialOk && lateralOk && (settlement.computed && settlement.isOk) && pileReinf.isSafe &&
            !capModelNA && capResult.punchingShearOk && capResult.beamShearOk && !capResult.flexureOverReinforced &&
            capResult.pilePunchingOk &&
            concreteUtil <= 1.0 &&
            inputPrompts.isEmpty() && !com.civileg.app.domain.pileSpacingBlocksSafety(input)
        if (capResult.flexureOverReinforced) warnings.add(
            "Cap flexure: still over-reinforced at the 2500 mm thickness limit; the section cannot be reinforced within the singly-reinforced limit (ACI 318 Rn method). No cap steel is issued - increase the cap thickness or the concrete strength."
        )

        if (!axialOk) warnings.add(String.format(
            "Pile axial %.0f kN per pile (load %.0f + dragload %.0f) > allowable %.0f kN per pile",
            axialDemandPerPile, loadPerPile, negSkinFriction, allowablePerPile
        ))
        codeNotes.add(String.format(java.util.Locale.US,
            "Utilisation %.3f (demand/capacity, one pile): governing check %s; design axial %.1f kN = governing pile load %.1f + dragload %.1f kN per pile (average %.1f kN shown for reference)",
            maxUtil, governingCheck, axialDemandPerPile, govPileLoad, negSkinFriction, loadPerPile))
        if (settlement.computed && !settlement.isOk) warnings.add("Settlement exceeds the entered allowable settlement")

        return PileDesignResult(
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
            capacityResult = capacity,
            groupResult = groupResult,
            settlementResult = settlement,
            capResult = capResult,
            lateralCapacity = lateralResult.allowableLateralCapacity,
            lateralUtilizationRatio = lateralUtilRatio,
            negativeSkinFriction = negSkinFriction,
            pileReinforcement = pileReinf,
            isSafe = overallSafe,
            utilizationRatio = maxUtil,
            governingPileLabel = "pile ${govPile + 1} of ${input.numberOfPiles} at (%.2f, %.2f) m".format(pileLayout.piles[govPile].x / 1000.0, pileLayout.piles[govPile].y / 1000.0),
            governingPileLoadKn = govPileLoad,
            governingPileUtilisation = axialUtil,
            upliftPileLoadKn = if (minPileLoad < 0.0) minPileLoad else 0.0,
            warnings = warnings,
            codeNotes = codeNotes
        )
    }

    // ══════════════════════════════════════════════════════════════
    // 2. GEOTECHNICAL CAPACITY (soil mechanics — code-independent)
    // ══════════════════════════════════════════════════════════════

    override fun calculatePileCapacity(input: PileInput): PileCapacityResult {
        InputGuard.positive("pileDiameter", input.pileDiameter)
        InputGuard.positive("pileLength", input.pileLength)
        InputGuard.positive("safetyFactor", input.effectiveSafetyFactor)

        val D = input.pileDiameter / 1000.0  // m
        val L = input.pileLength             // m
        val fs = input.effectiveSafetyFactor

        var Qs = 0.0
        var Qb = 0.0

        when (input.soilType) {
            SoilType.CLAY -> {
                // PILE-GEO-1: the design reference (see BookPileGeotech); no concrete-code method
                val (qs, qb) = com.civileg.app.domain.BookPileGeotech.clay(input, D, L)
                Qs = qs; Qb = qb
            }
            SoilType.SAND -> {
                // PILE-GEO-1: the design reference (see BookPileGeotech)
                val (qs, qb) = com.civileg.app.domain.BookPileGeotech.sand(input, D, L)
                Qs = qs; Qb = qb
            }
            SoilType.ROCK -> {
                // PILE-02: FHWA GEC-10 (NHI-18-024) section 10.3.5.3, "normal" rock socket:
                // side fSN = pa x sqrt(qu / pa) (Eq 10-21, C = 1.0), base qBN = 2.5 x qu (Eq 10-23);
                // the cu input is the rock qu; socket length is the entered embedment depth.
                val (qs, qb) = com.civileg.app.domain.PileGeotechSourced.rockSocket(
                    D, input.embedmentDepth, input.cu, input.fcu
                )
                Qs = qs; Qb = qb
            }
        }
        // PILE-02: the MIXED soil split (40/60) and the legacy water-table factor for rock/mixed had no
        // printed source and are removed; the water table enters through the effective stress in sand.

        val Qu = Qs + Qb
        val Qa = Qu / fs

        return PileCapacityResult(
            ultimateCapacity = Qu,
            allowableCapacity = Qa,
            shaftResistance = Qs,
            endBearingResistance = Qb,
            fs = fs,
            utilizationRatio = if (Qa > 0) input.axialLoad / Qa else 2.0
        )
    }

    // ══════════════════════════════════════════════════════════════
    // 3. PILE CAP DESIGN (ACI 318 §13.2 / §22.5 / §22.6)
    // ══════════════════════════════════════════════════════════════

    override fun designPileCap(input: PileCapInput): PileCapResult {
        InputGuard.positive("axialLoad", input.axialLoad.coerceAtLeast(1.0))
        InputGuard.positive("numberOfPiles", input.numberOfPiles)
        InputGuard.positive("pileDiameter", input.pileDiameter)
        InputGuard.positive("fcu", input.fcu)
        InputGuard.positive("fy", input.fy)

        val n = input.numberOfPiles
        val dPile = input.pileDiameter
        val s = input.pileSpacing

        val colW = input.columnWidth
        val colL = input.columnLength
        // Pile edge distance: detailing assumption (no ACI clause fixes it); not a code value.
        val minOverhang = max(dPile * 0.3, 150.0)

        // Pile positions (x along the cap width, y along the cap length) from the pattern or the standard layout for n.
        val layout = PileCapStatics.layout(n, s, input.pileGroupPattern)
        // Cap edge = pile edge + overhang on every side (never less than the column + overhang for a single pile)
        val capWidth = max(layout.extentX + dPile, colW) + 2 * minOverhang
        val capLength = max(layout.extentY + dPile, colL) + 2 * minOverhang
        val fc = input.fcu  // f'c used as entered

        // PileCapInput loads are service (the geotech path compares them to the ALLOWABLE capacity);
        // factor with 1.6 = upper bound of U = 1.2D + 1.6L (ACI 318-14 5.3.1; the same 1.2D + 1.6L is printed
        // as footnote [1] of SBC 304-CR-18 Table 5.3.1). No D/L split input, so the exact factor (1.2 to 1.6) is not applied.
        val lf = LF_LL
        val pu = input.axialLoad * lf
        // Column eccentricity adds a moment; momentX/Y are moments ABOUT the x/y axes (kN.m, service).
        val mxU = (input.momentX + input.axialLoad * input.eccentricityY) * lf
        val myU = (input.momentY + input.axialLoad * input.eccentricityX) * lf
        val reactions = PileCapStatics.reactions(layout, pu, mxU, myU)
        val notes = mutableListOf<String>()
        layout.note?.let { notes.add(it) }
        notes.add("Loads are service loads factored by $lf, the upper bound of 1.2D + 1.6L (no dead/live split is input)")
        if (PileCapStatics.hasUplift(reactions)) notes.add("A pile reaction is negative (uplift); it is left out of the section moments and shears")
        notes.add("Deep-beam (strut-and-tie) behaviour of a stocky cap is not checked; the beam-shear and flexure checks here assume a slender cap")
        notes.add("Column punching assumes an interior column; pile punching uses the equivalent square of each pile and the cap outline")

        // Section moments at the column faces (ACI 318-14 Table 13.2.7.1); bars along x resist MuX, along y MuY.
        val muX = PileCapStatics.faceMoment(layout, reactions, PileCapStatics.Axis.X, colW / 2.0)
        val muY = PileCapStatics.faceMoment(layout, reactions, PileCapStatics.Axis.Y, colL / 2.0)
        // The direction with the larger moment sits in the lower layer (d); the other layer sits one bar higher.
        val xIsLower = muX >= muY
        // vc = min(0.33, 0.17(1+2/β), 0.083(2+αs·d/bo))·√f'c — interior αs=40
        val beta = max(colW, colL) / min(colW, colL).coerceAtLeast(1.0)
        val vc1 = 0.33 * sqrt(fc)
        val vc2 = 0.17 * (1.0 + 2.0 / beta) * sqrt(fc)
        val m = input.fy / (0.85 * fc)
        // Min steel: 13.3.1 refers shallow foundations to Ch 7/8; Table 7.6.1.1 (0.0020.Ag for fy<420, else
        // max(0.0018x420/fy, 0.0014).Ag, gross b x h) - not the beam minimum of 9.6.1.2 used before.
        val rhoMin = if (input.fy < 420.0) 0.0020 else max(0.0018 * 420.0 / input.fy, 0.0014)

        // ── CAP-THICK-1: size the thickness for punching, one-way shear and flexure ──
        // Iterate +50 mm until punching (ACI 318-14 Table 22.6.5.2), one-way shear in both directions
        // (Eq 22.5.5.1) and the rho <= 0.025 flexure limit in both directions all pass; capped at 2500 mm,
        // where the checks stay false and the result fails honestly.
        // ACI 318-14 13.4.2.1 (= SBC 304-CR-18 13.4.2.1): the cap's effective depth of bottom reinforcement is
        // at least 300 mm, so start at d = 300.
        var capThickness = max(300.0 + input.cover + 20.0, dPile * 0.5 + 150.0)
        val maxCapThickness = 2500.0
        var dCap = 0.0
        var bo = 0.0
        var VuPunch = 0.0
        var vcPunch = 0.0
        var punchOk = false
        var punchStress = 0.0
        var punchCapacity = 0.0
        var beamOk = false
        var beamShearStress = 0.0
        var beamShearCapacity = 0.0
        var overReinforced = false
        var pilePunch: PileCapStatics.PilePunch? = null
        var asReqX = 0.0
        var asReqY = 0.0
        var asMinX = 0.0
        var asMinY = 0.0
        while (true) {
            dCap = capThickness - input.cover - 20.0

            // ── Punching shear (ACI 22.6.5), full column load, no pile deduction (conservative) ──
            val b1 = colW + dCap
            val b2 = colL + dCap
            bo = 2.0 * (b1 + b2)
            VuPunch = pu
            val vc3 = 0.083 * (2.0 + 40.0 * dCap / bo.coerceAtLeast(1.0)) * sqrt(fc)
            val vcPunchStress = minOf(vc1, vc2, vc3)
            vcPunch = PHI_SHEAR * vcPunchStress * bo * dCap / 1000.0  // kN
            punchOk = VuPunch <= vcPunch
            punchStress = VuPunch / (bo * dCap).coerceAtLeast(1.0) * 1000.0
            punchCapacity = PHI_SHEAR * vcPunchStress

            // ── One-way (beam) shear at d from each column face (ACI 22.5.5, 13.4.2.5 pile fractions) ──
            val vuX = PileCapStatics.sectionShear(layout, reactions, PileCapStatics.Axis.X, colW / 2.0 + dCap, dPile)
            val vuY = PileCapStatics.sectionShear(layout, reactions, PileCapStatics.Axis.Y, colL / 2.0 + dCap, dPile)
            val stressX = vuX / (capLength * dCap) * 1000.0
            val stressY = vuY / (capWidth * dCap) * 1000.0
            beamShearStress = max(stressX, stressY)
            beamShearCapacity = PHI_SHEAR * 0.17 * sqrt(fc)
            beamOk = beamShearStress <= beamShearCapacity

            // ── Pile punching: governing pile through the cap, section d/2 from the pile (ACI 22.6.4.1), same stress limits ──
            pilePunch = PileCapStatics.pilePunching(layout, reactions, dPile, dCap, capWidth, capLength, "ACI 318 22.6.4.1") { perim, sides ->
                val beta1 = 1.0  // equivalent square pile
                val alphaS = when (sides) { 0 -> 40.0; 1 -> 30.0; else -> 20.0 }
                PHI_SHEAR * minOf(0.33, 0.17 * (1.0 + 2.0 / beta1), 0.083 * (2.0 + alphaS * dCap / perim)) * sqrt(fc)
            }
            val pileOk = pilePunch?.ok ?: true

            // ── Flexure (ACI Rn-ρ, φ=0.9), each direction over the full cap dimension across it ──
            fun flex(mu: Double, b: Double, d: Double): Triple<Double, Double, Boolean> {
                val rn = mu * 1e6 / (PHI_FLEXURE * b * d * d)
                val rhoReq = (1.0 - sqrt(max(0.0, 1.0 - 2.0 * m * rn / input.fy))) / m
                val over = rhoReq > 0.025
                val asMin = rhoMin * b * capThickness  // As,min on the gross section b x h
                // Over the singly-reinforced limit: no required area is invented (the old clamp printed
                // 0.025 as if it were enough); the cap issues no steel and fails the row instead.
                if (over) return Triple(0.0, asMin, true)
                return Triple(max(rhoReq * b * d, asMin), asMin, false)
            }
            val dX = if (xIsLower) dCap else dCap - LAYER_OFFSET
            val dY = if (xIsLower) dCap - LAYER_OFFSET else dCap
            val fx = flex(muX, capLength, dX)
            val fy = flex(muY, capWidth, dY)
            asReqX = fx.first; asMinX = fx.second
            asReqY = fy.first; asMinY = fy.second
            overReinforced = fx.third || fy.third

            // A refused pile punching cannot be cleared by thickness: the loop ends where the refusal starts.
            if ((punchOk && beamOk && pileOk && !overReinforced) || pilePunch?.refusal != null || capThickness >= maxCapThickness) break
            capThickness += 50.0
        }
        pilePunch?.refusal?.let { notes.add(it) }

        // Bar selection must PROVIDE at least AsDesign (AUDIT 2026-11-21): a diameter is accepted only
        // if its provided area meets the requirement.
        fun selectBars(asReq: Double, asMin: Double, b: Double): RebarDetail {
            val asDesign = max(asReq, asMin)
            var selDia = BAR_DIAMETERS.last()
            var selSpacing = 100
            for (dia in BAR_DIAMETERS) {
                val area = PI * dia * dia / 4
                val nBars = ceil(asDesign / area).toInt().coerceAtLeast(4)
                val sp = floor(b / nBars).toInt().coerceAtLeast(100)
                val provided = area * (b / sp).toInt()
                if (sp <= 300 && provided >= asDesign) {
                    selDia = dia; selSpacing = sp; break
                }
            }
            val bars = (b / selSpacing).toInt()
            val asProv = PI * selDia * selDia / 4.0 * bars
            return RebarDetail(
                bars = bars, diameter = selDia.toInt(), spacing = selSpacing,
                area = asProv, requiredArea = asReq,
                ratio = if (asReq > 0) asProv / asReq else 1.0
            )
        }
        // Still over-reinforced at the 2500 mm page limit: no cap steel is issued (a number would
        // read like a design); the failing warning and the verdict carry it.
        val noSteel = RebarDetail(bars = 0, diameter = 0, spacing = 0, area = 0.0, requiredArea = 0.0, ratio = 0.0)
        val barsX = if (overReinforced) noSteel else selectBars(asReqX, asMinX, capLength)
        val barsY = if (overReinforced) noSteel else selectBars(asReqY, asMinY, capWidth)
        val flexRebar = if (overReinforced) noSteel else (if (barsX.requiredArea >= barsY.requiredArea) barsX else barsY)
        notes.add("Second reinforcement layer assumed ${LAYER_OFFSET.toInt()} mm above the first (bar diameter not known before selection)")

        val punchRebar = if (!punchOk) {
            val vsReq = max(0.0, VuPunch - vcPunch)
            val studsPerRow = max(4, (bo / 150.0).toInt())
            RebarDetail(
                bars = studsPerRow * 2,
                diameter = 12,
                spacing = 150,
                area = studsPerRow * 2 * PI * 12 * 12 / 4.0,
                requiredArea = vsReq,
                ratio = 1.2
            )
        } else null

        val concreteVolume = capWidth * capLength * capThickness / 1e9
        val steelWeight = (barsX.area * capWidth / 1e9 + barsY.area * capLength / 1e9) * STEEL_UNIT_WEIGHT  // mm2 x mm / 1e9 = m3

        return PileCapResult(
            capWidth = capWidth,
            capLength = capLength,
            capThickness = capThickness,
            punchingShearOk = punchOk,
            punchingShearStress = punchStress,
            punchingShearCapacity = punchCapacity,
            beamShearOk = beamOk,
            beamShearStress = beamShearStress,
            beamShearCapacity = beamShearCapacity,
            flexuralReinforcement = flexRebar,
            punchingReinforcement = punchRebar,
            concreteVolume = concreteVolume,
            steelWeight = steelWeight,
            reinforcementAlongX = barsX,
            reinforcementAlongY = barsY,
            notes = notes,
            pilePunchingOk = pilePunch?.refusal == null && (pilePunch?.ok ?: true),
            pilePunchingStress = if (pilePunch?.refusal == null) pilePunch?.stressMpa ?: 0.0 else 0.0,
            pilePunchingCapacity = if (pilePunch?.refusal == null) pilePunch?.capacityMpa ?: 0.0 else 0.0,
            pilePunchingRefusal = pilePunch?.refusal,
            flexureOverReinforced = overReinforced
        )
    }

    // ══════════════════════════════════════════════════════════════
    // 4. SETTLEMENT (PILE-02: Eq 6.92 + Fig 6.66, group factor Eq 6.96)
    // ══════════════════════════════════════════════════════════════

    override fun calculateSettlement(input: PileInput): PileSettlementResult {
        InputGuard.positive("pileDiameter", input.pileDiameter)
        InputGuard.positive("pileLength", input.pileLength)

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
        // Pile concrete modulus Ec = 4700 sqrt(f'c) MPa (ACI 318-14 19.2.2.1, from the SBC 304 text), in kPa.
        val epKpa = 4700.0 * kotlin.math.sqrt(input.fcu) * 1000.0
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

    // ══════════════════════════════════════════════════════════════
    // 5. GROUP EFFICIENCY (PILE-02: FHWA GEC-12 7.2.2)
    // ══════════════════════════════════════════════════════════════

    override fun checkGroupEfficiency(input: PileGroupInput): PileGroupResult {
        InputGuard.positive("pileDiameter", input.pileDiameter)
        InputGuard.positive("numberOfPiles", input.numberOfPiles.toDouble())

        val n = input.numberOfPiles
        val d = input.pileDiameter / 1000.0  // m
        val s = input.spacing * d             // spacing in m (spacing = xD)

        // PILE-02: FHWA GEC-12 (NHI-16-009) section 7.2.2.2 (see the shared module for the case table).
        val eta = com.civileg.app.domain.PileGeotechSourced.groupEfficiency(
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
        var groupUltimate = eta * n * singleUltimate
        if (input.soilType == SoilType.CLAY && n > 1) {
            val rows = kotlin.math.ceil(kotlin.math.sqrt(n.toDouble())).toInt()
            val cols = kotlin.math.ceil(n.toDouble() / rows).toInt()
            val block = com.civileg.app.domain.PileGeotechSourced.blockFailureCapacityKn(
                rows, cols, d, s, input.pileLength, input.cu
            )
            groupUltimate = minOf(groupUltimate, block)
        }
        val singleAllowable = singleUltimate / input.safetyFactor
        val groupCapacity = groupUltimate / input.safetyFactor

        val rows = kotlin.math.ceil(kotlin.math.sqrt(n.toDouble())).toInt()
        val cols = kotlin.math.ceil(n.toDouble() / rows).toInt()
        val pattern = if (rows == cols) "${rows}×${cols}" else "${rows}×${cols} (${n} piles)"

        return PileGroupResult(
            efficiencyFactor = if (n * singleAllowable > 0.0) groupCapacity / (n * singleAllowable) else 1.0,
            groupCapacity = groupCapacity,
            individualCapacity = singleAllowable,
            spacing = s * 1000.0,  // mm
            numberOfPiles = n,
            pattern = pattern
        )
    }

    // ══════════════════════════════════════════════════════════════
    // 6. LATERAL CAPACITY (PILE-02: FHWA GEC-9 6.5)
    // ══════════════════════════════════════════════════════════════

    override fun calculateLateralCapacity(input: PileInput): LateralLoadResult {
        InputGuard.positive("pileDiameter", input.pileDiameter)
        InputGuard.positive("pileLength", input.pileLength)

        // PILE-02: FHWA GEC-9 (HIF-18-031) section 6.5, short pile with a free head in uniform soil
        // (limit-equilibrium method). No lateral row for rock sockets. Mt is the head moment of ONE pile.
        if (input.soilType == SoilType.ROCK) {
            return LateralLoadResult(0.0, 0.0, 0.0, 0.0, 0.0, computed = false)
        }
        val Bb = input.pileDiameter / 1000.0  // m
        val L = input.pileLength              // m
        val mt = input.momentLoad / input.numberOfPiles  // kN.m per pile
        val (hu, mmax) = when (input.soilType) {
            SoilType.CLAY ->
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

    // ══════════════════════════════════════════════════════════════
    // 7. NEGATIVE SKIN FRICTION
    // ══════════════════════════════════════════════════════════════

    override fun calculateNegativeSkinFriction(input: PileInput): Double {
        return dragloadBasis(input)?.totalKN ?: 0.0
    }

    /**
     * PILE-NSF-3: the dragload of one pile and the sentence that explains it come from the same three
     * factors, so the page cannot print a product its own calculation does not use.
     *
     * Depth: the settling-layer depth entered on the page (PILE-NSF-5). It is never assumed: with the
     * field empty there is no dragload and the page asks for the depth in words, and a typed 0 is the
     * decision that there is no compressible layer above the shaft. The water table does not set the
     * depth; it only shapes sigma' below it.
     * Unit friction: 0.3 K_HC sigma' (the design reference), with sigma' the average effective stress
     * over that depth.
     */
    private fun dragloadBasis(input: PileInput): DragloadBasis? {
        if (input.soilType == SoilType.ROCK) return null

        // PILE-NSF-5: the depth is entered on the page. It is not assumed here, and an empty field is not a
        // depth of zero: with no depth there is no dragload, and pileInputPrompts asks for it in words. The
        // water table no longer sets this depth, so it can no longer zero the dragload silently; it only
        // shapes sigma' below.
        val depthM = dragloadDepthM(input) ?: return null
        if (depthM <= 0.0) return null

        val D = input.pileDiameter / 1000.0  // m
        val perimeter = PI * D

        val sigmaV = dragloadMidDepthEffectiveStress(input, depthM)

        // PILE-NSF-4: this used the sand expression 0.3 * K_HC * sigma' whatever soilType said, so a declared
        // clay profile got sand friction. Clay now takes the adhesion this engine already applies to the
        // positive shaft (BookPileGeotech.clay -> clayUnitAdhesion, the design reference); sand keeps the beta
        // method 0.3 * K_HC * sigma' (K_HC from table 4-6); rock has no dragload, as in the ECP engine.
        val qf = when (input.soilType) {
            SoilType.CLAY -> com.civileg.app.domain.BookPileGeotech.clayUnitAdhesion(input.pileType, input.cu)
            SoilType.SAND -> 0.3 * input.pileType.kHc * sigmaV
            SoilType.ROCK -> return null
        }

        val unitBasis = when (input.soilType) {
            SoilType.CLAY -> clayDragloadUnitFrictionBasis(input.pileType, input.cu)
            else -> sandDragloadUnitFrictionBasis(input, depthM, sigmaV)
        }

        return DragloadBasis(
            unitFrictionKPa = qf,
            perimeterM = perimeter,
            depthM = depthM,
            unitFrictionBasis = unitBasis,
            depthBasis = dragloadDepthBasis(input, depthM),
            methodBasis = "No ACI clause for negative skin friction is cited in this app; the unit friction follows the design reference."
        )
    }

    // ══════════════════════════════════════════════════════════════
    // 8. PILE STRUCTURAL REINFORCEMENT (ACI 10.6 / Ch.13)
    // ══════════════════════════════════════════════════════════════

    override fun designPileReinforcement(
        input: PileInput,
        axialLoad: Double,
        moment: Double
    ): PileReinforcementResult {
        val D = input.pileDiameter
        val cover = input.capConcreteCover
        val tieDia = 10.0
        val Ag = PI * (D / 2.0).pow(2)

        val fc = input.fcu  // f'c used as entered
        // Factored loads — governing of 1.2D+1.6L and 1.4D (use max envelope)
        val Pu = max(axialLoad * LF_DL_ALONE, axialLoad * LF_DL)
        val Mu = max(moment * LF_DL_ALONE, moment * LF_DL)

        val minAs = MIN_REIN_RATIO * Ag
        val maxAs = MAX_REIN_RATIO * Ag

        val MuNmm = Mu * 1e6
        val PuN = Pu * 1000.0
        val d = (D - cover - tieDia).coerceAtLeast(D * 0.5)
        val leverArm = d * 0.7

        var AsRequired = 0.0
        if (MuNmm > 0 && leverArm > 0) {
            AsRequired = max(0.0, (MuNmm - PuN * (d - D / 2.0)) / (PHI_FLEXURE * input.fy * leverArm))
        }

        // Axial: φPn = φ[0.85·f'c·(Ag−As) + fy·As] (ACI 22.4.2, tied φ=0.65)
        val AsMinAxial = if (fc > 0) {
            max(0.0, (PuN / PHI_TIED - 0.85 * fc * Ag) / (input.fy - 0.85 * fc).coerceAtLeast(1.0))
        } else minAs

        AsRequired = maxOf(AsRequired, AsMinAxial, minAs).coerceAtMost(maxAs)

        var selDia = 20.0
        var selCount = 6
        for (dia in BAR_DIAMETERS) {
            val area = PI * dia * dia / 4
            val count = ceil(AsRequired / area).toInt().coerceAtLeast(6)
            if (count <= 20 && count >= 4) {
                selDia = dia; selCount = count; break
            }
        }
        val AsProvided = selCount * PI * selDia * selDia / 4
        val ratio = AsProvided / Ag.coerceAtLeast(1.0)

        val tieSpacing = min(
            MAX_TIE_SPACING,
            max(MIN_TIE_SPACING, (16.0 * selDia))
        ).toInt()

        val Pn = PHI_TIED * (0.85 * fc * (Ag - AsProvided) + input.fy * AsProvided) / 1000.0
        val isSafe = Pn >= Pu

        return PileReinforcementResult(
            longitudinalBars = selCount,
            longitudinalDiameter = selDia.toInt(),
            longitudinalArea = AsProvided,
            requiredLongitudinalArea = AsRequired,
            tiesDiameter = tieDia.toInt(),
            tiesSpacing = tieSpacing,
            isSafe = isSafe,
            ratio = ratio
        )
    }
}
