package com.civileg.app.utils

import com.civileg.app.domain.calculations.ecp.EcpcCrackWidth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The rebar tool's crack width goes through the one ECP implementation. A check it cannot make
 * carries no width and says why; it does not fall back to a number.
 */
class RebarCrackWidthTest {

    @Test
    fun withoutACapTheWidthComesFromTheServiceStressAndTheResultSaysWhy() {
        val r = RebarCalculator.crackWidth(
            steelStress = 200.0,
            barDiameter = 16.0,
            barSpacing = 150.0,
            coverToBarCenter = 50.0,
            thickness = 200.0,
            section = EcpcCrackWidth.Section.ONE,
            steelStressCapMpa = null
        )
        assertEquals(0.3386532, r.crackWidth!!, 1e-6)
        assertNull(r.notComputed)
        assertEquals(EcpcCrackWidth.CapNote.LIMIT_PRINTED_NOT_APPLIED, r.capNoteReason)
    }

    @Test
    fun withoutAThicknessTheCheckCarriesNoWidth() {
        val r = RebarCalculator.crackWidth(
            steelStress = 200.0,
            barDiameter = 16.0,
            barSpacing = 150.0,
            coverToBarCenter = 50.0,
            thickness = 0.0,
            section = EcpcCrackWidth.Section.ONE,
            steelStressCapMpa = 250.0
        )
        assertNull(r.crackWidth)
        assertEquals(RebarCalculator.CrackWidthNotComputed.NO_THICKNESS, r.notComputed)
    }

    @Test
    fun handWorkedWidthOnAMetreStrip() {
        // Ø16 at 150 gives 1340.41 mm²/m; t_cef = 2.5 x 50 = 125; rho_r = 0.0107233
        // s_rm = 50 + 0.25 x 0.80 x 0.50 x 16 / 0.0107233 = 199.208
        // eps_sm = 200 / 200000 = 0.001, wk = 1.70 x 199.208 x 0.001 = 0.33865 mm
        val r = RebarCalculator.crackWidth(
            steelStress = 200.0,
            barDiameter = 16.0,
            barSpacing = 150.0,
            coverToBarCenter = 50.0,
            thickness = 200.0,
            section = EcpcCrackWidth.Section.ONE,
            steelStressCapMpa = 250.0
        )
        assertEquals(0.3386532, r.crackWidth!!, 1e-6)
        assertEquals(0.30, r.limitingCrackWidth, 1e-9)
        assertEquals(false, r.isAcceptable)
        assertNull(r.notComputed)
    }

    @Test
    fun theSectionSetsTheLimitAndNothingElseDoes() {
        val r = RebarCalculator.crackWidth(
            steelStress = 200.0,
            barDiameter = 16.0,
            barSpacing = 150.0,
            coverToBarCenter = 50.0,
            thickness = 200.0,
            section = EcpcCrackWidth.Section.FOUR,
            steelStressCapMpa = 250.0
        )
        assertEquals(0.10, r.limitingCrackWidth, 1e-9)
        assertEquals(false, r.isAcceptable)
    }

    @Test
    fun theNotesCarryTheSubstitutedNumbers() {
        val r = RebarCalculator.crackWidth(
            steelStress = 200.0,
            barDiameter = 16.0,
            barSpacing = 150.0,
            coverToBarCenter = 50.0,
            thickness = 200.0,
            section = EcpcCrackWidth.Section.ONE,
            steelStressCapMpa = 250.0
        )
        assertTrue(r.notes.any { it.contains("s_rm") })
        assertTrue(r.notes.any { it.contains("wk =") })
        assertTrue(r.notes.any { it.contains("slab cap") })
    }
}
