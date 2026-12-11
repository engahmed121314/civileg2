package com.civileg.app.ui.compose.components.drawings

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
        safetyChecks = result.safetyChecks.asDrawingChecks(),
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
        isSafe = result.isSafe,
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
 * Shear wall sheet summary. The wall engines report quantities per story and the drawing shows the whole wall,
 * so the quantities here are multiplied by the story count the drawing was built from. The SBC and ACI engines
 * return NaN for the utilization ratio rather than a made-up governing maximum, so the strip says n/a instead
 * of printing NaN%.
 */
fun shearWallDrawingSummary(
    result: com.civileg.app.domain.ShearWallResult,
    designCode: com.civileg.app.domain.entities.DesignCode,
    stories: Int
): DrawingResultSummary {
    val ratio = result.utilizationRatio
    return DrawingResultSummary(
        // The wall's own verdict is the one rule: only a clean list with no gaps is PASS.
        isSafe = result.verdict == com.civileg.app.domain.ShearWallVerdict.PASS,
        codeAcceptanceComplete = result.sourceVerified && result.unassessed.isEmpty(),
        listedChecksFailed = result.safetyChecks.any { !it.isSafe },
        utilizationRatio = if (ratio.isNaN()) 0.0 else ratio,
        utilizationText = if (ratio.isNaN()) "UTIL: n/a (no single ratio)" else null,
        concreteVolume = result.concreteVolumePerStory * stories,
        steelWeight = result.steelWeightPerStory * stories,
        safetyChecks = result.safetyChecks.map {
            GenericSafetyCheck(
                name = it.name, calculated = it.value, limit = it.limit, unit = it.unit,
                passed = it.isSafe, direction = it.direction
            )
        },
        // The unassessed clauses ride on the incomplete flag above, which is what holds the verdict short of
        // PASS. They are not turned into rows: a row with no value would read as a failed check if it ever
        // reached a surface that prints row names.
        codeNotes = result.basisNotes + result.codeNotes + result.warnings,
        designCodeLabel = designCode.version
    )
}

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
