package com.civileg.app.utils.exporters

import com.civileg.app.utils.exporters.ProfessionalEnglishPdfReporter.InventoryKeys
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * The inventory reading is all-or-nothing, and that rule is tested here rather than through a built PDF.
 *
 * The throw is the whole reason the block exists: a sheet carrying two of the three figures reads as though the third
 * were zero, so a partial reading must never reach paper. A guard that can only be reached by building a document is a
 * guard nothing exercises - which is what this file fixes - and it needs no fonts, no writer and no device.
 *
 * The no-keys case is the other half: most reports carry no inventory at all, and that has to add nothing rather than
 * an empty section, because an empty heading on a sheet that leaves the office is a question a reader has to ask.
 */
class InventoryReadingGuardTest {

    private fun complete(bars: String = "12", weight: String = "0.35", waste: String = "5") = mapOf(
        InventoryKeys.ADDITIONAL_BARS to bars,
        InventoryKeys.ADDITIONAL_WEIGHT to weight,
        InventoryKeys.WASTE_PERCENT to waste
    )

    @Test
    fun `no inventory keys print nothing`() {
        assertTrue("an empty map is no inventory entered, so nothing prints", ProfessionalEnglishPdfReporter.inventoryRows(emptyMap()).isEmpty())
    }

    @Test
    fun `unrelated results print nothing`() {
        val results = mapOf("design.fcu" to "30", "design.fy" to "360", "beam.span" to "5.0")
        assertTrue("a report with no inventory keys must not grow a section", ProfessionalEnglishPdfReporter.inventoryRows(results).isEmpty())
    }

    @Test
    fun `two of the three figures throws and names the one that is missing`() {
        val partial = complete() - InventoryKeys.WASTE_PERCENT
        try {
            ProfessionalEnglishPdfReporter.inventoryRows(partial)
            fail("a partial reading must throw rather than print")
        } catch (e: IllegalStateException) {
            val message = e.message ?: ""
            assertTrue("the message must say how many it got: $message", message.contains("2 of 3"))
            assertTrue("the message must name the missing key: $message", message.contains(InventoryKeys.WASTE_PERCENT))
            assertTrue("the message must not claim a report was written: $message", message.contains("No report is written"))
        }
    }

    @Test
    fun `one of the three figures throws too, so the guard is not only for two`() {
        val partial = mapOf(InventoryKeys.ADDITIONAL_BARS to "12")
        try {
            ProfessionalEnglishPdfReporter.inventoryRows(partial)
            fail("one figure of three must throw")
        } catch (e: IllegalStateException) {
            val message = e.message ?: ""
            assertTrue("the message must say 1 of 3: $message", message.contains("1 of 3"))
            assertTrue("both missing keys must be named: $message", message.contains(InventoryKeys.ADDITIONAL_WEIGHT))
            assertTrue("both missing keys must be named: $message", message.contains(InventoryKeys.WASTE_PERCENT))
        }
    }

    @Test
    fun `all three figures print three rows and no cost row when no price was given`() {
        val rows = ProfessionalEnglishPdfReporter.inventoryRows(complete())
        assertEquals("three figures, three rows", 3, rows.size)
        assertEquals("the bars row carries the value it was given", "12", rows.first { it.first == "Additional bars needed" }.second)
        assertTrue("no price was given, so no cost row", rows.none { it.first == "Additional cost" })
    }

    @Test
    fun `a price adds the cost row as a fourth`() {
        val rows = ProfessionalEnglishPdfReporter.inventoryRows(complete() + (InventoryKeys.ADDITIONAL_COST to "14500"))
        assertEquals("three figures and a price, four rows", 4, rows.size)
        assertEquals("the cost row carries the value it was given", "14500", rows.first { it.first == "Additional cost" }.second)
    }
}
