// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.boq

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The two readers feeding the page, end to end: a workbook read into the sheet's structure, a price
 * table read into rates, the rates put on the lines, and the page's own totals over the result.
 *
 * Both files are built here to the structure of the user's own files — the workbook's heading row and
 * its per-item sheets, the price table's three heading lines and its month columns — so the chain is
 * proved on every build. What this does not prove is a comparison against the original workbook
 * itself, which is the user's file and is not in this repository.
 */
class BoqXlsxImportProofTest {

    private val workbook: ByteArray = XlsxTestFile.writeSheets(
        listOf(
            "حفر وخرسانات " to listOf(
                listOf<Any?>("م", "بيان الأعمال", "الوحدة", "الكميه", "الفئه", "الإجمالى"),
                listOf<Any?>(1, "بالمتر المكعب حفر في ارض الموقع", "م3", 4145, 260, 1077700),
                listOf<Any?>(2, "بالمتر المكعب ردم برمال نظيفة", "م3", 100, 50, 5000),
                listOf<Any?>(3, "بالمتر المكعب توريد وعمل طبقة إحلال", null, 1, 0, 0),
                listOf<Any?>(99, "بالعدد بند لا يوجد له كتالوج", "عدد", 1, 0, 0)
            )
        )
    )

    private val priceFile: ByteArray = XlsxTestFile.writeSheets(
        listOf(
            "مصر" to listOf(
                listOf<Any?>("مصر — جمهورية مصر العربية ( الأسعار بالجنيه المصري )"),
                listOf<Any?>("صفحات 1-20 من الملف الأصلي (42 صفحة) — 793 بند"),
                listOf<Any?>("م", "البيان", "الوحدة", "سعر يونيو 2026", "سعر أكتوبر 2026", "سعر نوفمبر 2026"),
                listOf<Any?>(null, "الخامات الأساسية"),
                listOf<Any?>(1, "حفر ميكانيكى بجميع انواع التربة", "م3", 60, 61, 62.75),
                listOf<Any?>(2, "ردم وإحلال على طبقات", "م3", 70, 75, 79.48)
            ),
            "السعودية" to listOf(
                listOf<Any?>("السعودية — المملكة العربية السعودية ( الاسعار بالريال سعودي )"),
                listOf<Any?>("صفحات 21-34 من الملف الأصلي (42 صفحة) — 478 بند"),
                listOf<Any?>("م", "البيان", "الوحدة", "سعر يونيو 2026", "سعر أكتوبر 2026", "سعر نوفمبر 2026"),
                listOf<Any?>(3, "حفر - السعودية", "م3", 14, 15, 15.11)
            )
        )
    )

    private fun map(): WorkbookMap = when (val parsed = BoqWorkbookSheet.parse(workbook)) {
        is WorkbookMapResult.Success -> parsed.map
        is WorkbookMapResult.Failure -> throw AssertionError(parsed.reason)
    }

    private fun table(): PriceTable = when (val parsed = BoqPriceSheet.parse(priceFile, "price-table-2026-11-final.xlsx")) {
        is PriceImportResult.Success -> parsed.table
        is PriceImportResult.Failure -> throw AssertionError(parsed.reason)
    }

    @Test
    fun aWorkbookAndAPriceFileProduceThePagesRowsAmountsAndNamedGaps() {
        val region = ProjectRegion(Country.EGYPT, "EGP")
        val map = map()
        val table = table()
        assertEquals(listOf("1", "2", "3", "99"), map.lines.map { it.sourceNo })

        // The line takes its rate from a price row; the row brings its currency, region and date.
        var entries = BoqBuildUp.fromPriceTable(
            map, table, region,
            mapOf("1-1" to 1, "1-2" to 3, "1-99" to 2)
        )
        entries = BoqBuildUp.withQuantity(entries, "1-1", 10.0).toMutableMap()
        entries = BoqBuildUp.withQuantity(entries, "1-2", 5.0).toMutableMap()
        entries = BoqBuildUp.withQuantity(entries, "1-99", 2.0).toMutableMap()

        val built = BoqBuildUp.build(region, map, entries)
        val rows = built.rows.associateBy { it.line.lineId }

        // Priced and measured: the amount is the rate of the row it came from, with its stamp.
        val first = rows.getValue("1-1")
        assertNull(first.gap)
        assertEquals(627.5, first.amount!!, 0.0001)
        assertEquals("EGP", first.rate!!.currency)
        assertEquals(Country.EGYPT, first.rate!!.region)
        assertEquals("2026-11-01", first.rate!!.date)
        assertEquals(RateOrigin.IMPORTED, first.rate!!.origin)

        // A rate priced in another region is shown on the line and prices nothing.
        val second = rows.getValue("1-2")
        assertEquals(BuildUpGapKind.WRONG_REGION, second.gap!!.kind)
        assertNull(second.amount)

        // The workbook prints no unit for this line, so no rate can price it.
        assertEquals(BuildUpGapKind.BLANK_UNIT, rows.getValue("1-3").gap!!.kind)

        // The line is not in the catalogue, so it is shown unmatched and priced by nothing.
        assertEquals(BuildUpGapKind.UNMATCHED, rows.getValue("1-99").gap!!.kind)

        val totals = built.totals
        assertEquals(listOf("EGP"), totals.subtotals.map { it.currency })
        assertEquals(627.5, totals.combined!!, 0.0001)
        assertEquals(3, totals.unpricedCount)
        assertEquals(
            listOf(BuildUpGapKind.BLANK_UNIT, BuildUpGapKind.UNMATCHED, BuildUpGapKind.WRONG_REGION),
            totals.gaps.map { it.kind }
        )
    }

    @Test
    fun aLineWithNoRateFromEitherReaderIsAGapAndNeverAZero() {
        val region = ProjectRegion(Country.EGYPT, "EGP")
        val map = map()
        val built = BoqBuildUp.build(region, map, emptyMap())
        assertTrue(built.rows.all { it.amount == null })
        assertEquals(0, built.totals.pricedCount)
        assertNull(built.totals.combined)
        assertTrue(built.totals.gaps.any { it.kind == BuildUpGapKind.NO_RATE })
    }

    @Test
    fun theSamePriceRowReadByBothReadersGivesTheSameStamp() {
        val region = ProjectRegion(Country.EGYPT, "EGP")
        val table = table()
        val row = table.row(Country.EGYPT, 1)!!
        // The estimate tab's stamp and the build-up sheet's bridge must not disagree.
        val estimateStamp = BoqPricing.stampOf(table, row)!!
        val bridge = BoqBuildUp.fromPriceTable(map(), table, region, mapOf("1-1" to 1)).getValue("1-1").rate!!
        assertEquals(estimateStamp.value, bridge.value, 0.0001)
        assertEquals(estimateStamp.currency, bridge.currency)
        assertEquals(estimateStamp.region, bridge.region)
        assertEquals(estimateStamp.date, bridge.date)
    }
}
