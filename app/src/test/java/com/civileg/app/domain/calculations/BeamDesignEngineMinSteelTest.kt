package com.civileg.app.domain.calculations

import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The first-principles flexure path's minimum steel. ECP 203/2025 Eq [4-9] on b d is
 * 0.225 sqrt(f_cu)/f_y, not less than 1.1/f_y: at f_cu 30 and f_y 420 that is 0.002934, i.e. 0.293 %,
 * and 418 mm2 on 250 x 570. The expression this replaces, max(0.26 sqrt(f_cu)/f_y, 0.0013), gave
 * 0.339 % and 483 mm2 on the same section. The ACI branch is not touched and is pinned here so that
 * it stays untouched.
 */
class BeamDesignEngineMinSteelTest {

    private val b = 250.0
    private val d = 570.0

    @Test
    fun ecpMinimumIsEq49OnTheSection() {
        val r = BeamDesignEngine.designFlexure(b, d, 20.0, 30.0, 420.0, DesignCode.ECP, 16)
        assertEquals("0.225 sqrt(30) / 420 x 250 x 570", 418.1, r.asMin, 1.0)
        val note = r.codeNotes.firstOrNull { it.startsWith("Minimum reinforcement applied") }
        assertTrue("the note prints the ratio it used, not a formula: $note", note != null)
        assertTrue(
            "the note names the equation the minimum comes from, so a wording change cannot drop the cite: $note",
            note!!.contains("ECP 203-2025 Eq 4-9")
        )
        assertTrue("0.293 %", note.contains("0.293%"))
    }

    @Test
    fun aciMinimumIsUnchanged() {
        val r = BeamDesignEngine.designFlexure(b, d, 20.0, 30.0, 420.0, DesignCode.ACI, 16)
        assertEquals("max(0.25 sqrt(0.8x30)/420, 1.4/420) x 250 x 570", 475.0, r.asMin, 1.0)
    }
}
