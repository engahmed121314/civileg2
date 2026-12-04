package com.civileg.app.domain.calculations.provenance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ComputedValueTest {
    private fun sw() = ComputedValue(
        key = "slab_self_weight", unit = "kN/m2", computed = 3.75,
        source = ProvenanceSource.DERIVED, sourceLabel = "thickness x unit weight", inputs = listOf("totalThickness")
    )

    @Test fun usesComputedUntilOverridden() {
        val v = sw()
        assertEquals(3.75, v.value, 0.0)
        assertFalse(v.isOverridden)
        assertNull(v.userValue)
    }

    @Test fun overrideThenResetRestoresComputed() {
        val edited = sw().override(4.2)
        assertTrue(edited.isOverridden)
        assertEquals(4.2, edited.value, 0.0)
        assertEquals(3.75, edited.computed, 0.0) // the computed number is never lost
        val back = edited.reset()
        assertFalse(back.isOverridden)
        assertEquals(3.75, back.value, 0.0)
        assertEquals(sw(), back)
    }

    @Test fun typingTheComputedNumberIsNotAnOverride() {
        assertFalse(sw().override(3.75).isOverridden)
        assertFalse(sw().override(4.2).override(3.75).isOverridden)
    }

    @Test fun secondOverrideReplacesFirst() {
        assertEquals(5.0, sw().override(4.2).override(5.0).value, 0.0)
    }

    @Test fun nonFiniteIsRejected() {
        assertThrows(IllegalArgumentException::class.java) { sw().override(Double.NaN) }
        assertThrows(IllegalArgumentException::class.java) { sw().override(Double.POSITIVE_INFINITY) }
        assertThrows(IllegalArgumentException::class.java) { sw().copy(computed = Double.NaN) }
    }

    @Test fun mustNameItsSource() {
        assertThrows(IllegalArgumentException::class.java) { sw().copy(sourceLabel = "  ") }
        assertThrows(IllegalArgumentException::class.java) { sw().copy(key = "") }
    }

    @Test fun formatIsPlainDecimalWithoutTrailingZeros() {
        assertEquals("3.75", formatComputedValue(3.75))
        assertEquals("4", formatComputedValue(4.0))
        assertEquals("0.048", formatComputedValue(0.0479))
        assertEquals("1000000", formatComputedValue(1.0e6))
        assertEquals("0", formatComputedValue(0.0))
    }
}
