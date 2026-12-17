package com.civileg.app.domain.calculations.utils

import kotlin.math.ceil

/**
 * The number of bars across one metre at [spacingMm].
 *
 * A partial bar is still a bar, so the count rounds up: at 150 mm the metre holds 6.67 bar spaces and 7 bars.
 * This is the one place that turns a spacing into a count. Every page that prints "N Ø d @ s mm" and every
 * schedule that counts bars takes its number from here, so a label and the schedule beside it cannot disagree.
 *
 * It exists because the app used to hold two conventions: ceil in the engines and Math.round in the drawing and
 * staircase paths. The two agree at most spacings and diverge wherever the quotient lands below .5, where rounding
 * down halves a bar. The distinction this function does not cover: turning a bar COUNT into a spacing is the
 * opposite question and is answered where it is asked (floor(1000 / count)), not here.
 */
fun barsPerMetre(spacingMm: Double): Int =
    if (spacingMm <= 0.0) 0 else ceil(1000.0 / spacingMm).toInt()
