package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.base.WallOpeningDesign
import com.civileg.app.domain.calculations.wallopenings.ACIWallOpening
import com.civileg.app.domain.calculations.wallopenings.ECPWallOpening
import com.civileg.app.domain.calculations.wallopenings.SBCWallOpening
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The wall opening page has no DXF sheet: its warnings reach the reader through the English PDF, so
 * every warning has to carry an English twin. ECP composes its warnings in Arabic, ACI/SBC in
 * English, and both engines project one list into warnings/warningsEn.
 *
 * The worked geometry is a BEAM-mode lintel (clear span 2000 mm, lintel depth 200 mm). At 20 kN/m
 * the page passes with a confirmed load and warns about nothing; at 150 kN/m it fails flexure
 * (Eq.4-4 on ECP, 22.2.2.4.1 on ACI/SBC) and, on ECP, shear as well (Eq.4-27).
 */
class WallOpeningWarningExportTest {

    private val beam = WallOpeningDesign.Inputs(
        wallHeightMm = 2400.0,
        wallThicknessMm = 200.0,
        openingWidthMm = 2000.0,
        openingHeightMm = 1800.0,
        openingFromBaseMm = 400.0,
        wallLengthMm = 5000.0,
        fcu = 30.0,
        fy = 400.0,
        loadAboveOpeningKNm = 20.0,
        loadBasisConfirmed = true,
        exposure = com.civileg.app.domain.calculations.exposure.Exposure(
            com.civileg.app.domain.calculations.exposure.SurfaceExposure.INTERIOR
        ),
        ecpDurabilityRow = com.civileg.app.domain.calculations.exposure.EcpDurabilityRow.CARBONATION_DRY
    )

    private fun assertExportsEnglish(res: WallOpeningDesign.Result, mustContain: String) {
        assertTrue("the worked case must warn at all, or this test proves nothing", res.warnings.isNotEmpty())
        assertEquals("one English string per warning", res.warnings.size, res.warningsEn.orEmpty().size)
        val exported = exportWarnings(res.warnings, res.warningsEn)
        assertEquals("the export keeps every warning", res.warnings.size, exported.size)
        assertTrue("expected the $mustContain warning in $exported", exported.any { it.contains(mustContain) })
        assertFalse(
            "no exported warning may carry Arabic characters: $exported",
            exported.any { w -> w.any { it.code in 0x0600..0x06FF } }
        )
        assertFalse("no direction marks in the English text: $exported", exported.any { w -> w.any { it.code in 0x2066..0x2069 } })
    }

    @Test
    fun ecpWallOpeningExportsBothFailuresInEnglish() {
        val res = ECPWallOpening().design(beam.copy(loadAboveOpeningKNm = 150.0))
        assertEquals(WallOpeningDesign.Status.FAIL, res.status)
        // The coverage statement is a page banner, not a result warning: the list is the two failures only.
        assertEquals("flexure and shear", 2, res.warnings.size)
        assertExportsEnglish(res, "exceeds Mu,max")
    }

    @Test
    fun ecpWallOpeningExportsTheSuspendedVerdictInEnglish() {
        val passing = ECPWallOpening().design(beam)
        assertEquals(WallOpeningDesign.Status.PASS, passing.status)
        // A passing page carries no warning card at all. The coverage statement is page-level.
        assertEquals("no warnings on a clean pass", 0, passing.warnings.size)
        assertEquals(0, passing.warningsEn.orEmpty().size)
        // The banner used to say the print had no clause for an opening in a wall. It has one, 6-5-3-7, scoped to walls
        // the code deems unreinforced, so the banner names the clause and its scope instead of denying the source. Both
        // halves are pinned: the clause number must be there, and the old denial must not come back.
        assertTrue("the banner names the clause the print carries", ECPWallOpening.COVERAGE_STATEMENT_EN.contains("6-5-3-7"))
        assertTrue("the banner states the clause's scope", ECPWallOpening.COVERAGE_STATEMENT_EN.contains("deemed unreinforced"))
        assertFalse(
            "the banner must not deny that the print carries an opening rule",
            ECPWallOpening.COVERAGE_STATEMENT_EN.contains("does not claim a clause") ||
                ECPWallOpening.COVERAGE_STATEMENT_EN.contains("no clause")
        )
        // No edition year on any printed string (his rule): the statement names the code, not an edition.
        assertFalse("no edition year in the banner", ECPWallOpening.COVERAGE_STATEMENT_AR.contains("2025") || ECPWallOpening.COVERAGE_STATEMENT_EN.contains("2025"))
        assertTrue(ECPWallOpening.COVERAGE_STATEMENT_AR.any { it.code in 0x0600..0x06FF })

        val pending = ECPWallOpening().design(beam.copy(loadBasisConfirmed = false))
        assertEquals(WallOpeningDesign.Status.NOT_ASSESSED, pending.status)
        assertExportsEnglish(pending, "safety verdict is suspended")
    }

    @Test
    fun aciWallOpeningExportsItsWarningsInEnglish() {
        val res = ACIWallOpening().design(beam.copy(fy = 420.0, loadAboveOpeningKNm = 150.0))
        assertEquals(WallOpeningDesign.Status.FAIL, res.status)
        assertExportsEnglish(res, "compression-block capacity")
    }

    @Test
    fun sbcWallOpeningExportsItsWarningsInEnglish() {
        val res = SBCWallOpening().design(beam.copy(fy = 420.0, loadBasisConfirmed = false))
        assertEquals(WallOpeningDesign.Status.NOT_ASSESSED, res.status)
        assertExportsEnglish(res, "safety verdict is suspended")
    }
}
