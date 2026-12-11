package com.civileg.app.ui.compose.components.drawings

import com.civileg.app.domain.entities.AdvancedColumnResult
import com.civileg.app.domain.entities.GenericSafetyCheck
import com.civileg.app.domain.calculations.utils.BoqEstimator
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.calculations.base.*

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

/**
 * The footing's own mapping: as above, plus the ceiling row marked informational. That row restates the ceiling the
 * engine enforced, so it prints on the sheet and does not enter the PASS tally - a row that cannot fail is not a
 * check, and a tally that counts one means less than it says.
 */
private fun List<CalculatorEngine.DesignSafetyCheck>.asFootingDrawingChecks(): List<GenericSafetyCheck> =
    map { check ->
        val row = check.asDrawingCheck()
        if (FootingBarSpacingCeiling.isCeilingRow(row.name)) row.copy(informational = true) else row
    }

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
        steelBasis = BeamSteelBasis.NOTE,
        steelIsQuantity = true,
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
        steelBasis = ColumnSteelBasis.NOTE,
        steelIsQuantity = true,
        codeNotes = (if (!result.axialAssessed)
            listOf("AXIAL CAPACITY: e = ${String.format(java.util.Locale.US, "%.0f", result.axialEccentricityMm)} mm > max(0.05t, 20 mm) = ${String.format(java.util.Locale.US, "%.0f", result.axialEccentricityLimitMm)} mm, outside the ECP 203 4-2-1-3, Eq 4-12-a domain - no axial capacity is derived / اللامركزية = ${String.format(java.util.Locale.US, "%.0f", result.axialEccentricityMm)} مم > الحد ${String.format(java.util.Locale.US, "%.0f", result.axialEccentricityLimitMm)} مم: خارج نطاق المعادلة 4-12-أ، لا تُشتق قدرة محورية")
            else emptyList()) + (if (result.isSafe && !result.assessmentComplete)
            listOf("PRELIMINARY - NOT FULLY CHECKED / نتيجة أولية لم يكتمل التحقق منها: the moment capacity is not confirmed for this column, and the moment capacity basis note gives the reason / لم تُعتمد قدرة العزم لهذا العمود، وملاحظة أساس حساب العزم تذكر السبب")
            else emptyList()) + result.codeNotes,
        designCodeLabel = result.code.version + (if (!result.axialAssessed) " (axial outside 4-12-a)" else if (result.isSafe && !result.assessmentComplete) " (preliminary)" else ""),
        axialLoadRatio = if (result.axialCapacity > 0.0) result.appliedAxial / result.axialCapacity else 0.0
    )

/** A check that was not performed is neither a pass nor a failure: it leaves the assessment incomplete, and the reasons travel in assessmentIncomplete. */
fun footingAssessmentIncomplete(result: CalculatorEngine.FootingResult): Boolean =
    !result.assessmentIncomplete.isNullOrEmpty() && result.safetyChecks.none { !it.isSafe && !it.notAssessed }

/** One rule for the footing verdict: a failing listed check (not "not assessed") always counts as failed, whatever the engine's overall isSafe says. An isSafe = false that the declined checks explain is an incomplete assessment, not a failure. */
fun footingListedChecksFailed(result: CalculatorEngine.FootingResult): Boolean =
    result.safetyChecks.any { !it.isSafe && !it.notAssessed } || (!result.isSafe && !footingAssessmentIncomplete(result))

