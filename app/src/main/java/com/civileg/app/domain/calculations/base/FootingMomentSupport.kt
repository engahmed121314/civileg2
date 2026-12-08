package com.civileg.app.domain.calculations.base

/**
 * Which footing engines can be designed on a moment pair, and what to tell the engineer when one cannot.
 *
 * The ECP engine sizes the section on the factored pressure at the loaded edge (ECPFooting: q_design = q_factored x
 * q_max / q_avg). The ACI and SBC engines check bearing on the service moment pair - q_max carries both eccentricities -
 * but they size flexure and one-way shear on the average factored pressure, which carries no moment at all. A design
 * issued with Mx or My on those two codes would therefore understate the pressure at the loaded edge, so it is refused
 * here, once, instead of in each caller.
 *
 * The message is the user-facing part of that refusal, and it has two jobs: name the reason in the engineer's own terms,
 * and say what he can do about it. "Unsupported configuration" would do neither.
 */
object FootingMomentSupport {

    /** True when the code's engine sizes the section on the factored pressure at the loaded edge. */
    fun designsOnTheLoadedEdge(codeLabel: String): Boolean = codeLabel == "ECP"

    fun refusalMessage(codeLabel: String): String =
        "The $codeLabel footing engine checks bearing on the service moment pair but sizes flexure and one-way shear on " +
            "the average factored pressure, which carries no moment, so a design issued with Mx or My here would " +
            "understate the pressure at the loaded edge. Enter the footing concentric on $codeLabel for now - leave the " +
            "four moment fields blank - or design it on the ECP code, whose engine takes the pressure at the loaded edge."

    /**
     * Refuses a moment pair on a code whose engine cannot design on it. No-op otherwise.
     *
     * @param hasMomentPair true when Mx or My was entered.
     * @param designsOnLoadedEdge the engine's own capability, from [designsOnTheLoadedEdge].
     */
    fun requireDesignable(hasMomentPair: Boolean, designsOnLoadedEdge: Boolean, codeLabel: String) {
        if (!hasMomentPair || designsOnLoadedEdge) return
        throw IllegalArgumentException(refusalMessage(codeLabel))
    }
}
