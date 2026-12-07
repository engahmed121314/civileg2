package com.civileg.app.ui.compose.components.drawings

import com.civileg.app.domain.entities.AdvancedColumnResult
import com.civileg.app.domain.entities.CodeReference
import com.civileg.app.domain.entities.ReinforcementResult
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
        steelBasis = SteelBasis.TAKE_OFF,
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
        steelBasis = SteelBasis.TAKE_OFF,
        safetyChecks = result.safetyChecks.asDrawingChecks(),
        codeNotes = (if (!result.axialAssessed)
            listOf("AXIAL CAPACITY: e = ${String.format(java.util.Locale.US, "%.0f", result.axialEccentricityMm)} mm > max(0.05t, 20 mm) = ${String.format(java.util.Locale.US, "%.0f", result.axialEccentricityLimitMm)} mm, outside the ECP 203-2025 4-2-1-3, Eq 4-12-a domain - no axial capacity is derived / اللامركزية = ${String.format(java.util.Locale.US, "%.0f", result.axialEccentricityMm)} مم > الحد ${String.format(java.util.Locale.US, "%.0f", result.axialEccentricityLimitMm)} مم: خارج نطاق المعادلة 4-12-أ، لا تُشتق قدرة محورية")
            else emptyList()) + (if (result.isSafe && !result.assessmentComplete)
            listOf("PRELIMINARY - NOT FULLY CHECKED / نتيجة أولية لم يكتمل التحقق منها: the moment capacity is not confirmed for this column, and the moment capacity basis note gives the reason / لم تُعتمد قدرة العزم لهذا العمود، وملاحظة أساس حساب العزم تذكر السبب")
            else emptyList()) + result.codeNotes,
        designCodeLabel = result.code.version + (if (!result.axialAssessed) " (axial outside 4-12-a)" else if (result.isSafe && !result.assessmentComplete) " (preliminary)" else ""),
        axialLoadRatio = if (result.axialCapacity > 0.0) result.appliedAxial / result.axialCapacity else 0.0
    )

/**
 * The advanced column page's sheet (ECP 203 6-4-5).
 *
 * What travels as a check row: only what this page computes as a comparison, which is the Table 6-8 ceiling -
 * lambda_t / lambda_b for a rectangular section, lambda_D for a circular one, against the limit for that shape.
 * A row there carries name, calculated, limit and a pass, and a refused column is a failed row.
 *
 * What does not: the 6-4-5-b relaxation to Table 6-9-a. It is a permission this page cannot establish, not a
 * number to compare, so it never becomes a calculated value against a limit on the sheet. It travels as the
 * note the engine already words once, in both languages, plus the code label, exactly as the screen prints it.
 *
 * [DrawingResultSummary.isSafe] needs both the reinforcement result and the ceiling: a column above the ceiling
 * has no method in this edition, so a passing reinforcement check cannot make the sheet read PASS.
 */
fun advancedColumnDrawingSummary(result: AdvancedColumnResult): DrawingResultSummary {
    // A short column is read against no 6-4-5 ceiling, so the engine returns no ceiling row and the sheet would
    // carry no check row at all. The row it gets instead compares two numbers the engine already returns: the
    // steel the design requires and the steel the chosen bars provide. Nothing is derived for it.
    val rows = if (result.safetyChecks.isEmpty()) {
        listOf(reinforcementRow(result.reinforcementResult))
    } else {
        result.safetyChecks.map { check ->
            GenericSafetyCheck(
                name = check.name,
                calculated = check.calculated,
                limit = check.limit,
                unit = check.unit,
                passed = check.isSafe,
                reference = check.codeRef.ifBlank { null }
            )
        }
    }
    return DrawingResultSummary(
        // withinSlendernessCeiling is null on a code with no 6-4-5 ceiling, so the verdict reads != false: a
        // column that was never read against a ceiling is not a refused column.
        isSafe = result.reinforcementResult.isSafe && result.withinSlendernessCeiling != false,
        codeAcceptanceComplete = true,
        listedChecksFailed = rows.any { !it.passed },
        utilizationRatio = result.reinforcementResult.utilizationRatio,
        concreteVolume = result.concreteVolumePerMeter,
        steelWeight = result.steelWeightPerMeter,
        safetyChecks = rows,
        codeNotes = listOfNotNull(result.relaxationNote) +
            listOfNotNull(
                secondOrderSheetNote(
                    slender = result.isSlender,
                    addedMoment = result.additionalMoment,
                    deflectionMm = result.secondOrderDeflectionMm,
                    designMomentX = result.designMomentX,
                    designMomentY = result.designMomentY
                )
            ) +
            result.codeNotes + result.warnings,
        designCodeLabel = "ECP 203" + when {
            result.withinSlendernessCeiling == false ->
                " (6-4-5-a: slenderness above the Table 6-8 ceiling, no method for this column)"
            result.isSlender -> " (6-4-5-2 additional moment, ceiling Table 6-8)"
            else -> " (short column, Table 6-7 limits)"
        }
    )
}