fun footingDrawingSummary(result: CalculatorEngine.FootingResult): DrawingResultSummary =
    DrawingResultSummary(
        isSafe = result.isSafe && !footingListedChecksFailed(result),
        utilizationRatio = result.utilizationRatio,
        concreteVolume = result.concreteVolume,
        steelWeight = result.steelWeight,
        safetyChecks = result.safetyChecks.asFootingDrawingChecks(),
        steelBasis = FootingSteelBasis.NOTE,
        steelIsQuantity = true,
        designCodeLabel = foundationCodeLabel(result.code),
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
        // The waffle path computes no steel weight at all, so its figure is not a quantity and no number is printed.
        steelBasis = if (result.steelWeight > 0.0) SlabSteelBasis.NOTE else SlabSteelBasis.NOTE_NONE,
        steelIsQuantity = result.steelWeight > 0.0,
        designCodeLabel = result.code.version,
        // A pass with checks that the notes mark unverified or not assessed reads UNVERIFIED, as on the footing drawing.
        // Acceptance needs serviceability assessed (verdictComplete); a listed failure (isSafe false) still outranks it on the label.
        codeAcceptanceComplete = result.verdictComplete && result.codeNotes.none { it.contains("NOT ASSESSED", ignoreCase = true) || it.contains("unverified", ignoreCase = true) },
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
        // No steel figure is printed: FlatSlabSteelBasis has a bar-schedule-total sentence and a no-schedule sentence,
        // and this summary holds a per-panel figure that neither describes. Printing it needs a per-panel sentence in
        // that object, which is a quantity-basis decision and not a label.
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
        // The engine lists the clauses it did not assess; with any of them open the sheet must not read SAFE.
        codeAcceptanceComplete = result.notAssessedReason == null && result.codeNotes.none { it.contains("NOT ASSESSED", ignoreCase = true) },
        punchingShearRatio = if (result.punchingShearVc > 0.0) result.punchingShearVu / result.punchingShearVc else 0.0,
        deflectionRatio = if (result.allowableDeflection > 0.0) result.deflection / result.allowableDeflection else 0.0,
        designCodeLabel = if (designCode == com.civileg.app.domain.entities.DesignCode.ECP) foundationCodeTitle(designCode) else designCode.version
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
        steelBasis = StairSteelBasis.NOTE,
        steelIsQuantity = true,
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
        // The figure is TankSteelBasis.KG_PER_M3 x concrete volume: an indicative ratio, not designed bars, so it is
        // not printed as a quantity anywhere on the sheet.
        steelBasis = TankSteelBasis.NOTE,
        steelIsQuantity = false,
        codeNotes = listOf("Steel weight is an indicative ratio x concrete volume, not designed bars; cost unavailable"),
        designCodeLabel = result.code.version
    )

fun retainingWallDrawingSummary(
    result: CalculatorEngine.RetainingWallResult,
    wallLengthM: Double,
    scheduleSteelKg: Double?
): DrawingResultSummary =
    DrawingResultSummary(
        isSafe = result.isSafe,
        utilizationRatio = result.utilizationRatio,
        concreteVolume = result.concreteVolume,
        // The figure the BOQ row prints, from the same function the BOQ row reads it from, and the sentence that matches
        // it: the schedule total for the whole wall when one was built, the per-metre stem estimate x length when not.
        steelWeight = BoqEstimator.retainingWallSteelKg(result, wallLengthM, scheduleSteelKg),
        safetyChecks = result.safetyChecks.asDrawingChecks(),
        steelBasis = RetainingWallSteelBasis.note(scheduleSteelKg),
        steelIsQuantity = true,
        codeNotes = listOf(if (result.steelIsDesigned) "Steel weight sums the designed stem main bars, per m run; the bar schedule totals the whole wall." else "Steel weight is an indicative ratio x concrete volume, not designed bars."),
        designCodeLabel = result.code.version
    )

