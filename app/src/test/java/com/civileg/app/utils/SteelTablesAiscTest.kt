package com.civileg.app.utils

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The W rows are the AISC shapes, in the table's own units.
 *
 * The table stores cm³ for the section moduli and cm⁴ for the inertias, so an AISC value in in³ is multiplied by
 * 16.387064 and one in in⁴ by 41.62314. Two rows are pinned against published AISC records read independently of
 * the database the rows were generated from, so a wrong unit in the generator cannot pass both.
 */
class SteelTablesAiscTest {

    private fun section(name: String) = SteelTables.getSectionByName(name)!!

    @Test
    fun `W21x57 is the AISC shape`() {
        val s = section("W21×57")
        assertEquals(535.9, s.depth, 0.1)      // 21.1 in
        assertEquals(166.6, s.width, 0.1)      // 6.56 in
        assertEquals(10.3, s.tw, 0.1)          // 0.405 in
        assertEquals(16.5, s.tf, 0.1)          // 0.65 in
        assertEquals(107.7, s.area, 0.1)       // 16.7 in²
        assertEquals(84.8, s.weight, 0.1)      // 57 lb/ft
        assertEquals(1819.0, s.Sx, 1.0)        // 111 in³
        assertEquals(2114.0, s.Zx, 1.0)        // 129 in³
        assertEquals(153.2, s.Sy_aisc, 1.0)    // 9.35 in³
        assertEquals(242.5, s.Zy, 1.0)         // 14.8 in³
    }

    @Test
    fun `W14x74 is the AISC shape`() {
        val s = section("W14×74")
        assertEquals(360.7, s.depth, 0.1)      // 14.2 in
        assertEquals(256.5, s.width, 0.1)      // 10.1 in
        assertEquals(11.4, s.tw, 0.1)          // 0.45 in
        assertEquals(19.9, s.tf, 0.1)          // 0.785 in
        assertEquals(140.6, s.area, 0.1)       // 21.8 in²
        assertEquals(110.1, s.weight, 0.1)     // 74 lb/ft
        assertEquals(1835.4, s.Sx, 1.0)        // 112 in³
        assertEquals(2065.0, s.Zx, 1.0)        // 126 in³
    }

    @Test
    fun `every W row carries a plastic modulus a design can use`() {
        val w = SteelTables.wShapeSections
        assertEquals("the AISC W list the app carries", 31, w.size)
        w.forEach { s ->
            assertEquals("${s.name} Zx", true, s.Zx > 100.0)   // cm³: no W shape is under 100
            assertEquals("${s.name} Zy", true, s.Zy > 0.0)
            assertEquals("${s.name} area", true, s.area > 5.0)
        }
    }
}
