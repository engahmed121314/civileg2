// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * How a page dump is read into rows, pinned on the beam card the run 51926507982 read wrong.
 *
 * The two dumps below are the card's own lines, copied from 04-before-input-change and 05-after-input-change of that
 * run: same span field, 5.0 then 6.0. The reading it failed with took the line under a label, which on an RTL row is
 * the row below it, and the text it was handed had already collapsed repeated strings - so the bottom reinforcement
 * read 2 dia 12, the top row's steel, and the deflection row read a moment row's name. Both are the page's
 * neighbours. The label is the text at the larger left of its row and the value is the rest of that row.
 */
class PageDumpRowsTest {

    private val before = """
        top=8490 left=80 2-leg 10 mm @ 200.0 mm
        top=8490 left=900 الكانات
        top=8500 left=80 5Ø16
        top=8500 left=780 التسليح السفلي
        top=8560 left=80 145.5 kN.m
        top=8560 left=860 سعة العزم
        top=8570 left=80 2Ø12
        top=8570 left=790 التسليح العلوي
        top=8630 left=80 197.9 kN
        top=8630 left=850 سعة القص
        top=8660 left=810 الحديد المكسح
        top=8700 left=0 +
        top=8700 left=0 FIT
        top=8700 left=0 التسليح السفلي
        top=8700 left=0 سعة العزم
        top=8700 left=0 الكانات
        top=8700 left=80 10.0 / 12.0
        top=8700 left=80 الكانات أصلاً على أوسع تباعد يسمح به الكود لهذا المقطع، فتكسية سيخ لن تسمح بتوسيعها أكثر ولا تضيف سعة يستفيد منها التصميم؛ فيبقى السيخ مستقيماً.
        top=8700 left=260 الترخيم: النسبة بين البحر والعمق (الفعلي / حد الجدول)
    """.trimIndent()

    private val after = before
        .replace("top=8500 left=80 5Ø16", "top=8500 left=80 6Ø18")
        .replace("top=8560 left=80 145.5 kN.m", "top=8560 left=80 195.2 kN.m")
        .replace("top=8700 left=80 10.0 / 12.0", "top=8700 left=80 12.0 / 12.0")

    private val bottom = "التسليح السفلي"
    private val moment = "سعة العزم"
    private val deflection = "الترخيم: النسبة بين البحر والعمق (الفعلي / حد الجدول)"

    @Test
    fun theBottomRowReadsItsOwnSteelAndNotTheTopRows() {
        assertEquals("5Ø16", PageDumpRows.rowValue(before, bottom))
        // The value the failed reading produced: the top row's steel, which sits on the line under the bottom label.
        assertNotEquals("2Ø12", PageDumpRows.rowValue(before, bottom))
    }

    @Test
    fun theBottomRowReadsTheSteelAfterTheSpanChanged() {
        assertEquals("6Ø18", PageDumpRows.rowValue(after, bottom))
    }

    @Test
    fun theMomentRowReadsItsOwnCapacityOnBothSides() {
        assertEquals("145.5 kN.m", PageDumpRows.rowValue(before, moment))
        assertEquals("195.2 kN.m", PageDumpRows.rowValue(after, moment))
    }

    @Test
    fun theDeflectionRowReadsTheRatioAndNotAMoment() {
        val was = PageDumpRows.rowValue(before, deflection)
        assertTrue("expected the ratio, got " + was, was != null && was.startsWith("10.0 / 12.0"))
        assertTrue("a moment row's value must not appear: " + was, was != null && !was.contains("kN.m"))
        val now = PageDumpRows.rowValue(after, deflection)
        assertTrue("expected the ratio, got " + now, now != null && now.startsWith("12.0 / 12.0"))
    }

    @Test
    fun aContainerCoordinateIsDroppedFromTheRowModelAndCounted() {
        assertTrue("the dump's container block must be counted", PageDumpRows.sentinelCount(before) >= 5)
        // FIT exists only inside that block, so it is not a row and has no value.
        assertNull(PageDumpRows.rowValue(before, "FIT"))
        // The row names repeated in the block must not shadow the rows that carry them.
        assertEquals("145.5 kN.m", PageDumpRows.rowValue(before, moment))
    }

    @Test
    fun aLabelThePageDoesNotPrintHasNoValue() {
        assertNull(PageDumpRows.rowValue(before, "لا يطبع هذا النص على البطاقة"))
    }

    @Test
    fun thePlainReadingKeepsOneLinePerTextAndDropsTheCoordinates() {
        val plain = PageDumpRows.plainLines(before)
        assertTrue(plain.contains(bottom))
        assertTrue(plain.none { it.startsWith("top=") })
        assertEquals(plain.size, plain.distinct().size)
    }
}
