package com.civileg.app.domain.calculations.ecp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * ECP 203 4-1-2-4 (Eq 4-12-a): the printed coefficients already contain the 0.8.
 * 0.8 x 0.67/1.5 = 0.357 against the printed 0.35, and 0.8 x 1/1.15 = 0.696 against the printed 0.67.
 * The pure-compression end point computes the printed expression, so it carries the 0.8; every other
 * point has to carry it too, or the curve sits on a different basis from its own end point.
 */
class ECPInteractionDiagramAlphaTest {

    private lateinit var engine: ECPAdvancedColumn

    @Before
    fun setUp() {
        engine = ECPAdvancedColumn()
    }

    private fun diagram400() = engine.generateInteractionDiagram(
        fcu = 30.0,
        fy = 420.0,
        width = 400.0,
        depth = 400.0,
        totalAs = 1600.0
    )

    @Test
    fun `the curve never carries more axial load than its own pure-compression end point`() {
        val points = diagram400()
        val endPoint = points.first()
        assertEquals("the first point is the pure-compression point", 0.0, endPoint.phiMn, 1e-9)

        // Before this was fixed the curve reached 2256.9 kN at M = 35.4 kN.m, above its own end point of 2165.5 kN.
        val worst = points.drop(1).filter { it.phiMn > 0.0 }.maxByOrNull { it.phiPn }!!
        assertTrue(
            "at M = ${worst.phiMn} kN.m the curve carries ${worst.phiPn} kN against an end point of " +
                "${endPoint.phiPn} kN: axial capacity cannot rise as moment rises",
            worst.phiPn <= endPoint.phiPn + 1e-6
        )
    }

    @Test
    fun `every interior point carries the same 0_8 as the end point`() {
        val points = diagram400()
        val balanced = points.maxByOrNull { it.phiMn }!!

        assertEquals("balanced phiMn on the 0.8 basis", 57.8, balanced.phiMn, 0.2)
        assertEquals("balanced phiPn on the 0.8 basis", 1232.5, balanced.phiPn, 0.2)
        // The same point without the 0.8 printed 72.2 kN.m and 1540.6 kN.
        assertTrue("the unscaled curve read 72.2 kN.m here", balanced.phiMn < 72.2)
    }
}
