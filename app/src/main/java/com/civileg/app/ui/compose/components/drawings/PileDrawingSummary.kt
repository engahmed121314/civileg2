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
 */
fun pileDrawingSummary(result: PileDesignResult): DrawingResultSummary {
    val cap = result.capResult
    val loadPerPile = result.axialLoad / result.numberOfPiles
    val allowablePerPile = result.capacityResult.allowableCapacity * result.groupResult.efficiencyFactor
    val axialDemandPerPile = loadPerPile + result.negativeSkinFriction
    // Nov 29 rule: a check that is not computed is left out of the list (no NOT ASSESSED row); the plain note stays in the
    // warnings (PILE_CAP_NOT_ASSESSED_NOTE / PILE_CAPACITY_NOT_ASSESSED_NOTE) that the sheet prints under codeNotes.
    val checks = buildList {
        if (!result.capacityNotAssessed) {
            add(GenericSafetyCheck(
                name = "Pile axial capacity (load + dragload)",
                calculated = axialDemandPerPile,
                limit = allowablePerPile,
                unit = "kN",
                passed = axialDemandPerPile <= allowablePerPile
            ))
        }
        add(GenericSafetyCheck(
            name = "Settlement",
            calculated = result.settlementResult.totalSettlement,
            limit = result.settlementResult.allowableSettlement,
            unit = "mm",
            passed = result.settlementResult.isOk
        ))
        if (!result.capChecksNotAssessed) {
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
        add(GenericSafetyCheck(
            name = "Lateral load",
            calculated = result.lateralLoad,
            limit = result.lateralCapacity,
            unit = "kN",
            passed = result.lateralUtilizationRatio <= 1.0
        ))
        if (!result.capChecksNotAssessed) {
            add(GenericSafetyCheck(
                name = "Pile longitudinal steel",
                calculated = result.pileReinforcement.ratio * 100.0,
                limit = 4.0,
                unit = "%",
                passed = result.pileReinforcement.isSafe
            ))
        }
    }
    return DrawingResultSummary(
        isSafe = result.isSafe,
        // A pile design is never code-accepted yet (PileQualification): the sheet must not print SAFE for it.
        codeAcceptanceComplete = result.codeAcceptanceComplete,
        listedChecksFailed = !result.isSafe,
        utilizationRatio = result.utilizationRatio,
        concreteVolume = cap.concreteVolume,
        steelWeight = cap.steelWeight,
        safetyChecks = checks,
        codeNotes = result.warnings + result.codeNotes,
        designCodeLabel = ""
    )
}
