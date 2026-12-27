// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.boq

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The workbook map: the sheets are navigation and build-up, the line ids and their order are the
 * workbook's own, and the catalogue key rides beside them rather than replacing them.
 */
class BoqWorkbookMapTest {

    @Test
    fun theDerivedStructureCoversEveryItemOnceInWorkbookOrder() {
        val map = WorkbookMaps.derived()
        assertEquals(TradeSection.entries.size, map.sheets.size)
        assertEquals(BoqCatalogue.items.size, map.lines.size)
        // Every item appears exactly once, and no line is invented.
        assertEquals(BoqCatalogue.items.map { it.id }.toSet(), map.lines.mapNotNull { it.catalogueKey }.toSet())
        assertEquals(BoqCatalogue.items.map { it.sourceNo }.toSet(), map.lines.map { it.sourceNo }.toSet())
        assertEquals(map.lines.size, map.lines.map { it.lineId }.distinct().size)
        assertEquals(MapSource.DERIVED, map.source)
        // Inside each sheet the lines run in the workbook's printed item order.
        for (sheet in map.sheets) {
            val numbers = sheet.lines.map { it.sourceNo.trim().toInt() }
            assertEquals(numbers.sorted(), numbers)
            assertEquals((1..sheet.lines.size).toList(), sheet.lines.map { it.order })
        }
    }

    @Test
    fun theDerivedStructureFollowsTheTradeOrderOfTheWorkbook() {
        val map = WorkbookMaps.derived()
        assertEquals(
            listOf(
                TradeSection.EARTHWORK, TradeSection.CONCRETE, TradeSection.MASONRY, TradeSection.INSULATION,
                TradeSection.PLASTER, TradeSection.PAINT, TradeSection.CLADDING, TradeSection.CEILINGS,
                TradeSection.DOORS_WINDOWS, TradeSection.METALWORK, TradeSection.EXTERNAL
            ),
            map.sheets.map { section -> TradeSection.entries.first { it.labelAr == section.nameAr } }
        )
        assertEquals((1..map.sheets.size).toList(), map.sheets.map { it.order })
    }

    @Test
    fun anImportedMapKeepsItsOwnLineIdsAndOrder() {
        val json = """
            { "kind": "boq-workbook-map",
              "sheets": [
                { "sheet": "A", "nameAr": "حفر وخرسانة", "nameEn": "Earthwork and concrete",
                  "lines": [
                    { "line": "A-3", "no": "3", "description": "إحلال", "unit": "م3", "item": "b003" },
                    { "line": "A-1", "no": "1", "description": "حفر", "unit": "م3", "item": "b001" }
                  ] },
                { "sheet": "B", "nameAr": "محارة", "nameEn": "Plaster",
                  "lines": [ { "line": "B-1", "no": "34", "description": "محارة", "unit": "م2", "item": "b033" } ] }
              ] }
        """.trimIndent()
        val result = BoqWorkbookMapImport.parse(json)
        assertTrue(result is WorkbookMapResult.Success)
        val map = (result as WorkbookMapResult.Success).map
        assertEquals(MapSource.IMPORTED, map.source)
        assertEquals(listOf("A", "B"), map.sheets.map { it.sheetId })
        assertEquals(listOf("حفر وخرسانة", "محارة"), map.sheets.map { it.nameAr })
        assertEquals(listOf("A-3", "A-1", "B-1"), map.lines.map { it.lineId })
        assertEquals(listOf(1, 2), map.sheets[0].lines.map { it.order })
        assertEquals(listOf("b003", "b001", "b033"), map.lines.map { it.catalogueKey })
        assertEquals(listOf("3", "1", "34"), map.lines.map { it.sourceNo })
        assertEquals(BoqUnit.M3, map.line("A-3")!!.unit)
        assertEquals("A", map.sheetOfLine("A-1")!!.sheetId)
    }

    @Test
    fun twoWorkbookLinesMayCarryTheSameCatalogueItem() {
        val json = """
            { "kind": "boq-workbook-map",
              "sheets": [ { "sheet": "A", "nameAr": "خرسانات", "nameEn": "Concrete",
                "lines": [
                  { "line": "A-1", "description": "خرسانة مسلحة أساسات", "unit": "م3", "item": "b011" },
                  { "line": "A-2", "description": "خرسانة مسلحة هيكل", "unit": "م3", "item": "b011" }
                ] } ] }
        """.trimIndent()
        val map = (BoqWorkbookMapImport.parse(json) as WorkbookMapResult.Success).map
        assertEquals(2, map.linesForItem("b011").size)
        assertEquals(2, map.lines.size)
    }

    @Test
    fun aLineIdUsedTwiceIsRefused() {
        val json = """
            { "kind": "boq-workbook-map",
              "sheets": [ { "sheet": "A", "nameAr": "خرسانات", "nameEn": "Concrete",
                "lines": [
                  { "line": "A-1", "description": "أول", "unit": "م3", "item": "b011" },
                  { "line": "A-1", "description": "تاني", "unit": "م3", "item": "b011" }
                ] } ] }
        """.trimIndent()
        val result = BoqWorkbookMapImport.parse(json) as WorkbookMapResult.Success
        assertEquals(1, result.map.lines.size)
        assertEquals(1, result.report.rejected.size)
        assertTrue(result.report.rejected.single().reason.contains("used twice"))
    }

    @Test
    fun aLineWithNoCatalogueItemIsKeptAndWarnedAbout() {
        val json = """
            { "kind": "boq-workbook-map",
              "sheets": [ { "sheet": "A", "nameAr": "خرسانات", "nameEn": "Concrete",
                "lines": [ { "line": "A-1", "description": "بند جديد", "unit": "م3", "item": "b999" } ] } ] }
        """.trimIndent()
        val result = BoqWorkbookMapImport.parse(json) as WorkbookMapResult.Success
        val line = result.map.lines.single()
        assertNull(line.catalogueKey)
        assertEquals("بند جديد", line.description)
        assertTrue(result.report.warnings.single().contains("unmatched"))
    }

    @Test
    fun aLineWithNoUnitIsKeptAndMarkedBlank() {
        val json = """
            { "kind": "boq-workbook-map",
              "sheets": [ { "sheet": "A", "nameAr": "خرسانات", "nameEn": "Concrete",
                "lines": [ { "line": "A-1", "description": "بند", "item": "b011" } ] } ] }
        """.trimIndent()
        val result = BoqWorkbookMapImport.parse(json) as WorkbookMapResult.Success
        val line = result.map.lines.single()
        assertTrue(line.unitIsBlank)
        assertEquals("", line.unit.code)
        assertTrue(result.report.warnings.single().contains("no unit"))
    }

    @Test
    fun aFileThatIsNotAMapIsRefused() {
        assertTrue(BoqWorkbookMapImport.parse("{}") is WorkbookMapResult.Failure)
        assertTrue(BoqWorkbookMapImport.parse("not json") is WorkbookMapResult.Failure)
        val otherKind = """{ "kind": "price-table", "sheets": [] }"""
        assertTrue(BoqWorkbookMapImport.parse(otherKind) is WorkbookMapResult.Failure)
    }
}
