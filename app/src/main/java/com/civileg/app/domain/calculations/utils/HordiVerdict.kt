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

    /** Warnings that mean "an input or condition is missing", never a failed check. */
    fun isMissingInputWarning(w: String) =
        w.startsWith("Bar surface/bond class UNKNOWN") || w.startsWith("Deflection not assessed") ||
            w.startsWith("ASSUMED INPUT") || w.contains("NOT MET with the assumed 50 mm topping")

    fun classify(res: SlabDesignResult, extraFailReasons: List<String> = emptyList()): Verdict {
        val genuine = res.warnings.filterNot { isMissingInputWarning(it) }
        val fails = buildList {
            if (!res.isSafe && genuine.isNotEmpty()) addAll(genuine)
            addAll(extraFailReasons)
        }.distinct()
        val needed = buildList {
            if (!res.bondClassAssessed) add("Declare the bar surface/bond class (plain or deformed)")
            if (!res.serviceabilityAssessed) add("Declare support condition and ordinary loading for the deflection check, or compute deflection")
        }
        val kind = when {
            fails.isNotEmpty() -> Kind.FAIL
            needed.isNotEmpty() || !res.isSafe -> Kind.INCOMPLETE
            else -> Kind.COMPLETE
        }
        return Verdict(kind, fails, needed)
    }

    /** Persisted key/value contract: Design.inputData.assessment = COMPLETE | INCOMPLETE | FAIL. */
    const val KEY = "assessment"

    fun label(kind: Kind): String = kind.name

    /**
     * Generic slab result of the hollow-block path (CalculatorEngine.SlabResult).
     * A known failed check wins; missing bond / deflection / assumed topping is INCOMPLETE;
     * COMPLETE only when engineeringAcceptance holds.
     */
    fun classifySlab(res: com.civileg.app.domain.calculations.utils.CalculatorEngine.SlabResult): Kind {
        val genuine = res.warnings.filterNot { isMissingInputWarning(it) }
        return when {
            !res.isSafe && (genuine.isNotEmpty() || res.warnings.isEmpty()) -> Kind.FAIL
            res.engineeringAcceptance && genuine.isEmpty() -> Kind.COMPLETE
            else -> Kind.INCOMPLETE
        }
    }
}
