// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.boq

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.YearMonth

/**
 * The price table read from the file the office actually sends: one sheet per country, a title line,
 * a row of headings, section headings between the blocks of prices, and a price column per month.
 *
 * The layout here is the recorded layout of `price-table-2026-11-final.xlsx` — its sheet names, its
 * three heading lines, its columns (`م | البيان | الوحدة | سعر يونيو 2026 | سعر أكتوبر 2026 |
 * سعر نوفمبر 2026 | نسبة التغير الشهري | نسبة التغير الكلي`), the section headings it prints between
 * blocks, the row it leaves without a description, and the `-` it prints where it has no price. The
 * file itself is the user's and is not in this repository; what is tested is the reader against that
 * structure.
 */
class BoqPriceSheetTest {

    private val headings = listOf<Any?>(
        "م", "البيان", "الوحدة", "سعر يونيو 2026", "سعر أكتوبر 2026", "سعر نوفمبر 2026",
        "نسبة التغير الشهري", "نسبة التغير الكلي"
    )

    private fun rows(title: String, note: String, data: List<List<Any?>>, header: List<Any?> = headings): List<List<Any?>> =
        listOf(listOf<Any?>(title), listOf<Any?>(note), header) + data

    private fun hisFile(): ByteArray = XlsxTestFile.writeSheets(
        listOf(
            "مصر" to rows(
                "مصر — جمهورية مصر العربية ( الأسعار بالجنيه المصري )",
                "صفحات 1-20 من الملف الأصلي (42 صفحة) — 793 بند",
                listOf(
                    listOf<Any?>(1, "حديد استثماري", "طن", 38200, 38540, 39507, 0.025, 0.034),
                    listOf<Any?>(null, "الخامات الأساسية"),
                    listOf<Any?>(2, "حديد عز", "طن", 39500, 39852, 40852, 0.025, 0.034),
                    listOf<Any?>(3, null, "طن", 39000, 39347, 40335, 0.025, 0.034),
                    listOf<Any?>(4, "بند بلا سعر", "طن", 39000, 39347, "-"),
                    listOf<Any?>(5, "بند بلا وحدة", null, 100, 101, 102),
                    listOf<Any?>(null, "بند بلا رقم", "طن", 10, 11, 12)
                )
            ),
            "السعودية" to rows(
                "السعودية — المملكة العربية السعودية ( الاسعار بالريال سعودي - السعر الأصلي عن شهر يونيو 2026 )",
                "صفحات 21-34 من الملف الأصلي (42 صفحة) — 478 بند",
                listOf(
                    listOf<Any?>(1, "حديد تسليح", "طن", 3000, 2912, 2807, -0.036, -0.064),
                    listOf<Any?>(2, "اسمنت بورتلاندي عادي", "طن", 310, 318.12, 318.12, 0.0, 0.026)
                )
            ),
            "الإمارات" to rows(
                "الإمارات — دولة الإمارات العربية المتحدة - رأس الخيمة (الأسعار بالدرهم إماراتي - السعر الأصلي عن شهر يناير 2026)",
                "صفحات 35-42 من الملف الأصلي (42 صفحة) — 272 بند",
                listOf(
                    listOf<Any?>(1, "اسمنت مقاوم للملاح", "كيس 50كج", 12.5, 14.5, 14.5, 0.0, 0.16),
                    listOf<Any?>(2, "زجاج مقسى 6مم", "م2", 60, 65, "-")
                ),
                header = listOf<Any?>(
                    "م", "البيان", "الوحدة", "سعر يناير 2026", "سعر أكتوبر 2026", "سعر نوفمبر 2026",
                    "نسبة التغير الشهري", "نسبة التغير الكلي"
                )
            ),
            "ملاحظات القراءة" to listOf(
                listOf<Any?>("ملاحظات القراءة — ما لم يُقرأ أو يحتاج مراجعة"),
                listOf<Any?>("الوحدة: الصفحات تطبع وحدات كثيرة")
            )
        )
    )

