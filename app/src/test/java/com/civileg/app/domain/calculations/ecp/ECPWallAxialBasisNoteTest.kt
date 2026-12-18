package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.shearwall.ShearWallNoteArabic
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The wall page and the report say which axial load the 6-8-3-5 (c) test was made against.
 *
 * The engine has one axial load and no load combinations, so the threshold is applied to whatever the user entered.
 * A reader who assumes it was applied to the earthquake combination will take a credited concrete term at face value
 * on a wall the print says must neglect it. The sentence has to survive in both surfaces, and in Arabic.
 */
class ECPWallAxialBasisNoteTest {

    @Test
    fun theSentenceSaysWhichNumberTheTestUsed() {
        val note = AXIAL_BASIS_NOTE
        assertTrue("names the clause: $note", note.contains("6-8-3-5"))
        assertTrue("names the input: $note", note.contains("axial load entered"))
        assertTrue("says what to check it with: $note", note.contains("maximum axial compression"))
        assertTrue("names the combination: $note", note.contains("earthquake combination"))
    }

    @Test
    fun thePageCanWordItInArabic() {
        val arabic = ShearWallNoteArabic.reason(AXIAL_BASIS_NOTE)
        assertFalse("left in English on an Arabic page: $arabic", arabic == AXIAL_BASIS_NOTE)
        assertTrue("no Arabic script: $arabic", arabic.any { it in '\u0600'..'\u06FF' })
        assertTrue("lost the clause: $arabic", arabic.contains("6-8-3-5"))
    }
}
