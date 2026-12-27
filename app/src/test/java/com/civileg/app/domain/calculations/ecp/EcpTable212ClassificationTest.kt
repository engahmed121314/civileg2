// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.ecp.SteelDesignEngine.SectionProperties
import com.civileg.app.domain.calculations.ecp.SteelDesignEngine.SteelGrade
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sqrt

/**
 * ECP 205 2.3.1 classification limits, Tables 2.12a, 2.12b, 2.12c and 2.14, as
 * [EcpSectionClassification] carries them.
 *
 * Every coefficient asserted below is a constant the print tabulates, and each limit is that
 * coefficient over sqrt(Fy in t/cm2). The printed page of each row is in docs/CLAUSE_LOG.md.
 * The engine reads two of the table's cells, the web in bending (alpha 0.5, psi -1) and the
 * compression flange (compression and bending, tip in compression, psi 1); the other cells are
 * asserted here so that the transcription is pinned even where the engine does not reach it.
 */
class EcpTable212ClassificationTest {
    private val engine = SteelDesignEngine()

    private val ipe300 = SectionProperties(
        name = "IPE300", h = 300.0, b = 150.0, tw = 7.1, tf = 10.7,
        Ix = 8.356e7, Iy = 6.038e6, Zx = 628.0e3, Zy = 125.0e3,
        Sx = 557.0e3, Sy = 80.5e3, rx = 124.0, ry = 33.5,
        A = 5381.0, J = 20.1e4
    )

    private fun section(b: Double, tw: Double, tf: Double) = SectionProperties(
        name = "test", h = 600.0, b = b, tw = tw, tf = tf,
        Ix = 1.0e9, Iy = 1.0e8, Zx = 2.0e6, Zy = 3.0e5,
        Sx = 1.8e6, Sy = 2.5e5, rx = 240.0, ry = 70.0, A = 12000.0, J = 2.0e6
    )

    @Test
    fun `st37 flexure limits are the printed coefficients over sqrt Fy`() {
        val l = EcpSectionClassification.iSectionFlexure(
            EcpSectionClassification.Fabrication.ROLLED, 2.40
        )
        val root = sqrt(2.40)
        assertEquals(16.9 / root, l.flange.compact, 1e-9)              // Table 2.12c, rolled, compact
        assertEquals(50.0 * sqrt(0.43) / root, l.flange.nonCompact, 1e-9) // Table 2.12c, rolled, 50 sqrt(Ksigma)
        assertEquals(127.0 / root, l.web.compact, 1e-9)                // Table 2.12a, web in bending, alpha 0.5
        assertEquals(222.0 / root, l.web.nonCompact, 1e-9)             // Table 2.12a, psi = -1
    }

    @Test
    fun `the flange noncompact cell reproduces the print's separate compression cell`() {
        // Table 2.12c prints 33 for a rolled flange in compression and 50 sqrt(Ksigma) for the
        // compression and bending column. With Ksigma = 0.43 from Table 2.14 the second reads
        // 32.787, which is the first to the print's rounding: the check that the cell is read right.
        assertEquals(32.78719, 50.0 * sqrt(EcpSectionClassification.K_SIGMA_UNIFORM_COMPRESSION), 1e-4)
        assertEquals(33.0, 50.0 * sqrt(EcpSectionClassification.K_SIGMA_UNIFORM_COMPRESSION), 0.3)
    }

    @Test
    fun `the stiffer grade tightens every limit by sqrt of its yield`() {
        val st37 = EcpSectionClassification.iSectionFlexure(EcpSectionClassification.Fabrication.ROLLED, 2.40)
        val st52 = EcpSectionClassification.iSectionFlexure(EcpSectionClassification.Fabrication.ROLLED, 3.60)
        val ratio = sqrt(2.40 / 3.60)
        assertEquals(st37.web.compact * ratio, st52.web.compact, 1e-9)
        assertEquals(st37.flange.nonCompact * ratio, st52.flange.nonCompact, 1e-9)
    }

    @Test
    fun `every printed web cell is reachable and none of them is the AISC coefficient`() {
        assertEquals(58.0, EcpSectionClassification.webCompact(1.0), 1e-9)   // alpha = 1.0, compression
        assertEquals(127.0, EcpSectionClassification.webCompact(0.5), 1e-9)  // alpha = 0.5, bending
        assertEquals(699.0 / (13.0 * 0.75 - 1.0), EcpSectionClassification.webCompact(0.75), 1e-9)
        assertEquals(63.6 / 0.4, EcpSectionClassification.webCompact(0.4), 1e-9)

        assertEquals(64.0, EcpSectionClassification.webNonCompact(1.0), 1e-9)   // psi = 1
        assertEquals(222.0, EcpSectionClassification.webNonCompact(-1.0), 1e-9) // psi = -1
        assertEquals(111.0, EcpSectionClassification.webNonCompact(0.0), 1e-9)  // 222/(2+0)
        assertEquals(111.0 * 3.0 * sqrt(2.0), EcpSectionClassification.webNonCompact(-2.0), 1e-9)
    }

