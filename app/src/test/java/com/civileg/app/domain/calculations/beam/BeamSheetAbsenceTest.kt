package com.civileg.app.domain.calculations.beam

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The beam sheet's two absence lines, in every state the engine can be in, and the enum names they are keyed on.
 *
 * Each case names the line it must print and the line another state owns, because the four bent-up lines share the
 * prefix MARK 5 - BENT-UP: and a positive-only test would pass a line that prints the wrong state under the right
 * prefix. The last case reads the enum's source: the object holds the status names as strings so it loads without the
 * parcel machinery, and a rename in the engine must not leave a state unmatched.
 */
class BeamSheetAbsenceTest {

    private val reason = "Fewer than 3 bottom bars: at least 2 stay straight and one third stay into the support, so no bar is free to bend."

    @Test fun aDesignedMarkOwesNoLine() {
        assertNull(BeamSheetAbsence.bentUpLine(BeamSheetAbsence.STATUS_DESIGNED, bars = 2, reason = ""))
    }

    @Test fun nonePossibleNamesTheStateAndTheEnginesReason() {
        val line = BeamSheetAbsence.bentUpLine(BeamSheetAbsence.STATUS_NONE_POSSIBLE, bars = 0, reason = reason)!!
        assertEquals(BeamSheetAbsence.NONE_POSSIBLE + " - " + reason, line)
        assertFalse(line.contains("NOT APPLICABLE"))
        assertFalse(line.contains("NOT COMPUTED"))
    }

    @Test fun notApplicableNamesTheStateAndTheEnginesReason() {
        val line = BeamSheetAbsence.bentUpLine(BeamSheetAbsence.STATUS_NOT_APPLICABLE, bars = 0, reason = "A cantilever carries no bent bar.")!!
        assertEquals(BeamSheetAbsence.NOT_APPLICABLE + " - A cantilever carries no bent bar.", line)
        assertFalse(line.contains("NONE POSSIBLE"))
    }

    @Test fun designedWithNoBarIsNamedRatherThanSwallowed() {
        val line = BeamSheetAbsence.bentUpLine(BeamSheetAbsence.STATUS_DESIGNED, bars = 0, reason = "")!!
        assertEquals(BeamSheetAbsence.DESIGNED_WITHOUT_A_BAR, line)
        // Not the same line as a state the engine reached on purpose, and not silence either.
        assertFalse(line == BeamSheetAbsence.NONE_POSSIBLE)
        assertFalse(line == BeamSheetAbsence.NOT_APPLICABLE)
    }

    @Test fun noResultBorrowsNoVerdict() {
        assertEquals(BeamSheetAbsence.NOT_COMPUTED, BeamSheetAbsence.bentUpLine(null, bars = 0, reason = ""))
        assertEquals(BeamSheetAbsence.NOT_COMPUTED, BeamSheetAbsence.bentUpLine("SOMETHING_ELSE", bars = 0, reason = ""))
        // A reason with no state does not turn the not-computed line into a verdict.
        assertFalse(BeamSheetAbsence.bentUpLine(null, 0, reason)!!.contains("NONE POSSIBLE"))
    }

    @Test fun aReasonIsAppendedAndABlankOneIsNot() {
        // The line's own prefix contains " - ", so the blank-reason case is the line exactly, not a search for a dash.
        assertEquals(BeamSheetAbsence.NONE_POSSIBLE, BeamSheetAbsence.bentUpLine(BeamSheetAbsence.STATUS_NONE_POSSIBLE, 0, ""))
        assertTrue(BeamSheetAbsence.bentUpLine(BeamSheetAbsence.STATUS_NONE_POSSIBLE, 0, "  why  ")!!.endsWith(" - why"))
    }

    @Test fun topBarsAreStatedOnlyWhenTheMarkIsNotDrawn() {
        assertNull(BeamSheetAbsence.topBarsLine(topCount = 3, topDiaMm = 16.0))
        assertEquals(BeamSheetAbsence.NO_TOP_BARS, BeamSheetAbsence.topBarsLine(topCount = 0, topDiaMm = 0.0))
        // A count with no diameter draws nothing, so it owes the line as well.
        assertEquals(BeamSheetAbsence.NO_TOP_BARS, BeamSheetAbsence.topBarsLine(topCount = 3, topDiaMm = 0.0))
    }

    @Test fun everyStatusNameThisObjectKeysOnIsStillAnEnumEntry() {
        val source = listOf(
            File("src/main/java/com/civileg/app/domain/calculations/beam/BeamBentUpBars.kt"),
            File("app/src/main/java/com/civileg/app/domain/calculations/beam/BeamBentUpBars.kt")
        ).firstOrNull { it.isFile } ?: throw AssertionError("BeamBentUpBars.kt not found from " + File(".").absolutePath)
        val text = source.readText()
        val entries = Regex("enum class Status \\{([^}]*)\\}").find(text)
            ?.groupValues?.get(1)?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() }
            ?: throw AssertionError("enum class Status not found in " + source.path)
        for (name in listOf(BeamSheetAbsence.STATUS_DESIGNED, BeamSheetAbsence.STATUS_NONE_POSSIBLE, BeamSheetAbsence.STATUS_NOT_APPLICABLE)) {
            assertTrue("BeamSheetAbsence keys on $name and the engine no longer declares it", entries.contains(name))
        }
    }
}
