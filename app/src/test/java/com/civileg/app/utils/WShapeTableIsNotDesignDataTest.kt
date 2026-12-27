// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The W block is read from the AISC Shapes Database, 16th edition, and these cases are the record of that source.
 *
 * The block it replaced described sections that do not exist - W21x57 was 181 mm wide with an 8.4 mm flange and an Ix
 * of 559 cm4, against 166.6 mm, 16.5 mm and 48699 in the database - so the values here are pinned against the database
 * itself rather than against whatever the table happens to hold. A change to any of them has to be a change read out of
 * the database, which is what the numbers being in a test is for.
 */
class WShapeTableIsNotDesignDataTest {

    private fun row(name: String) = SteelTables.getSectionByName(name)!!

    @Test
    fun `the block holds the AISC database values for three sections read out of it`() {
        val w21 = row("W21×57")
        assertEquals(536.0, w21.depth, 0.05)
        assertEquals(166.6, w21.width, 0.05)
        assertEquals(10.3, w21.tw, 0.05)
        assertEquals(16.5, w21.tf, 0.05)
        assertEquals(107.7, w21.area, 0.05)
        assertEquals(48699.0, w21.iy, 0.5)
        assertEquals(1819.0, w21.Sx, 0.5)
        assertEquals(2113.9, w21.Zx, 0.5)

        val w14 = row("W14×74")
        assertEquals(361.0, w14.depth, 0.05)
        assertEquals(256.5, w14.width, 0.05)
        assertEquals(33090.4, w14.iy, 0.5)
        assertEquals(2064.8, w14.Zx, 0.5)

        val w8 = row("W8×10")
        assertEquals(200.0, w8.depth, 0.05)
        assertEquals(100.1, w8.width, 0.05)
        assertEquals(1282.0, w8.iy, 0.5)
        assertEquals(145.4, w8.Zx, 0.5)
    }

    @Test
    fun `every W row is design data and the catalogue offers it`() {
        assertEquals(31, SteelTables.wShapeSections.size)
        val catalogue = SteelTables.getAllSections().map { SteelTables.normalizeName(it.name) }.toSet()
        for (section in SteelTables.wShapeSections) {
            assertTrue(section.name, catalogue.contains(SteelTables.normalizeName(section.name)))
        }
        assertNotNull(SteelTables.getSectionByDepth(536.0, "W"))
    }

    @Test
    fun `a W name resolves whichever way it is written`() {
        val canonical = row("W21×57")
        assertSame(canonical, row("W21x57"))
        assertSame(canonical, row("W 21x57"))
        assertSame(canonical, row("w21×57"))
    }
}
