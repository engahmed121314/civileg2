// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * An isolated footing's result must state the mesh its engine chose, because the sheet draws from the result and from
 * nothing else.
 *
 * The drawing path used to answer the page's preferred 16 mm and 150 mm whenever the result stated neither
 * (CalculatorEngine, `?: preferredDiameter` / `?: preferredSpacing`). That is how a sheet came to draw 16 mm @ 150 -
 * 1340.4 mm2/m - beside the engine's own minimum of 1517 mm2/m and report the design below its own minimum: the
 * design stated no mesh, and the drawing supplied one nobody designed.
 *
 * This is the guard that would have caught it, and it is also the instrument that says which world the defect is in:
 * if the engine states a mesh here, the substitution was the whole fault and removing it is the fix; if it states
 * none, the picker is the fault and this test is the pin for that instead.
 *
 * The inputs are an ordinary ECP isolated pad (1200 kN service 900 kN, 400 mm square column, 200 kPa soil). They are
 * not the case that found the defect, which is not reconstructible from the sheet: what is under test is whether the
 * result states a mesh at all, not the arithmetic that chose it.
 */
class IsolatedFootingMeshStatedTest {

    private fun design() = testCalculatorEngine().calculateFooting(
        type = CalculatorEngine.FootingType.ISOLATED,
        p = 1200.0, ps = 900.0,
        fcu = 30.0, fy = 400.0, soil = 200.0,
        colB = 400.0, colT = 400.0,
        code = DesignCode.ECP,
        coverMm = 75.0
    )

    @Test
    fun theResultStatesTheMeshItsEngineChose() {
        val res = design()
        assertTrue(
            "the isolated design states no bar diameter, so the sheet has no mesh to draw and must not be given one",
            res.barDiameter > 0
        )
        assertTrue(
            "the isolated design states no bar spacing, so the sheet has no mesh to draw and must not be given one",
            res.reinforcementBottom.spacing > 0.0
        )
        assertEquals(
            "the sheet draws barDiameter, and the bottom row states a different diameter",
            res.barDiameter, res.reinforcementBottom.diameter
        )
        // A spacing the design states is one it was held to: the engine clamps into [100, ceiling] and the ceiling is
        // printed on the page, so a stated spacing outside it would be a spacing nothing held.
        assertTrue(
            "the stated spacing ${res.reinforcementBottom.spacing} mm is outside the 100 mm floor",
            res.reinforcementBottom.spacing >= 100.0
        )
    }
}
