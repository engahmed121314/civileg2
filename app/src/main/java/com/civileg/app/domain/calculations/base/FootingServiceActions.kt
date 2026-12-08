package com.civileg.app.domain.calculations.base

/**
 * The service (unfactored) actions a footing design works from, resolved once for every code.
 *
 * Plan size and the bearing check are service-level checks, and the factored design pressure is derived from the same
 * pair, so both numbers have to come from the same place. Until this existed each of the three engines divided the
 * factored moments by the combination factor on its own, and the division is the one thing the engines themselves say
 * is not grounded: a factored moment divided by a load factor is not the service moment, because the dead and live
 * moments are not in that ratio. So the service triple is an input, and this is the single rule that reads it:
 *
 *  - All three service values given: they are used exactly as entered, and nothing is divided.
 *  - None given: the legacy conversion stands - service axial load as entered when it is, the factored moments divided
 *    by the factor, which is only sound when they are zero and therefore comes out zero. A non-zero factored moment with
 *    no service pair is refused rather than divided.
 *  - Part of the triple given: refused. A service moment without its axial load, or one component of a biaxial pair,
 *    is not a service state, and filling the gap from the factored side is the conversion this class exists to stop.
 */
object FootingServiceActions {

    /** Service actions for the plan, bearing and factored-pressure derivation. kN and kN.m. */
    data class ServiceActions(val axialKn: Double, val momentXKnM: Double, val momentYKnM: Double)

    fun resolve(
        factoredAxialKn: Double,
        factoredMomentXKnM: Double,
        factoredMomentYKnM: Double,
        serviceAxialKn: Double?,
        serviceMomentXKnM: Double?,
        serviceMomentYKnM: Double?,
        combinationFactor: Double
    ): ServiceActions {
        require(combinationFactor > 0.0) { "combinationFactor must be positive, was $combinationFactor" }
        val anyServiceMoment = serviceMomentXKnM != null || serviceMomentYKnM != null
        if (anyServiceMoment) {
            require(serviceAxialKn != null && serviceMomentXKnM != null && serviceMomentYKnM != null) {
                "The service actions are entered as a set: service axial load, Mx and My together. " +
                    "Missing: " + listOfNotNull(
                        if (serviceAxialKn == null) "service N" else null,
                        if (serviceMomentXKnM == null) "service Mx" else null,
                        if (serviceMomentYKnM == null) "service My" else null
                    ).joinToString(", ") + ". No service action is derived from the factored pair."
            }
            return ServiceActions(serviceAxialKn, serviceMomentXKnM, serviceMomentYKnM)
        }
        require(serviceAxialKn == null || (factoredMomentXKnM == 0.0 && factoredMomentYKnM == 0.0)) {
            "Moments are not supported together with an entered service load: the service and factored moment components are not available, and dividing by a load factor is not a grounded conversion."
        }
        return ServiceActions(
            axialKn = serviceAxialKn ?: (factoredAxialKn / combinationFactor),
            momentXKnM = factoredMomentXKnM / combinationFactor,
            momentYKnM = factoredMomentYKnM / combinationFactor
        )
    }
}
