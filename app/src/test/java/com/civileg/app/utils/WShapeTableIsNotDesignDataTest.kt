package com.civileg.app.utils

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The W block describes sections that do not exist, so nothing may design on it.
 *
 * Read against the AISC Shapes Database 16th edition: W21x57 is 165 mm wide with a 16.5 mm flange and a 9.65 mm web,
 * and the row in SteelTables is 181 / 8.4 / 6.4 with an Ix of 559 cm4 against 48699. W14x74 and W8x10 fail
 * differently again, so the block cannot be repaired by a factor. These cases hold the refusal in place until every
 * row is replaced from a sourced table.
 */
class WShapeTableIsNotDesignDataTest {

    @Test
    fun `every W row is recorded and none of them is design data`() {
        assertTrue("the block is kept so the defect stays on the record", SteelTables.wShapeSections.isNotEmpty())
        for (section in SteelTables.wShapeSections) {
            assertFalse(section.name, SteelTables.isDesignData(section.name))
        }
        assertTrue("an IPE is still design data", SteelTables.isDesignData("IPE 300"))
    }

    @Test
    fun `a W name resolves to no section at all`() {
        assertNull(SteelTables.getSectionByName("W21×57"))
        assertNull(SteelTables.getSectionByName("W14×74"))
        assertNotNull("the refusal is for the W block only", SteelTables.getSectionByName("IPE 300"))
    }

    @Test
    fun `the catalogue does not offer a W section and a depth search finds none`() {
        assertTrue(SteelTables.getAllSections().none { it.name.startsWith("W") })
        assertNull(SteelTables.getSectionByDepth(530.0, "W"))
    }
}
