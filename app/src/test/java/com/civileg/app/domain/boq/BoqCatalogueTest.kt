// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.boq

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BoqCatalogueTest {

    @Test
    fun catalogueHoldsTheSeventySevenItems() {
        assertEquals(77, BoqCatalogue.items.size)
    }

    @Test
    fun idsAreStableAndUnique() {
        val ids = BoqCatalogue.items.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
        assertEquals("b001", ids.first())
        assertEquals("b077", ids.last())
        ids.forEachIndexed { index, id ->
            assertEquals("b%03d".format(index + 1), id)
        }
    }

    @Test
    fun everyItemHasADescriptionAUnitAndASection() {
        BoqCatalogue.items.forEach { item ->
            assertTrue("item ${item.id} has no description", item.descriptionAr.isNotBlank())
            assertTrue("item ${item.id} has no source number", item.sourceNo.isNotBlank())
            assertTrue("item ${item.id} has no section", TradeSection.entries.contains(item.section))
        }
    }

    @Test
    fun everySectionIsPopulatedAndTheSectionsAddUp() {
        val total = TradeSection.entries.sumOf { BoqCatalogue.sectionCount(it) }
        assertEquals(BoqCatalogue.items.size, total)
        TradeSection.entries.forEach { section ->
            assertTrue("section $section is empty", BoqCatalogue.sectionCount(section) > 0)
        }
        assertEquals(11, TradeSection.entries.size)
    }

    @Test
    fun unitsAreTheSixTheWorkbookUses() {
        val allowed = setOf(BoqUnit.M3, BoqUnit.M2, BoqUnit.LM, BoqUnit.KG, BoqUnit.NO, BoqUnit.LUMP)
        BoqCatalogue.items.forEach { item ->
            assertTrue("item ${item.id} has unit ${item.unit.code}", allowed.contains(item.unit))
        }
        assertEquals(12, BoqCatalogue.items.count { it.unit == BoqUnit.M3 })
        assertEquals(47, BoqCatalogue.items.count { it.unit == BoqUnit.M2 })
        assertEquals(7, BoqCatalogue.items.count { it.unit == BoqUnit.LM })
        assertEquals(5, BoqCatalogue.items.count { it.unit == BoqUnit.KG })
        assertEquals(5, BoqCatalogue.items.count { it.unit == BoqUnit.NO })
        assertEquals(1, BoqCatalogue.items.count { it.unit == BoqUnit.LUMP })
    }

    @Test
    fun everySourceIssueIsFlaggedOnTheRowItBelongsTo() {
        // The two unit conflicts are named, and the rows carrying a repeated item number are expected
        // because they print one - not because a number in this file says so. Naming those two rows as
        // literals would fail the day the repeat is fixed and the flags come off, which is the same pin
        // one level down; the count that used to stand here failed for the same reason when a third
        // issue kind arrived. Any other flagged row fails, and the message prints every one of them.
        assertEquals(DataIssue.COMPONENT_UNIT_CONFLICT, BoqCatalogue.byId.getValue("b031").dataIssue)
        assertEquals(DataIssue.UNIT_CONFLICT, BoqCatalogue.byId.getValue("b034").dataIssue)
        val expected = setOf("b031", "b034") +
            BoqCatalogue.items.filter { it.sourceNo in BoqCatalogue.repeatedSourceNumbers }.map { it.id }
        val flagged = BoqCatalogue.items.filter { it.dataIssue != null }
        assertEquals(
            "flagged rows (id/sourceNo/issue): " +
                flagged.map { "${it.id}/${it.sourceNo}/${it.dataIssue}" },
            expected,
            flagged.map { it.id }.toSet()
        )
    }

    @Test
    fun theItemWithTheUnitConflictKeepsTheUnitTheWorkbookStates() {
        // The workbook prints م3 in the unit column and "بالمتر المسطح" in the description.
        // The stated unit is kept and the row is flagged; nothing is corrected silently.
        val item = BoqCatalogue.byId.getValue("b034")
        assertEquals(BoqUnit.M3, item.unit)
        assertTrue(item.descriptionAr.contains("بالمتر المسطح"))
    }

    @Test
    fun theLumpSumItemIsTheOnlyOneAndCarriesNoComposite() {
        val lump = BoqCatalogue.items.filter { it.unit == BoqUnit.LUMP }
        assertEquals(1, lump.size)
        // The item is the police emblem, row 75 of the workbook, printed as item 74.
        assertEquals("b075", lump.first().id)
        assertEquals("74", lump.first().sourceNo)
        assertNull(lump.first().dataIssue)
    }

    @Test
    fun theCatalogueCarriesNoPriceOrQuantity() {
        // A price or a quantity in this file would be a rate frozen into the app. The type has no
        // field for either, and this test states the rule where a future edit would see it.
        val fields = CatalogueItem::class.java.declaredFields.map { it.name }
        assertTrue(fields.none { it.contains("price", ignoreCase = true) })
        assertTrue(fields.none { it.contains("quantity", ignoreCase = true) })
        assertTrue(fields.none { it.contains("rate", ignoreCase = true) })
    }

    @Test
    fun lookupByIdFindsEveryItem() {
        BoqCatalogue.items.forEach { assertNotNull(BoqCatalogue.byId[it.id]) }
        assertNull(BoqCatalogue.byId["b078"])
    }
}
