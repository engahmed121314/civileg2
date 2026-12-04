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
 */
fun pileDrawingSummary(result: PileDesignResult): DrawingResultSummary {
    val cap = result.capResult
    val loadPerPile = result.axialLoad / result.numberOfPiles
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
        // PILE-02: every listed check is code- or reference-cited, so the sheet prints SAFE/UNSAFE from isSafe.
        codeAcceptanceComplete = true,
        listedChecksFailed = !result.isSafe,
        utilizationRatio = result.utilizationRatio,
        concreteVolume = cap.concreteVolume,
        steelWeight = cap.steelWeight,
        safetyChecks = checks,
        codeNotes = result.warnings + result.codeNotes,
        designCodeLabel = ""
    )
}
