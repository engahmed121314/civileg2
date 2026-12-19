package com.civileg.app.domain.calculations.utils

/**
 * The multiplication behind a stair's concrete, in the line that prints it.
 *
 * The flights are identical because the model has one flight's geometry and nothing in it distinguishes them; the
 * landings are the ones the page actually designed. Every term the total is made of is printed, so a reader can
 * reproduce the number instead of taking it on trust: "2 flights, identical, 1.296 x 2 = 2.592 m3 + landings 0.539
 * m3 = 3.131 m3". The card and the report print this one line, from here, so they cannot say it differently.
 */
fun CalculatorEngine.StairResult.concreteBasisLine(): String {
    if (flightCount <= 1) return "1 flight, " + String.format("%.3f", concreteVolume) + " m\u00B3"
    val flights = flightCount.toString() + " flights, identical, " +
        String.format("%.3f", perFlightConcreteVolume) + " x " + flightCount + " = " +
        String.format("%.3f", perFlightConcreteVolume * flightCount) + " m\u00B3"
    return if (landingConcreteVolume > 0.0)
        flights + " + landings " + String.format("%.3f", landingConcreteVolume) + " m\u00B3 = " +
            String.format("%.3f", concreteVolume) + " m\u00B3"
    // What the number does not cover is said where the number is, not left to be inferred from silence.
    else flights + ", landings not counted"
}
