// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.column

import com.civileg.app.domain.calculations.testCalculatorEngine
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.ColumnBracing
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The tie row is the tie the design produced.
 *
 * `StirrupReinforcement.description` was a constructor parameter whose default was the literal "5Φ8/m'", and the column
 * path never passed one. So every column in the app - on the card, in the report, and in the saved record - said "5Φ8/m'"
 * whatever its ties were, while the drawing beside it printed the real diameter, spacing and count. One column read as
 * 5Φ8/m' in one document and 15Φ10 @ 200 in the other.
 *
 * The default is now the rate of the two fields it sits between, so a caller cannot print a rate the design did not
 * produce by leaving an argument out. The override stays for the callers whose row is more than a rate: a beam's
 * "2-leg 10 mm @ 200 mm", and the sentence that says a spacing is nominal minimum detailing.
 */
class ColumnTieRowDerivationTest {

    @Test
    fun `the rate is the diameter and the spacing, not a literal`() {
        assertEquals("5Φ10/m'", CalculatorEngine.StirrupReinforcement(diameter = 10, spacing = 200.0).description)
        assertEquals("6Φ12/m'", CalculatorEngine.StirrupReinforcement(diameter = 12, spacing = 150.0).description)
        assertEquals("8Φ8/m'", CalculatorEngine.StirrupReinforcement(diameter = 8, spacing = 125.0).description)
        // No spacing is not a rate: the diameter alone, rather than a rate derived from a zero.
        assertEquals("Φ10", CalculatorEngine.StirrupReinforcement(diameter = 10, spacing = 0.0).description)
    }

    @Test
    fun `a designed column's row is the rate of its own ties`() {
        // 300 x 300 ECP column at 1000 kN, fcu 30, fy 420: whatever ties the engine sizes, the row must be those ties.
        val r = testCalculatorEngine().designColumn(
            width = 300.0, depth = 300.0, pu = 1000.0, mx = 0.0, my = 0.0,
            fcu = 30.0, fy = 420.0, code = DesignCode.ECP,
            clearHeight = 3000.0, bracing = ColumnBracing.Braced, alpha1 = 10.0, alpha2 = 10.0
        )
        val expected = "${(1000.0 / r.stirrups.spacing).toInt()}Φ${r.stirrups.diameter}/m'"
        assertEquals("the row is the ties the design sized: ${r.stirrups.diameter} mm at ${r.stirrups.spacing} mm",
            expected, r.stirrups.description)
        // And it is not the old literal, which is what every column used to print.
        assertEquals(false, r.stirrups.description == "5Φ8/m'")
    }

    @Test
    fun `a caller with words the two fields cannot carry still wins`() {
        // The beam path states the legs and whether the spacing is nominal; that sentence is not a rate and is kept.
        val beam = CalculatorEngine.StirrupReinforcement(
            diameter = 10, spacing = 200.0, numLegs = 2,
            description = "2-leg 10 mm @ 200 mm (nominal minimum detailing: the shear design did not set this spacing)"
        )
        assertEquals(
            "2-leg 10 mm @ 200 mm (nominal minimum detailing: the shear design did not set this spacing)",
            beam.description
        )
    }
}
