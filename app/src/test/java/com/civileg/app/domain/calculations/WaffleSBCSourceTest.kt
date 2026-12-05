package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.base.SBCWaffleReview
import com.civileg.app.domain.calculations.sbc.SBCAdvancedSlab
import com.civileg.app.domain.calculations.aci.ACIAdvancedSlab
import com.civileg.app.domain.entities.*
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.PI

class WaffleSBCSourceTest {
    private val supports = SlabSupportConditions(EdgeCondition.SIMPLY_SUPPORTED,EdgeCondition.SIMPLY_SUPPORTED,EdgeCondition.SIMPLY_SUPPORTED,EdgeCondition.SIMPLY_SUPPORTED)
    private val slab = SlabType.Waffle(350.0,150.0,300.0,600.0,6.0,7.5,supports)
    private val adopted = slab.copy(analysisMomentKnMPerM = 70.0, adoptedEffectiveDepthMm = 316.0, adoptedSteelAreaMm2PerRib = 2*PI*16*16/4)

    @Test fun `printed 56 geometry and printed 197 temperature minima`() {
        val r = SBCWaffleReview.evaluate(slab,30.0,400.0)
        assertTrue(r.geometryChecks.all { it.passed })
        assertEquals(450.0,r.geometryChecks[2].actual,0.0)
        assertEquals(525.0,r.geometryChecks[1].limit,0.0)
        assertEquals(50.0,r.geometryChecks[3].limit,0.0)
        assertEquals(100.0,r.toppingTemperatureMinimumMm2PerM,1e-9)
        assertEquals(200.0,r.toppingTemperatureMaxSpacingMm,0.0)
        assertNull(r.section)
        assertEquals("INCOMPLETE",r.assessment)
        listOf(420.0 to 90.0,500.0 to 75.6,600.0 to 70.0).forEach { (fy,a) ->
            assertEquals(a,SBCWaffleReview.evaluate(slab,30.0,fy).toppingTemperatureMinimumMm2PerM,1e-8)
        }
    }

    @Test fun `adopted section hand calculation uses direct cylinder strength and strain phi`() {
        // Printed172/182/169. fc'30,fy420,b150,d316,As402.12386.
        // beta1=.8357143,a44.1547767,c52.8347756,epsT=.01494273,phi=.9.
        // phiMn44.67706552kNm. Entered70kNm/m*.6m=42kNm/rib, passes this check only.
        val s = SBCWaffleReview.evaluate(adopted,30.0,420.0).section!!
        assertEquals(.8357142857,s.beta1,1e-9)
        assertEquals(44.1547767469,s.compressionBlockMm,1e-8)
        assertEquals(52.8347755946,s.neutralAxisMm,1e-8)
        assertEquals(.01494272786,s.tensileStrain,1e-10)
        assertEquals(.90,s.phi,1e-9)
        assertEquals(44.6770655208,s.phiMnKnM,1e-8)
        assertEquals(42.0,s.momentPerRibKnM,1e-9)
        assertTrue(s.passed)
        assertEquals("INCOMPLETE",SBCWaffleReview.evaluate(adopted,30.0,420.0).assessment)
        val fail = SBCWaffleReview.evaluate(adopted.copy(analysisMomentKnMPerM = 80.0),30.0,420.0)
        assertFalse(fail.section!!.passed)
        assertEquals("FAIL",fail.assessment)
    }

    @Test fun `both advanced routes bypass invented analysis and issue no schedules`() {
        val s = SBCAdvancedSlab().designSlab(adopted,30.0,420.0,6.0,4.0,loadCombination = LoadCombination.DEAD_LIVE)
        val a = ACIAdvancedSlab().designSlab(adopted,30.0,420.0,6.0,4.0,loadCombination = LoadCombination.DEAD_LIVE)
        assertEquals(s.waffleReview!!.section,a.waffleReview!!.section)
        assertEquals(SBCWaffleReview.ACI_LABEL,a.waffleReview!!.referenceLabel)
        listOf(s,a).forEach { r ->
            assertFalse(r.flexureResult.isSafe)
            assertFalse(r.shearCheck.assessed)
            assertNull(r.punchingShearCheck)
            assertFalse(r.deflectionCheck.isSafe)
            assertEquals(0,r.reinforcementLayout.bottomBars.numberOfBars)
            assertEquals(0.0,r.concreteVolume,0.0)
        }
    }

