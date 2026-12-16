package com.civileg.app.domain.calculations

import com.civileg.app.domain.entities.CrackWidthNotComputedReason
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ACI 318-14 and SBC 304-CR-18 24.3.2 limit a bar spacing, not a crack width, and the row the live beam page prints
 * has to say which of the two it is and which code's table it was read from.
 *
 * The numbers here are hand-derived from Table 24.3.2: s <= the lesser of 380 (280 / fs) - 2.5 cc and 300 (280 / fs).
 * With fs taken as the (2/3)fy that 24.3.2.1 permits, fy = 400 MPa gives fs = 266.67 MPa, 280/fs = 1.05, so the first
 * limit is 380 x 1.05 - 2.5 x 40 = 299 mm and the second is 300 x 1.05 = 315 mm: the lesser is 299 mm.
 */
class CrackSpacingCheckTest {

    // 300 wide, 40 mm cover, one 16 mm bar on the tension face: the clear width is 220 mm and a single bar has no
    // neighbour to be spaced from, so the spacing it provides is 220 + 16 = 236 mm.
    private fun check(
        codeName: String = "SBC 304-CR-18",
        clause: String = CrackSpacing.SBC_24_3_2,
        sourceNote: String = "",
        width: Double = 300.0,
        cover: Double = 40.0,
        bars: Int = 1,
        barDia: Double = 16.0,
        area: Double = 201.0,
        d: Double = 544.0,
        moment: Double = 60.0,
        fy: Double = 400.0
    ) = CrackSpacingCheck.of(
        codeName = codeName, clause = clause, sourceNote = sourceNote,
        sectionWidthMm = width, coverMm = cover, numberOfBars = bars, barDiameterMm = barDia,
        steelAreaMm2 = area, effectiveDepthMm = d, serviceMomentKnm = moment, fyMpa = fy
    )

    @Test
    fun `the spacing the section provides is measured against the table, and no width is printed`() {
        val r = check()
        assertTrue("the row must carry a spacing", r.hasSpacing)
        assertEquals("one 16 mm bar in a 300 mm section with 40 mm cover", 236.0, r.spacingProvidedMm!!, 1e-9)
        assertNull("a spacing is not a width", r.calculatedWidth)
        assertEquals("no width, no allowable width", 0.0, r.allowableWidth, 0.0)
        assertNull("a spacing was produced, so nothing is missing", r.notComputed)
        // fs = 60e6 / (201 x 0.875 x 544) = 627 MPa, so the first limit is 380 x (280/627) - 100 = 69.7 mm and it
        // governs: a single bar spanning 236 mm fails it.
        assertEquals(69.7, r.spacingMaxMm!!, 0.1)
        assertFalse("236 mm against 69.7 mm is not safe", r.isSafe)
    }

    @Test
    fun `with no service moment the stress is the 2 over 3 fy the clause permits, and the row says so`() {
        val r = check(moment = 0.0, fy = 400.0)
        assertEquals("299 mm from the table at fs = (2/3)fy", 299.0, r.spacingMaxMm!!, 0.01)
        assertTrue(
            "a permitted stress is not a computed one: the row says which it used",
            r.codeReference.contains("not a computed stress")
        )
        assertTrue("236 mm against 299 mm passes", r.isSafe)
    }

    @Test
    fun `no service moment and no fy is a named not-run, not a pass`() {
        val r = check(moment = 0.0, fy = 0.0)
        assertEquals(CrackWidthNotComputedReason.ZERO_SERVICE_MOMENT, r.notComputed)
        assertFalse("a check that did not run cannot read as safe", r.isSafe)
    }

    @Test
    fun `no provided steel is a named not-run`() {
        val r = check(area = 0.0, bars = 0)
        assertEquals(CrackWidthNotComputedReason.NO_PROVIDED_STEEL, r.notComputed)
        assertFalse(r.isSafe)
    }

    @Test
    fun `no effective depth is a named not-run`() {
        val r = check(d = 0.0)
        assertEquals(CrackWidthNotComputedReason.NO_EFFECTIVE_DEPTH, r.notComputed)
        assertFalse(r.isSafe)
    }

    @Test
    fun `each code is cited by its own table, and neither names the other code`() {
        val aci = check(
            codeName = "ACI 318-14",
            clause = CrackSpacing.ACI_24_3_2,
            sourceNote = "read through the SBC reproduction"
        )
        assertEquals("the clause is the caller's, not a default", CrackSpacing.ACI_24_3_2, aci.clause)
        assertTrue("the citation names the ACI table", aci.codeReference.startsWith("ACI 318-14 Table 24.3.2"))
        assertTrue("the source note is carried", aci.codeReference.endsWith("read through the SBC reproduction"))
        assertFalse("an ACI beam is not judged by ECP's table", aci.codeReference.contains("ECP"))

        val sbc = check()
        assertEquals(CrackSpacing.SBC_24_3_2, sbc.clause)
        assertTrue(sbc.codeReference.startsWith("SBC 304-CR-18 Table 24.3.2"))
        assertFalse("an SBC beam is not judged by ECP's table", sbc.codeReference.contains("ECP"))
        assertFalse("nor by ECP's exposure limit", sbc.codeReference.contains("Table 4-11"))
    }

    @Test
    fun `the provided spacing is the advanced pages' arithmetic, over the gaps plus one diameter`() {
        assertEquals("300 wide, 40 cover, 3 x 16 mm", 102.0, CrackSpacing.spacingProvidedMm(300.0, 40.0, 3, 16.0), 1e-9)
        assertEquals("a single bar is the clear width plus its own diameter", 236.0, CrackSpacing.spacingProvidedMm(300.0, 40.0, 1, 16.0), 1e-9)
        assertEquals("400 wide, 50 cover, 5 x 20 mm", 70.0, CrackSpacing.spacingProvidedMm(400.0, 50.0, 5, 20.0), 1e-9)
    }
}
