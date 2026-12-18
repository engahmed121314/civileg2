package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Every beam designs its links on the cracked share of Eq [4-30] and is then raised to the 6-1-2-2-4(a) minimum.
 *
 * The concrete-only case of 6-1-2-2-4(d)(2) is not taken: the clause requires the web to satisfy Eq [4-41] as well,
 * and that equation is not computable from the print we hold. A beam under the uncracked capacity therefore no longer
 * reports "minimum per code" as though the concrete alone carried the shear.
 *
 * Hand numbers, fcu = 30, gamma_c = 1.5, gamma_s = 1.15, fy = 420:
 *   q_cu(cracked)   = 0.12 sqrt(30/1.5) = 0.5367 N/mm2
 *   q_cu(uncracked) = 0.16 sqrt(30/1.5) = 0.7155 N/mm2
 *   b = 250, d = 850: capacity 152.1 kN, excess at Vu 130 kN = 15 961 N, designed 51.4 mm2/m
 *   b = 600, d = 850: capacity 364.9 kN, excess at Vu 360 kN = 86 305 N, designed 278.0 mm2/m
 *   minimum (a): max(0.4/fy * b, 5 phi 8 per metre = 251.3) -> 251.3 at b = 250, 571.4 at b = 600
 */
class BeamShearCrackedBasisTest {

    private val beam = ECPBeam()

    private fun shear(width: Double, vuKn: Double, h: Double) = beam.calculateShearReinforcement(
        fcu = 30.0, fy = 420.0, width = width, effectiveDepth = 850.0,
        designShear = vuKn, axialLoad = 0.0, loadCombination = LoadCombination.DEAD_LIVE,
        totalDepthMm = h
    )

    @Test
    fun `a deep beam under the uncracked capacity is designed on the cracked basis, not told the concrete suffices`() {
        val r = shear(width = 250.0, vuKn = 130.0, h = 900.0)
        assertTrue(
            "the basis must be named on screen: ${r.warnings}",
            r.warnings.any { it.contains("cracked share") }
        )
        assertFalse(
            "and the old minimum-as-basis sentence must be gone: ${r.warnings}",
            r.warnings.any { it.contains("at minimum per code") }
        )
        assertFalse("no page may claim the concrete alone carries this beam", r.warnings.any { it.contains("concrete alone") })
        assertTrue("links are required, so no zeroed stirrup", r.stirrupDiameter > 0.0)
    }

    @Test
    fun `the floored cracked value at b 250 is the five phi eight floor, and the designed area is reported`() {
        val r = shear(width = 250.0, vuKn = 130.0, h = 900.0)
        assertEquals("the (a) floor governs at 251.3 mm2/m", 251.3, r.requiredShearReinforcement, 0.2)
        val note = r.codeNotes.first { it.startsWith("Shear basis:") }
        assertTrue("the designed area is reported, not hidden: $note", note.contains("51.4 mm2/m"))
        assertTrue("and the minimum is named as the governing one: $note", note.contains("minimum governs here"))
        assertTrue("with the printed coefficient: $note", note.contains("0.537 N/mm2"))
    }

    @Test
    fun `a wider beam pins the floor as a floor, above the designed area`() {
        val r = shear(width = 600.0, vuKn = 360.0, h = 900.0)
        assertEquals("the (a) floor governs at 571.4 mm2/m", 571.4, r.requiredShearReinforcement, 0.3)
        val note = r.codeNotes.first { it.startsWith("Shear basis:") }
        assertTrue("the designed area is the smaller number and is stated: $note", note.contains("278.0 mm2/m"))
    }

    @Test
    fun `the concrete-only case is recorded as not taken, with the reason`() {
        val r = shear(width = 250.0, vuKn = 130.0, h = 900.0)
        val note = r.codeNotes.first { it.contains("concrete-only case of 6-1-2-2-4(d)(2) is not taken") }
        assertTrue("Eq 4-41 is the reason: $note", note.contains("Eq [4-41]"))
        assertTrue("and the beam still gets designed links: $note", note.contains("designed links"))
    }
}
