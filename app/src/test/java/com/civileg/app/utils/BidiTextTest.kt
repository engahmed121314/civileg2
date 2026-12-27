// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

/**
 * A clause reference in an Arabic line is isolated; a date, a range and a decimal are left exactly as they are.
 *
 * The two halves matter equally. Wrapping every dashed digit run would touch "2025-12-24", "300-400" and "0.5-1.0" on
 * screens that have nothing to do with clauses, and a reference that prints correctly today but with two invisible
 * characters inside it is a change a reader cannot see and a dump can.
 */
class BidiTextTest {

    private val lri = '\u2066'
    private val pdi = '\u2069'

    @Test
    fun `a dashed clause reference is isolated`() {
        assertEquals("فحص الجساءة (${lri}6-7-3-2$pdi)", BidiText.isolateReferences("فحص الجساءة (6-7-3-2)"))
    }

    @Test
    fun `every reference in a line is isolated, not just the first`() {
        val out = BidiText.isolateReferences("غير جاسئة: 6-7-3-2 غير متحققة؛ (6-7-3-3)")
        assertEquals(2, out.count { it == lri })
        assertEquals(2, out.count { it == pdi })
        assertEquals("غير جاسئة: ${lri}6-7-3-2$pdi غير متحققة؛ (${lri}6-7-3-3$pdi)", out)
    }

    @Test
    fun `a date is left alone`() {
        val text = "تاريخ المراجعة 2025-12-24"
        assertSame(text, BidiText.isolateReferences(text))
    }

    @Test
    fun `a dimension range is left alone`() {
        for (text in listOf("العرض 300-400 مم", "من 1000-1200 مم", "150-200")) {
            assertSame(text, BidiText.isolateReferences(text))
        }
    }

    @Test
    fun `a decimal range is left alone`() {
        val text = "المعامل 0.5-1.0"
        assertSame(text, BidiText.isolateReferences(text))
    }

    @Test
    fun `a reference that already carries a mark is not marked twice`() {
        val marked = "فحص الجساءة (\u200E6-7-3-2)"
        assertSame(marked, BidiText.isolateReferences(marked))
        val isolated = "فحص الجساءة (${lri}6-7-3-2$pdi)"
        assertSame(isolated, BidiText.isolateReferences(isolated))
    }

    @Test
    fun `the dump strip removes the marks and nothing else`() {
        val isolated = "فحص الجساءة (${lri}6-7-3-2$pdi)"
        assertEquals("فحص الجساءة (6-7-3-2)", BidiText.withoutMarks(isolated))
        val handMarked = "فحص الجساءة (\u200E6-7-3-2)"
        assertEquals("فحص الجساءة (6-7-3-2)", BidiText.withoutMarks(handMarked))
        val plain = "لا يوجد مرجع هنا"
        assertSame(plain, BidiText.withoutMarks(plain))
    }

    @Test
    fun `text with no reference comes back as the same instance`() {
        val text = "لا يوجد مرجع هنا"
        assertSame(text, BidiText.isolateReferences(text))
    }
}
