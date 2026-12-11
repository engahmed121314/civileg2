package com.civileg.app.domain.calculations.base

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Direct report-suppression check: a blocked strap footing's report row carries the refusal and no figure at all, and
 * an issuable design carries its quantity with the basis sentence.
 *
 * This one is executable: [StrapFootingReportLine] is pure Kotlin with no Android dependency, so it is type-checked and
 * run with kotlinc rather than listed as not run.
 */
class StrapFootingReportLineTest {

    private val basis = "counts both pad directions cover to cover and the strap bars straight between the pads"

    @Test
    fun aBlockedDesignPrintsTheRefusalAndNoNumber() {
        val s = StrapFootingReportLine.steelRowValue(
            issuedKg = null,
            basisNote = basis,
            reasonEn = "strap top mat 12 dia 20 cannot be placed at 33 mm clear against the 60 mm SBC requires"
        )
        assertTrue("the row says nothing was issued", s.contains("not issued"))
        assertTrue("the reason travels with it", s.contains("cannot be placed at 33 mm"))
        assertFalse("no weight unit appears", s.contains("kg"))
        assertFalse("the basis sentence describes a quantity that does not exist", s.contains(basis))
    }

    @Test
    fun aBlockedDesignIsNotAZero() {
        val s = StrapFootingReportLine.steelRowValue(null, basis, "rejected")
        assertFalse(s.contains("0.0"))
        assertFalse(s.contains("0 kg"))
        assertEquals("not issued - rejected", s)
    }

    @Test
    fun anIssuedDesignPrintsItsQuantityAndItsBasis() {
        val s = StrapFootingReportLine.steelRowValue(250.04, basis, "unused")
        assertEquals("250.0 kg - $basis", s)
    }
}
