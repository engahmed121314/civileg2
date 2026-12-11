package com.civileg.app.domain.calculations.shearwall

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The sentence the page shows instead of a design names what is missing, in the order the fields appear, in both
 * languages, and it names a blank wall class the same way it names a blank dimension.
 */
class ShearWallMissingInputsTest {

    @Test
    fun `a blank class and a blank dimension read correctly in one sentence`() {
        val s = ShearWallMissingInputs.sentence(
            listOf(ShearWallMissingInputs.wallClass, ShearWallMissingInputs.wallLength)
        )
        assertEquals(
            "Not calculated. Missing: " +
                "Wall class (is the wall part of the lateral earthquake-resisting system?), Wall length" +
                " / لم يتم الحساب. ناقص: " +
                "نوع الحائط (هل الحائط جزء من نظام مقاومة الزلازل الجانبي؟)، طول الحائط",
            s
        )
        // the old sentence said what kind of value it wanted, which is wrong for a question that is not a number
        assertFalse(s, s.contains("Enter a number for"))
    }

    @Test
    fun `the class is listed before any dimension whatever order the caller builds`() {
        val reversed = ShearWallMissingInputs.sentence(
            listOf(ShearWallMissingInputs.wallLength, ShearWallMissingInputs.wallClass)
        )
        assertTrue(reversed, reversed.indexOf("Wall class") < reversed.indexOf("Wall length"))
        // and the Arabic half follows the same order
        val arabic = reversed.substringAfter("/ لم يتم الحساب. ناقص: ")
        assertTrue(arabic, arabic.indexOf("نوع الحائط") < arabic.indexOf("طول الحائط"))
    }

    @Test
    fun `the coupling question is its own item, asked after the role`() {
        val s = ShearWallMissingInputs.sentence(
            listOf(ShearWallMissingInputs.couplingBeams, ShearWallMissingInputs.wallThickness)
        )
        assertTrue(s, s.contains("Coupling beams (is the wall linked to an adjacent wall by coupling beams?)"))
        assertTrue(s, s.contains("كمرات الربط"))
        assertFalse(s, s.contains("Wall class"))
        assertTrue(s, s.indexOf("Coupling beams") < s.indexOf("Wall thickness"))
    }

    @Test
    fun `every name the page can report has both languages`() {
        listOf(
            ShearWallMissingInputs.wallClass, ShearWallMissingInputs.couplingBeams,
            ShearWallMissingInputs.wallLength, ShearWallMissingInputs.wallThickness,
            ShearWallMissingInputs.storyHeight, ShearWallMissingInputs.numberOfStories,
            ShearWallMissingInputs.axialLoad, ShearWallMissingInputs.shearForce,
            ShearWallMissingInputs.bendingMoment, ShearWallMissingInputs.concreteStrength,
            ShearWallMissingInputs.fy, ShearWallMissingInputs.fyv, ShearWallMissingInputs.clearCover
        ).forEach {
            assertFalse(it.english, it.english.isBlank())
            assertFalse(it.arabic, it.arabic.isBlank())
        }
    }

    @Test
    fun `an unknown name keeps its place after the listed ones`() {
        val unknown = MissingInput("Something new", "شيء جديد")
        val ordered = ShearWallMissingInputs.inPageOrder(
            listOf(unknown, ShearWallMissingInputs.wallLength)
        )
        assertEquals(ShearWallMissingInputs.wallLength, ordered.first())
        assertEquals(unknown, ordered.last())
    }
}
