package com.civileg.app.domain.calculations.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BOQItemTest {

    @Test fun `priced row total is quantity times the entered rate`() {
        val r = BOQItem("1", "Concrete - F1", "m3", 2.5, unitPrice = 1500.0, priceDate = "2026-12-03")
        assertTrue(r.priced)
        assertEquals(3750.0, r.total, 1e-9)
    }

    @Test fun `unpriced row is not priced and adds nothing to a total`() {
        val r = BOQItem("2", "Formwork - F1", "m2", 4.0)
        assertFalse(r.priced)
        assertEquals(0.0, r.total, 1e-9)
        // A total over mixed rows is a partial subtotal, never a project cost.
        val priced = BOQItem("1", "Concrete - F1", "m3", 2.5, unitPrice = 1500.0)
        assertEquals(3750.0, listOf(priced, r).sumOf { it.total }, 1e-9)
    }
}
