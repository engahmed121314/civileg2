package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.calculations.EnglishExportGuard
import com.civileg.app.domain.calculations.aci.AISCSteelDesignEngine
import com.civileg.app.domain.entities.SteelGrade
import com.civileg.app.domain.entities.SteelSectionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The steel member page handed the English PDF reporter `res.codeNotes`, which the SBC engine writes in Arabic, so an
 * SBC member report printed Arabic notes on an English sheet. The engine now writes both lists in one call
 * (`noteBoth`), so the English list cannot fall behind the Arabic one by a row, and the page passes
 * `codeNotesEn.ifEmpty { codeNotes }`.
 *
 * This test takes that same expression for the two designs the member page runs on the SBC code path and hands the
 * result to the shared guard.
 */
class SteelNotesEnglishTest {

    private val section = SteelSectionType.ISection(
        h = 300.0, bf = 150.0, tf = 10.7, tw = 7.1, grade = SteelGrade.A36
    )

    @Test
    fun theSbcBeamNotesReachTheEnglishReporterWithNoArabicInThem() {
        val res = SBCSteelDesignEngine().designBeam(
            section = section, grade = SteelGrade.A36,
            Mu = 100.0, Vu = 50.0, w_LL = 10.0, span = 6000.0, Lb = 2000.0
        )
        assertTrue("the beam engine writes notes", res.codeNotes.isNotEmpty())
        assertEquals(
            "Arabic ${res.codeNotes.size} rows against English ${res.codeNotesEn.size}: both lists are written by one " +
                "call, so a difference means a row was added outside noteBoth",
            res.codeNotes.size, res.codeNotesEn.size
        )
        EnglishExportGuard.assertEnglish("steel member (SBC beam)", res.codeNotesEn.ifEmpty { res.codeNotes })
    }

    @Test
    fun theSbcColumnNotesReachTheEnglishReporterWithNoArabicInThem() {
        val res = SBCSteelDesignEngine().designColumn(
            section = section, grade = SteelGrade.A36,
            Pu = 800.0, Mux = 20.0, Muy = 0.0,
            Kx = 1.0, Ky = 1.0, Lx = 3000.0, Ly = 3000.0
        )
        assertTrue("the column engine writes notes", res.codeNotes.isNotEmpty())
        assertEquals(
            "Arabic ${res.codeNotes.size} rows against English ${res.codeNotesEn.size}",
            res.codeNotes.size, res.codeNotesEn.size
        )
        EnglishExportGuard.assertEnglish("steel member (SBC column)", res.codeNotesEn.ifEmpty { res.codeNotes })
    }

    @Test
    fun theAiscBeamAndColumnNotesReachTheEnglishReporterWithNoArabicInThem() {
        val engine = AISCSteelDesignEngine()
        val flex = engine.designFlexuralMember(
            section = section, grade = SteelGrade.A36,
            Mux = 100.0, Muy = 0.0, Vux = 50.0, Vuy = 0.0, Lb = 2000.0
        )
        assertEquals(
            "Arabic ${flex.codeNotes.size} rows against English ${flex.codeNotesEn.size}: both lists are written by one call",
            flex.codeNotes.size, flex.codeNotesEn.size
        )
        EnglishExportGuard.assertEnglish("steel member (ACI beam)", flex.codeNotesEn.ifEmpty { flex.codeNotes })

        val comp = engine.designCompressionMember(
            section = section, grade = SteelGrade.A36,
            Pu = 800.0, Kx = 1.0, Ky = 1.0, Lx = 3000.0, Ly = 3000.0
        )
        assertEquals(
            "Arabic ${comp.codeNotes.size} rows against English ${comp.codeNotesEn.size}",
            comp.codeNotes.size, comp.codeNotesEn.size
        )
        EnglishExportGuard.assertEnglish("steel member (ACI column)", comp.codeNotesEn.ifEmpty { comp.codeNotes })
    }
}