    @Test
    fun hisPriceTableIsReadRowByRowWithTheFourValuesOfEveryRate() {
        val parsed = BoqPriceSheet.parse(hisFile(), "price-table-2026-11-final.xlsx")
        assertTrue((parsed as? PriceImportResult.Failure)?.reason.orEmpty(), parsed is PriceImportResult.Success)
        val success = parsed as PriceImportResult.Success
        val table = success.table

        assertEquals("سعر نوفمبر 2026", table.basis)
        assertEquals(mapOf(Country.EGYPT to "EGP", Country.SAUDI to "SAR", Country.UAE to "AED"), table.currencies)

        val egypt = table.forCountry(Country.EGYPT)
        assertEquals(listOf(1, 2, 3), egypt.map { it.no })
        assertEquals(39507.0, egypt.first().price, 0.0001)
        assertEquals(BoqUnit.TON.code, egypt.first().unit.code)
        assertEquals("2026-11-01", egypt.first().date)
        assertEquals("حديد استثماري", egypt.first().description)

        // The row the file leaves without a description is kept and said, not dropped.
        assertEquals("", egypt[2].description)
        assertTrue(success.report.warnings.any { it.contains("no description") })

        val saudi = table.forCountry(Country.SAUDI)
        assertEquals(2807.0, saudi.first().price, 0.0001)
        assertEquals("2026-11-01", saudi.first().date)

        // The UAE sheet's own first price column is January 2026; November is still the newest.
        val uae = table.forCountry(Country.UAE)
        assertEquals(1, uae.size)
        assertEquals(14.5, uae.single().price, 0.0001)
    }

    @Test
    fun everyRowThatCannotCarryAllFourValuesIsRefusedWithItsNumberAndReason() {
        val parsed = BoqPriceSheet.parse(hisFile()) as PriceImportResult.Success
        val rejected = parsed.report.rejected

        // The row the file prints a "-" for is not a price.
        assertTrue(rejected.any { it.where.contains("no. 4") && it.reason.contains("\"-\"") })
        // A price with no unit prices nothing.
        assertTrue(rejected.any { it.where.contains("no. 5") && it.reason.contains("no unit") })
        // A price with no row number cannot be named, so it cannot be carried.
        assertTrue(rejected.any { it.reason.contains("no row number") })
        // And none of them became a row: six rows are rows, and the fourth refusal is the UAE row
        // that prints a "-" for its price.
        assertEquals(6, parsed.report.accepted)
        assertEquals(10, parsed.report.read)
        assertEquals(4, rejected.size)
        assertEquals(3, parsed.table.forCountry(Country.EGYPT).size)
    }

    @Test
    fun theNewestMonthIsTheRateAndAnOlderMonthCanBeAskedFor() {
        val latest = BoqPriceSheet.parse(hisFile()) as PriceImportResult.Success
        assertEquals(39507.0, latest.table.forCountry(Country.EGYPT).first().price, 0.0001)

        val june = BoqPriceSheet.parse(hisFile(), month = YearMonth.of(2026, 6)) as PriceImportResult.Success
        assertEquals(38200.0, june.table.forCountry(Country.EGYPT).first().price, 0.0001)
        assertEquals("2026-06-01", june.table.forCountry(Country.EGYPT).first().date)
        assertEquals("سعر يونيو 2026", june.table.basis)
    }

    @Test
    fun aPriceColumnThatStatesNoMonthIsNotStampedWithAnyDate() {
        val file = XlsxTestFile.writeSheets(
            listOf(
                "مصر" to rows(
                    "مصر — جمهورية مصر العربية",
                    "بلا تاريخ",
                    listOf(listOf<Any?>(1, "حديد استثماري", "طن", 39507)),
                    header = listOf<Any?>("م", "البيان", "الوحدة", "سعر")
                )
            )
        )
        val parsed = BoqPriceSheet.parse(file)
        assertTrue(parsed is PriceImportResult.Failure)
        val failure = parsed as PriceImportResult.Failure
        assertTrue(failure.reason.contains("states no month"))
        // The reason names the column and the missing day, rather than the whole file failing silently.
        assertTrue(failure.report.warnings.any { it.contains("states no month") })
    }

