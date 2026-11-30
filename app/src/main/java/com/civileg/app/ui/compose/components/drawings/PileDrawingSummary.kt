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
    val checks = listOf(
        GenericSafetyCheck(
            name = "Pile axial capacity (load + dragload)",
            calculated = axialDemandPerPile,
            limit = allowablePerPile,
            unit = "kN",
            // PILE-NA-1: rock/mixed capacity has no sourced method: shown, never a pass, never a failure
            passed = !result.capacityNotAssessed && axialDemandPerPile <= allowablePerPile,
            notAssessed = result.capacityNotAssessed
        ),
        GenericSafetyCheck(
            name = "Settlement",
            calculated = result.settlementResult.totalSettlement,
            limit = result.settlementResult.allowableSettlement,
            unit = "mm",
            passed = result.settlementResult.isOk
        ),
        GenericSafetyCheck(
            name = "Cap punching shear",
            calculated = cap.punchingShearStress,
            limit = cap.punchingShearCapacity,
            unit = "MPa",
            passed = !result.capChecksNotAssessed && cap.punchingShearOk,
            notAssessed = result.capChecksNotAssessed
        ),
        GenericSafetyCheck(
            name = "Cap one-way shear",
            calculated = cap.beamShearStress,
            limit = cap.beamShearCapacity,
            unit = "MPa",
            passed = !result.capChecksNotAssessed && cap.beamShearOk,
            notAssessed = result.capChecksNotAssessed
        ),
        GenericSafetyCheck(
            name = "Lateral load",
            calculated = result.lateralLoad,
            limit = result.lateralCapacity,
            unit = "kN",
            passed = result.lateralUtilizationRatio <= 1.0
        ),
        GenericSafetyCheck(
            name = "Pile longitudinal steel",
            calculated = result.pileReinforcement.ratio * 100.0,
            limit = 4.0,
            unit = "%",
            passed = !result.capChecksNotAssessed && result.pileReinforcement.isSafe,
            notAssessed = result.capChecksNotAssessed
        )
    )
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
