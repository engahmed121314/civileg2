package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.ecp.EcpcCrackWidth.Beta
import com.civileg.app.domain.calculations.ecp.EcpcCrackWidth.Beta1
import com.civileg.app.domain.calculations.ecp.EcpcCrackWidth.Beta2
import com.civileg.app.domain.calculations.ecp.EcpcCrackWidth.Geometry
import com.civileg.app.domain.calculations.ecp.EcpcCrackWidth.K
import com.civileg.app.domain.calculations.ecp.EcpcCrackWidth.K1
import com.civileg.app.domain.calculations.ecp.EcpcCrackWidth.K2
import com.civileg.app.domain.calculations.ecp.EcpcCrackWidth.Section
import com.civileg.app.domain.calculations.ecp.EcpcCrackWidth.Surface
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pins the printed crack-width expression and every coefficient it uses. The expected values are
 * worked by hand from the printed form, not read back from the object.
 */
class EcpcCrackWidthTest {

    private val beam = Geometry(
        widthMm = 300.0,
        totalDepthMm = 600.0,
        coverToSteelCentroidMm = 50.0,
        steelAreaMm2 = 1000.0,
    )

    private val coefficients = EcpcCrackWidth.Coefficients(
        beta = Beta.Load,
        beta1 = Beta1.RIBBED,
        beta2 = Beta2.SHORT_TERM,
        k1 = K1.FromSection(Surface.RIBBED),
        k2 = K2.Bending,
    )

    private val inputs = EcpcCrackWidth.Inputs(
        geometry = beam,
        barDiameterMm = 16.0,
        steelStressMpa = 200.0,
        steelStressCapMpa = 250.0,
        steelStressAtCrackingMpa = 100.0,
        section = Section.ONE,
        coefficients = coefficients,
    )

    @Test
    fun effectiveTensionAreaIsTwoAndAHalfTimesTheDistanceToTheSteel() {
        assertEquals(125.0, beam.tCefMm, 1e-9)
        assertEquals(1000.0 / (300.0 * 125.0), beam.rhoR, 1e-12)
    }

    @Test
    fun slabEffectiveTensionAreaIsCappedAtAThirdOfTheDistanceToTheNeutralAxis() {
        val slab = Geometry(
            widthMm = 1000.0,
            totalDepthMm = 200.0,
            coverToSteelCentroidMm = 30.0,
            steelAreaMm2 = 800.0,
            neutralAxisDepthMm = 50.0,
            isSlab = true,
        )
        // 2.5 x 30 = 75, capped at (200 - 50) / 3 = 50
        assertEquals(50.0, slab.tCefMm, 1e-9)
    }

    @Test(expected = IllegalArgumentException::class)
    fun aSlabWithoutANeutralAxisDepthIsRefused() {
        Geometry(
            widthMm = 1000.0,
            totalDepthMm = 200.0,
            coverToSteelCentroidMm = 30.0,
            steelAreaMm2 = 800.0,
            isSlab = true,
        )
    }

    @Test
    fun handWorkedWidth() {
        // s_rm = 50 + 0.25 x 0.80 x 0.50 x 16 / 0.0266667 = 110
        // eps_sm = (200 / 200000) x (1 - 0.80 x 1.00 x (100/200)^2) = 0.0008
        // wk = 1.70 x 110 x 0.0008 = 0.1496
        val result = EcpcCrackWidth.result(inputs)
        assertEquals(110.0, result.sRmMm, 1e-9)
        assertEquals(0.0008, result.epsSm, 1e-12)
        assertEquals(0.1496, result.widthMm, 1e-12)
        assertEquals(0.30, result.allowableMm, 1e-9)
        assertTrue(result.isSafe)
        assertFalse(result.steelStressCapped)
    }

