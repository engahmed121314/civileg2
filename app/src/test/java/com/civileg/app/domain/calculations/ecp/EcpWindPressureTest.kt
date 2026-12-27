// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The ECP 201-2012 wind pressure: q of 7-4-1, k of Table 7-3, C_t of Table 7-2, C_i of Table 7-4 and C_s of
 * Annex 7-A.
 *
 * The hand case is Cairo: V = 33 m/s from Table 7-1, flat ground so C_t = 1.00 from Table 7-2, a building under
 * 60 m so C_s = 1.00 from item A-2. q = 0.5 x 10^-3 x 1.25 x 33^2 = 0.680625 kN/m2, worked by hand and checked
 * against a second implementation.
 */
class EcpWindPressureTest {

    private fun cairoTopography() = EcpWindPressure.Topography.FLAT

    private fun baseInput(
        v: Double = 33.0,
        ct: EcpWindPressure.Topography = cairoTopography(),
        exposure: EcpWindPressure.Exposure = EcpWindPressure.Exposure.OPEN,
        zExt: Double? = 10.0,
        zInt: Double? = 10.0,
        openings: EcpWindPressure.Openings = EcpWindPressure.Openings.MOST_WINDWARD,
        structural: EcpWindPressure.StructuralInput? = null
    ) = EcpWindPressure.Input(
        basicWindSpeedMs = v,
        topography = ct,
        exposure = exposure,
        externalHeightM = zExt,
        internalHeightM = zInt,
        openings = openings,
        structural = structural
    )

    // ── q, Eq 7-4 ────────────────────────────────────────────────────────────

    @Test
    fun `q_isThePrintedEquationWithRhoAsTheValueTheCodePrints`() {
        val r = EcpWindPressure.calculate(baseInput())!!
        // 0.5e-3 x 1.25 x 33^2 x 1.00 x 1.00
        assertEquals(0.680625, r.qKnM2, 1e-9)
        assertEquals(1.25, r.rhoKgM3, 1e-9)
        assertEquals(1.00, r.ct, 1e-9)
        assertEquals(1.00, r.structuralFactor.cs, 1e-9)
        assertTrue("the substitution must be on the result", r.qBasisEn.contains("0.680625") || r.qBasisEn.contains("0.6806"))
    }

    @Test
    fun `q_carriesTheTopographicFactorOfItsOwnCase`() {
        val steep = EcpWindPressure.calculate(baseInput(ct = EcpWindPressure.Topography.SLOPE_15_TO_20))!!
        assertEquals(1.60, steep.ct, 1e-9)
        assertEquals(0.680625 * 1.60, steep.qKnM2, 1e-9)
    }

    // ── Table 7-2, the topographic factor ────────────────────────────────────

    @Test
    fun `topography_keepsTheSevenPrintedCasesAndTheirFiveValues`() {
        val cases = EcpWindPressure.Topography.entries
        assertEquals("the printed page has seven cases", 7, cases.size)
        assertEquals("carrying five distinct values", 5, cases.map { it.ct }.distinct().size)
        // The pairs that share a value are different site descriptions, and the card must be able to name which.
        assertEquals(2, cases.count { it.ct == 1.00 })
        assertEquals(2, cases.count { it.ct == 1.80 })
        assertTrue(cases.any { it == EcpWindPressure.Topography.FLAT })
        assertTrue(cases.any { it == EcpWindPressure.Topography.HILL_SLOPES })
        assertTrue(cases.any { it == EcpWindPressure.Topography.SLOPE_OVER_20 })
        assertTrue(cases.any { it == EcpWindPressure.Topography.PEAKS_AND_CRESTS })
    }

    // ── Table 7-3, k ─────────────────────────────────────────────────────────

    @Test
    fun `table73_readsThePrintedBandAndNeverInterpolates`() {
        val open = EcpWindPressure.Exposure.OPEN
        assertEquals("the 0-10 m band", 1.00, open.kAt(10.0)!!, 1e-9)
        assertEquals("just above it is the next band's own value", 1.15, open.kAt(10.5)!!, 1e-9)
        assertEquals(2.50, open.kAt(240.0)!!, 1e-9)
        assertNull("the table stops at 240 m", open.kAt(240.5))

        val city = EcpWindPressure.Exposure.CITY_CENTRE
        assertEquals(1.00, city.kAt(30.0)!!, 1e-9)
        assertEquals(1.15, city.kAt(100.0)!!, 1e-9)

        val suburban = EcpWindPressure.Exposure.SUBURBAN
        assertEquals(1.00, suburban.kAt(30.0)!!, 1e-9)
        assertEquals(1.05, suburban.kAt(30.5)!!, 1e-9)
    }

