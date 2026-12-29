package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The clause notes the footing engines write reach the result the page and the report read.
 *
 * They were built beside the design and dropped on the way out: ECP, ACI and SBC all write their notes as they design,
 * `FootingDesignResult` carries them, and `FootingResult` - the type the page and the PDF hold - carried neither. So the
 * page could only show the validator's findings, and a reader saw a notes card with no clause in it and reasonably
 * assumed the design's reasons were in it.
 *
 * One case per code, because the plumbing is per engine: a single ECP case would pass while ACI or SBC still dropped
 * theirs, which is the shape of every one of these rows.
 */
class FootingCodeNotesReachTheResultTest {

    private fun design(code: DesignCode) = testCalculatorEngine().calculateFooting(
        type = CalculatorEngine.FootingType.ISOLATED,
        p = 1200.0, ps = 900.0, fcu = 30.0, fy = 400.0, soil = 200.0,
        colB = 400.0, colT = 600.0, code = code, coverMm = 75.0
    )

    @Test
    fun everyCodeCarriesItsEnginesNotesOnTheResult() {
        for (code in listOf(DesignCode.ECP, DesignCode.ACI, DesignCode.SBC)) {
            val res = design(code)
            assertTrue("$code designed a footing and the result carried no clause notes", res.codeNotes.isNotEmpty())
        }
    }

    @Test
    fun theNotesAreTheEnginesOwnSentences() {
        // The ECP engine opens its notes with the design it ran, before any conditional line: if that is missing, the
        // list on the result is not the engine's list.
        val res = design(DesignCode.ECP)
        assertTrue(
            "the result's notes do not contain the engine's own opening line: ${res.codeNotes.take(3)}",
            res.codeNotes.any { it.contains("ECP 203: Isolated Footing Design") }
        )
    }
}
