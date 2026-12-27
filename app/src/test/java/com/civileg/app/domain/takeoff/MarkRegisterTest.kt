// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.takeoff

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * One element, one mark, from the drawing through the takeoff to the schedule.
 *
 * The prefixes here are the office's own where its sheets show them; a sheet with no prefix gets no mark rather than
 * a guessed letter, because a wrong letter looks like a different element instead of looking wrong.
 */
class MarkRegisterTest {

    private fun register() = MarkRegister.empty(MarkPrefixes.officeTakeoff())

    @Test
    fun anElementGetsItsSheetsNextMark() {
        var r = register()
        r = r.register("f1", TakeoffSheet.REINFORCED_FOOTINGS)
        r = r.register("f2", TakeoffSheet.REINFORCED_FOOTINGS)
        r = r.register("c1", TakeoffSheet.GROUND_COLUMNS)
        assertEquals("ق1", r.markOf("f1"))
        assertEquals("ق2", r.markOf("f2"))
        assertEquals("ع1", r.markOf("c1"))
        assertTrue(r.isConsistent())
    }

    @Test
    fun registeringTheSameElementTwiceDoesNotGiveItASecondMark() {
        var r = register().register("f1", TakeoffSheet.REINFORCED_FOOTINGS)
        r = r.register("f1", TakeoffSheet.REINFORCED_FOOTINGS)
        assertEquals(1, r.elements().size)
        assertEquals("ق1", r.markOf("f1"))
    }

    @Test
    fun aSheetWithNoLetterInTheConventionGetsNoMark() {
        val r = register().register("s1", TakeoffSheet.SLAB)
        assertNull(r.markOf("s1"))
        assertNull(r.nextMark(TakeoffSheet.SLAB))
        assertTrue(r.elements().isEmpty())
    }

    @Test
    fun twoElementsCannotCarryOneMark() {
        var r = register()
            .register("f1", TakeoffSheet.REINFORCED_FOOTINGS)
            .register("f2", TakeoffSheet.REINFORCED_FOOTINGS)
        // f2 is already ق2: renaming it onto f1's mark is refused, and the register is left as it was.
        val after = r.rename("f2", "ق1")
        assertEquals("ق2", after.markOf("f2"))
        assertTrue(after.isConsistent())
        assertEquals(2, after.elements().size)

        // Its own mark, or one nothing else holds, is accepted.
        assertEquals("ق7", after.rename("f2", "ق7").markOf("f2"))
        assertEquals("ق2", after.rename("f2", "  ").markOf("f2"))
        r = after
        assertTrue(r.isConsistent())
    }

    @Test
    fun theNextMarkRunsOnFromWhatIsRegisteredSoARemovedMarkIsNotHandedOutAgain() {
        var r = register()
            .register("f1", TakeoffSheet.REINFORCED_FOOTINGS)
            .register("f2", TakeoffSheet.REINFORCED_FOOTINGS)
            .register("f3", TakeoffSheet.REINFORCED_FOOTINGS)
        r = r.remove("f3")
        assertEquals("ق3", r.nextMark(TakeoffSheet.REINFORCED_FOOTINGS))
        assertEquals("ق2", r.markOf("f2"))
        assertNull(r.markOf("f3"))
    }

    @Test
    fun aMarkFindsItsElementAndAnElementFindsItsMark() {
        val r = register()
            .register("f1", TakeoffSheet.REINFORCED_FOOTINGS)
            .register("b1", TakeoffSheet.BEAMS)
        val element = r.elementOf("ك1")
        assertEquals("b1", element?.elementId)
        assertEquals(TakeoffSheet.BEAMS, element?.sheet)
        assertEquals("ك1", r.markOf("b1"))
        assertNull(r.elementOf("Z9"))
    }

    @Test
    fun thePlateConventionNumbersAColumnC1AndSoOn() {
        var r = MarkRegister.empty(MarkPrefixes.plate())
        r = r.register("c1", TakeoffSheet.GROUND_COLUMNS).register("c2", TakeoffSheet.GROUND_COLUMNS)
        assertEquals("C1", r.markOf("c1"))
        assertEquals("C2", r.markOf("c2"))
        // The plate table carries only what is evidenced: a footing has no plate prefix yet.
        assertNull(r.register("f1", TakeoffSheet.REINFORCED_FOOTINGS).markOf("f1"))
        assertEquals(MarkConvention.PLATE, r.convention)
    }

    @Test
    fun theRegisterComesBackFromASaveWithEveryMarkItHad() {
        val r = register()
            .register("f1", TakeoffSheet.REINFORCED_FOOTINGS)
            .register("c1", TakeoffSheet.GROUND_COLUMNS)
            .register("b1", TakeoffSheet.BEAMS)
        val restored = MarkRegister.decode(r.encode(), MarkPrefixes.officeTakeoff())
        assertEquals(r.elements(), restored.elements())
        assertEquals("ع1", restored.markOf("c1"))
        assertEquals(MarkConvention.TAKEOFF, restored.convention)
        assertFalse(restored.encode().isBlank())
    }

    @Test
    fun aSaveThatIsNotThisRegisterGivesAnEmptyOneRatherThanThrowing() {
        assertTrue(MarkRegister.decode("", MarkPrefixes.officeTakeoff()).elements().isEmpty())
        assertTrue(MarkRegister.decode("nonsense", MarkPrefixes.plate()).elements().isEmpty())
    }
}