    @Test
    fun `theTwoHeightsAreTwoInputsAndTheInternalOneIsNotReused`() {
        val r = EcpWindPressure.calculate(
            baseInput(exposure = EcpWindPressure.Exposure.OPEN, zExt = 60.0, zInt = 10.0)
        )!!
        assertEquals("external k at 60 m", 1.85, r.kExternal, 1e-9)
        assertEquals("internal k at 10 m", 1.00, r.kInternal, 1e-9)
        assertEquals(60.0, r.externalHeightM, 1e-9)
        assertEquals(10.0, r.internalHeightM, 1e-9)
        assertTrue("a missing internal height refuses rather than reusing the external one",
            EcpWindPressure.calculate(baseInput(zInt = null)) == null)
    }

    // ── Table 7-4, C_i ───────────────────────────────────────────────────────

    @Test
    fun `ci_isTheRowsOwnValueAndOnlyTheDistributedRowHasTwoSigns`() {
        assertEquals(listOf(0.7), EcpWindPressure.ciValues(EcpWindPressure.Openings.MOST_WINDWARD))
        assertEquals(listOf(-0.5), EcpWindPressure.ciValues(EcpWindPressure.Openings.MOST_LEEWARD))
        assertEquals(listOf(-0.7), EcpWindPressure.ciValues(EcpWindPressure.Openings.MOST_BOTH_PARALLEL))
        assertEquals(listOf(0.3, -0.3), EcpWindPressure.ciValues(EcpWindPressure.Openings.DISTRIBUTED_ALL_FOUR))
        assertEquals(listOf(-0.2), EcpWindPressure.ciValues(EcpWindPressure.Openings.MOST_WINDWARD_AND_LEEWARD))
        assertEquals(5, EcpWindPressure.Openings.entries.size)
    }

    // ── Annex 7-A, C_s ───────────────────────────────────────────────────────

    @Test
    fun `cs_isOneOnlyForTheThreeA2CasesAndSaysWhich`() {
        val under60 = EcpWindPressure.structuralFactor(
            EcpWindPressure.StructuralInput(50.0, 8.0, 0.02, 0.6, false, 30.0)
        )
        assertEquals(1.0, under60.cs, 1e-9)
        assertEquals(EcpWindPressure.CsBasis.UNDER_60_M, under60.basis)
        assertTrue(under60.basisEn.contains("under 60.0 m"))

        val slender = EcpWindPressure.structuralFactor(
            EcpWindPressure.StructuralInput(80.0, 25.0, 0.02, 0.375, true, 48.0)
        )
        assertEquals("h = 80 is under 4 x 25", 1.0, slender.cs, 1e-9)
        assertEquals(EcpWindPressure.CsBasis.UNDER_FOUR_TIMES_LEAST_DIMENSION, slender.basis)
        assertTrue(slender.basisEn.contains("four times the least plan dimension"))
    }

    @Test
    fun `cs_outsideA2_isEqA1_andTheHandCasePinsTheNumber`() {
        // h = 80 m, b = 10 m, zr = 48 m, suburban z0 = 0.30, damping 0.02, n1 = 30/h = 0.375 Hz, V = 33 m/s,
        // k at zr = 1.05 from Table 7-3. Worked independently: I_zr = 0.197038, B^2 = 0.578252, R^2 = 0.304668,
        // nu = 0.220285 Hz, g = 3.818203, C_s = 1.014530.
        val cs = EcpWindPressure.structuralFactor(
            EcpWindPressure.StructuralInput(80.0, 10.0, 0.02, 30.0 / 80.0, true, 48.0),
            v = 33.0,
            kAtZr = 1.05,
            z0M = 0.30
        )
        assertEquals(EcpWindPressure.CsBasis.EQUATION_A_1, cs.basis)
        assertEquals(1.014530, cs.cs, 1e-6)
        assertEquals(0.197038, cs.izr!!, 1e-6)
        assertEquals(0.578252, cs.bSquared!!, 1e-6)
        assertEquals(0.304668, cs.rSquared!!, 1e-6)
        assertEquals(3.818203, cs.g!!, 1e-6)
        assertTrue("the terms must be on the result", cs.basisEn.contains("A-5c") && cs.basisEn.contains("A-2a"))
    }

