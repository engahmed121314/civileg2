package com.civileg.app.domain.calculations.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The flat slab's punching line, asserted in all four states and in both halves of each.
 *
 * Every case names the sentence it must print and the sentence another state owns, because a positive-only test passes
 * a line that prints the right words for the wrong state: the safe sentence and the failing one share the word
 * PUNCHING, and the stud line shares the prefix with both.
 */
class FlatSlabPunchingLineTest {

    private val studs = "PUNCHING STUDS: 12\u03C610@150 (SCHEMATIC)"

    @Test fun aDesignedRingIsTheWholeLine() {
        val line = FlatSlabPunchingLine.of(studs, computed = true, ok = true)
        assertEquals(studs, line)
        // The ring is shear reinforcement, so the concrete-alone claim must not appear beside it.
        assertFalse(line.contains("CONCRETE ALONE"))
    }

    @Test fun concreteAloneCarryingVuClaimsNoReinforcementIsRequired() {
        val line = FlatSlabPunchingLine.of(null, computed = true, ok = true)
        assertEquals(FlatSlabPunchingLine.CONCRETE_ALONE_OK, line)
        assertTrue(line.contains("NO SHEAR REINFORCEMENT REQUIRED"))
        assertFalse(line.contains("FAILS"))
        assertFalse(line.contains("NONE DESIGNED"))
    }

    @Test fun concreteAloneFailingClaimsReinforcementIsRequiredAndNoneIsDesigned() {
        val line = FlatSlabPunchingLine.of(null, computed = true, ok = false)
        assertEquals(FlatSlabPunchingLine.CONCRETE_ALONE_FAILS, line)
        assertTrue(line.contains("FAILS"))
        assertTrue(line.contains("SHEAR REINFORCEMENT REQUIRED"))
        assertTrue(line.contains("NONE DESIGNED"))
        // The safe sentence's claim is the opposite one and must not be printed on a failing check.
        assertFalse(line.contains("NO SHEAR REINFORCEMENT REQUIRED"))
    }

    @Test fun aCheckThatDidNotRunBorrowsNoVerdict() {
        val line = FlatSlabPunchingLine.of(null, computed = false, ok = true)
        assertEquals(FlatSlabPunchingLine.NOT_COMPUTED, line)
        assertFalse(line.contains("CARRY"))
        assertFalse(line.contains("REQUIRED"))
        // ok is true here and the line still does not read as the safe verdict.
        assertFalse(line == FlatSlabPunchingLine.CONCRETE_ALONE_OK)
    }

    @Test fun aDesignedRingIsNotPrintedForACheckThatDidNotRun() {
        assertEquals(FlatSlabPunchingLine.NOT_COMPUTED, FlatSlabPunchingLine.of(studs, computed = false, ok = false))
    }
}
