package com.civileg.app.ui.compose.components.drawings

import com.civileg.app.domain.entities.GenericSafetyCheck
import com.civileg.app.domain.calculations.utils.CalculatorEngine

/**
 * Maps engine-level safety checks into the drawing-level [GenericSafetyCheck]
 * model so a drawing sheet can display the same checks the results screen shows.
 */
fun CalculatorEngine.DesignSafetyCheck.asDrawingCheck(): GenericSafetyCheck =
    GenericSafetyCheck(
        name = name,
        calculated = value,
        limit = limit,
        unit = unit,
        passed = isSafe,
        notAssessed = notAssessed,
        direction = direction
    )

private fun List<CalculatorEngine.DesignSafetyCheck>.asDrawingChecks(): List<GenericSafetyCheck> =
    map { it.asDrawingCheck() }

fun beamDrawingSummary(result: CalculatorEngine.BeamResult): DrawingResultSummary =
    DrawingResultSummary(
        isSafe = result.isSafe && result.codeAcceptanceComplete,
        // A pass with an incomplete assessment reads UNVERIFIED; only a failed listed check reads UNSAFE.
        codeAcceptanceComplete = result.codeAcceptanceComplete,
        listedChecksFailed = result.safetyChecks.any { !it.isSafe && !it.notAssessed },
        utilizationRatio = result.utilizationRatio,
        concreteVolume = result.concreteVolume,
        steelWeight = result.steelWeight,
        safetyChecks = result.safetyChecks.asDrawingChecks(),
        codeNotes = result.codeNotes + result.warnings,
        designCodeLabel = result.shearCodeReview?.basis ?: "Unverified edition"
    )

fun columnDrawingSummary(result: CalculatorEngine.ColumnResult): DrawingResultSummary =
    DrawingResultSummary(
        isSafe = result.isSafe,
        codeAcceptanceComplete = result.assessmentComplete,
        utilizationRatio = result.utilizationRatio,
        concreteVolume = result.concreteVolume,
        steelWeight = result.steelWeight,
        safetyChecks = result.safetyChecks.asDrawingChecks(),
        codeNotes = (if (!result.axialAssessed)
            listOf("AXIAL CAPACITY: e = ${String.format(java.util.Locale.US, "%.0f", result.axialEccentricityMm)} mm > max(0.05t, 20 mm) = ${String.format(java.util.Locale.US, "%.0f", result.axialEccentricityLimitMm)} mm, outside the ECP 203 4-2-1-3, Eq 4-12-a domain - no axial capacity is derived / اللامركزية = ${String.format(java.util.Locale.US, "%.0f", result.axialEccentricityMm)} مم > الحد ${String.format(java.util.Locale.US, "%.0f", result.axialEccentricityLimitMm)} مم: خارج نطاق المعادلة 4-12-أ، لا تُشتق قدرة محورية")
            else emptyList()) + (if (result.isSafe && !result.assessmentComplete)
            listOf("PRELIMINARY - NOT FULLY CHECKED / نتيجة أولية لم يكتمل التحقق منها: the moment capacity is not confirmed for this column, and the moment capacity basis note gives the reason / لم تُعتمد قدرة العزم لهذا العمود، وملاحظة أساس حساب العزم تذكر السبب")
            else emptyList()) + result.codeNotes,
        designCodeLabel = result.code.version + (if (!result.axialAssessed) " (axial outside 4-12-a)" else if (result.isSafe && !result.assessmentComplete) " (preliminary)" else ""),
        axialLoadRatio = if (result.axialCapacity > 0.0) result.appliedAxial / result.axialCapacity else 0.0
    )

/** One rule for the footing verdict: a failing listed check (not "not assessed") always counts as failed, whatever the engine's overall isSafe says. */
fun footingListedChecksFailed(result: CalculatorEngine.FootingResult): Boolean =
    !result.isSafe || result.safetyChecks.any { !it.isSafe && !it.notAssessed }

fun footingDrawingSummary(result: CalculatorEngine.FootingResult): DrawingResultSummary =
    DrawingResultSummary(
        isSafe = result.isSafe && !footingListedChecksFailed(result),
        utilizationRatio = result.utilizationRatio,
        concreteVolume = result.concreteVolume,
        steelWeight = result.steelWeight,
        safetyChecks = result.safetyChecks.asDrawingChecks(),
        designCodeLabel = ecp2025Label(result.code),
        // The listed footing checks do not make a full assessment (service-load basis, punching demand model, minimum spacing and the
        // BBS/BOQ scope are unverified), so a passing result reads UNVERIFIED on the drawing, as in the PDF. A failed check is carried separately and reads UNSAFE.
        codeAcceptanceComplete = false,
        listedChecksFailed = footingListedChecksFailed(result)
    )

