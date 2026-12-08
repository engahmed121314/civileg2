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
        assertEquals("AISC 360 (edition not verified)", SteelCodeEdition.of(DesignCode.ACI))
        assertEquals("SBC 306", SteelCodeEdition.of(DesignCode.SBC))
        assertEquals("ECP 205", SteelCodeEdition.of(DesignCode.ECP))
    }

    @Test
    fun `no edition string carries a year or an edition number`() {
        DesignCode.entries.forEach { code ->
            val text = SteelCodeEdition.of(code)
            // A four digit year alone is not the test it was written as: "AISC 360-16" slipped past it, because the
            // edition year arrives as a two digit suffix on the code number. Both shapes are caught here.
            assertFalse("$text must not carry a four digit year", Regex("\\d{4}").containsMatchIn(text))
            assertFalse("$text must not carry an edition suffix like -16", Regex("\\d\\s*-\\s*\\d{2}(\\D|$)").containsMatchIn(text))
            assertFalse("$text must not name a print edition", text.contains("ed.", ignoreCase = true))
        }
    }

    @Test
    fun `a chip carries the short code name and the report carries the hedge`() {
        // The chip has to fit in a FilterChip and the report is where a reader checks the edition, so the two strings
        // differ by design and neither may carry a year.
        assertEquals("AISC 360", SteelCodeEdition.chipLabel(DesignCode.ACI))
        assertEquals("SBC 306", SteelCodeEdition.chipLabel(DesignCode.SBC))
        assertEquals("ECP 205", SteelCodeEdition.chipLabel(DesignCode.ECP))
        DesignCode.entries.forEach { code ->
            val chip = SteelCodeEdition.chipLabel(code)
            assertFalse("$chip must not hedge", chip.contains("edition", ignoreCase = true))
            assertFalse("$chip must not carry a year", Regex("\\d{4}").containsMatchIn(chip))
            assertFalse("$chip must not carry an edition suffix", Regex("\\d\\s*-\\s*\\d{2}(\\D|$)").containsMatchIn(chip))
        }
        assertTrue(SteelCodeEdition.of(DesignCode.ACI).contains("edition not verified"))
    }

    @Test
    fun `the three selections do not share one label`() {
        val labels = DesignCode.entries.map { SteelCodeEdition.of(it) }
        assertEquals(DesignCode.entries.size, labels.toSet().size)
        assertTrue(labels.all { it.isNotBlank() })
    }
}
