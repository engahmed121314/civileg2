package com.civileg.app.domain.calculations.column

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The reading rule for a saved column shape, including the records saved before the field existed.
 *
 * The old-record cases are the point of the test: a record that carries only the isCircular boolean has to keep meaning
 * what the old page meant by it, or every project saved before today is redesigned as the wrong section the first time
 * it is opened.
 */
class ColumnShapeTest {

    @Test
    fun `a record saved before the shape field reads as the boolean meant it`() {
        // No stored name at all: the old page's false was a rectangle and its true was a circle.
        assertEquals(ColumnShape.RECTANGULAR, ColumnShape.of(null, isCircularLegacy = false))
        assertEquals(ColumnShape.CIRCULAR, ColumnShape.of(null, isCircularLegacy = true))
        // A blank string is the same record: a field that was written empty says nothing.
        assertEquals(ColumnShape.RECTANGULAR, ColumnShape.of("   ", isCircularLegacy = false))
        assertEquals(ColumnShape.CIRCULAR, ColumnShape.of("", isCircularLegacy = true))
    }

    @Test
    fun `a stored name wins over the boolean it was saved beside`() {
        // The name is the newer statement. A T is not a circle even if the old boolean was left true beside it, and a
        // rectangle is not a circle even though a caller that has not been moved onto the name may still set it.
        assertEquals(ColumnShape.TEE, ColumnShape.of("TEE", isCircularLegacy = true))
        assertEquals(ColumnShape.ELL, ColumnShape.of("ELL", isCircularLegacy = false))
        assertEquals(ColumnShape.RECTANGULAR, ColumnShape.of("RECTANGULAR", isCircularLegacy = true))
        assertEquals(ColumnShape.CIRCULAR, ColumnShape.of("CIRCULAR", isCircularLegacy = false))
        // Written in either case, and with the whitespace a text field leaves behind.
        assertEquals(ColumnShape.CIRCULAR, ColumnShape.of("circular", isCircularLegacy = false))
        assertEquals(ColumnShape.ROUNDED_RECTANGLE, ColumnShape.of(" rounded_rectangle ", isCircularLegacy = false))
    }

    @Test
    fun `a name this app does not know is refused rather than read as a rectangle`() {
        // Answering RECTANGULAR here would print a design for a section nobody chose. Nothing is guessed.
        assertNull(ColumnShape.of("HEXAGON", isCircularLegacy = false))
        assertNull(ColumnShape.of("HEXAGON", isCircularLegacy = true))
    }
}
