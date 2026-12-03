package com.civileg.app.domain.calculations.utils

import kotlin.math.ceil

/**
 * One count of stirrups per beam, read by both the engine's weight card (CalculatorEngine.designBeam) and the bar schedule
 * on the beam sheet (ElementDxfDrawings.beamSheet), so the two cannot disagree on how many stirrups there are.
 *
 * Layout: a support zone at each end at spacing sSup and the middle at spacing sMid. The zone length is an input when the design
 * gives one, otherwise span / 4 (the sheet's own derived default, code page pending; not a code number).
 * Count = 2 x ceil(zone / sSup) + ceil((span - 2 zone) / sMid). Spacings are floored at 50 mm, as the sheet does.
 */
object BeamStirrupLayout {
    fun zoneMm(spanMm: Double, supportZoneMm: Double): Double =
        if (supportZoneMm > 0.0) supportZoneMm.coerceAtMost(spanMm / 2.0) else spanMm / 4.0

    fun supportCount(spanMm: Double, supportZoneMm: Double, supportSpacingMm: Double): Int =
        2 * ceil(zoneMm(spanMm, supportZoneMm) / supportSpacingMm.coerceAtLeast(50.0)).toInt()

    fun midCount(spanMm: Double, supportZoneMm: Double, midSpacingMm: Double): Int =
        ceil((spanMm - 2.0 * zoneMm(spanMm, supportZoneMm)) / midSpacingMm.coerceAtLeast(50.0)).toInt()

    fun count(spanMm: Double, supportZoneMm: Double, supportSpacingMm: Double, midSpacingMm: Double): Int =
        supportCount(spanMm, supportZoneMm, supportSpacingMm) + midCount(spanMm, supportZoneMm, midSpacingMm)
}