    @Test fun `advanced result carries its own assessment, not a note phrase`() {
        // The page has to know the result is incomplete without reading a sentence out of its notes: the field states it,
        // and the fabrication-drawing gate reads the field and quotes it. Nothing here asserts the note wording, so the
        // note can be rewritten or removed later without touching this test.
        val direct = SBCWaffleReview.advanced(slab,30.0,420.0)
        val s = SBCAdvancedSlab().designSlab(adopted,30.0,420.0,6.0,4.0,loadCombination = LoadCombination.DEAD_LIVE)
        val a = ACIAdvancedSlab().designSlab(adopted,30.0,420.0,6.0,4.0,loadCombination = LoadCombination.DEAD_LIVE)
        listOf(direct,s,a).forEach { r ->
            assertFalse(r.deflectionAssessed)
            assertNotNull(r.notAssessedReason)
            assertTrue(r.notAssessedReason!!.isNotBlank())
            try {
                com.civileg.app.domain.calculations.slab.SlabDrawingPackageBuilder.buildPackage(r)
                fail("a partial waffle review must not issue a fabrication drawing")
            } catch (e: IllegalArgumentException) {
                // The refusal quotes the field, which is what proves the gate read the field and not a phrase.
                assertTrue(e.message!!.contains(r.notAssessedReason!!))
            }
        }
    }

    @Test fun `geometry boundary failures outrank missing analysis`() {
        assertEquals("FAIL",SBCWaffleReview.evaluate(slab.copy(ribWidth = 99.0),30.0,420.0).assessment)
        assertEquals("FAIL",SBCWaffleReview.evaluate(slab.copy(ribSpacing = 901.0),30.0,420.0).assessment)
        assertEquals("FAIL",SBCWaffleReview.evaluate(slab.copy(totalThickness = 349.0),30.0,420.0).assessment)
        assertFalse(SBCWaffleReview.evaluate(slab.copy(totalThickness = 526.0,ribDepth = 476.0),30.0,420.0).geometryChecks[1].passed)
    }

    @Test fun `strain below printed slab minimum fails even with low demand`() {
        // epsT=.003, beta1=.835714: As1202.533163 gives phi=.727586; demand .6kNm.
        val r = SBCWaffleReview.evaluate(adopted.copy(analysisMomentKnMPerM = 1.0, adoptedSteelAreaMm2PerRib = 1202.533163265306),30.0,420.0)
        assertEquals(.003,r.section!!.tensileStrain,1e-9)
        assertEquals(.7275862069,r.section!!.phi,1e-9)
        assertFalse(r.section!!.passed)
        assertEquals("FAIL",r.assessment)
    }

    @Test(expected = IllegalArgumentException::class) fun `partial drawing is blocked before placeholder geometry`() {
        val r = SBCWaffleReview.advanced(slab,30.0,420.0)
        com.civileg.app.domain.calculations.slab.SlabDrawingPackageBuilder.buildPackage(r)
    }

    @Test(expected = IllegalArgumentException::class) fun `partial optional group is not silently filled`() {
        SBCWaffleReview.evaluate(slab.copy(analysisMomentKnMPerM = 50.0),30.0,420.0)
    }
    @Test(expected = IllegalArgumentException::class) fun `negative moment is outside section scope`() {
        SBCWaffleReview.evaluate(adopted.copy(analysisMomentKnMPerM = -1.0),30.0,420.0)
    }
    @Test(expected = IllegalArgumentException::class) fun `effective depth outside section is rejected`() {
        SBCWaffleReview.evaluate(adopted.copy(adoptedEffectiveDepthMm = 350.0),30.0,420.0)
    }
    @Test(expected = IllegalArgumentException::class) fun `compression controlled trial is not accepted by rho cap`() {
        SBCWaffleReview.evaluate(adopted.copy(adoptedSteelAreaMm2PerRib = 4000.0),30.0,420.0)
    }
}
