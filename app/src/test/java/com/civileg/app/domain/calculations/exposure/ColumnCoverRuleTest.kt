// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.exposure

import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Table 20.6.1.3.1 as the SBC print gives it, member row "beams, columns, pedestals and tension ties":
 * cast against and permanently in contact with ground 75 mm; exposed to weather or in contact with ground 50 mm
 * for Dia 18 through Dia 50 and 40 mm for Dia 16 and smaller; not exposed 40 mm. The two refusals are the
 * print's own gaps: it has no severity classes at all, and its exposed row stops at Dia 16 and Dia 50.
 */
class ColumnCoverRuleTest {

    private fun cover(code: DesignCode, surface: SurfaceExposure, bar: Double, severity: EnvironmentSeverity? = null) =
        ColumnCoverRule.cover(code, Exposure(surface, severity), bar)

    @Test
    fun `an interior column takes the not-exposed column row`() {
        val r = cover(DesignCode.SBC, SurfaceExposure.INTERIOR, 20.0)
        assertTrue(r is CoverOutcome.Cover)
        r as CoverOutcome.Cover
        assertEquals(40.0, r.mm, 0.0)
        assertEquals("Table 20.6.1.3.1", r.governingTable)
        assertTrue(r.governingRow, r.governingRow.contains("not exposed") && r.governingRow.contains("columns"))
    }

    @Test
    fun `an exposed column with Dia 18 through Dia 50 takes 50 mm`() {
        val r = cover(DesignCode.SBC, SurfaceExposure.EXPOSED_TO_WEATHER, 20.0)
        r as CoverOutcome.Cover
        assertEquals(50.0, r.mm, 0.0)
        assertTrue(r.governingRow, r.governingRow.contains("Dia 18 through Dia 50"))
    }

    @Test
    fun `an exposed column with Dia 16 takes 40 mm`() {
        val r = cover(DesignCode.ACI, SurfaceExposure.EXPOSED_TO_WEATHER, 16.0)
        r as CoverOutcome.Cover
        assertEquals(40.0, r.mm, 0.0)
        assertTrue(r.governingRow, r.governingRow.contains("Dia 16"))
    }

    @Test
    fun `a column cast against ground takes the 75 mm row`() {
        val r = cover(DesignCode.SBC, SurfaceExposure.CAST_AGAINST_GROUND, 20.0)
        r as CoverOutcome.Cover
        assertEquals(75.0, r.mm, 0.0)
        assertTrue(r.governingRow, r.governingRow.contains("cast against"))
    }

    @Test
    fun `in contact with ground reads the same row as exposed to weather`() {
        val ground = cover(DesignCode.SBC, SurfaceExposure.IN_CONTACT_WITH_GROUND, 25.0) as CoverOutcome.Cover
        val weather = cover(DesignCode.SBC, SurfaceExposure.EXPOSED_TO_WEATHER, 25.0) as CoverOutcome.Cover
        assertEquals(weather.mm, ground.mm, 0.0)
        assertEquals(weather.governingRow, ground.governingRow)
    }

    @Test
    fun `no severity is not a missing row`() {
        val r = cover(DesignCode.SBC, SurfaceExposure.INTERIOR, 20.0, null)
        assertTrue(r is CoverOutcome.Cover)
    }

    @Test
    fun `a severity class stops on the severity axis, not on the exposure`() {
        val r = cover(DesignCode.SBC, SurfaceExposure.INTERIOR, 20.0, EnvironmentSeverity.SEVERE)
        assertTrue(r is CoverOutcome.Refused)
        r as CoverOutcome.Refused
        assertTrue(r.reasonEn, r.reasonEn.contains("severity axis"))
        assertTrue(r.reasonEn, r.reasonEn.contains("severe"))
    }

    @Test
    fun `a bar between Dia 16 and Dia 18 stops on the bar axis`() {
        val r = cover(DesignCode.SBC, SurfaceExposure.EXPOSED_TO_WEATHER, 17.0)
        assertTrue(r is CoverOutcome.Refused)
        assertTrue((r as CoverOutcome.Refused).reasonEn.contains("bar axis"))
    }

    @Test
    fun `a bar larger than Dia 50 stops on the bar axis in the exposed row`() {
        val r = cover(DesignCode.SBC, SurfaceExposure.EXPOSED_TO_WEATHER, 57.0)
        assertTrue(r is CoverOutcome.Refused)
        assertTrue((r as CoverOutcome.Refused).reasonEn.contains("bar axis"))
    }

    @Test
    fun `ECP refuses rather than guess a row nobody read`() {
        val r = cover(DesignCode.ECP, SurfaceExposure.INTERIOR, 20.0)
        assertTrue(r is CoverOutcome.Refused)
        assertTrue((r as CoverOutcome.Refused).reasonEn.contains("ECP"))
    }
}
