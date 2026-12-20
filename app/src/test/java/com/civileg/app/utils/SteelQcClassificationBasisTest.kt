package com.civileg.app.utils

import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sqrt

/**
 * The QC page's steel classification, read in the code the card names.
 *
 * ECP 205 2.3.1 sends the limits to Table 2.12a (stiffened webs) and 2.12c (outstand flanges), every
 * cell a tabulated coefficient over sqrt(Fy in t/cm2), and the flange element is the outstand c
 * measured from the face of the web, c = (b - tw)/2 over tf. The page used to compute 0.38 sqrt(E/Fy)
 * and 3.76 sqrt(E/Fy) with E = 200,000 and b = bf/2 - the AISC table - under a card that said
 * "ECP 205 (steel)". On a W21x44 that is the difference between a compact and a noncompact web.
 *
 * St 37 at 240 MPa: Fy = 240/98.0665 = 2.44732 t/cm2, sqrt = 1.56439.
 *   Table 2.12c rolled outstand, compact: 16.9/1.56439 = 10.8029
 *   Table 2.12a web in bending, compact: 127/1.56439 = 81.1822
 * AISC for the same grade: 0.38 sqrt(200000/240) = 10.970, 3.76 sqrt(200000/240) = 108.542.
 */
class SteelQcClassificationBasisTest {

    private fun webRow(outcome: QualityControlEngine.QcOutcome) =
        outcome.checks.first { it.name.startsWith("Web compact") }

    private fun flangeRow(outcome: QualityControlEngine.QcOutcome) =
        outcome.checks.first { it.name.startsWith("Flange compact") }

    private fun qc(code: DesignCode, key: String = "W21×44") = QualityControlEngine.steelQc(
        code = code, sectionKey = key, fyMpa = 240.0, spanM = 6.0, muKnM = 50.0, vuKn = 20.0
    )

    @Test
    fun `the ECP web row reads the print's limit and the print's answer`() {
        // W21x44 from SteelTables: h 525, bf 165, tw 5.6, tf 6.9.
        // lw = (525 - 2 x 6.9)/5.6 = 91.2857.
        // ECP: 91.2857 > 81.1822, so the web is NOT compact. AISC's 108.542 said it was, which is
        // what this page printed before the classifier moved into EcpSectionClassification.
        val web = webRow(qc(DesignCode.ECP))
        assertEquals(91.2857, web.calculated, 1e-3)
        assertEquals(81.1822, web.limit, 1e-3)
        assertFalse("the print's web limit is 81.18, so 91.29 is not compact", web.passed)
        // Held in a local: `reference` is a public property declared in another module, so Kotlin will not smart-cast
        // it after the `!!` and the second read would not compile.
        val webRef = web.reference!!
        assertTrue(webRef, webRef.contains("ECP 205 Table 2.12a and 2.12c"))
    }

    @Test
    fun `the ECP flange row measures the outstand from the web face`() {
        // c = (bf - tw)/2 = (165 - 5.6)/2 = 79.7, over tf 6.9 -> 11.5507.
        // bf/(2 tf) = 11.9565 is the AISC b, and on this section both are past the limit, so the
        // row's verdict does not move - but the ratio it prints does, and the ratio is the reason.
        val flange = flangeRow(qc(DesignCode.ECP))
        assertEquals(11.5507, flange.calculated, 1e-3)
        assertEquals(10.8029, flange.limit, 1e-3)
        assertFalse(flange.passed)
        val flangeRef = flange.reference!!
        assertTrue(flangeRef, flangeRef.contains("ECP 205 Table 2.12a and 2.12c"))
    }

    @Test
    fun `the ACI and SBC rows keep their own table and their own b`() {
        val aci = qc(DesignCode.ACI)
        assertEquals(108.542, webRow(aci).limit, 1e-2)
        assertEquals(11.9565, flangeRow(aci).calculated, 1e-3)
        val aciRef = webRow(aci).reference!!
        assertTrue(aciRef, aciRef.contains("AISC 360 Table B4.1b"))

        val sbc = qc(DesignCode.SBC)
        assertEquals(108.542, webRow(sbc).limit, 1e-2)
        val sbcRef = webRow(sbc).reference!!
        assertTrue(sbcRef, sbcRef.contains("SBC 306 Table B4.1b"))
    }

    @Test
    fun `an ECP card does not claim ECP numbers over an AISC strength row`() {
        // The capacity rows are still phi 0.90 with 0.60 Fy Aw and no lateral-torsional reduction,
        // so the card has to name that basis and not ECP. Naming what is left is the point.
        val outcome = qc(DesignCode.ECP)
        val flexure = outcome.checks.first { it.name.startsWith("Flexural capacity") }
        val flexureRef = flexure.reference!!
        assertTrue(flexureRef, flexureRef.contains("AISC 360 form (phi 0.90)"))
        assertTrue(flexureRef, flexureRef.contains("ECP 205 flexure and shear are not computed"))
        assertFalse(flexureRef, flexureRef.contains("ECP 205 (steel)"))
        assertEquals(
            "AISC 360 form (phi 0.90); ECP 205 flexure and shear are not computed by this QC screening",
            outcome.details.first { it.first == "Selected steel design basis" }.second
        )
    }

    @Test
    fun `a section whose web class the two tables disagree on now reads the print's answer`() {
        // The four shapes in the table whose web sits between the two compact limits, with the ratio:
        // W18x35 82.42, W18x40 85.69, W21x44 91.29, W21x50 91.07, against ECP's 81.18 and AISC's 108.54.
        val straddlers = listOf("W18x35" to 82.42, "W18x40" to 85.69, "W21×44" to 91.29, "W21×50" to 91.07)
        for ((key, lambda) in straddlers) {
            val row = webRow(qc(DesignCode.ECP, key))
            assertEquals(key, lambda, row.calculated, 0.02)
            assertFalse("$key: the print's limit is 81.18", row.passed)
            assertEquals(key, 81.1822, row.limit, 1e-3)
        }
        // The section class is the worst element on every one of them, and their flanges are
        // noncompact under both tables, so the section class itself does not move on these four.
        val w21 = qc(DesignCode.ECP)
        assertFalse(flangeRow(w21).passed)
        assertFalse(webRow(w21).passed)
    }

    @Test
    fun `the print's limit moves with the grade, the AISC one moves with E`() {
        // 16.9/sqrt(Fy in t/cm2): at St 52, 360 MPa -> 3.67098 t/cm2 -> 8.8203.
        val st52 = QualityControlEngine.steelQc(
            code = DesignCode.ECP, sectionKey = "W21×44", fyMpa = 360.0, spanM = 6.0, muKnM = 50.0, vuKn = 20.0
        )
        assertEquals(8.8203, flangeRow(st52).limit, 1e-3)
        assertEquals(127.0 / sqrt(360.0 / 98.0665), webRow(st52).limit, 1e-9)
    }
}