    @Test
    fun `cs_neverFallsBelowOne`() {
        // A stiff, heavily damped tower in a city: the raw A-1 value is 0.879325, and item A-1's floor makes it 1.00.
        val cs = EcpWindPressure.structuralFactor(
            EcpWindPressure.StructuralInput(60.0, 5.0, 0.05, 5.0, false, 36.0),
            v = 30.0,
            kAtZr = 1.00,
            z0M = 1.00
        )
        assertEquals(1.0, cs.cs, 1e-9)
        assertTrue("and it says the floor was applied", cs.basisEn.contains("floor"))
    }

    // ── What the calculation does not produce ────────────────────────────────

    // ── The face pressures, Eq 7-1 and Eq 7-2 ────────────────────────────────

    @Test
    fun `faces_areCeKqAndCiKqOnTheHandCase`() {
        // q = 0.680625, k at both heights = 1.00, C_i = +0.7 (most openings on the windward face).
        val r = EcpWindPressure.calculate(baseInput())!!
        val byFace = r.faces.associateBy { it.face }
        assertEquals(0.5445, byFace[EcpWindPressure.Face.WINDWARD]!!.peKnM2, 1e-9)     // +0.8 x 1.00 x q
        assertEquals(-0.3403125, byFace[EcpWindPressure.Face.LEEWARD]!!.peKnM2, 1e-9)  // -0.5 x q
        assertEquals(-0.4764375, byFace[EcpWindPressure.Face.SIDE]!!.peKnM2, 1e-9)     // -0.7 x q
        assertEquals(-0.5445, byFace[EcpWindPressure.Face.ROOF]!!.peKnM2, 1e-9)        // -0.8 x q
        assertEquals(0.4764375, byFace[EcpWindPressure.Face.WINDWARD]!!.piKnM2.single(), 1e-9)
        assertEquals(0.0680625, byFace[EcpWindPressure.Face.WINDWARD]!!.netKnM2.single(), 1e-9)
        assertEquals(-1.0209375, byFace[EcpWindPressure.Face.ROOF]!!.netKnM2.single(), 1e-9)
    }

    @Test
    fun `faces_carryTwoNetsOnlyOnTheAllFourFacesOpeningCase`() {
        val single = EcpWindPressure.calculate(baseInput())!!
        assertTrue(single.faces.all { it.netKnM2.size == 1 })

        val both = EcpWindPressure.calculate(
            baseInput(openings = EcpWindPressure.Openings.DISTRIBUTED_ALL_FOUR)
        )!!
        assertTrue("C_i = +/-0.3 gives every face two nets", both.faces.all { it.netKnM2.size == 2 })
        val windward = both.faces.first { it.face == EcpWindPressure.Face.WINDWARD }
        assertEquals(2, windward.piKnM2.size)
        assertEquals(0.2041875, windward.piKnM2[0], 1e-9)
        assertEquals(-0.2041875, windward.piKnM2[1], 1e-9)
        assertEquals(0.3403125, windward.netKnM2[0], 1e-9)
        assertEquals(0.7486875, windward.netKnM2[1], 1e-9)
        assertEquals("the larger magnitude governs the face", 0.7486875, windward.governingNetKnM2, 1e-9)
    }

    @Test
    fun `faces_readKAtTheirOwnHeightAndTheInternalOneAtItsOwn`() {
        val r = EcpWindPressure.calculate(baseInput(zExt = 60.0, zInt = 10.0))!!
        val windward = r.faces.first { it.face == EcpWindPressure.Face.WINDWARD }
        // P_e uses k at 60 m (1.85 open), P_i uses k at 10 m (1.00 open), so they are not the same factor.
        assertEquals(0.8 * 1.85 * r.qKnM2, windward.peKnM2, 1e-9)
        assertEquals(0.7 * 1.00 * r.qKnM2, windward.piKnM2.single(), 1e-9)
    }

