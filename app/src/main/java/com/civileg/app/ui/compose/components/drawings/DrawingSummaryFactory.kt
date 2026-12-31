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
        informational = informational,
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
            listOf("AXIAL CAPACITY: on the governing axis, e = ${String.format(java.util.Locale.US, "%.0f", result.axialEccentricityMm)} mm > its own e_min = max(0.05t, 20 mm) = ${String.format(java.util.Locale.US, "%.0f", result.axialEccentricityLimitMm)} mm, outside " +
                (if (result.code == com.civileg.app.domain.entities.DesignCode.ECP) "the ECP 203 4-2-1-3, Eq 4-12-a domain" else "the domain the axial capacity is derived in (source: -)") +
                " - no axial capacity is derived")
            else emptyList()) + (if (result.isSafe && !result.assessmentComplete)
            // The cause is not always the moment capacity now: an unplaced layout and a refused circular section reach
            // the same state, so the sentence names the state and points at the note that names the cause.
            listOf("PRELIMINARY - NOT FULLY CHECKED: a check this design needs did not run, and the basis notes below name it")
            else emptyList()) + result.codeNotes,
        designCodeLabel = result.code.version + (if (!result.axialAssessed) " (axial outside 4-12-a)" else if (result.isSafe && !result.assessmentComplete) " (preliminary)" else ""),
        axialLoadRatio = if (result.axialCapacity > 0.0) result.appliedAxial / result.axialCapacity else 0.0,
        // The facts the column sheet printed nowhere while its screen printed all three: the cover the bars were placed
        // at, and the strengths the design was formed at. The verdict was already on the block as STATUS.
        coverMm = result.coverMm,
        concreteStrengthMpa = result.fcuMpa,
        steelYieldMpa = result.fyMpa
    )

/** A check that was not performed is neither a pass nor a failure: it leaves the assessment incomplete, and the reasons travel in assessmentIncomplete. */
fun footingAssessmentIncomplete(result: CalculatorEngine.FootingResult): Boolean =
    !result.assessmentIncomplete.isNullOrEmpty() &&
        // Only a declined check makes an assessment incomplete. A note that states the SCOPE of a check that did run -
        // the isolated footing's interior-column note - is not a check that was skipped, and counting it here would turn
        // a result the engine called unsafe into "incomplete" on the drawing, which is a quieter word for the same
        // footing. The combined footing's declined columns do carry a notAssessed row, so that path is unchanged.
        result.safetyChecks.any { it.notAssessed } &&
        result.safetyChecks.none { !it.isSafe && !it.notAssessed }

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
        // Acceptance needs serviceability assessed, which is verdictComplete on the result itself; a listed
        // failure (isSafe false) still outranks it on the label. The scan of codeNotes for "NOT ASSESSED" or
        // "unverified" that used to sit here was a second name for the same fact, and a phrase is not a signal.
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
        // The screen sheet prints the punching outcome in the DXF sheet's words. Not computed covers both halves of the
        // absence: no capacity was formed, or the page did not assess the method - a verdict is printed only for a check
        // that ran, which is what FlatSlabPunchingLine.of enforces.
        punchingLine = com.civileg.app.domain.calculations.utils.FlatSlabPunchingLine.of(
            studsLine = com.civileg.app.domain.calculations.utils.FlatSlabStuds.callout(result),
            computed = result.notAssessedReason == null && result.punchingShearVc > 0.0,
            ok = result.punchingShearOk
        ),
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
        // The figure is the bar schedule's own total when the design issues one, and zero with a stated reason when it
        // does not. It is printed as a quantity only when a schedule produced it.
        steelBasis = TankSteelBasis.note(result.steelFromSchedule, result.type.name.contains("CIRCULAR")),
        steelIsQuantity = result.steelFromSchedule,
        codeNotes = listOf(
            // One sentence about the steel, from the same function the page prints. The basis line above is gated on a
            // printed figure (DrawingResultSummary.steelBasisLines), so on a design with no schedule this note is the
            // sheet's only word on the absence - and it used to be a second, different word: the circular tank's sheet
            // said "this design issues no bar schedule" over a design whose bars are designed and drawn, which is the
            // claim TankSteelBasis.CIRCULAR_NOTE exists to replace. Cost is the one thing the basis sentence does not
            // cover, so the figure's own sentence is not repeated here.
            if (result.steelFromSchedule) "cost unavailable"
            else TankSteelBasis.note(result.steelFromSchedule, result.type.name.contains("CIRCULAR")),
            // The same sentence the calculation step prints: the thickness rule is an app assumption, and a sheet that
            // stayed silent about it would read as a code value the reader can rely on.
            TankThicknessBasis.note(result.code, result.type.name.contains("CIRCULAR")),
            TankThicknessBasis.baseNote(result.code, result.type.name.contains("CIRCULAR"))
        ),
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
        codeNotes = listOfNotNull(
            if (result.steelIsDesigned) "Steel weight sums the designed stem main bars, per m run; the bar schedule totals the whole wall."
            else "Steel weight is an indicative ratio x concrete volume, not designed bars.",
            // What this figure's pressure block actually is. It used to say "the drawing shows a line across the
            // backfill and the pressure block adds the water's part of the thrust" - true of the DXF and false of
            // this figure, which draws a schematic triangle from ka and takes no surcharge and no water. A document
            // that promises the water and does not show it is worse than one that stays silent, because the reader
            // stops looking. So the sentence names this surface and says what it omits.
            "Pressure block on this figure: a schematic triangle drawn from the design's ka. It does not show the "
                + "surcharge's uniform pressure or the break at the water table. The layered diagram, drawn from the "
                + "design's own soil, surcharge and water components at the water table depth, is on the DXF sheet.",
            com.civileg.app.domain.calculations.base.RetainingWallWaterNote.of(result.waterTableDepthM, result.height)
        ),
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

/** Status-box wording: the code family alone, with no qualifier about what was compared. */
fun foundationCodeStatus(code: com.civileg.app.domain.entities.DesignCode): String = when (code) {
    com.civileg.app.domain.entities.DesignCode.ECP, com.civileg.app.domain.entities.DesignCode.SBC ->
        foundationCodeTitle(code)
    else -> code.version
}

/** The header label for a foundation sheet: the code family alone, with no qualifier about what was compared. */
private fun foundationCodeLabel(code: com.civileg.app.domain.entities.DesignCode): String =
    if (code == com.civileg.app.domain.entities.DesignCode.ECP || code == com.civileg.app.domain.entities.DesignCode.SBC)
        foundationCodeTitle(code) else code.version
