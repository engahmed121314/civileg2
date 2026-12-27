// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.base

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * An empty Arabic side must never print nothing: the Arabic line falls back to the English one.
 * A producer that has not been converted yet passes an empty twin, and the page must still say
 * something a reader can use.
 */
class ServiceabilityNoteArTest {

    @Test
    fun emptyArabicSideFallsBackToTheEnglishLine() {
        val n = ServiceabilityNote(text = "h = 120 mm < 150 mm, so a calculation is required", state = NoteState.NOT_CALCULATED)
        assertEquals(n.line(), n.lineAr())
    }

    @Test
    fun arabicSideIsPrintedWhenTheProducerSuppliesIt() {
        val n = ServiceabilityNote(text = "en", state = NoteState.EXEMPT, textAr = "جدول 4-10: الفحص معفى")
        assertEquals("الترخيم: الفحص معفى. جدول 4-10: الفحص معفى", n.lineAr())
    }
}