    @Test
    fun aDateColumnDatesTheRowsWhenThePriceColumnStatesNoMonth() {
        val file = XlsxTestFile.writeSheets(
            listOf(
                "مصر" to rows(
                    "مصر — الأسعار بالجنيه المصري",
                    "بلا شهر في العنوان",
                    listOf(
                        listOf<Any?>(1, "حديد استثماري", "طن", 39507, 46300),
                        listOf<Any?>(2, "حديد عز", "طن", 40852, "2026-10-09")
                    ),
                    header = listOf<Any?>("م", "البيان", "الوحدة", "سعر", "التاريخ")
                )
            )
        )
        val parsed = BoqPriceSheet.parse(file) as PriceImportResult.Success
        assertEquals(listOf("2026-10-05", "2026-10-09"), parsed.table.rows.map { it.date })
    }

    @Test
    fun aCurrencyTheFileStatesIsUsedAndSaidWhenItIsNotTheCountrys() {
        val file = XlsxTestFile.writeSheets(
            listOf(
                "مصر" to rows(
                    "مصر — الأسعار بالريال سعودي",
                    "عملة مخالفة",
                    listOf(listOf<Any?>(1, "حديد استثماري", "طن", 38200, 38540, 39507))
                )
            )
        )
        val parsed = BoqPriceSheet.parse(file) as PriceImportResult.Success
        assertEquals("SAR", parsed.table.currencies[Country.EGYPT])
        assertTrue(parsed.report.warnings.any { it.contains("states SAR for Egypt") })
    }

    @Test
    fun aSheetThatIsNotACountryIsSaidRatherThanRefused() {
        val parsed = BoqPriceSheet.parse(hisFile()) as PriceImportResult.Success
        assertTrue(parsed.report.warnings.any { it.contains("ملاحظات القراءة") && it.contains("not a sheet of prices") })
        // The month its column states is printed as the day the row was priced, and the import says so.
        assertTrue(parsed.report.warnings.any { it.contains("2026-11-01") && it.contains("first day of the month") })
    }

    @Test
    fun theRecordedRowCountIsReadWhole() {
        fun data(from: Int, count: Int): List<List<Any?>> = (0 until count).map { i ->
            listOf<Any?>(from + i, "بند ${from + i}", "طن", 100.0 + i, 110.0 + i, 120.0 + i, 0.01, 0.02)
        }
        val file = XlsxTestFile.writeSheets(
            listOf(
                "مصر" to rows("مصر — الأسعار بالجنيه المصري", "800 بند", data(1, 800)),
                "السعودية" to rows("السعودية — الاسعار بالريال سعودي", "500 بند", data(1, 500)),
                "الإمارات" to rows("الإمارات — الأسعار بالدرهم إماراتي", "243 بند", data(1, 243))
            )
        )
        val parsed = BoqPriceSheet.parse(file) as PriceImportResult.Success
        assertEquals(1543, parsed.report.accepted)
        assertEquals(1543, parsed.report.read)
        assertTrue(parsed.report.rejected.isEmpty())
        assertEquals(1543, parsed.table.rows.size)
        assertEquals(800, parsed.table.rows.count { it.country == Country.EGYPT })
        assertEquals(500, parsed.table.rows.count { it.country == Country.SAUDI })
        assertEquals(243, parsed.table.rows.count { it.country == Country.UAE })
        // Every row carries the four values of a rate, and none of them was filled in.
        for (row in parsed.table.rows) {
            assertTrue(row.price > 0.0)
            assertTrue(row.date == "2026-11-01")
            assertTrue(parsed.table.currencyFor(row.country).length == 3)
        }
        assertNull(parsed.table.rows.firstOrNull { it.date.isBlank() })
    }

