// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * One rule for the connection's notes, on the screen and on the paper.
 *
 * The screen and the PDF both ask this object, so these assertions are what keeps the report from saying less than the
 * card. The rule: Arabic page prints the engine's Arabic list; English page prints the twin and only when the twin
 * covers the whole list; anything else prints nothing, because a page that printed half a list in one language and
 * half in the other is worse than a page that prints neither.
 */
class ConnectionReportNotesTest {

    private val ar = listOf("الوصلة أقصر من الحمل المطلوب", "المسافة بين البراغي أقل من الحد")
    private val en = listOf("Connection strength is below the required load", "Bolt spacing is below the minimum")

    @Test
    fun `the Arabic page prints the engine's Arabic list`() {
        assertEquals(ar, ConnectionReportNotes.forPage(ar, en, isArabic = true))
    }

    @Test
    fun `the English page prints the twin when it covers the whole list`() {
        assertEquals(en, ConnectionReportNotes.forPage(ar, en, isArabic = false))
    }

    @Test
    fun `a twin shorter than the list prints nothing on the English page`() {
        // The failure this guards: a page showing one English note where the engine composed two, which reads as a
        // result with one problem when it has two.
        assertTrue(ConnectionReportNotes.forPage(ar, en.take(1), isArabic = false).isEmpty())
    }

    @Test
    fun `a result with no twin prints nothing on the English page`() {
        // A design restored from JSON written before the twin existed comes back with null here.
        assertTrue(ConnectionReportNotes.forPage(ar, null, isArabic = false).isEmpty())
    }

    @Test
    fun `an empty list prints nothing in either language`() {
        assertTrue(ConnectionReportNotes.forPage(emptyList(), emptyList(), isArabic = true).isEmpty())
        assertTrue(ConnectionReportNotes.forPage(emptyList(), emptyList(), isArabic = false).isEmpty())
    }

    @Test
    fun `the verdict prints capacity, demand and the verdict in that order`() {
        assertEquals(
            "84.8 kN / 120.0 kN - CHECK FAILS",
            ConnectionReportNotes.verdict(84.83, 120.0, isSafe = false, safeText = "SAFE", unsafeText = "CHECK FAILS")
        )
        assertEquals(
            "184.0 kN / 120.0 kN - SAFE",
            ConnectionReportNotes.verdict(184.0, 120.0, isSafe = true, safeText = "SAFE", unsafeText = "CHECK FAILS")
        )
    }
}
