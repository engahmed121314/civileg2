package com.civileg.app.domain.calculations.detailing

import kotlin.math.ceil

/**
 * How many ties a member length takes at a designed spacing.
 *
 * The rule is ceil(length / spacing) + 1, and it is the app's rule wherever a schedule is counted: the bars that come out
 * of it can always be spaced at or under the spacing the design used. floor(length / spacing) + 1 cannot. A 3100 mm
 * length at 200 mm gives 16 ties that way, which is 15 gaps of 206.7 mm, wider than the design assumed.
 */
object TieCount {
    fun forLength(lengthMm: Double, spacingMm: Double): Int = ceil(lengthMm / spacingMm).toInt() + 1
}