    @Test
    fun theAllowableIsTheSectionsTableValue() {
        assertEquals(0.30, EcpcCrackWidth.result(inputs.copy(section = Section.ONE)).allowableMm, 1e-9)
        assertEquals(0.20, EcpcCrackWidth.result(inputs.copy(section = Section.TWO)).allowableMm, 1e-9)
        assertEquals(0.15, EcpcCrackWidth.result(inputs.copy(section = Section.THREE)).allowableMm, 1e-9)
        assertEquals(0.10, EcpcCrackWidth.result(inputs.copy(section = Section.FOUR)).allowableMm, 1e-9)
    }

    @Test
    fun withoutACapTheWidthComesFromTheServiceStressAndTheRowSaysWhy() {
        val r = EcpcCrackWidth.result(inputs.copy(steelStressCapMpa = null))
        assertEquals(200.0, r.steelStressUsedMpa, 1e-9)
        assertFalse(r.steelStressCapped)
        assertEquals(EcpcCrackWidth.CapNote.LIMIT_PRINTED_NOT_APPLIED, r.capNoteReason)
        assertEquals(0.1496, r.widthMm, 1e-12)
    }

    @Test
    fun withACapTheNoteIsAbsent() {
        assertNull(EcpcCrackWidth.result(inputs).capNoteReason)
    }

    @Test
    fun theStressIsCappedBeforeItIsUsed() {
        val capped = EcpcCrackWidth.result(inputs.copy(steelStressMpa = 300.0))
        assertEquals(250.0, capped.steelStressUsedMpa, 1e-9)
        assertTrue(capped.steelStressCapped)
    }

    @Test
    fun anUncrackedSectionCarriesNoWidthRatherThanANegativeOne() {
        val uncracked = EcpcCrackWidth.result(inputs.copy(steelStressAtCrackingMpa = 400.0))
        assertEquals(0.0, uncracked.widthMm, 0.0)
    }

    @Test
    fun restraintBetaFollowsTheLesserDimension() {
        assertEquals(1.30, Beta.Restraint(300.0).value, 1e-9)
        assertEquals(1.50, Beta.Restraint(550.0).value, 1e-9)
        assertEquals(1.70, Beta.Restraint(800.0).value, 1e-9)
        assertEquals(1.70, Beta.Load.value, 1e-9)
    }

    @Test
    fun kHasThreeCasesNotOneValueWithAFlag() {
        assertEquals(0.80, K.GeneralRestraint.value, 1e-9)
        assertEquals(0.80, K.SectionRamp(300.0).value, 1e-9)
        assertEquals(0.65, K.SectionRamp(550.0).value, 1e-9)
        assertEquals(0.50, K.SectionRamp(800.0).value, 1e-9)
        assertEquals(1.000, K.ExtrinsicDeformation.value, 1e-9)
    }

    @Test
    fun k1PicksUpTheImposedDeformationFactor() {
        assertEquals(0.80, K1.FromSection(Surface.RIBBED).value, 1e-9)
        assertEquals(1.60, K1.FromSection(Surface.PLAIN).value, 1e-9)
        assertEquals(0.64, K1.UnderImposedDeformation(Surface.RIBBED, K.GeneralRestraint).value, 1e-9)
        assertEquals(0.80, K1.UnderImposedDeformation(Surface.RIBBED, K.ExtrinsicDeformation).value, 1e-9)
        assertEquals(0.40, K1.UnderImposedDeformation(Surface.RIBBED, K.SectionRamp(800.0)).value, 1e-9)
    }

    @Test
    fun k2FollowsTheSectionForce() {
        assertEquals(0.50, K2.Bending.value, 1e-9)
        assertEquals(1.00, K2.AxialTension.value, 1e-9)
        assertEquals(0.75, K2.BendingWithAxialTension(0.0010, 0.0005).value, 1e-9)
    }

    @Test(expected = IllegalArgumentException::class)
    fun swappedBoundaryStrainsAreRefused() {
        K2.BendingWithAxialTension(0.0005, 0.0010)
    }

    @Test
    fun theFormulaTextIsGeneratedFromThisObject() {
        val text = EcpcCrackWidth.formulaText()
        assertTrue(text.contains("wk = beta * s_rm * eps_sm"))
        assertTrue(text.contains("50 + 0.25 * k1 * k2 * phi / rho_r"))
    }
}
