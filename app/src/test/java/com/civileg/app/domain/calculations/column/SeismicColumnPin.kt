// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.column

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.SeismicConfinementZone
import org.junit.Assert.assertEquals

/**
 * The one place this suite pins the bar its hand figures are written against, and the one place the three printed
 * terms are spelled out. Two test classes measure the same column - 300 x 300, clear height 2400 mm - one through the
 * live page and one through the advanced design, and the trap that has bitten twice is that either of them can quietly
 * measure the engine's own bar choice instead of the clause's formula.
 */
internal object SeismicColumnPin {

    const val SMALLER_SIDE_MM = 300.0
    const val CLEAR_HEIGHT_MM = 2400.0
    const val DIA_MM = 16.0
    const val BARS = 6

    /**
     * The live page, with the bar entered. Both parameters are needed: CalculatorEngine takes the manual branch only
     * when autoOptimize is false - `val manualBars = if (!autoOptimize) manualNumBars else null` - so manualNumBars
     * alone leaves the automatic design running, and that path picks the bar itself: Dia 14 for SBC and Dia 12 for ECP
     * on this column. Measured that way the clause is right and the expectation is wrong, which is why the pin is here
     * once rather than written out in each test.
     */
    fun liveColumn(engine: CalculatorEngine, code: DesignCode, isSeismic: Boolean = true) = engine.designColumn(
        width = SMALLER_SIDE_MM, depth = SMALLER_SIDE_MM, pu = 500.0, fcu = 30.0, fy = 420.0,
        code = code, clearHeight = CLEAR_HEIGHT_MM, preferredDiameter = DIA_MM.toInt(),
        autoOptimize = false, manualNumBars = BARS, isSeismic = isSeismic
    )

    fun liveZone(engine: CalculatorEngine, code: DesignCode, isSeismic: Boolean = true) =
        liveColumn(engine, code, isSeismic).detailing?.seismicConfinement

    /** The zone as the live page carries it, checked against the three printed terms. */
    fun assertClauseZone(zone: InclinedColumnDetailing.SeismicConfinement?, barMm: Double, tag: String) {
        requireNotNull(zone) { "$tag: no confined zone on the detailing" }
        assertTerms(zone.confinementZoneLengthMm, zone.tieSpacingInZoneMm, zone.spacingOutsideZoneMm,
            zone.tiesInConfinementZone, barMm, tag)
    }

    /** The zone as the advanced result carries it, checked against the same three terms. */
    fun assertClauseZone(zone: SeismicConfinementZone?, barMm: Double, tag: String) {
        requireNotNull(zone) { "$tag: no confined zone on the result" }
        assertTerms(zone.lengthMm, zone.spacingInZoneMm, zone.spacingOutsideMm, zone.tiesInZone, barMm, tag)
    }

    /**
     * lo and the zone spacing do not move with the bar on this column - lo is max(300, 2400/6 = 400, 450) and the
     * spacing is floored by 300/4 = 75 - but the spacing beyond lo is six times the bar, so it is computed from the bar
     * rather than written as a number. The advanced design selects its own bar and takes no way to pin it, so that
     * caller passes the bar its result reports; the live page's caller passes DIA_MM, the bar it entered.
     */
    private fun assertTerms(loMm: Double, spacingInZoneMm: Double, spacingOutsideMm: Double, tiesInZone: Int,
                            barMm: Double, tag: String) {
        assertEquals("$tag 18.7.5.1: lo = max(300, 400, 450)", 450.0, loMm, 1e-9)
        assertEquals("$tag 18.7.5.3: s = min(300/4 = 75, 6 x bar, so)", 75.0, spacingInZoneMm, 1e-9)
        assertEquals("$tag 18.7.5.5: beyond lo = min(6 x $barMm, 150)", minOf(6.0 * barMm, 150.0), spacingOutsideMm, 1e-9)
        assertEquals("$tag ceil(450 / 75)", 6, tiesInZone)
    }
}
