package com.civileg.app.domain.calculations

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The mechanism that keeps the Arabic beside the English instead of choosing one by the device.
 *
 * Two cases matter most, and they are the two a screen can fail: the app is English and the page must show the engine's
 * English unchanged, and the app is Arabic with nothing collected and the page must show the English rather than go
 * blank.
 */
class EngineNoteArabicTest {

    @Test
    fun fsTEmitsTheEnglishAndKeepsTheArabic() {
        EngineNoteArabic.begin()
        val note = fsT("ملاحظة عربية", "An English note")
        assertEquals("the engine emits the English", "An English note", note)
        val map = EngineNoteArabic.snapshot()
        assertEquals("the Arabic is kept beside it", "ملاحظة عربية", map["An English note"])
        EngineNoteArabic.clear()
    }

    @Test
    fun oneResultDoesNotReadAnotherResultsArabic() {
        EngineNoteArabic.begin()
        fsT("أول", "first note")
        val first = EngineNoteArabic.snapshot()

        EngineNoteArabic.begin() // a second design starts
        fsT("ثانٍ", "second note")
        val second = EngineNoteArabic.snapshot()

        assertEquals(setOf("first note"), first.keys)
        assertEquals(setOf("second note"), second.keys)
        EngineNoteArabic.clear()
    }

    @Test
    fun theEnglishScreenShowsTheEngineEnglishAndTheArabicScreenShowsArabic() {
        val notes = listOf("first note", "second note")
        val arabic = mapOf("first note" to "أول", "second note" to "ثانٍ")
        assertEquals("English screen: unchanged", notes, EngineNoteArabic.display(notes, arabic, isArabic = false))
        assertEquals("Arabic screen: the Arabic", listOf("أول", "ثانٍ"), EngineNoteArabic.display(notes, arabic, isArabic = true))
    }

    @Test
    fun anArabicScreenWithNothingCollectedNeverGoesBlank() {
        val notes = listOf("first note", "second note")
        assertEquals("no Arabic collected: the English shows",
            notes, EngineNoteArabic.display(notes, emptyMap(), isArabic = true))
        assertEquals("partly collected: the rest still shows English",
            listOf("أول", "second note"),
            EngineNoteArabic.display(notes, mapOf("first note" to "أول"), isArabic = true))
    }

    @Test
    fun theFirstArabicGivenForAnEnglishNoteWins() {
        EngineNoteArabic.begin()
        fsT("الأول", "same note")
        fsT("الثاني", "same note")
        assertEquals("first wins", "الأول", EngineNoteArabic.snapshot()["same note"])
        EngineNoteArabic.clear()
    }

    @Test
    fun nothingIsCollectedOutsideAStartedResult() {
        EngineNoteArabic.clear()
        val note = fsT("خارج", "outside a result")
        assertEquals("still English", "outside a result", note)
        assertTrue("and nothing was kept", EngineNoteArabic.snapshot().isEmpty())
    }

    @Test
    fun theGateIsTheWholeJustificationForTheChange() {
        EngineNoteArabic.clear()
        assertEquals("outside a build: an Arabic surface still gets Arabic",
            "عربي", fsTWith("عربي", "English") { true })
        assertEquals("outside a build: an English surface gets English",
            "English", fsTWith("عربي", "English") { false })

        EngineNoteArabic.collect {
            assertEquals("inside a build: English whatever the device says",
                "English", fsTWith("عربي", "English") { true })
            assertEquals("and the Arabic is kept beside it", "عربي", EngineNoteArabic.snapshot()["English"])
        }
    }

    @Test
    fun aBuildThatThrowsDoesNotLeaveTheThreadCollecting() {
        EngineNoteArabic.clear()
        try {
            EngineNoteArabic.collect<Unit> { throw IllegalStateException("a validation guard") }
        } catch (e: IllegalStateException) {
            // the guard threw, as it does on bad input
        }
        assertFalse("nothing is left collecting", EngineNoteArabic.isCollecting())
        assertTrue("and nothing was kept", EngineNoteArabic.snapshot().isEmpty())
        assertEquals("so the surface picks by the device again",
            "عربي", fsTWith("عربي", "English") { true })
    }

    @Test
    fun aBuildInsideABuildLeavesTheOuterOneCollecting() {
        EngineNoteArabic.clear()
        EngineNoteArabic.collect {
            fsT("خارجي", "outer note")

            EngineNoteArabic.collect {
                fsT("داخلي", "inner note")
                assertEquals("the inner build has only its own", setOf("inner note"), EngineNoteArabic.snapshot().keys)
            }

            assertTrue("the outer build is still collecting", EngineNoteArabic.isCollecting())
            fsT("خارجي ثانٍ", "outer note two")
            assertEquals("and has its own notes, inner one excluded",
                setOf("outer note", "outer note two"), EngineNoteArabic.snapshot().keys)
        }
        assertFalse("nothing is left collecting after the outer build", EngineNoteArabic.isCollecting())
    }
}
