// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.ui.compose.components.drawings

import com.civileg.app.domain.calculations.utils.BeamUdlDiagram
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/**
 * The moment and shear curves MomentShearForceDiagram computes for itself when the caller does not supply values.
 *
 * The beam page does supply values (BeamUdlDiagram.samples), so these curves are not what the page draws today;
 * the agreement test below is what keeps the two paths from drifting apart.
 */
class BeamDiagramCurvesTest {

    private val wu = 12.0
    private val span = 6.0

    private fun momentAt(curve: List<Pair<Float, Float>>, xRatio: Float): Double =
        curve.first { abs(it.first - xRatio) < 1e-6 }.second.toDouble()

    // -wu*L^2/8 * (1 - x)(1 - 4x), written out here rather than read from the component.
    private fun proppedCantileverMoment(x: Double): Double = -
        wu * span * span / 8.0 * (1.0 - x) * (1.0 - 4.0 * x)

    @Test
    fun proppedCantileverMoment_isHoggingAtTheFixedEndAndSaggingAtMidspan() {
        val curve = calculateMomentDiagram(span, wu, CalculatorEngine.SupportType.FIXED_HINGED)

        assertTrue("fixed end must be hogging", curve.first().second < 0f)
        assertEquals(-wu * span * span / 8.0, curve.first().second.toDouble(), 1e-3)
        assertEquals(0.0, curve.last().second.toDouble(), 1e-3)

        val midspan = momentAt(curve, 0.5f)
        assertTrue("midspan must be sagging", midspan > 0.0)
        assertEquals(wu * span * span / 16.0, midspan, 1e-3)

        // The contraflexure sits at L/4, which falls between samples 12 and 13 of 50.
        assertTrue("moment must change sign across L/4", momentAt(curve, 0.24f) < 0.0)
        assertTrue("moment must change sign across L/4", momentAt(curve, 0.26f) > 0.0)
        assertEquals(0.0, proppedCantileverMoment(0.25), 1e-9)
    }

    @Test
    fun proppedCantileverMoment_followsItsExpressionAtEverySample() {
        val curve = calculateMomentDiagram(span, wu, CalculatorEngine.SupportType.FIXED_HINGED)
        for ((x, m) in curve) {
            assertEquals(proppedCantileverMoment(x.toDouble()), m.toDouble(), 1e-3)
        }
    }

    @Test
    fun proppedCantileverMoment_agreesWithTheCurveTheBeamPageSupplies() {
        val supplied = BeamUdlDiagram.samples(span, wu * span * 5.0 / 8.0, CalculatorEngine.SupportType.FIXED_HINGED, 50)
        val computed = calculateMomentDiagram(span, wu, CalculatorEngine.SupportType.FIXED_HINGED)
        assertEquals(supplied.size, computed.size)
        for ((s, c) in supplied.zip(computed)) {
            assertEquals(s.momentKnM, c.second.toDouble(), 1e-3)
        }
    }

    @Test
    fun proppedCantileverShear_keepsTheReactionsItAlreadyHad() {
        val curve = calculateShearDiagram(span, wu, CalculatorEngine.SupportType.FIXED_HINGED)
        assertEquals(5.0 * wu * span / 8.0, curve.first().second.toDouble(), 1e-3)
        assertEquals(-3.0 * wu * span / 8.0, curve.last().second.toDouble(), 1e-3)
    }

    @Test
    fun rollerHingedDrawsTheSimplySupportedParabola() {
        val roller = calculateMomentDiagram(span, wu, CalculatorEngine.SupportType.ROLLER_HINGED)
        val hinged = calculateMomentDiagram(span, wu, CalculatorEngine.SupportType.HINGED_HINGED)
        assertEquals(hinged, roller)
        assertEquals(wu * span * span / 8.0, momentAt(roller, 0.5f), 1e-3)
    }

    @Test
    fun everySupportGetsACurveOfItsOwn() {
        for (support in CalculatorEngine.SupportType.entries) {
            val moment = calculateMomentDiagram(span, wu, support)
            val shear = calculateShearDiagram(span, wu, support)
            assertEquals(51, moment.size)
            assertEquals(51, shear.size)
            assertEquals(0.0, moment.first().first.toDouble(), 1e-6)
            assertEquals(1.0, moment.last().first.toDouble(), 1e-6)
            assertTrue(moment.all { it.second.isFinite() })
            assertTrue(shear.all { it.second.isFinite() })
        }
    }
}