    @Test
    fun `aMissingPrintedInputRefusesInsteadOfAssumingOne`() {
        val noTopography = EcpWindPressure.Input(
            basicWindSpeedMs = 33.0,
            topography = null,
            exposure = EcpWindPressure.Exposure.OPEN,
            externalHeightM = 10.0,
            internalHeightM = 10.0,
            openings = EcpWindPressure.Openings.MOST_WINDWARD,
            structural = null
        )
        assertNull(EcpWindPressure.calculate(noTopography))
    }

    @Test
    fun `sheetBasis_opensWithTheClauseAndShowsBothHeightsWithTheirOwnK`() {
        val r = EcpWindPressure.calculate(baseInput(zExt = 60.0, zInt = 10.0))!!
        val lines = EcpWindPressure.sheetBasis(r)
        assertTrue("the standard and the clause come before any number", lines.first().startsWith("ECP 201 - wind pressure, clause 7-4-1, Eq 7-4"))
        assertTrue("then the substitution", lines[1].startsWith("q = 0.5 x 10^-3"))
        assertTrue("the topographic case is named", lines.any { it.contains("C_t = 1.00") && it.contains("Table 7-2") })
        assertTrue("the exposure and its z0 are named", lines.any { it.contains("z0 = 0.05") && it.contains("Table 7-3") })
        val kLine = lines.first { it.startsWith("k = ") }
        assertTrue("both heights are on one line", kLine.contains("external height 60.0 m") && kLine.contains("internal height 10.0 m"))
        assertTrue("each with its own k", kLine.contains("k = 1.85") && kLine.contains("k = 1.00"))
        assertTrue("the structural factor case is named", lines.any { it.contains("A-2 case 1") })
        assertTrue("the openings case is named", lines.any { it.contains("C_i = +0.7") && it.contains("Table 7-4") })
        val ar = EcpWindPressure.sheetBasisAr(r)
        assertEquals("the Arabic block has the same number of lines", lines.size, ar.size)
        assertTrue("and no edition year in either", (lines + ar).none { it.contains("201-2012") })
        val folio = Regex("printed\\s+\\d")
        assertTrue("and no folio in either", (lines + ar).none { folio.containsMatchIn(it) })
    }

    @Test
    fun `cardRows_showBothNetsWhereTheTableGivesBothAndOneElsewhere`() {
        val single = EcpWindPressure.cardRows(EcpWindPressure.calculate(baseInput())!!)
        val singleFaceRows = single.filter { it.labelEn.contains(" - net") }
        assertEquals("four faces", 4, singleFaceRows.size)
        assertTrue("one net each on the windward-openings case",
            singleFaceRows.all { !it.valueEn.substringBefore(" kN/m2").contains("/") })

        val both = EcpWindPressure.cardRows(
            EcpWindPressure.calculate(baseInput(openings = EcpWindPressure.Openings.DISTRIBUTED_ALL_FOUR))!!
        )
        val bothFaceRows = both.filter { it.labelEn.contains(" - net") }
        assertTrue("two nets each on the all-four-faces case",
            bothFaceRows.all { it.valueEn.substringBefore(" kN/m2").contains("/") })
        assertEquals("the English and Arabic rows are the same rows", single.size, both.size)
        assertTrue("each row carries both languages", single.all { it.labelEn.isNotEmpty() && it.labelAr.isNotEmpty() })
    }

    @Test
    fun `theBasisLinesCarryNoEditionYear`() {
        // The app prints no edition year anywhere, and a basis line on a sheet is the most visible place there is.
        val r = EcpWindPressure.calculate(baseInput())!!
        assertFalse("the English basis line must not carry an edition year", r.qBasisEn.contains("201-2012"))
        assertFalse("and neither must the Arabic one", r.qBasisAr.contains("201-2012"))
    }

    @Test
    fun `theAirDensityIsTheValueTheCodePrints`() {
        assertEquals(1.25, EcpWindPressure.AIR_DENSITY_KG_M3, 1e-9)
    }
}
