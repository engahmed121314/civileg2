package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.ShearWallInput
import com.civileg.app.domain.WallType
import com.civileg.app.domain.calculations.shearwall.ShearWallNoteArabic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * An ordinary ECP wall has no shear row, and that is right: the wall shear provision sits in 6-8-3, and 6-8-3-1
 * limits that section to ductile structural walls forming part of the seismic-force-resisting system. The print
 * gives no wall shear clause outside that section.
 *
 * What was wrong was the silence. The page said the capacity was "not established" without saying why, which reads
 * as a missing read rather than a scoped clause. The refusal now names the scope, and this holds it to that: the
 * reason is on the page, it names 6-8-3 and the scope, no shear row is invented for an ordinary wall, and the Arabic
 * page carries the same sentence.
 */
class ShearWallOrdinaryWallShearRefusalTest {

    private val engine = ECPShearWall()

    /** Ordinary wall, Vu 800 kN against 0.25 Nu = 500 kN, so the 6-5-3-6 waiver does not apply. */
    private val notExempt = ShearWallInput(
        wallType = WallType.ORDINARY, wallLength = 4000.0, wallThickness = 300.0, wallHeight = 3000.0,
        numberOfStories = 1, axialLoad = 2000.0, shearForce = 800.0, bendingMoment = 3000.0,
        fcu = 30.0, fy = 400.0, fyv = 400.0
    )

    @Test
    fun `the refusal names the scope clause and not just the absence`() {
        val r = engine.designWall(notExempt)
        val refusal = r.codeNotes.firstOrNull { it.startsWith("Not exempt under 6-5-3-6") }
        assertTrue("the ordinary wall refusal did not print: ${r.codeNotes}", refusal != null)
        val note = refusal!!
        assertTrue("the refusal does not name 6-8-3: $note", note.contains("6-8-3"))
        assertTrue("the refusal does not name the scope: $note", note.contains("seismic-force-resisting system"))
        assertTrue("the refusal does not say the print has no clause outside that section: $note",
            note.contains("no wall shear clause outside that section"))
        assertTrue("the refusal does not say the capacity is not established: $note",
            note.contains("not established"))
    }

    @Test
    fun `no shear strength row is invented for an ordinary wall`() {
        val r = engine.designWall(notExempt)
        assertTrue(
            "an ordinary wall now reports a shear strength row: ${r.safetyChecks.map { it.name }}",
            r.safetyChecks.none { it.name.startsWith("Wall shear") }
        )
    }

    @Test
    fun `the refusal has an Arabic twin that keeps the scope`() {
        val note = engine.designWall(notExempt).codeNotes.first { it.startsWith("Not exempt under 6-5-3-6") }
        val ar = ShearWallNoteArabic.note(note)
        assertNotEquals("the ordinary wall refusal would print in English on the Arabic page", note, ar)
        assertTrue("the Arabic refusal lost 6-8-3: $ar", ar!!.contains("6-8-3"))
        assertTrue("the Arabic refusal lost the scope: $ar", ar.contains("نظام مقاومة الزلازل"))
        assertEquals("the Arabic refusal is not a full sentence", true, ar.length > 40)
    }

    @Test
    fun `the exempt branch still says the check may be dispensed with`() {
        // Vu 400 kN against 0.25 Nu = 500 kN: 6-5-3-6 (a) applies and no refusal sentence should print.
        val exempt = notExempt.copy(shearForce = 400.0)
        val r = engine.designWall(exempt)
        assertTrue(
            "the exemption row did not print: ${r.safetyChecks.map { it.name }}",
            r.safetyChecks.any { it.name.startsWith("6-5-3-6") && it.isSafe }
        )
        assertTrue(
            "the refusal printed on an exempt wall: ${r.codeNotes}",
            r.codeNotes.none { it.startsWith("Not exempt under 6-5-3-6") }
        )
    }
}
