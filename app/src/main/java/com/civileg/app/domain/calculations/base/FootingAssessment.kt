package com.civileg.app.domain.calculations.base

import com.civileg.app.domain.calculations.utils.CalculatorEngine

/**
 * Whether a footing's assessment is open, which is what the report's status band and the drawing's verdict both read.
 *
 * A check that was declined leaves the assessment open. A note that states the SCOPE of a check that did run does not:
 * the isolated footing's interior-column note is not a check that was skipped, and counting it here would stamp a
 * result the engine called unsafe as merely incomplete, which is a quieter word for the same footing.
 *
 * The overall [CalculatorEngine.FootingResult.isSafe] flag is deliberately not a term. It was one, on the report path,
 * and it made the band read NOT FULLY CHECKED on every footing whose checks passed - a warning that fired everywhere
 * carried no information anywhere, so a reader learned to skip it and then missed the case where it was true.
 */
fun footingAssessmentIncomplete(result: CalculatorEngine.FootingResult): Boolean =
    !result.assessmentIncomplete.isNullOrEmpty() &&
        result.safetyChecks.any { it.notAssessed } &&
        result.safetyChecks.none { !it.isSafe && !it.notAssessed }

/**
 * One rule for the footing verdict: a failing listed check always counts as failed, whatever the engine's overall
 * [CalculatorEngine.FootingResult.isSafe] says. An isSafe = false that the declined checks explain is an incomplete
 * assessment, not a failure.
 */
fun footingListedChecksFailed(result: CalculatorEngine.FootingResult): Boolean =
    result.safetyChecks.any { !it.isSafe && !it.notAssessed } || (!result.isSafe && !footingAssessmentIncomplete(result))
