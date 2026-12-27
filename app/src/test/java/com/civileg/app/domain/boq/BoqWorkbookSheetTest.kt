// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.boq

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The BOQ workbook read sheet by sheet: the trade sheets first, then one sheet per item, with each
 * item's own price analysis beneath it.
 *
 * The layout here is the recorded layout of `CIVIL BOQ with Items Breakdown.xlsx` — its sheet names,
 * its heading row (`م | بيان الأعمال | الوحدة | الكميه | الفئه | الإجمالى`), the heading printed at
 * row 5 on some item sheets, the price analysis whose numbering restarts at 1 under every item, and
 * the numbers the workbook prints twice. The workbook itself is the user's and is not in this
 * repository; what is tested is the reader against that structure.
 */
class BoqWorkbookSheetTest {

    private val headings = listOf<Any?>("م", "بيان الأعمال", "الوحدة", "الكميه", "الفئه", "الإجمالى")

    private fun tradeSheet(header: List<Any?> = headings): List<List<Any?>> = listOf(
        header,
        listOf<Any?>(1, "بالمتر المكعب حفر في ارض الموقع في جميع انواع التربة", "م3", 4145, 260, 1077700),
        listOf<Any?>(null, "أعمال مساحية", "م3", 1, 0.5, 0.5),
        listOf<Any?>(1, "تنظيف السطح جيدا", "م3", 1, 0.5, 0.5),
        listOf<Any?>(2, "بالمتر المكعب ردم برمال نظيفة مورده من خارج الموقع", "م3", 100, 50, 5000)
    )

    private fun itemSheetWithHeaderAtRow5(): List<List<Any?>> = listOf(
        emptyList(),
        emptyList(),
        emptyList(),
        emptyList(),
        headings,
        listOf<Any?>(62, "بالمتر المسطح توريد وتركيب شبابيك من الألومنيوم", "م2", 1, 0, 0),
        listOf<Any?>(null, "اولا : المواد"),
        listOf<Any?>(null, "الومنيوم لزوم قطاعات الشباك الجامبو", "م2", 1, 1500, 1500)
    )

    private fun hisWorkbook(): ByteArray = XlsxTestFile.writeSheets(
        listOf(
            "حفر وخرسانات " to tradeSheet(),
            "العزل" to listOf(
                listOf<Any?>("بند", "بيان الأعمال", "الوحدة", "الكمية", "الفئة", "الاجمالى"),
                listOf<Any?>(null, "أعمال الطبقه العازله"),
                listOf<Any?>(21, "بالمتر المسطح توريد وعمل بيتومين علي البارد", "م2", 3500, 148, 518000),
                listOf<Any?>(null, "تحليل السعر للبند"),
                listOf<Any?>(1, "تنظيف السطح جيدا و أزالة جميع الأتربة", "م2", "ج.م", 7),
                listOf<Any?>(2, "نفل", "م2", "ج.م", 7),
                listOf<Any?>(22, "بالمتر المسطح توريد و عمل طبقة عازلة للرطوبة", "م2", 1185, 340, 402900)
            ),
            "بند 49 - اسقف معلقة بلاطات جبسي" to listOf(
                headings,
                listOf<Any?>(49, "بالمتر المسطح :توريد وتركيب أسقف معلقة من البلاطات الجبسية", "م2", 1, 0, 0),
                listOf<Any?>(null, "اولا : المواد"),
                listOf<Any?>(null, "توريد بلاطات جبسية ( 60×60 )", "م2", 1, 170, 170)
            ),
            "بند 53جبسيه ماصه للصوت" to listOf(
                headings,
                listOf<Any?>(53, "بالمتر المسطح توريد وتركيب اسقف معلقة من ترابيع ماصة للصوت", "م2", 1, 0, 0)
            ),
            " 53-هاندريل" to listOf(
                headings,
                listOf<Any?>(53, "بالمتر الطولى توريد وتركيب هندريل من مواسير استنلس", "م.ط", 1, 0, 0)
            ),
            "62- شبابيك الالومنيوم" to itemSheetWithHeaderAtRow5(),
            "Sheet1" to listOf(emptyList())
        )
    )

    @Test
    fun hisWorkbookIsReadSheetBySheetWithItsOwnLineIdsAndOrder() {
        val parsed = BoqWorkbookSheet.parse(hisWorkbook())
        assertTrue((parsed as? WorkbookMapResult.Failure)?.reason.orEmpty(), parsed is WorkbookMapResult.Success)
        val map = (parsed as WorkbookMapResult.Success).map
        val report = (parsed as WorkbookMapResult.Success).report

        assertEquals(MapSource.IMPORTED, map.source)
        // The blank sheet is not a sheet of this workbook: it is named and skipped, not refused.
        assertEquals(6, map.sheets.size)
        assertEquals(
            listOf("حفر وخرسانات", "العزل", "بند 49 - اسقف معلقة بلاطات جبسي", "بند 53جبسيه ماصه للصوت", "53-هاندريل", "62- شبابيك الالومنيوم"),
            map.sheets.map { it.nameAr }
        )
        assertEquals((1..6).toList(), map.sheets.map { it.order })
        assertTrue(report.warnings.any { it.contains("Sheet1") && it.contains("not read") })

        val earthwork = map.sheets.first()
        assertEquals(2, earthwork.lines.size)
        assertEquals(listOf("1", "2"), earthwork.lines.map { it.sourceNo })
        assertEquals(listOf(1, 2), earthwork.lines.map { it.order })
        assertEquals(BoqUnit.M3.code, earthwork.lines.first().unit.code)
        assertTrue(earthwork.lines.first().description.startsWith("بالمتر المكعب حفر"))
        assertEquals("1-1", earthwork.lines.first().lineId)
        assertEquals("1-2", earthwork.lines[1].lineId)

        // The price analysis under each item restarts at 1 and is not a line; the reader says how
        // many rows that was, so the reading can be checked against the file.
        assertTrue(report.warnings.any { it.contains("price analysis") })

        val insulation = map.sheets[1]
        assertEquals(listOf("21", "22"), insulation.lines.map { it.sourceNo })
        assertEquals(2, insulation.lines.size)
    }