fun slabDrawingSummary(result: CalculatorEngine.SlabResult): DrawingResultSummary =
    DrawingResultSummary(
        isSafe = if(result.type == CalculatorEngine.SlabType.HOLLOW_BLOCK) result.engineeringAcceptance else result.isSafe,
        utilizationRatio = result.utilizationRatio,
        concreteVolume = result.concreteVolume,
        steelWeight = result.steelWeight,
        safetyChecks = result.safetyChecks.asDrawingChecks(),
        designCodeLabel = result.code.version,
        // A pass with checks that did not run reads UNVERIFIED, as on the footing drawing. Acceptance needs
        // serviceability assessed, and verdictComplete is that fact (isSafe && serviceabilityAssessed); a listed
        // failure (isSafe false) still outranks it on the label.
        //
        // The second half of this gate used to search result.codeNotes for "NOT ASSESSED" or "unverified". Neither
        // word reaches codeNotes on this path: the ECP solid slab adds five notes and none of them is a status (the
        // shear formula, the clause reference, K and z, As required and provided, the distribution-steel rule); the
        // SBC engines put the unassessed deflection in the deflection check's own message and in a warning and set
        // serviceabilityAssessed = false, and "unverified" appears nowhere in the slab engines. A gate that can only
        // fire on wording added later is not a gate on the engine's answer, so it is gone and the field decides.
        codeAcceptanceComplete = result.verdictComplete,
        listedChecksFailed = !result.isSafe
    )

fun flatSlabDrawingSummary(
    result: com.civileg.app.domain.FlatSlabResult,
    designCode: com.civileg.app.domain.entities.DesignCode = com.civileg.app.domain.entities.DesignCode.ECP
): DrawingResultSummary =
    DrawingResultSummary(
        isSafe = result.isSafe,
        utilizationRatio = result.utilizationRatio,
        concreteVolume = result.concreteVolumePerPanel,
        steelWeight = result.steelWeightPerPanel,
        safetyChecks = result.safetyChecks.map {
            GenericSafetyCheck(
                name = it.name,
                calculated = it.calculated,
                limit = it.limit,
                unit = it.unit,
                passed = it.passed,
                informational = it.informational,
                direction = it.direction
            )
        },
        codeNotes = result.codeNotes,
        // The engine says in one field whether the verdict is open, and with it open the sheet must not read SAFE.
        // The note search that used to sit beside it matched a prefix the flat-slab engines no longer write: their
        // notes are facts about the input with no "not assessed" opening, and the reason they used to prefix now
        // lives in notAssessedReason, which is the field above.
        codeAcceptanceComplete = result.notAssessedReason == null,
        punchingShearRatio = if (result.punchingShearVc > 0.0) result.punchingShearVu / result.punchingShearVc else 0.0,
        deflectionRatio = if (result.allowableDeflection > 0.0) result.deflection / result.allowableDeflection else 0.0,
        designCodeLabel = if (designCode == com.civileg.app.domain.entities.DesignCode.ECP) "ECP 203" else designCode.version
    )

fun stairDrawingSummary(result: CalculatorEngine.StairResult): DrawingResultSummary =
    DrawingResultSummary(
        isSafe = result.isSafe,
        codeAcceptanceComplete = result.codeAcceptanceComplete,
        codeNotes = result.qualificationNotes,
        utilizationRatio = result.flexureRatio ?: 0.0,
        utilizationText = stairFlexureStripText(result.flexureRatio, result.flexureRatioBasis),
        concreteVolume = result.concreteVolume,
        steelWeight = result.steelWeight,
        safetyChecks = result.safetyChecks.asDrawingChecks(),
        designCodeLabel = result.code.version
    )

/** Drawing-strip text for the stair: one named flexure check, or n/a. Never a generic utilization. */
fun stairFlexureStripText(ratio: Double?, basis: String): String =
    if (ratio == null) "FLEXURE: n/a" else "FLEXURE $basis: ${"%.0f".format(ratio * 100.0)}%"