/**
 * The row a short column's sheet carries in place of the ceiling rows.
 *
 * The clause is the one the engine already cites on this page for the required area, so the row names the same
 * provision the design note beside it names and no new heading is written here.
 */
private fun reinforcementRow(r: ReinforcementResult): GenericSafetyCheck =
    GenericSafetyCheck(
        name = "Reinforcement: As provided vs As required",
        calculated = r.astProvided,
        limit = r.astRequired,
        unit = "mm2",
        passed = r.astProvided >= r.astRequired,
        reference = CodeReference.ECP.COLUMN_AXIAL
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
        steelBasis = SteelBasis.TAKE_OFF,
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
        steelBasis = SteelBasis.TAKE_OFF,
        safetyChecks = result.safetyChecks.asDrawingChecks(),
        designCodeLabel = result.code.version,
        // Acceptance reads the result's own record: verdictComplete is isSafe && serviceabilityAssessed, so a slab whose
        // serviceability check did not run can never read complete. A listed failure (isSafe false) still outranks it on the label.
        // The scan of codeNotes for "NOT ASSESSED" that used to sit here is gone: this engine never writes that phrase into a
        // slab's notes (its service notes read "check required" / "check exempt"), so the scan guarded nothing, and a verdict
        // read out of prose would flip with any wording change.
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
        steelBasis = SteelBasis.PER_PANEL,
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
        // The engine lists the clauses it did not assess; with any of them open the sheet must not read SAFE. That list is the
        // record. The scan of codeNotes for "NOT ASSESSED" is gone: it was case-insensitive and the only note it could catch is
        // the very string notAssessedReason is built from, so it read the same fact twice, once out of prose.
        codeAcceptanceComplete = result.notAssessedReason == null,
        punchingShearRatio = if (result.punchingShearVc > 0.0) result.punchingShearVu / result.punchingShearVc else 0.0,
        deflectionRatio = if (result.allowableDeflection > 0.0) result.deflection / result.allowableDeflection else 0.0,
        designCodeLabel = sheetCodeLabel(designCode)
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
        steelBasis = SteelBasis.TAKE_OFF,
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
        steelBasis = SteelBasis.RATIO_NOT_DESIGNED,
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
        steelBasis = if (result.steelIsDesigned) SteelBasis.STEM_BARS_PER_M else SteelBasis.RATIO_NOT_DESIGNED,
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
        steelBasis = SteelBasis.TAKE_OFF,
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
        steelBasis = SteelBasis.UNKNOWN,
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
 * Foundation engines (footing, combined, strap, pile) cite ECP 203-2025 and SBC 304-CR-2018 clause by clause on their steps;
 * other clauses are not compared. Other codes keep the shared family label (no edition claimed).
 */
/**
 * The code label a sheet prints: the code, and no edition year.
 *
 * Ahmed's rule, 7 Dec: no year is printed on any sheet. A printed year is a claim about which edition a
 * calculation follows, and the engine's clauses come from more than one place, so the claim cannot be made
 * per clause - while no year is always true. The clause numbers stay; what a clause number needs is a page
 * behind it, not an edition in front of it.
 *
 * One place, because the label was written out at every surface and drifted: this file alone carried two
 * copies with different strings for the same code.
 */
fun sheetCodeLabel(code: com.civileg.app.domain.entities.DesignCode): String = when (code) {
    com.civileg.app.domain.entities.DesignCode.ECP -> "ECP 203"
    com.civileg.app.domain.entities.DesignCode.SBC -> "SBC 304-CR"
    com.civileg.app.domain.entities.DesignCode.ACI -> "ACI 318"
    // Never code.version: that string carries the edition ("ECP 203-2020", "ACI 318-19", "SBC 304-2018" as
    // ProfessionalBeamDrawing's comment documents it), which is the year this function exists to keep off a
    // sheet. An unknown code falls back to its own name, which has no year in it.
    else -> code.name
}

fun foundationCodeTitle(code: com.civileg.app.domain.entities.DesignCode): String = sheetCodeLabel(code)

/** Status-box wording: the edition plus the fact that only the clauses named on the steps are checked. */
fun foundationCodeStatus(code: com.civileg.app.domain.entities.DesignCode): String = when (code) {
    com.civileg.app.domain.entities.DesignCode.ECP, com.civileg.app.domain.entities.DesignCode.SBC ->
        foundationCodeTitle(code) + " (partial)"
    else -> code.version
}

private fun ecp2025Label(code: com.civileg.app.domain.entities.DesignCode): String =
    if (code == com.civileg.app.domain.entities.DesignCode.ECP || code == com.civileg.app.domain.entities.DesignCode.SBC)
        foundationCodeTitle(code) + " (partial: clauses on steps)" else code.version
