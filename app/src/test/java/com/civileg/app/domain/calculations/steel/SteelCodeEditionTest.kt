package com.civileg.app.domain.calculations.steel

import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * One steel reference per selection, for every steel report and sheet.
 *
 * The year is deliberately absent: the steel engines do not hold a code copy that settles an edition year, so a
 * string carrying one would be a value with no source. This test fails if a year is added back.
 */
class SteelCodeEditionTest {

    @Test
    fun `each selection maps to the steel reference its engine runs on`() {
        assertEquals("AISC 360", SteelCodeEdition.of(DesignCode.ACI))
        assertEquals("SBC 306", SteelCodeEdition.of(DesignCode.SBC))
        assertEquals("ECP 205", SteelCodeEdition.of(DesignCode.ECP))
    }

    @Test
    fun `no edition string carries a four digit year`() {
        DesignCode.entries.forEach { code ->
            val text = SteelCodeEdition.of(code)
            assertFalse("$text must not carry a year", Regex("\\d{4}").containsMatchIn(text))
            assertFalse("$text must not name a print edition", text.contains("ed.", ignoreCase = true))
        }
    }

    @Test
    fun `no edition string carries a two digit edition suffix`() {
        // The four-digit check above could not fail on the defect it names: AISC prints its edition as a
        // two-digit suffix, so "AISC 360-16" passed it while carrying exactly the year this class says it
        // does not print. This is the assertion that fails on that string.
        DesignCode.entries.forEach { code ->
            val text = SteelCodeEdition.of(code)
            assertFalse("$text must not carry an edition suffix", Regex("-\\d{2,4}").containsMatchIn(text))
        }
    }

    @Test
    fun `the three selections do not share one label`() {
        val labels = DesignCode.entries.map { SteelCodeEdition.of(it) }
        assertEquals(DesignCode.entries.size, labels.toSet().size)
        assertTrue(labels.all { it.isNotBlank() })
    }
}
