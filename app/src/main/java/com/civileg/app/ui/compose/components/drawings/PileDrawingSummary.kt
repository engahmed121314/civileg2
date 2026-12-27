// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.ui.compose.components.drawings

import com.civileg.app.domain.PileDesignResult
import com.civileg.app.domain.entities.GenericSafetyCheck

/**
 * Sheet summary for the pile page.
 *
 * PILE-MAP-1: this summary used to be built from isSafe and utilisation alone, so the pile sheet printed
 * CONC 0.00 m3 and STEEL 0.0 kg for a cap with a real 7.17 m3 / 312.5 kg take-off, "CHECKS: N/A" although six
 * checks had been computed, and STATUS: SAFE (green) for a design the app itself labels PRELIMINARY.
 * The quantities now come from the cap result and the checks from the same pass/fail flags the engine uses.
 * PILE-02: the PRELIMINARY/NOT ASSESSED model is gone. Every listed check has a cited method; a check whose
 * input is missing is left out of the list (its plain prompt sits in the warnings the sheet prints), and the
 * verdict is SAFE or NOT SAFE from isSafe alone.
 * PILE-SET-1: the acceptance flag used to be asserted true, so a design whose settlement never ran printed SAFE
 * with no settlement row and no note. It now reads the settlement assessment, the engine names the skipped check
 * once with its reason, and the engine verdict cannot be SAFE while that check is missing.
 */
fun pileDrawingSummary(result: PileDesignResult): DrawingResultSummary {
    val cap = result.capResult
    // MS-1: the row prints the pile the design is checked against, not the average. On the default
    // 2x2 group the elastic distribution puts 2000/4 + 50 x 0.90 / 3.24 = 500 + 13.889 = 513.889 kN
    // on the worst pile, and the verdict ratio beside this row is computed from that same pile, so the
    // printed demand divided by the printed allowable reproduces the printed ratio (959.209 / 207.345
    // = 4.62615). governingPileLoadKn is 0 on a result assembled without the distribution - a caller
    // that builds a PileDesignResult by hand - and there the average is the only per-pile load known.
    val averageLoadPerPile = result.axialLoad / result.numberOfPiles
    val loadPerPile = if (result.governingPileLoadKn > 0.0) result.governingPileLoadKn else averageLoadPerPile
    // PILE-02: same allowable the engine verdict uses (group capacity, block failure included, per pile).
    val allowablePerPile = result.groupResult.groupCapacity / result.numberOfPiles
    val axialDemandPerPile = loadPerPile + result.negativeSkinFriction
    // PILE-C2 (pile-02 form): the app's own rule, with no ECP cite - at or below 3D spacing this page
    // treats the cap as a stocky element and its shear rows are omitted (the plain strut-and-tie note
    // rides in the warnings the sheet prints).
    val capModelNA = result.groupResult.spacing <= 3.0 * result.pileDiameterMm
    val checks = buildList {
        add(GenericSafetyCheck(
            name = "Pile axial capacity (load + dragload)",
            calculated = axialDemandPerPile,
            limit = allowablePerPile,
            unit = "kN",
            passed = axialDemandPerPile <= allowablePerPile
        ))
        if (result.settlementResult.computed) {
            add(GenericSafetyCheck(
                name = "Settlement",
                calculated = result.settlementResult.totalSettlement,
                limit = result.settlementResult.allowableSettlement,
                unit = "mm",
                passed = result.settlementResult.isOk
            ))
        }
        if (!capModelNA) {
            add(GenericSafetyCheck(
                name = "Cap punching shear",
                calculated = cap.punchingShearStress,
                limit = cap.punchingShearCapacity,
                unit = "MPa",
                passed = cap.punchingShearOk
            ))
            if (cap.pilePunchingCapacity > 0.0) {
                add(GenericSafetyCheck(
                    name = "Cap pile punching shear",
                    calculated = cap.pilePunchingStress,
                    limit = cap.pilePunchingCapacity,
                    unit = "MPa",
                    passed = cap.pilePunchingOk
                ))
            }
            add(GenericSafetyCheck(
                name = "Cap one-way shear",
                calculated = cap.beamShearStress,
                limit = cap.beamShearCapacity,
                unit = "MPa",
                passed = cap.beamShearOk
            ))
        }
        // PILE-02: the lateral check compares the PER-PILE demand with the per-pile allowable capacity;
        // rock sockets have no lateral row (an entered lateral load on rock is a plain prompt).
        val lateralDemandPerPile = result.lateralLoad / result.numberOfPiles
        if (result.lateralCapacity > 0.0) {
            add(GenericSafetyCheck(
                name = "Lateral load per pile",
                calculated = lateralDemandPerPile,
                limit = result.lateralCapacity,
                unit = "kN",
                passed = lateralDemandPerPile <= result.lateralCapacity
            ))
        }
        add(GenericSafetyCheck(
            name = "Pile longitudinal steel",
            calculated = result.pileReinforcement.ratio * 100.0,
            limit = 4.0,
            unit = "%",
            passed = result.pileReinforcement.isSafe
        ))
    }
    return DrawingResultSummary(
        isSafe = result.isSafe,
        // PILE-SET-1: settlement is the one row this page can leave out, so the flag reads that assessment instead
        // of asserting itself true. A sheet that says SAFE over a check that never ran is green and silent: the
        // reader cannot tell "settlement passed" from "settlement was never run".
        codeAcceptanceComplete = result.settlementResult.computed,
        // PILE-SET-1: FAIL only when a listed check failed. isSafe is also false for an open prompt, a skipped
        // settlement or a stocky cap, and none of those is a failed check; those read UNVERIFIED, with the reason in the notes.
        listedChecksFailed = checks.any { !it.passed },
        utilizationRatio = result.utilizationRatio,
        concreteVolume = cap.concreteVolume,
        steelWeight = cap.steelWeight,
        // The cap mesh only: PileSteelBasis.CAP_NOTE is the sentence for this figure, and the group figure with the
        // pile shafts is the BOQ row's (PileSteelBasis.NOTE).
        steelBasis = com.civileg.app.domain.calculations.base.PileSteelBasis.CAP_NOTE,
        steelIsQuantity = true,
        safetyChecks = checks,
        codeNotes = result.warnings + result.codeNotes,
        designCodeLabel = ""
    )
}
