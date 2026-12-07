package com.civileg.app.domain.entities

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The label says what is known and hedges what is not: the ECP edition is the one edition verified against
 * the print, so its label names it, and ACI 318 and SBC 304 keep their hedge because nobody has held either.
 *
 * The asymmetry is the assertion on purpose. A sweep that strips years will strip the ECP year, and a sweep
 * that fills hedges will fill the other two; this test fails on both.
 */
class DesignCodeLabelTest {

    @Test
    fun `the ECP label names the verified edition and the other two stay hedged`() {
        assertEquals(
            "the ECP edition is verified against the print and must be named",
            "ECP 203-2025",
            DesignCode.ECP.version
        )
        listOf(DesignCode.ACI, DesignCode.SBC).forEach { code ->
            assertTrue(
                "no one has held the ${code.name} edition, so its label keeps the hedge: ${code.version}",
                code.version.contains("edition not verified", ignoreCase = true)
            )
        }
    }
}
