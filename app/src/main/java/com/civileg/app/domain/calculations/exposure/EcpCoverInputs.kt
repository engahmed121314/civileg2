package com.civileg.app.domain.calculations.exposure

/** Which of the two ECP cover questions the page still has to ask. */
sealed class CoverInputMissing {
    /** The exposure class of the tension surface, ECP 203-2025 Table 4-11. */
    object ExposureClass : CoverInputMissing()
    /** The environmental condition, ECP 203-2025 Table 2-21. */
    object DurabilityCondition : CoverInputMissing()
}

/** The two answers, or the question that is still open. */
sealed class CoverInputsOutcome {
    data class Ready(val inputs: EcpColumnInputs) : CoverInputsOutcome()
    data class Missing(val missing: CoverInputMissing) : CoverInputsOutcome()
}

/**
 * The ECP cover inputs the page has to have before a cover can be read, decided in one place.
 *
 * This is a function rather than a null check inside the page's ViewModel because a guard nothing compiles and no test
 * can fail is a guard nobody knows exists. Both answers are required and neither has a default: a cover read from a
 * class nobody chose is a fabricated input, and on a cover it stays silent because 40 mm looks plausible.
 *
 * The class is reported first because the page asks it first. Reporting the second question while the first is open
 * would send the reader past the one he has to answer to get anywhere.
 */
object EcpCoverInputs {

    fun resolve(
        exposureClass: EcpExposureClass?,
        condition: EcpCarbonationCondition?,
        fcuNmm2: Double
    ): CoverInputsOutcome = when {
        exposureClass == null -> CoverInputsOutcome.Missing(CoverInputMissing.ExposureClass)
        condition == null -> CoverInputsOutcome.Missing(CoverInputMissing.DurabilityCondition)
        else -> CoverInputsOutcome.Ready(EcpColumnInputs(exposureClass, fcuNmm2, condition.durability))
    }
}
