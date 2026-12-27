// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.column

import com.civileg.app.domain.calculations.ColumnPlacement
import com.civileg.app.domain.calculations.ColumnPosition
import com.civileg.app.domain.calculations.aci.ACIAdvancedColumn
import com.civileg.app.domain.calculations.sbc.SBCAdvancedColumn
import com.civileg.app.domain.entities.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The confined zone a seismic column needs has to be on the result the page and the drawing read, not only in the
 * engine's notes. Hand figures on the column SeismicColumnPin measures, 300 x 300 with a clear height of 2400 mm:
 *  - lo = max(300, 2400/6 = 400, 450) = 450 mm
 *  - spacing in the zone = min(300/4 = 75, 6 x bar, so) = 75 mm
 *  - ties in the zone = ceil(450 / 75) = 6
 *  - spacing beyond lo = min(6 x bar, 150) mm
 * ACI's and SBC's clauses print the same three terms; each number is read from its own page, and the test would fail
 * if either path fell back to ECP's rule (lo 500, spacing 128).
 *
 * The advanced design selects its own bar and this entry point takes neither a bar nor the live page's pin, so the one
 * term that moves with the bar - the spacing beyond lo - is checked against the bar the result reports: Dia 14 for SBC
 * and Dia 22 for ACI on this column. The other three do not move with it.
 */
class AdvancedColumnConfinementZoneTest {

    private val endConditions = ColumnEndConditions(EndCondition.FIXED, EndCondition.FIXED)
    private val columnType = ColumnType.Rectangular(300.0, 300.0)

    private fun aci(seismic: Boolean) = ACIAdvancedColumn().designAdvancedColumn(
        columnPlacement = ColumnPlacement(ColumnPosition.INTERIOR),
        columnType = columnType, fcu = 30.0, fy = 420.0,
        axialLoad = 500.0, momentX = 40.0, momentY = 40.0,
        unsupportedLength = 2.4, endConditions = endConditions,
        connectedSlab = ConnectedSlabType.SOLID, hasCap = false, inventory = null,
        loadCombination = LoadCombination.DEAD_LIVE, isSpiral = false, isSeismicZone = seismic
    )

    private fun sbc(seismic: Boolean) = SBCAdvancedColumn().designAdvancedColumn(
        columnPlacement = ColumnPlacement(ColumnPosition.INTERIOR),
        columnType = columnType, fcu = 30.0, fy = 420.0,
        axialLoad = 500.0, momentX = 40.0, momentY = 40.0,
        unsupportedLength = 2.4, endConditions = endConditions,
        connectedSlab = ConnectedSlabType.SOLID, hasCap = false, inventory = null,
        loadCombination = LoadCombination.DEAD_LIVE, isSpiral = false, isSeismicZone = seismic
    )

    @Test
    fun `an ACI seismic column carries its zone on the result`() {
        val r = aci(true)
        val z = r.seismicConfinementZone
        assertNotNull("a special moment frame column must carry its zone", z)
        SeismicColumnPin.assertClauseZone(z, r.reinforcementResult.barDiameter, "ACI")
        assertEquals("ACI 318M 18.7.5.1, 18.7.5.3, 18.7.5.5", z!!.reference)
    }

    @Test
    fun `an SBC seismic column carries its zone on the result`() {
        val r = sbc(true)
        val z = r.seismicConfinementZone
        assertNotNull("an SBC seismic column must carry its zone", z)
        SeismicColumnPin.assertClauseZone(z, r.reinforcementResult.barDiameter, "SBC")
        assertEquals("SBC 304 18.7.5.1, 18.7.5.3, 18.7.5.5", z!!.reference)
    }

    @Test
    fun `a non-seismic column carries no zone, absent rather than zero`() {
        assertNull("ACI, no seismic case", aci(false).seismicConfinementZone)
        assertNull("SBC, no seismic case", sbc(false).seismicConfinementZone)
    }
}
