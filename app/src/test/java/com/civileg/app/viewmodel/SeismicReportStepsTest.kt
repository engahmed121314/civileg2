package com.civileg.app.viewmodel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SeismicReportStepsTest {

    @Test
    fun ecpStepsCarryTheRunNumbersAndNoGenericTemplate() {
        val steps = SeismicReportSteps.ecp(
            ct = 0.075, heightM = 15.0, periodS = 0.572, ag = 0.15, soilS = 1.5, importance = 1.0, r = 5.0,
            sdG = 0.0492, weightKn = 5000.0, baseShearKn = 246.0,
            baseShearFormula = "V = Sd(T1) \u00d7 \u03bb \u00d7 W (\u03bb = 1.00, T1 = 0.572 s, Ct = 0.075)",
            reference = "ECP 201-2012", floorForces = listOf(16.4, 32.8, 49.2, 65.6, 82.0)
        )
        assertEquals(listOf(1, 2, 3, 4, 5), steps.map { it.stepNumber })
        val all = steps.joinToString(" ") { it.formula + it.formulaWithValues + it.result }
        assertTrue(all.contains("T1 = 0.075 x 15.0^0.75 = 0.572 s"))
        assertTrue(all.contains("Fb = 246.00"))
        assertTrue(all.contains("sum Fi = 246.00"))
        assertTrue(all.contains("lambda = 1.00"))
        assertFalse(all.contains("\u03bb"))
        assertFalse(all.contains("2.0%"))
        assertFalse(all.contains("SDS = (2/3)"))
        assertEquals("Not assessed", steps.last().result)
    }
}
