package com.civileg.app.domain.calculations.utils

import kotlin.math.ceil
import kotlin.math.floor

/**
 * One count of stirrups per beam, read by both the engine's weight card (CalculatorEngine.designBeam) and the bar schedule
 * on the beam sheet (ElementDxfDrawings.beamSheet), so the two cannot disagree on how many stirrups there are.
 *
 * Layout: a support zone at each end at spacing sSup and the middle at spacing sMid. The zone length is an input when the design
 * gives one, otherwise span / 4 (the sheet's own derived default; not a code number).
 * Count is the number of stirrups actually placed: each zone and the middle are laid out end to end at their own spacing with both
 * ends included, and a zone end that lands exactly on a stirrup is one stirrup, not two. A ceil of each segment counts those shared
 * ends twice and loses one stirrup on every layout where a zone end falls on a stirrup (6 m at 100/200: 45 against 46 placed).
 * Spacings are floored at 50 mm, as the sheet does.
 */
object BeamStirrupLayout {
    fun zoneMm(spanMm: Double, supportZoneMm: Double): Double =
        if (supportZoneMm > 0.0) supportZoneMm.coerceAtMost(spanMm / 2.0) else spanMm / 4.0

    /** Stirrups in the run from [fromMm] to [toMm] at [spacingMm], both ends included. */
    private fun positionsInclusive(fromMm: Double, toMm: Double, spacingMm: Double): Int =
        floor((toMm - fromMm) / spacingMm + 1e-9).toInt() + 1

    /** True when [valueMm] is an exact multiple of [spacingMm], so a stirrup sits exactly on that boundary. */
    private fun landsOnStirrup(valueMm: Double, spacingMm: Double): Boolean {
        val ratio = valueMm / spacingMm
        return kotlin.math.abs(ratio - Math.round(ratio).toDouble()) < 1e-9
    }

    fun count(spanMm: Double, supportZoneMm: Double, supportSpacingMm: Double, midSpacingMm: Double): Int {
        val zone = zoneMm(spanMm, supportZoneMm)
        val sSup = supportSpacingMm.coerceAtLeast(50.0)
        val sMid = midSpacingMm.coerceAtLeast(50.0)
        val midLength = spanMm - 2.0 * zone
        val support = positionsInclusive(0.0, zone, sSup)
        val mid = positionsInclusive(0.0, midLength, sMid)
        val shared = (if (landsOnStirrup(zone, sSup)) 1 else 0) + (if (landsOnStirrup(midLength, sMid)) 1 else 0)
        return 2 * support + mid - shared
    }

    /**
     * ECP stirrup bend diameter D, ECP 203-2025 Table 4-7 footnote: 4 phi for steel 240, 6 phi for phi up to 25 and
     * 8 phi above 25 for high grade. Plain steel 240 is taken as fy <= 240.
     */
    fun ecpBendDiaMm(diaMm: Double, fyMpa: Double): Double =
        diaMm * (if (fyMpa <= 240.0) 4.0 else if (diaMm <= 25.0) 6.0 else 8.0)

    /** ECP stirrup hook extension: 10 phi on a 135 degree hook, ECP 203-2025 Fig 4-24 (item 4-2-5-2 b). */
    fun ecpHookExtensionMm(diaMm: Double): Double = 10.0 * diaMm

    /**
     * Cut length of one closed stirrup under the ECP basis. [clearWidthMm] and [clearHeightMm] are width and depth less 2 cover (outside of the bar).
     * APP RULE, not a code number (ECP chapters 4 and 7 give no stirrup cut-length formula): perimeter to the bar axes, less the four
     * corner arcs at bend diameter D, plus two hooks, each a 135 degree arc at D plus the 10 phi extension; rounded up to 10 mm.
     * The code fixes the extension, D and the hook angle (Fig 4-24 draws the tail leaving the leg at 45 degrees); it gives no
     * cut-length formula. The 135 degree arc matches the SBC path in Detailing.stirrupCut, so the two lanes agree on the angle.
     */
    fun ecpStirrupCutMm(clearWidthMm: Double, clearHeightMm: Double, diaMm: Double, fyMpa: Double): Double {
        val rc = ecpBendDiaMm(diaMm, fyMpa) / 2.0 + diaMm / 2.0
        val perimeter = 2.0 * (clearWidthMm - diaMm) + 2.0 * (clearHeightMm - diaMm)
        val corners = 4.0 * (2.0 * rc - (Math.PI / 2.0) * rc)
        val hooks = 2.0 * ((135.0 / 180.0) * Math.PI * rc + ecpHookExtensionMm(diaMm))
        return ceil((perimeter - corners + hooks) / 10.0) * 10.0
    }
}
