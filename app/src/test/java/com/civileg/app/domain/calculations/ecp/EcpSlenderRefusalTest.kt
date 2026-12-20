package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.ecp.SteelDesignEngine.SectionProperties
import com.civileg.app.domain.calculations.ecp.SteelDesignEngine.SlenderFlexure
import com.civileg.app.domain.calculations.ecp.SteelDesignEngine.SteelGrade
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * The refusal a slender section gets, ECP 205 5.1.3.3 (printed 5-6) and 6.2 (printed 6-2).
 *
 * The engine does not compute a slender section's flexural capacity yet, and the refusal used to be
 * one generic sentence. It now names the clause that owns the section, what that clause requires,
 * and the ratio that made the section slender - and it says "outside this engine's scope" where the
 * print itself sends the section to another document, so a reader is not left waiting for work that
 * is not coming.
 *
 * St 37 at a governing thickness under 40 mm: Fy = 2.40 t/cm2, sqrt = 1.549193.
 *   lambda_rf = 50 sqrt(0.43)/1.549193 = 21.1640;  lambda_rw = 222/1.549193 = 143.3003.
 * The page numbers of both clauses are in docs/CLAUSE_LOG.md, not in the sentence.
 */
class EcpSlenderRefusalTest {
    private val engine = SteelDesignEngine()

    private fun section(h: Double, b: Double, tw: Double, tf: Double) = SectionProperties(
        name = "test", h = h, b = b, tw = tw, tf = tf,
        Ix = 1.0e9, Iy = 1.0e8, Zx = 2.0e6, Zy = 3.0e5,
        Sx = 1.8e6, Sy = 2.5e5, rx = 240.0, ry = 70.0, A = 12000.0, J = 2.0e6
    )

    @Test
    fun `a slender flange at or below 30 names 5_1_3_3 and the strength it would need`() {
        // b 400, tw 7, tf 8, h 600: lf = (400 - 7)/16 = 24.5625 > 21.1640, and 24.56 <= 30;
        // lw = (600 - 16)/7 = 83.43 < 143.3003, so the web is not slender.
        val s = section(600.0, 400.0, 7.0, 8.0)
        assertEquals(SlenderFlexure.FLANGE_5133, engine.slenderFlexureCase(s, SteelGrade.ST37))
        val en = engine.slenderRefusalEn(s, SteelGrade.ST37)
        assertTrue(en, en.startsWith("Slender flange (λf=24.6 > λrf=21.2): ECP 205 5.1.3.3 gives Mn as the smaller of Eq 5.18"))
        assertTrue(en, en.contains("Eq 5.11 on the gross properties with Cb = 1"))
        assertTrue(en, en.endsWith("This engine does not compute it yet, so no capacity is shown."))
        assertTrue(engine.slenderRefusalAr(s, SteelGrade.ST37).contains("5.1.3.3"))
    }

    @Test
    fun `a slender flange above 30 says the print puts it outside this engine`() {
        // b 600, tw 8, tf 8, h 600: lf = (600 - 8)/16 = 37.00 > 30; lw = 584/8 = 73.00, not slender.
        val s = section(600.0, 600.0, 8.0, 8.0)
        assertEquals(SlenderFlexure.FLANGE_CHAPTER_13, engine.slenderFlexureCase(s, SteelGrade.ST37))
        val en = engine.slenderRefusalEn(s, SteelGrade.ST37)
        assertTrue(en, en.startsWith("Slender flange (λf=37.0 > 30): ECP 205 5.1.3.3 sends a flange above λ = 30 to Chapter 13"))
        assertTrue(en, en.endsWith("That chapter is outside this engine's scope, so no capacity is shown."))
        // It must not read as a gap that is being worked on.
        assertFalse(en, en.contains("yet"))
        assertTrue(engine.slenderRefusalAr(s, SteelGrade.ST37).contains("الفصل 13"))
    }

    @Test
    fun `a slender web names 6_2 and its own R_PG`() {
        // h 2000, tw 8: lw = (2000 - 50)/8 = 243.75 > 143.3003; lf = (400 - 8)/50 = 7.84, compact.
        val s = section(2000.0, 400.0, 8.0, 25.0)
        assertEquals(SlenderFlexure.WEB_62, engine.slenderFlexureCase(s, SteelGrade.ST37))
        val en = engine.slenderRefusalEn(s, SteelGrade.ST37)
        assertTrue(en, en.startsWith("Slender web (λw=243.8 > λrw=143.3): ECP 205 6.2 gives Mn from Eq 6.5 and 6.6 with R_PG from Eq 6.8."))
        assertFalse("the flange is compact here, so it must not be mentioned", en.contains("flange is slender too"))
        assertTrue(engine.slenderRefusalAr(s, SteelGrade.ST37).contains("6.2"))
    }

    @Test
    fun `a section slender in both elements is one refusal, not two stacked`() {
        // h 2000, tw 8, b 600, tf 8: lw = 248.00 and lf = (600 - 8)/16 = 37.00, both past their limits.
        val s = section(2000.0, 600.0, 8.0, 8.0)
        assertEquals(SlenderFlexure.WEB_62, engine.slenderFlexureCase(s, SteelGrade.ST37))
        val en = engine.slenderRefusalEn(s, SteelGrade.ST37)
        assertTrue(en, en.contains("Slender web"))
        assertTrue(en, en.contains("The flange is slender too (λf=37.0 > λrf=21.2)."))
        assertEquals("one sentence, not two stacked", 1, en.split("Slender ").size - 1)
    }

    @Test
    fun `a refused section still returns no capacity and is not safe`() {
        val s = section(600.0, 400.0, 7.0, 8.0)
        val r = engine.designBeam(Mu = 10.0, Vu = 10.0, w_LL = 1.0, span = 4000.0, section = s, grade = SteelGrade.ST37)
        assertEquals("Not assessed (لم يُفحص)", r.momentCheck.classification)
        assertFalse(r.isSafe)
        assertTrue(r.warningsEn.toString(), r.warningsEn.any { it.contains("5.1.3.3") })
        assertTrue(r.warnings.toString(), r.warnings.any { it.contains("5.1.3.3") })
        try {
            engine.localBucklingMn(s, SteelGrade.ST37)
            fail("a slender section must not return a capacity")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("5.1.3.3"))
        }
    }

    @Test
    fun `a section that is not slender gets no refusal at all`() {
        // IPE 300: lf 6.68 and lw 39.24, both compact.
        val s = SectionProperties(
            name = "IPE300", h = 300.0, b = 150.0, tw = 7.1, tf = 10.7,
            Ix = 8.356e7, Iy = 6.038e6, Zx = 628.0e3, Zy = 125.0e3,
            Sx = 557.0e3, Sy = 80.5e3, rx = 124.0, ry = 33.5,
            A = 5381.0, J = 20.1e4
        )
        assertEquals(null, engine.slenderFlexureCase(s, SteelGrade.ST37))
        assertEquals("", engine.slenderRefusalEn(s, SteelGrade.ST37))
        assertEquals("", engine.slenderRefusalAr(s, SteelGrade.ST37))
    }
}