fun tankDrawingSummary(result: CalculatorEngine.TankResult): DrawingResultSummary =
    DrawingResultSummary(
        // PASS only when no supported check failed AND the whole tank is inside the sourced scope.
        isSafe = result.isSafe && result.codeAcceptanceComplete,
        codeAcceptanceComplete = result.codeAcceptanceComplete,
        // A failed, assessed listed check outranks "not assessed" on the label.
        listedChecksFailed = result.safetyChecks.any { !it.isSafe && !it.notAssessed },
        utilizationRatio = result.utilizationRatio,
        concreteVolume = result.concreteVolume,
        steelWeight = result.steelWeight,
        safetyChecks = result.safetyChecks.asDrawingChecks(),
        codeNotes = listOf("Steel weight is an indicative ratio x concrete volume, not designed bars; cost unavailable"),
        designCodeLabel = result.code.version
    )

fun retainingWallDrawingSummary(result: CalculatorEngine.RetainingWallResult): DrawingResultSummary =
    DrawingResultSummary(
        isSafe = result.isSafe,
        utilizationRatio = result.utilizationRatio,
        concreteVolume = result.concreteVolume,
        steelWeight = result.steelWeight,
        safetyChecks = result.safetyChecks.asDrawingChecks(),
        codeNotes = listOf(if (result.steelIsDesigned) "Steel weight sums the designed stem main bars, per m run; the bar schedule totals the whole wall." else "Steel weight is an indicative ratio x concrete volume, not designed bars."),
        designCodeLabel = result.code.version
    )

fun strapFootingDrawingSummary(result: CalculatorEngine.StrapFootingResult): DrawingResultSummary =
    DrawingResultSummary(
        isSafe = result.isSafe,
        utilizationRatio = result.utilizationRatio,
        concreteVolume = result.concreteVolume,
        steelWeight = result.steelWeight,
        safetyChecks = result.safetyChecks.asDrawingChecks(),
        designCodeLabel = ecp2025Label(result.footing1.code)
    )

fun waffleSlabDrawingSummary(
    result: com.civileg.app.domain.calculations.base.WaffleSlabDesign.WaffleSlabResult
): DrawingResultSummary =
    DrawingResultSummary(
        isSafe = result.isSafe,
        utilizationRatio = result.utilizationRatio,
        concreteVolume = result.concreteVolume,
        steelWeight = result.steelWeight,
        safetyChecks = result.safetyChecks.map {
            GenericSafetyCheck(it.name, it.calculated, it.limit, it.unit, it.passed, direction = it.direction)
        },
        codeNotes = result.warnings + result.codeNotes
    )

fun hordiSlabDrawingSummary(
    result: com.civileg.app.domain.entities.SlabDesignResult
): DrawingResultSummary =
    DrawingResultSummary(
        isSafe = result.isSafe,
        utilizationRatio = result.utilizationRatio,
        codeNotes = result.warnings + result.codeNotes
    )

/**
 * Foundation engines (footing, combined, strap, pile) cite ECP 203 and SBC 304 clause by clause on their steps;
 * other clauses are not compared. Other codes keep the shared family label.
 *
 * No edition year is printed: the book's name and the clause numbers are what the sheet cites, and an app cannot
 * claim a year it does not check against. SBC 304's own print carries CR-18 in its title and is printed here as
 * SBC 304 for the same reason.
 */
fun foundationCodeTitle(code: com.civileg.app.domain.entities.DesignCode): String = when (code) {
    com.civileg.app.domain.entities.DesignCode.ECP -> "ECP 203"
    com.civileg.app.domain.entities.DesignCode.SBC -> "SBC 304"
    else -> code.version
}

/** Status-box wording: the book plus the fact that only the clauses named on the steps are checked. */
fun foundationCodeStatus(code: com.civileg.app.domain.entities.DesignCode): String = when (code) {
    com.civileg.app.domain.entities.DesignCode.ECP, com.civileg.app.domain.entities.DesignCode.SBC ->
        foundationCodeTitle(code) + " (partial)"
    else -> code.version
}

private fun ecp2025Label(code: com.civileg.app.domain.entities.DesignCode): String =
    if (code == com.civileg.app.domain.entities.DesignCode.ECP || code == com.civileg.app.domain.entities.DesignCode.SBC)
        foundationCodeTitle(code) + " (partial: clauses on steps)" else code.version
