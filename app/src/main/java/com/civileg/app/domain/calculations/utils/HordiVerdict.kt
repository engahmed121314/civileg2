// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.entities.SlabDesignResult

/**
 * One verdict per hordi page. A genuine failed check (FAIL) always outranks missing
 * inputs (INCOMPLETE). An unassessed deflection check or undeclared bar surface is
 * INCOMPLETE, never SAFE and never FAIL by itself.
 */
object HordiVerdict {
    enum class Kind { FAIL, INCOMPLETE, COMPLETE }

    /** The reason a result carries when the bar surface/bond class is not declared. One wording, shared with the screen. */
    const val BOND_NOT_ASSESSED = "Declare the bar surface/bond class (plain or deformed)"

    /**
     * The reason a result carries when the deflection check has no declared support condition or no computed
     * value. The sentence comes from the deflection family, so the prompt and the note behind it cannot drift.
     */
    val DEFLECTION_NOT_ASSESSED: String =
        com.civileg.app.domain.calculations.base.DeflectionNote.missingInput(
            com.civileg.app.domain.entities.DesignCode.ECP, false,
            "declare support condition and ordinary loading for the deflection check, or compute the deflection",
            "HordiVerdict.DEFLECTION_NOT_ASSESSED"
        ).text

    data class Verdict(val kind: Kind, val failReasons: List<String>, val inputsNeeded: List<String>)

    /**
     * Structured: uses [SlabDesignResult.assessedFailure], never warning text, to decide FAIL.
     * Legacy results (flag null): isSafe=false with bond assessed and a deflection that is both computed
     * and a code acceptance can only be a failed check, so FAIL; otherwise INCOMPLETE. Missing-input
     * warnings are read from the structured [SlabDesignResult.missingInputWarnings] the engine filled,
     * never from warning text.
     */
    fun classify(res: SlabDesignResult, extraFailReasons: List<String> = emptyList()): Verdict {
        val failed = res.assessedFailure
            ?: (!res.isSafe && res.bondClassAssessed && res.serviceabilityAssessed && res.serviceabilityCodeAcceptance != false)
        // The engine marks its own missing-input warnings on the result; nothing here reads text.
        val missingInputs = (res.missingInputWarnings ?: emptyList()).toSet()
        val fails = buildList {
            if (failed) {
                // The engine names the checks that failed. Only when it names none (a payload that
                // predates the field) does this fall back to the warning list, and even then a
                // missing-input sentence is never listed as a reason.
                val named = res.failedCheckReasons
                if (!named.isNullOrEmpty()) addAll(named) else addAll(res.warnings.filterNot { it in missingInputs })
            }
            addAll(extraFailReasons)
        }.distinct()
        val needed = buildList {
            if (!res.bondClassAssessed) add(BOND_NOT_ASSESSED)
            if (!res.serviceabilityAssessed) {
                add(DEFLECTION_NOT_ASSESSED)
            } else if (res.serviceabilityCodeAcceptance == false) {
                // The ratio was computed, so telling the engineer to declare an input he already declared
                // would send him to change something that is correct. What is open is the acceptance.
                add(com.civileg.app.domain.calculations.base.DeflectionNote
                    .approximationNotAcceptance("a joist", "HordiVerdict").text)
            }
        }
        val kind = when {
            failed || extraFailReasons.isNotEmpty() -> Kind.FAIL
            needed.isNotEmpty() || !res.isSafe -> Kind.INCOMPLETE
            else -> Kind.COMPLETE
        }
        return Verdict(kind, fails, needed)
    }

    /**
     * The single source of the ECP case-review failures (rib section, concrete-only shear threshold).
     * Used by the screen verdict AND by the persisted assessment so they cannot drift.
     */
    fun reviewFailures(review: com.civileg.app.domain.calculations.ecp.ECP2020JoistCaseReview.Result?): List<String> =
        buildList {
            review?.section?.let { if (!it.sectionPasses) add("Section check failed (ECP rib section)") }
            review?.shearDemandWithinConcreteThreshold?.let { if (!it) add("Shear demand exceeds the concrete-only threshold") }
        }

    /** Persisted key/value contract: Design.inputData.assessment = COMPLETE | INCOMPLETE | FAIL. */
    const val KEY = "assessment"

    fun label(kind: Kind): String = kind.name

    /**
     * Generic slab result of the hollow-block path (CalculatorEngine.SlabResult).
     * Structured: a flagged assessed failure wins; missing bond / deflection / assumed topping is
     * INCOMPLETE; COMPLETE only when engineeringAcceptance holds. No warning text is parsed.
     */
    fun classifySlab(res: com.civileg.app.domain.calculations.utils.CalculatorEngine.SlabResult): Kind {
        val failed = res.assessedFailure ?: (!res.isSafe && res.bondClassAssessed && res.serviceabilityAssessed)
        return when {
            failed -> Kind.FAIL
            res.engineeringAcceptance -> Kind.COMPLETE
            else -> Kind.INCOMPLETE
        }
    }
}