    @Test
    fun aRateKnownToTheMonthPrintsItsMonthAndOnlyARateKnownToTheDayPrintsADay() {
        // His price list states the month a price belongs to, so the row carries MONTH and every
        // surface prints "November 2026" rather than a day the file never wrote.
        val monthTable = BoqPriceSheet.parse(hisFile()) as PriceImportResult.Success
        val monthRow = monthTable.table.row(Country.EGYPT, 1)!!
        assertEquals(DatePrecision.MONTH, monthRow.datePrecision)
        val monthStamp = BoqPricing.stampOf(monthTable.table, monthRow)!!
        assertEquals("November 2026", monthStamp.dateLabel(false))
        assertEquals("نوفمبر 2026", monthStamp.dateLabel(true))

        // A file that states the day keeps the day, so the branch is not one-way.
        val dayFile = XlsxTestFile.writeSheets(
            listOf(
                "مصر" to rows(
                    "مصر — الأسعار بالجنيه المصري",
                    "بلا شهر في العنوان",
                    listOf(listOf<Any?>(1, "حديد استثماري", "طن", 39507, 46300)),
                    header = listOf<Any?>("م", "البيان", "الوحدة", "سعر", "التاريخ")
                )
            )
        )
        val dayTable = BoqPriceSheet.parse(dayFile) as PriceImportResult.Success
        val dayRow = dayTable.table.row(Country.EGYPT, 1)!!
        assertEquals(DatePrecision.DAY, dayRow.datePrecision)
        assertEquals("2026-10-05", dayRow.date)
        assertEquals("2026-10-05", BoqPricing.stampOf(dayTable.table, dayRow)!!.dateLabel(false))
    }

    @Test
    fun aPriceFileThatSaysItsPrecisionIsReadWithIt() {
        val json = """
            { "kind": "price-table", "name": "his", "basis": "نوفمبر 2026",
              "currencies": { "Egypt": "EGP" },
              "rows": [
                { "country": "Egypt", "no": 1, "description": "حديد", "unit": "طن", "price": 39507,
                  "date": "2026-11-01", "precision": "MONTH" },
                { "country": "Egypt", "no": 2, "description": "أسمنت", "unit": "طن", "price": 318,
                  "date": "2026-11-04" }
              ] }
        """.trimIndent()
        val table = (BoqImport.parsePriceTable(json, "his") as PriceImportResult.Success).table
        assertEquals(DatePrecision.MONTH, table.row(Country.EGYPT, 1)!!.datePrecision)
        assertEquals("November 2026", BoqPricing.stampOf(table, table.row(Country.EGYPT, 1)!!)!!.dateLabel(false))
        // A row that says nothing is a row whose date is a day, and it prints the day.
        assertEquals(DatePrecision.DAY, table.row(Country.EGYPT, 2)!!.datePrecision)
        assertEquals("2026-11-04", BoqPricing.stampOf(table, table.row(Country.EGYPT, 2)!!)!!.dateLabel(false))
    }

    @Test
    fun aTableReadFromTheWorkbookIsStoredInTheSameShapeAndComesBackTheSame() {
        val read = BoqPriceSheet.parse(hisFile(), "price-table-2026-11-final.xlsx") as PriceImportResult.Success
        val json = BoqPriceJson.write(read.table)
        val back = BoqImport.parsePriceTable(json, "price-table-2026-11-final.xlsx")
        assertTrue((back as? PriceImportResult.Failure)?.reason.orEmpty(), back is PriceImportResult.Success)
        val table = (back as PriceImportResult.Success).table

        assertEquals(read.table.name, table.name)
        assertEquals(read.table.basis, table.basis)
        assertEquals(read.table.currencies, table.currencies)
        assertEquals(read.table.rows.size, table.rows.size)
        assertEquals(read.table.rows.map { it.no }, table.rows.map { it.no })
        assertEquals(read.table.rows.map { it.country }, table.rows.map { it.country })
        assertEquals(read.table.rows.map { it.price }, table.rows.map { it.price })
        assertEquals(read.table.rows.map { it.date }, table.rows.map { it.date })
        assertEquals(read.table.rows.map { it.unit.code }, table.rows.map { it.unit.code })
        // The precision survives the round trip, so a stored table cannot come back as days.
        assertEquals(read.table.rows.map { it.datePrecision }, table.rows.map { it.datePrecision })
        assertTrue(table.rows.all { it.datePrecision == DatePrecision.MONTH })
    }
}
