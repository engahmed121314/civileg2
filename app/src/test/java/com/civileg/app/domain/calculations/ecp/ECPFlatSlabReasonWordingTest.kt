// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.FlatSlabInput
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The reason a panel carries when a check did not run. It states the check and why, in both languages, and it carries
 * no status word in front of it: "Not assessed" told a reader nothing about which check or what would change it.
 *
 * A panel with a known failure carries no reason at all - a reason beside a failure reads as "nothing was checked".
 */
class ECPFlatSlabReasonWordingTest {

    private val engine = ECPFlatSlab()

    @Test
    fun theReasonNamesTheCheckAndCarriesNoStatusWordInFront() {
        // Aspect ratio 1.5 > 1.3, so the empirical method does not apply, and nothing else fails on this panel.
        val r = engine.design(FlatSlabInput(lx = 6000.0, ly = 9000.0, slabThickness = 450.0, columnWidth = 700.0, columnDepth = 700.0))
        val en = r.notAssessedReasonEn
        assertNotNull("a panel where the empirical method does not apply must say so", en)
        assertTrue("the sentence names the check: $en", en!!.startsWith("The empirical method (ECP 203 6-2-5-5-a) does not apply"))
        assertTrue("the sentence says why: $en", en.contains("aspect ratio"))
        assertFalse("no status word in front of it: $en", en.startsWith("Not assessed"))
        assertFalse("no status word anywhere in it: $en", en.contains("not assessed"))
        // The locale-dependent field carries the same sentence. In a JVM test fsT resolves to English (LocaleHelper has
        // no app context), so this asserts the shape that has to hold under either language: no status word in front of
        // it, in English or in Arabic. The Arabic wording itself is the sibling string on the same line of the engine
        // and is exercised on device.
        val localised = r.notAssessedReason
        assertNotNull("the locale-dependent sentence is carried too", localised)
        assertFalse("no English status word in front: $localised", localised!!.startsWith("Not assessed"))
        assertFalse("no Arabic status word in front: $localised", localised.startsWith("غير مُقيَّم"))
        assertFalse("no English status word inside it: $localised", localised.contains("Not assessed"))
    }

    @Test
    fun aKnownFailureCarriesNoReasonAtAll() {
        // Aspect ratio 1.5 (empirical method not applicable) and punching fails: a failure, so no reason sentence.
        val r = engine.design(FlatSlabInput(lx = 6000.0, ly = 9000.0, slabThickness = 150.0, columnWidth = 300.0, columnDepth = 300.0))
        assertNull("a failure carries no English reason", r.notAssessedReasonEn)
        assertNull("a failure carries no Arabic reason", r.notAssessedReason)
    }
}