fun strapFootingDrawingSummary(result: CalculatorEngine.StrapFootingResult): DrawingResultSummary =
    DrawingResultSummary(
        isSafe = result.isSafe && result.safetyChecks.none { !it.isSafe && !it.notAssessed },
        listedChecksFailed = result.safetyChecks.any { !it.isSafe && !it.notAssessed },
        utilizationRatio = result.utilizationRatio,
        concreteVolume = result.concreteVolume,
        steelWeight = result.steelWeight,
        safetyChecks = result.safetyChecks.asDrawingChecks(),
        steelBasis = StrapFootingSteelBasis.NOTE,
        steelIsQuantity = true,
        designCodeLabel = foundationCodeLabel(result.footing1.code)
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
 * Foundation engines (footing, combined, strap, pile) cite the Egyptian and Saudi concrete codes clause by clause on
 * their steps; other clauses are not compared. The label names the code family and not the edition, because the
 * header says which code a check came from, not which print of it was read. Other codes keep the shared family label.
 */
fun foundationCodeTitle(code: com.civileg.app.domain.entities.DesignCode): String = when (code) {
    com.civileg.app.domain.entities.DesignCode.ECP -> "ECP 203"
    com.civileg.app.domain.entities.DesignCode.SBC -> "SBC 304-CR"
    else -> code.version
}

/** Status-box wording: the code family plus the fact that only the clauses named on the steps are checked. */
fun foundationCodeStatus(code: com.civileg.app.domain.entities.DesignCode): String = when (code) {
    com.civileg.app.domain.entities.DesignCode.ECP, com.civileg.app.domain.entities.DesignCode.SBC ->
        foundationCodeTitle(code) + " (partial)"
    else -> code.version
}

/** The header label for a foundation sheet: the code family, then what the check did and did not compare. */
private fun foundationCodeLabel(code: com.civileg.app.domain.entities.DesignCode): String =
    if (code == com.civileg.app.domain.entities.DesignCode.ECP || code == com.civileg.app.domain.entities.DesignCode.SBC)
        foundationCodeTitle(code) + " (partial: clauses on steps)" else code.version

/**
 * The advanced column's sheet summary.
 *
 * It carries the confinement design the engine formed - lo, the hoop spacing inside the critical region and beyond it, the
 * tie count, the cross ties and the longitudinal bar's development length - and the longitudinal ratio row. Those numbers
 * were already in the engine before this summary existed: the page printed them on a card and nothing reached the drawing,
 * the bar schedule or the quantity. Nothing here computes a number the engine did not form.
 *
 * The advanced column result carries no single verdict, only its warnings, so the sheet reports FAIL when a warning says
 * FAIL and no verdict is invented beyond that. [designCodeLabel] is passed in because the result does not carry its code,
 * and a sheet that guessed it would be describing a different code's design.
 */
fun advancedColumnDrawingSummary(
    result: AdvancedColumnResult,
    designCodeLabel: String,
    steelBasis: String? = null
): DrawingResultSummary {
    val notes = mutableListOf<String>()
    result.confinement?.let { c ->
        // The cross-tie count is printed only where the path that formed the detail counted one: a null means the
        // count was never made, and printing it as 0 would read as "none required".
        notes += ("Confinement (SBC 304-CR-18 18.7.5.1, 18.7.5.3, 18.7.5.5): lo = %.0f mm at each end, hoop spacing " +
            "%.0f mm inside it (%d ties), %.0f mm beyond it").format(
            java.util.Locale.US, c.hingeZoneLengthMm, c.hoopSpacingInHingeZoneMm, c.hingeTieCount,
            c.hoopSpacingBeyondHingeZoneMm
        ) + (c.crossTiesRequired?.let { ", $it cross ties." } ?: ".")
        notes += "Development length of the longitudinal bar: %.0f mm.".format(java.util.Locale.US, c.developmentLengthMm)
    }
    result.longitudinalRatioCheck?.let { r ->
        notes += "Longitudinal steel ratio %.2f%% against the %.0f%% limit (%s).".format(
            java.util.Locale.US, r.ratioPercent, r.maxPercent, r.clause
        )
    }
    return DrawingResultSummary(
        isSafe = result.warnings.none { it.startsWith("FAIL") },
        steelWeight = result.steelWeightPerMeter,
        steelBasis = steelBasis,
        steelIsQuantity = false,
        codeNotes = notes + result.codeNotes + result.warnings,
        designCodeLabel = designCodeLabel
    )
}