    @Test
    fun theNumberPrintedTwiceStaysTwoLinesAndEachFindsItsOwnItem() {
        val map = (BoqWorkbookSheet.parse(hisWorkbook()) as WorkbookMapResult.Success).map
        val handrail = map.lines.single { it.lineId == "5-53" }
        val ceiling = map.lines.single { it.lineId == "4-53" }

        assertEquals("53", handrail.sourceNo)
        assertEquals("53", ceiling.sourceNo)
        assertEquals(BoqUnit.LM.code, handrail.unit.code)
        assertEquals(BoqUnit.M2.code, ceiling.unit.code)
        // 53 is printed by two catalogue items; the unit the workbook prints separates them.
        assertEquals("b054", handrail.catalogueKey)
        assertEquals("b052", ceiling.catalogueKey)
        assertEquals(map.lines.size, map.lines.map { it.lineId }.distinct().size)
    }

    @Test
    fun anItemRowOnASheetWhoseHeadingIsLowIsStillALine() {
        val map = (BoqWorkbookSheet.parse(hisWorkbook()) as WorkbookMapResult.Success).map
        val aluminium = map.sheets.last()
        assertEquals(1, aluminium.lines.size)
        assertEquals("62", aluminium.lines.single().sourceNo)
        assertEquals(BoqUnit.M2.code, aluminium.lines.single().unit.code)
        assertNotNull(aluminium.lines.single().catalogueKey)
    }

    @Test
    fun anItemWhoseUnitCellIsBlankIsKeptAndMarkedRatherThanGivenAUnit() {
        val file = XlsxTestFile.writeSheets(
            listOf(
                "الرخام" to listOf(
                    headings,
                    listOf<Any?>(40, "بالمتر المسطح توريد و تركيب أرضيات من الجرانيت", null, 1, 0, 0),
                    listOf<Any?>(41, "بالمتر المسطح توريد و تركيب رخام", "م2", 1, 0, 0)
                )
            )
        )
        val parsed = BoqWorkbookSheet.parse(file) as WorkbookMapResult.Success
        val lines = parsed.map.lines
        assertTrue(lines.first().unitIsBlank)
        assertTrue(parsed.report.warnings.any { it.contains("item 40 prints no unit") })
        // The line whose unit the workbook does print is not marked.
        assertTrue(!lines[1].unitIsBlank)
    }

    @Test
    fun anItemNumberTheCatalogueDoesNotHoldIsUnmatchedAndNamed() {
        val file = XlsxTestFile.writeSheets(
            listOf(
                "74- اعمال شعار الشرطة" to listOf(
                    headings,
                    listOf<Any?>(77, "بالعدد توريد وتركيب شعار الشرطة", "عدد", 1, 0, 0)
                )
            )
        )
        val parsed = BoqWorkbookSheet.parse(file) as WorkbookMapResult.Success
        assertNull(parsed.map.lines.single().catalogueKey)
        assertTrue(parsed.report.warnings.any { it.contains("item 77") && it.contains("no catalogue item prints this number") })
    }

    @Test
    fun aNumberedRowThatDoesNotAdvanceTheItemIsPartOfTheAnalysis() {
        val file = XlsxTestFile.writeSheets(
            listOf(
                "الدهانات" to listOf(
                    headings,
                    listOf<Any?>(29, "بالمتر المسطح توريد وعمل دهانات بلاستيك", "م2", 1, 0, 0),
                    listOf<Any?>(1, "مواد الدهان", "م2", 1, 10, 10),
                    listOf<Any?>(2, "مصنعية", "م2", 1, 20, 20),
                    listOf<Any?>(3, "أمن صناعي", "م2", 1, 5, 5),
                    listOf<Any?>(30, "بالمتر المسطح توريد وعمل دهانات زيتية", "م2", 1, 0, 0)
                )
            )
        )
        val parsed = BoqWorkbookSheet.parse(file) as WorkbookMapResult.Success
        assertEquals(listOf("29", "30"), parsed.map.lines.map { it.sourceNo })
        assertEquals(2, parsed.map.lines.size)
    }

    @Test
    fun theMapItProducesIsOneTheMapImportWouldAccept() {
        val map = (BoqWorkbookSheet.parse(hisWorkbook()) as WorkbookMapResult.Success).map
        // The rules the map import enforces: a line id used once, a name on every sheet, a line
        // that points only at an item the catalogue holds.
        assertEquals(map.lines.size, map.lines.map { it.lineId }.distinct().size)
        for (sheet in map.sheets) {
            assertTrue(sheet.nameAr.isNotBlank() && sheet.nameEn.isNotBlank())
            assertEquals((1..sheet.lines.size).toList(), sheet.lines.map { it.order })
        }
        for (line in map.lines) {
            line.catalogueKey?.let { assertNotNull(BoqCatalogue.byId[it]) }
        }
    }
}
