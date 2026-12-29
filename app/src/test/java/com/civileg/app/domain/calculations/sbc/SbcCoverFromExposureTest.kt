package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.calculations.ColumnPlacement
import com.civileg.app.domain.calculations.ColumnPosition
import com.civileg.app.domain.calculations.exposure.SurfaceExposure
import com.civileg.app.domain.entities.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * SBC 304 Table 20.6.1.3.1 gives a column its cover from the exposure and the bar size, and from nothing else.
 *
 * The seismic switch used to move it: 50 mm in a seismic zone, 40 mm otherwise, which is the app's choice and not the
 * table's row. The switch now declares the member and the cover is read from the exposure entered on the page. These
 * pins are what make that visible: the same column designed with the switch on and off must print the same cover row,
 * and each exposure row must give the number the table prints.
 *
 * The exposed row of the table splits by bar size - Dia 18 through Dia 50 gives 50 mm, Dia 16 and smaller gives 40 mm.
 * This engine takes the Dia 18 through Dia 50 value, because the bar is an output of the design and cannot pick the
 * sub-row before the design runs. That is stated in the cover row the design prints, so the reader sees which sub-row
 * was taken rather than a number with no row.
 */
class SbcCoverFromExposureTest {

    private fun design(
        exposure: SurfaceExposure = SurfaceExposure.INTERIOR,
        seismic: Boolean = false
    ) = SBCAdvancedColumn().designAdvancedColumn(
        columnType = ColumnType.Rectangular(300.0, 600.0), fcu = 30.0, fy = 400.0,
        axialLoad = 1200.0, momentX = 80.0, momentY = 40.0, unsupportedLength = 3.5,
        endConditions = ColumnEndConditions(EndCondition.FIXED, EndCondition.FIXED),
        connectedSlab = ConnectedSlabType.SOLID,
        hasCap = false, inventory = null, loadCombination = LoadCombination.DEAD_LIVE,
        columnPlacement = ColumnPlacement(ColumnPosition.INTERIOR),
        isSeismicZone = seismic,
        exposure = exposure
    )

    private fun coverRow(exposure: SurfaceExposure, seismic: Boolean = false): String =
        design(exposure, seismic).codeNotes.single { it.startsWith("SBC 304 Table 20.6.1.3.1:") }

    @Test
    fun `the seismic switch does not move the cover`() {
        val withSwitch = coverRow(SurfaceExposure.INTERIOR, seismic = true)
        val withoutSwitch = coverRow(SurfaceExposure.INTERIOR, seismic = false)
        assertEquals(withoutSwitch, withSwitch)
        assertTrue(withSwitch, withSwitch.contains("cover = 40 mm"))
    }

    @Test
    fun `each exposure row gives the number the table prints`() {
        assertTrue(coverRow(SurfaceExposure.INTERIOR), coverRow(SurfaceExposure.INTERIOR).contains("cover = 40 mm"))
        assertTrue(
            coverRow(SurfaceExposure.EXPOSED_TO_WEATHER),
            coverRow(SurfaceExposure.EXPOSED_TO_WEATHER).contains("cover = 50 mm")
        )
        assertTrue(
            coverRow(SurfaceExposure.CAST_AGAINST_GROUND),
            coverRow(SurfaceExposure.CAST_AGAINST_GROUND).contains("cover = 75 mm")
        )
    }

    @Test
    fun `the cover row names the table and the exposure it was read from`() {
        for (exposure in SurfaceExposure.entries) {
            val row = coverRow(exposure)
            assertTrue(row, row.contains("Table 20.6.1.3.1"))
            assertTrue(row, row.contains("exposure entered on the page (${exposure.labelEn})"))
            assertTrue(row, row.contains("no row keyed on seismicity"))
        }
    }
}
