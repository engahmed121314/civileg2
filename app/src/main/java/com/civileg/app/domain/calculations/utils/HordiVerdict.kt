package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.entities.SlabDesignResult

/**
 * One verdict per hordi page. A genuine failed check (FAIL) always outranks missing
 * inputs (INCOMPLETE). An unassessed deflection check or undeclared bar surface is
 * INCOMPLETE, never SAFE and never FAIL by itself.
 */
object HordiVerdict {
    enum class Kind { FAIL, INCOMPLETE, COMPLETE }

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
            if (!res.bondClassAssessed) add("Declare the bar surface/bond class (plain or deformed)")
            if (!res.serviceabilityAssessed) {
                add("Declare support condition and ordinary loading for the deflection check, or compute deflection")
            } else if (res.serviceabilityCodeAcceptance == false) {
                // A payload saved while the beam table applied to a joist was read as "not a code
                // acceptance" carries false here. The reading has changed: 9.3.1.1 and Table 9.3.1.1
                // are the beam table and a rib is a nonprestressed beam, so the ratio is a code
                // acceptance. What is stale is the saved verdict, not the design, and the way out is
                // to recalculate the page.
                add("The saved result predates the 9.3.1.1 reading of a rib's deflection: recalculate " +
                    "the page to assess the ratio as a code acceptance")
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

    /**
     * The verdict for a page with nothing calculated yet: INCOMPLETE, with the reason, and never an empty
     * reason list. An empty list reads as "no failed check", and a default that reads as a pass is how a
     * page ends up printing a verdict for a design that was never computed.
     */
    fun notCalculated(): Verdict = Verdict(
        Kind.INCOMPLETE,
        emptyList(),
        listOf("Calculate the design: no result is available to assess")
    )

    /**
     * The verdict row the hordi page exports, built from the classified verdict and not from a fixed
     * sentence. A failed check names the checks; an acceptance still waiting on an input names that input;
     * only when nothing else is open does it read that the adopted detailing is not issued. That sentence
     * used to stand in for every incomplete case, so a page waiting on an undeclared bar surface told the
     * engineer its detailing was not issued and never named the thing it was waiting for.
     *
     * There is no COMPLETE row: this page never issues adopted detailing, so its row is FAIL or INCOMPLETE,
     * and a verdict whose checks all pass is the case that reads the detailing sentence.
     */
    fun rowLabel(failReasons: List<String>, inputsNeeded: List<String>): String = when {
        failReasons.isNotEmpty() -> "FAIL - " + failReasons.joinToString("; ")
        inputsNeeded.isNotEmpty() -> "INCOMPLETE - " + inputsNeeded.joinToString("; ")
        else -> "INCOMPLETE - adopted detailing not issued"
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