    @Test
    fun `the outstand flange cells split by rolled or welded and by the tip stress`() {
        val compression = EcpSectionClassification.outstandFlange(
            EcpSectionClassification.Fabrication.ROLLED,
            EcpSectionClassification.OutstandCondition.COMPRESSION_DUE_TO_MX
        )
        assertEquals(16.9, compression.compact, 1e-9)
        assertEquals(33.0, compression.nonCompact, 1e-9)

        val weldedCompression = EcpSectionClassification.outstandFlange(
            EcpSectionClassification.Fabrication.WELDED,
            EcpSectionClassification.OutstandCondition.COMPRESSION_DUE_TO_MX
        )
        assertEquals(15.3, weldedCompression.compact, 1e-9)
        assertEquals(28.0, weldedCompression.nonCompact, 1e-9)

        val weldedBending = EcpSectionClassification.outstandFlange(
            EcpSectionClassification.Fabrication.WELDED,
            EcpSectionClassification.OutstandCondition.COMPRESSION_AND_BENDING_TIP_IN_COMPRESSION
        )
        assertEquals(15.3, weldedBending.compact, 1e-9)
        assertEquals(43.0 * sqrt(0.43), weldedBending.nonCompact, 1e-9)

        // Tip in tension: the print prints alpha c/tf against 16.9/sqrt(alpha Fy), so the
        // coefficient carries 1/sqrt(alpha).
        val tipInTension = EcpSectionClassification.outstandFlange(
            EcpSectionClassification.Fabrication.ROLLED,
            EcpSectionClassification.OutstandCondition.COMPRESSION_AND_BENDING_TIP_IN_TENSION,
            alpha = 0.5
        )
        assertEquals(16.9 / sqrt(0.5), tipInTension.compact, 1e-9)
    }

    @Test
    fun `internal flange elements carry one pair for bending and compression`() {
        val l = EcpSectionClassification.internalFlange()
        assertEquals(58.0, l.compact, 1e-9)
        assertEquals(64.0, l.nonCompact, 1e-9)
    }

    @Test
    fun `the engine reports the print's limits and not the AISC table`() {
        val details = engine.designBeam(
            Mu = 10.0, Vu = 10.0, w_LL = 1.0, span = 4000.0,
            section = ipe300, grade = SteelGrade.ST37
        ).localBucklingCheck!!.details
        assertTrue(details, details.contains("λp=10.9"))
        assertTrue(details, details.contains("λr=21.2"))
        assertTrue(details, details.contains("λp=82.0"))
        assertTrue(details, details.contains("λr=143.3"))
        assertTrue(details, details.contains("ECP 205 Table 2.12a and Table 2.12c"))
        assertFalse(details, details.contains("B4.1b"))
    }

    @Test
    fun `a web between the print's compact and noncompact limits is not compact`() {
        // b=300, tw=6, tf=20: lambda_w = (600-40)/6 = 93.3333, between lambda_pw = 81.9782 and
        // lambda_rw = 143.3004, so the web is noncompact. The AISC compact limit of 111.22 called
        // the same web compact, which is the classification this table changes.
        val r = engine.designBeam(
            Mu = 10.0, Vu = 10.0, w_LL = 1.0, span = 4000.0,
            section = section(b = 300.0, tw = 6.0, tf = 20.0), grade = SteelGrade.ST37
        )
        assertEquals("Noncompact (غير مدمج)", r.localBucklingCheck!!.classification)
    }

    @Test
    fun `a flange between the print's noncompact limit and the AISC one is slender`() {
        // b=400, tw=6, tf=20: lambda_f = (400-6)/40 = 9.85, compact. b=400, tf=8 gives
        // lambda_f = (400-7)/16 = 24.5625, above lambda_rf = 21.1640 and below the AISC 29.5804,
        // so the print calls slender what AISC called noncompact. A slender section is refused:
        // the class is reported and the capacity is not, because 5.1.3.3 is not implemented.
        val slender = engine.designBeam(
            Mu = 10.0, Vu = 10.0, w_LL = 1.0, span = 4000.0,
            section = section(b = 400.0, tw = 7.0, tf = 8.0), grade = SteelGrade.ST37
        )
        assertEquals("Slender (نحيف)", slender.localBucklingCheck!!.classification)
        assertEquals("Not assessed (لم يُفحص)", slender.momentCheck.classification)
        assertTrue(slender.warnings.any { it.contains("5.1.3.3") })
        assertTrue(slender.warningsEn.any { it.contains("5.1.3.3") })
        assertFalse(slender.isSafe)
    }
}
