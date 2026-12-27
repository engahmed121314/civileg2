// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.exposure.EcpColumnInputs
import com.civileg.app.domain.calculations.exposure.EcpDurabilityRow
import com.civileg.app.domain.calculations.exposure.EcpExposureClass
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A strap footing reads its cover the way a single footing does: from Table 4-13 and the clause 2-4-3-2-7 floor of
 * Tables 2-21 to 2-23, through the same function, with the governing table named on the record and on both pads.
 *
 * It fell back to FootingCover's 50 mm app rule before, a number read from no table, and the page's own cover field
 * was collected and then dropped before it reached the engine.
 */
class EcpStrapFootingCoverTest {

    private val engine = CalculatorEngine(io.mockk.mockk(relaxed = true))

    private fun strap(coverMm: Double? = null, ecpCover: EcpColumnInputs? = null) = engine.calculateStrapFooting(
        col1Load = 800.0, col2Load = 1200.0, distance = 5000.0,
        col1W = 400.0, col1D = 400.0, col2W = 400.0, col2D = 400.0,
        soil = 200.0, fcu = 30.0, fy = 420.0, code = DesignCode.ECP, preferredDiameter = 16,
        coverMm = coverMm, ecpCover = ecpCover
    )

    private val humid = EcpColumnInputs(EcpExposureClass.THIRD, 30.0, EcpDurabilityRow.CARBONATION_HUMID)

    @Test
    fun theClassAndTheRowNameTheTableThatGoverned() {
        // Class 3 at fcu 30 is 30 mm in Table 4-13; the continuously humid row of Table 2-21 is 35 mm, so the row governs.
        val r = strap(ecpCover = humid)
        assertEquals(35.0, r.coverMm, 0.0)
        assertEquals("Table 2-21", r.coverTable)
        assertTrue("the row is named: ${r.coverRow}", r.coverRow!!.contains("35"))
        // Both pads carry the same cover and the same basis, because they are one design at one cover.
        assertEquals(35.0, r.footing1.coverMm, 0.0)
        assertEquals("Table 2-21", r.footing1.coverTable)
        assertEquals(35.0, r.footing2.coverMm, 0.0)
        assertEquals("Table 2-21", r.footing2.coverTable)
    }

    @Test
    fun theCoverThePageCollectsIsTheCoverTheDesignUses() {
        // The page's cover field used to be required and then dropped: the design ran on the app's 50 mm while the
        // field said something else. It is now the design's cover and is printed as the user's own input.
        val r = strap(coverMm = 60.0)
        assertEquals(60.0, r.coverMm, 0.0)
        assertEquals(60.0, r.footing1.coverMm, 0.0)
        assertNull("no table gave this cover, so none is named", r.coverTable)
        assertTrue("and the row says where it came from: ${r.coverRow}", r.coverRow!!.contains("entered"))
    }

    @Test
    fun noCoverInputIsRefusedRatherThanFifty() {
        val e = assertThrows(IllegalArgumentException::class.java) { strap() }
        assertTrue("names the exposure class: ${e.message}", e.message!!.contains("exposure class"))
        assertTrue("and the environment row: ${e.message}", e.message!!.contains("environment row"))
    }

    @Test
    fun theOtherCodesKeepTheirClauseDefault() {
        // SBC 304-CR-18 and ACI 318 print a cast-against-ground cover, so a strap with none typed still runs on it.
        val sbc = engine.calculateStrapFooting(
            col1Load = 800.0, col2Load = 1200.0, distance = 5000.0,
            col1W = 400.0, col1D = 400.0, col2W = 400.0, col2D = 400.0,
            soil = 200.0, fcu = 30.0, fy = 420.0, code = DesignCode.SBC, preferredDiameter = 16
        )
        assertEquals(75.0, sbc.coverMm, 0.0)
        assertNull("no table produced it, and none is claimed", sbc.coverTable)
    }
}
