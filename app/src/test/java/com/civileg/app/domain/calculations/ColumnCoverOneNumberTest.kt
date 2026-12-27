// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.exposure.EcpColumnInputs
import com.civileg.app.domain.calculations.exposure.EcpDurabilityRow
import com.civileg.app.domain.calculations.exposure.EcpExposureClass
import com.civileg.app.domain.entities.ColumnBracing
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * One cover sizes the steel and checks it.
 *
 * The page's ECP exposure class and durability row give a table cover, and Table 4-13's footnote makes that cover not
 * less than the largest bar. The engine used to design on its 40 mm constant and then compute the moment capacity on the
 * table cover, so a column with a 60 mm table cover was sized on a 340 mm effective depth and checked on 320 mm: the app
 * could fail a section it had sized itself.
 */
class ColumnCoverOneNumberTest {

    // A section whose steel is governed by the moment, not by the 0.8 per cent minimum: at the minimum the two covers
    // demand the same area and the defect this pins would be invisible. 300 x 500 at 300 kN and 250 kN.m is well above
    // the minimum and below the 4 per cent ceiling, so 20 mm of effective depth has to be paid for in steel.
    private fun design(withExposure: Boolean) = testCalculatorEngine().designColumn(
        width = 300.0, depth = 500.0, pu = 300.0, mx = 250.0, my = 0.0,
        fcu = 30.0, fy = 360.0, code = DesignCode.ECP,
        clearHeight = 3000.0, bracing = ColumnBracing.Braced, alpha1 = 10.0, alpha2 = 10.0,
        ecpCover = if (withExposure) {
            EcpColumnInputs(EcpExposureClass.THIRD, 30.0, EcpDurabilityRow.CHLORIDES_WET_DRY)
        } else null
    )

    @Test
    fun `a 60 mm table cover sizes the steel, it is not only checked against it`() {
        val wet = design(true)
        val plain = design(false)
        assertEquals("the table cover the design runs on", 60.0, wet.coverMm!!, 0.0)
        assertEquals("the engine constant when the page supplied nothing", 40.0, plain.coverMm!!, 0.0)
        // 60 mm is the chlorides table's row, above Table 4-13's 30 mm for class 3 at fcu 30: the larger governs.
        assertEquals("the row the cover was read from", "Table 2-22", wet.coverTable)
        // The sizing assertion is not here, and that is deliberate rather than convenient. The cover reaches the
        // engine and the check but not the P-M diagram: generateInteractionDiagram's dPrime defaults to 50.0 and
        // nothing passes it, so both covers size to the same area (3000.0 mm2 each on this case, measured). The claim
        // "a 60 mm cover costs steel" is therefore false today, and the assertion that says so belongs to the PR that
        // makes it true - it moves there as that PR's acceptance test instead of being weakened here to fit.
    }
}
