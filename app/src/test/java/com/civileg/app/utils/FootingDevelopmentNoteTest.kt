// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.utils

import com.civileg.app.utils.FootingDevelopmentNote.Bar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The footing anchorage note, one builder for three sheets.
 *
 * The ECP numbers are hand-pinned from Eq. 4-66, not read back from the builder: Ld = alpha*beta*eta*(fy/gammaS)/(4*fbu)*db
 * with fbu = 0.30*sqrt(fcu/1.5), alpha 1.0 (straight), beta 0.75 (ribbed), eta 1.0, gammaS 1.15.
 *   fy 400, fcu 30, db 16: fbu = 0.30*sqrt(20) = 1.3416 MPa; Ld = 0.75*(400/1.15)/(4*1.3416)*16 = 777.8 mm, above the
 *     item (ج) minimum max(40 db, 300) = 640 mm, so 778 mm governs.
 *   fy 240, fcu 30, db 16: the same fbu, Ld = 0.75*(240/1.15)/(4*1.3416)*16 = 466.7 mm, below the minimum, so 640 mm
 *     governs. This is the case the drawing file's private Table 4-9 factor got wrong: it printed 35 db = 560 mm.
 */
class FootingDevelopmentNoteTest {

    private fun one(code: String, fy: Double, fcu: Double, db: Double, available: Double) =
        FootingDevelopmentNote.notes(code, fy, fcu, listOf(Bar("1", db, available))).single()

    @Test
    fun `the ECP length is the formula with its clause and factors`() {
        val s = one("ECP", fy = 400.0, fcu = 30.0, db = 16.0, available = 900.0)
        assertTrue("required length from the formula: $s", s.contains("required ld 778 mm"))
        assertTrue("the clause that produced it: $s", s.contains("ECP 203") && s.contains("Eq. 4-66"))
        assertTrue("the factors that produced it: $s", s.contains("alpha=1.0") && s.contains("beta=0.75") && s.contains("eta=1.0"))
        assertTrue("the available length and the verdict: $s", s.contains("available 900 mm") && s.contains("OK"))
    }

    @Test
    fun `the code minimum governs a low grade bar and the note says so`() {
        val s = one("ECP", fy = 240.0, fcu = 30.0, db = 16.0, available = 600.0)
        assertTrue("40 db = 640 mm governs the 466.7 mm formula: $s", s.contains("required ld 640 mm"))
        assertTrue("the minimum is named: $s", s.contains("minimum"))
        assertTrue("640 mm is more than the 600 mm available: $s", s.contains("NOT SATISFIED"))
    }

    @Test
    fun `a bar that exactly fits passes and one millimetre short does not`() {
        val fits = one("ECP", fy = 400.0, fcu = 30.0, db = 16.0, available = 777.8)
        val short = one("ECP", fy = 400.0, fcu = 30.0, db = 16.0, available = 777.7)
        assertTrue("777.8 mm available covers a 777.8 mm requirement: $fits", fits.endsWith("OK"))
        assertTrue("777.7 mm does not: $short", short.endsWith("NOT SATISFIED"))
    }

    @Test
    fun `SBC prints no length and names the f'c it would need`() {
        val s = one("SBC", fy = 400.0, fcu = 30.0, db = 16.0, available = 900.0)
        assertTrue("no required length is printed: $s", s.contains("NOT COMPUTED"))
        assertFalse("no number is offered for ld: $s", s.contains("required ld 7"))
        assertTrue("the table that needs f'c is named: $s", s.contains("SBC Table 25.4.2.2"))
        assertTrue("the strength the page does hold is printed: $s", s.contains("fcu = 30.0 MPa"))
        assertTrue("the available length is still printed: $s", s.contains("available 900 mm"))
    }

    @Test
    fun `ACI names ACI and never SBC`() {
        val s = one("ACI", fy = 420.0, fcu = 30.0, db = 16.0, available = 900.0)
        assertTrue("ACI's own clause: $s", s.contains("ACI 318 25.4.2.3"))
        assertFalse("an ACI design must not cite an SBC table: $s", s.contains("SBC"))
        assertTrue(s.contains("NOT COMPUTED"))
    }

    @Test
    fun `two marks are named together with both available lengths`() {
        val lines = FootingDevelopmentNote.notes("SBC", 400.0, 30.0, listOf(Bar("1", 16.0, 900.0), Bar("2", 16.0, 1200.0)))
        assertEquals("one sentence covers both marks", 1, lines.size)
        assertTrue("both marks named: ${lines[0]}", lines[0].contains("marks 1 and 2"))
        assertTrue("both lengths named: ${lines[0]}", lines[0].contains("900 mm and 1200 mm"))
    }

    @Test
    fun `ECP prints one line per mark`() {
        val lines = FootingDevelopmentNote.notes("ECP", 400.0, 30.0, listOf(Bar("1", 16.0, 900.0), Bar("2", 20.0, 600.0)))
        assertEquals(2, lines.size)
        assertTrue(lines[0].contains("mark 1"))
        assertTrue(lines[1].contains("mark 2"))
        assertTrue("the 20 mm bar needs 972 mm and has 600: ${lines[1]}", lines[1].contains("required ld 972 mm"))
        assertTrue(lines[1].contains("NOT SATISFIED"))
    }

    @Test
    fun `a bar with no length to develop gets the reason and no number`() {
        for (available in listOf(0.0, -75.0)) {
            val s = one("ECP", fy = 400.0, fcu = 30.0, db = 16.0, available = available)
            assertTrue("the reason is named: $s", s.contains("no length to develop"))
            assertTrue("the geometry is named: $s", s.contains("the column face is at the bar's end"))
            assertFalse("no length is offered: $s", s.contains("required ld"))
            assertFalse("no comparison is offered: $s", s.contains("OK"))
            assertFalse("no comparison is offered: $s", s.contains("NOT SATISFIED"))
        }
    }

    @Test
    fun `the clamp does not silence the bars that do have a length`() {
        val lines = FootingDevelopmentNote.notes(
            "ECP", 400.0, 30.0,
            listOf(Bar("pad 1 at the property line", 16.0, -75.0), Bar("pad 1 away from it", 16.0, 900.0))
        )
        assertEquals(2, lines.size)
        assertTrue(lines[0].contains("no length to develop"))
        assertTrue("the far side is still checked: ${lines[1]}", lines[1].contains("required ld 778 mm") && lines[1].endsWith("OK"))
    }

    @Test
    fun `no materials means no sentence at all`() {
        assertTrue(FootingDevelopmentNote.notes("ECP", 0.0, 30.0, listOf(Bar("1", 16.0, 900.0))).isEmpty())
        assertTrue(FootingDevelopmentNote.notes("ECP", 400.0, 0.0, listOf(Bar("1", 16.0, 900.0))).isEmpty())
        assertTrue(FootingDevelopmentNote.notes("ECP", 400.0, 30.0, emptyList()).isEmpty())
    }
}
