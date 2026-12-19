package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.utils.CalculatorEngine

/**
 * Adapters from the four spellings the result types grew to the one [Assessment] shape.
 *
 * Nothing here changes a page: each adapter reads the fields its result already carries, so the ten types that had a
 * state now have the same one and every existing reader keeps working. The fifty-seven page-level results with no
 * state at all are untouched - they get the shape when their own page is next changed, not in a sweep.
 *
 * Two of the spellings are about the code-acceptance review rather than about a check that ran, so an unset review is
 * reported as incomplete with that as its reason: it is a step the result did not finish, not a failure.
 */

/** A check that did not run, named with its own reason when it carries one. */
private fun CalculatorEngine.DesignSafetyCheck.incompleteReason(): String =
    if (reason.isNullOrBlank()) name else "$name: $reason"

private fun List<CalculatorEngine.DesignSafetyCheck>.failedReasons(): List<String> =
    filter { !it.isSafe && !it.notAssessed }.map { it.name }

private fun List<CalculatorEngine.DesignSafetyCheck>.incompleteReasons(): List<String> =
    filter { it.notAssessed }.map { it.incompleteReason() }

private const val CODE_REVIEW_NOT_COMPLETE = "the code-acceptance review is not complete"

fun CalculatorEngine.ColumnResult.assessment(): Assessment = AssessmentState.of(
    failedReasons = safetyChecks.failedReasons(),
    incompleteReasons = safetyChecks.incompleteReasons() +
        // The axial capacity is a value on the card, not a listed check, so it is named here when it was not assessed.
        (if (axialAssessed) emptyList() else listOf("the axial capacity was not assessed"))
)

fun CalculatorEngine.BeamResult.assessment(): Assessment = AssessmentState.of(
    failedReasons = safetyChecks.failedReasons(),
    incompleteReasons = safetyChecks.incompleteReasons() +
        (if (codeAcceptanceComplete) emptyList() else listOf(CODE_REVIEW_NOT_COMPLETE))
)

fun CalculatorEngine.StairResult.assessment(): Assessment = AssessmentState.of(
    failedReasons = safetyChecks.failedReasons(),
    incompleteReasons = safetyChecks.incompleteReasons() +
        (if (codeAcceptanceComplete) emptyList() else listOf(CODE_REVIEW_NOT_COMPLETE))
)

fun CalculatorEngine.TankResult.assessment(): Assessment = AssessmentState.of(
    failedReasons = safetyChecks.failedReasons(),
    incompleteReasons = safetyChecks.incompleteReasons() +
        (if (codeAcceptanceComplete) emptyList() else listOf(CODE_REVIEW_NOT_COMPLETE))
)

fun CalculatorEngine.FootingResult.assessment(): Assessment = AssessmentState.of(
    failedReasons = safetyChecks.failedReasons(),
    incompleteReasons = safetyChecks.incompleteReasons() + assessmentIncomplete.orEmpty()
)

fun com.civileg.app.domain.calculations.base.FootingDesignResult.assessment(): Assessment =
    AssessmentState.of(
        failedReasons = if (isSafe) emptyList() else listOf("a listed check did not pass"),
        incompleteReasons = assessmentIncomplete.orEmpty()
    )

fun com.civileg.app.domain.calculations.ecp.CombinedFootingResult.assessment(): Assessment =
    AssessmentState.of(
        failedReasons = if (isSafe) emptyList() else listOf("a listed check did not pass"),
        incompleteReasons = assessmentIncomplete.orEmpty()
    )

/** The slab carries one named refusal rather than a list, so it is the single reason its state can have. */
fun com.civileg.app.domain.FlatSlabResult.assessment(): Assessment = AssessmentState.of(
    failedReasons = if (isSafe) emptyList() else listOf("a listed check did not pass"),
    incompleteReasons = listOfNotNull(notAssessedReason)
)

/** A single shear or punching check: it either ran and passed, ran and failed, or did not run. */
fun com.civileg.app.domain.entities.ShearCheckResult.assessment(): Assessment = AssessmentState.of(
    failedReasons = if (isSafe) emptyList() else listOf("the check did not pass"),
    incompleteReasons = listOfNotNull(notAssessedReason)
)

fun com.civileg.app.ui.compose.components.drawings.DrawingResultSummary.assessment(): Assessment =
    AssessmentState.of(
        failedReasons = if (isSafe) emptyList() else listOf("a listed check did not pass"),
        incompleteReasons = if (codeAcceptanceComplete) emptyList() else listOf(CODE_REVIEW_NOT_COMPLETE)
    )
