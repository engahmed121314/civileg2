package com.civileg.app.domain.calculations.shearwall

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The wall page does not design without hu or d.
 *
 * Both used to be optional: the page designed and the engine printed "not entered" on the result afterwards. These
 * cases are the refusal, the sentence a reader sees, and the two things that must not happen - a defaulted depth or a
 * clear height taken from the storey height.
 */
class ShearWallRequiredInputsTest {

    private fun check(hu: String, d: String, ductile: Boolean = true, wallLength: Double = 4000.0) =
        ShearWallRequiredInputs.check(hu, d, ductile, wallLength)

    @Test
    fun aDuctileWallWithoutAClearHeightIsRefused() {
        val r = check(hu = "", d = "3600")
        assertEquals(ShearWallRequiredInputs.Field.CLEAR_HEIGHT, r?.field)
        assertEquals(ShearWallRequiredInputs.CLEAR_HEIGHT_REQUIRED_EN, r?.messageEn)
        assertTrue("the sentence must say it is not the storey height: ${r?.messageEn}",
            r!!.messageEn.contains("not the storey height"))
    }

    @Test
    fun aWallWithoutADepthIsNotRefused() {
        // d is an advanced input a simple user cannot answer, so it does not gate the page: the wall-shear row is
        // absent from the result until it is given, and the wall designs everything else.
        assertNull("a blank depth must not stop the design", check(hu = "2700", d = ""))
    }

    @Test
    fun anOrdinaryWallDoesNotNeedADepth() {
        assertNull("an ordinary wall is designed by 6-5 and never reads d", check(hu = "2700", d = "", ductile = false))
    }

    @Test
    fun aTypedDepthOutOfRangeIsStillRefusedOnAnOrdinaryWall() {
        val r = check(hu = "2700", d = "5000", ductile = false, wallLength = 4000.0)
        assertEquals(ShearWallRequiredInputs.Field.SHEAR_DEPTH, r?.field)
    }

    @Test
    fun aClearHeightOfZeroIsRefusedWithItsOwnSentence() {
        val r = check(hu = "0", d = "3600")
        assertEquals(ShearWallRequiredInputs.Field.CLEAR_HEIGHT, r?.field)
        assertTrue("${r?.messageEn}", r!!.messageEn.contains("greater than 0"))
    }

    @Test
    fun aCompleteWallIsNotRefused() {
        assertNull(check(hu = "2700", d = "3600"))
    }

    @Test
    fun bothSentencesExistInArabicToo() {
        assertTrue(ShearWallRequiredInputs.CLEAR_HEIGHT_REQUIRED_AR.any { it in '\u0600'..'\u06FF' })
        assertTrue(ShearWallRequiredInputs.SHEAR_DEPTH_INVALID_AR.any { it in '\u0600'..'\u06FF' })
        assertTrue(ShearWallRequiredInputs.CLEAR_HEIGHT_REQUIRED_AR.contains("hu"))
        assertTrue(ShearWallRequiredInputs.SHEAR_DEPTH_INVALID_AR.contains("d"))
    }
}
