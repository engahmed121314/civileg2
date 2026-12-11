package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.base.WaffleBeamLayout
import com.civileg.app.domain.calculations.base.WaffleHeadCalc
import com.civileg.app.domain.calculations.base.WaffleSlabDesign
import com.civileg.app.domain.calculations.base.WaffleSlabDesign.SupportCase
import com.civileg.app.domain.calculations.base.WaffleSlabDesign.WaffleSlabInput
import com.civileg.app.domain.calculations.ecp.ECPWaffleSlabDesign
import com.civileg.app.domain.calculations.sbc.SBCWaffleSlabDesign
import com.civileg.app.domain.calculations.aci.ACIWaffleSlabDesign
import com.civileg.app.domain.calculations.utils.BbsGenerator
import com.civileg.app.domain.calculations.utils.BoqEstimator
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.*
import org.junit.Test

class WaffleScopeRegressionTest {
    private val engine = ECPWaffleSlabDesign()
    private val beam = WaffleSlabInput(supportCase = SupportCase.ON_BEAMS)

    @Test fun `no support choice cannot silently become a beam slab`() {
        val r = engine.design(WaffleSlabInput())
        assertFalse(r.assessed)
        assertNull(r.ribDesign)
        assertEquals("INCOMPLETE", r.assessment)
    }

    @Test fun `columns have no head assumptions or fabrication outputs`() {
        val r = engine.design(beam.copy(supportCase = SupportCase.ON_COLUMNS))
        assertNull(r.ribDesign)
        assertNull(r.punchingShearCheck)
        assertNull(r.solidHeadDesign)
        assertFalse(r.isSafe)
        assertEquals(0.0, r.concreteVolume, 0.0)
        assertFalse(r.assessed)
    }

    @Test fun `SBC and ACI whole page remain unassessed`() {
        listOf(SBCWaffleSlabDesign(), ACIWaffleSlabDesign()).forEach {
            val r = it.design(beam)
            assertFalse(r.assessed)
            assertNull(r.ribDesign)
            assertEquals(4, r.safetyChecks.size)
        }
    }

    @Test fun `high live load and aspect ratio outside sourced branch are withheld`() {
        assertNull(engine.design(beam.copy(liveLoad = 5.01)).ribDesign)
        assertNull(engine.design(beam.copy(ly = 12001.0)).ribDesign)
        assertNotNull(engine.design(beam.copy(liveLoad = 5.0)).ribDesign)
        assertNotNull(engine.design(beam.copy(ly = 12000.0)).ribDesign)
    }

    @Test fun `Marcus interpolation and solid envelope hand calculation`() {
        // ECP Table 6-2(a), printed: r1.25 => alpha .5745, beta .237.
        // the design reference concrete density25; full-solid analysis envelope25*.350=8.750.
        // wu=1.4*(3+8.75)+1.6*3=21.25; wX=7.324875; MX=32.9619375; VX=21.974625.
        // wY=3.02175; MY=21.2466796875; VY=11.3315625.
        val (a, b) = WaffleHeadCalc.loadShare(1.25, 3.0)
        assertEquals(.5745, a, 1e-9)
        assertEquals(.237, b, 1e-9)
        val r = engine.design(beam)
        val x = engine.designRib(30.0,400.0,150.0,300.0,600.0,6000.0,21.25*.5745,LoadCombination.DEAD_LIVE,25.0)
        val y = engine.designRib(30.0,400.0,150.0,300.0,600.0,7500.0,21.25*.237,LoadCombination.DEAD_LIVE,25.0)
        assertEquals(x.flexureReinforcement, r.ribDesign!!.flexureReinforcement)
        assertEquals(y.flexureReinforcement, r.ribDesignY!!.flexureReinforcement)
        assertEquals(x.utilizationRatio, r.ribDesign!!.utilizationRatio, 1e-9)
        assertFalse(r.assessed)
        assertFalse(r.isSafe)
    }

    @Test fun `trial geometry volume is not the self weight envelope`() {
        // the design reference: L=2X+ne+(n-1)b. Default nX9 nY11, X375 Y525.
        // Concrete6*7.5*.35-9*11*.45*.45*.3=9.73575 m3, not full-solid15.75.
        val r = engine.design(beam)
        assertEquals(9, r.voidsAlongX)
        assertEquals(11, r.voidsAlongY)
        assertEquals(375.0, r.solidPartXMm, 1e-9)
        assertEquals(525.0, r.solidPartYMm, 1e-9)
        assertEquals(9.73575, r.concreteVolume, 1e-8)
        val sourceExample = WaffleBeamLayout.layout(8000.0,8000.0,500.0,100.0,250.0)!!
        assertEquals(15, sourceExample.nx)
        assertEquals(300.0, sourceExample.xxMm, 1e-9)
        assertEquals(0.0, r.steelWeight, 0.0)
        assertTrue(BbsGenerator.generateWaffleSlabBbs("WS1",r,6000.0,7500.0,600.0,1000.0).isEmpty())
        assertTrue(BoqEstimator.waffleSlabRows(r,6.0,7.5).isEmpty())
    }

    @Test fun `known failures outrank incomplete design`() {
        val r = engine.design(beam.copy(deadLoad = 100.0))
        assertTrue(r.hasFailedChecks)
        assertTrue(r.verdict.startsWith("FAIL"))
        assertEquals("FAIL", r.assessment)
        assertFalse(r.isSafe)
    }

    @Test fun `cover input changes the calculated reinforcement rather than only the drawing`() {
        val a = engine.design(beam.copy(clearCover = 20.0))
        val b = engine.design(beam.copy(clearCover = 55.0))
        assertNotEquals(a.ribDesign!!.flexureReinforcement, b.ribDesign!!.flexureReinforcement)
    }

    @Test fun `assessment metadata distinguishes complete incomplete and failure`() {
        val partial = WaffleSlabDesign.WaffleSlabResult(isSafe = false, utilizationRatio = .5)
        assertEquals("INCOMPLETE", partial.assessment)
        assertEquals("COMPLETE", partial.copy(assessed = true, isSafe = true).assessment)
        assertEquals("FAIL", partial.copy(assessed = true).assessment)
    }

    @Test fun `rib bars read as a count per rib, never as a bar at the rib spacing`() {
        val r = engine.design(beam)
        val text = WaffleSlabDesign.ribBarText(r.ribDesign!!)
        assertEquals("4 φ12 per rib (2 + 2)", text)
        assertFalse(text.contains("@600"))
        assertEquals("3 φ12 per rib", WaffleSlabDesign.ribBarText(r.ribDesignY!!))
    }

    @Test fun `required steel belongs to the depth the bars and capacity use`() {
        // X rib: 4 dia 12 in 2 + 2 rows, centroid 49.5 mm, d = 250.5 mm. At that d the requirement is 447.4 mm2,
        // not the 405 mm2 that a single-row d of 269 mm would give. Y rib is one row, so d stays 269 and 247 mm2.
        val r = engine.design(beam)
        assertEquals(250.5, r.ribDesign!!.ribEffectiveDepthMm, 1e-9)
        assertEquals(447.4, r.ribDesign!!.flexureReinforcement.requiredArea, 0.5)
        assertEquals(269.0, r.ribDesignY!!.ribEffectiveDepthMm, 1e-9)
        assertEquals(247.0, r.ribDesignY!!.flexureReinforcement.requiredArea, 0.5)
    }

    @Test fun `the effective span takes the greater of clear plus h and 1 point 05 clear, then caps`() {
        // ECP 203-2025 6-2-1-1-1 item أ, printed: «مساوياً للبحر الخالص، مضافاً إليه سمك البلاطة أو ١٫٠٥ البحر
        // الخالص أيهما أكبر على أن لا يزيد عن المسافة بين محاور الركائز». Greater of the two, then capped.
        // The case in the test above has the cap binding below both candidates, so a min of all three gives the
        // same answer there. These two cases have the cap clear of both, so the two rules disagree and the printed
        // one is pinned: a short span on wide supports takes clear + h, a long span takes 1.05 clear.
        val rule = com.civileg.app.domain.calculations.ecp.ECP2020JoistRules
        // clear 2000, h 300, 400 mm supports each side: centre-to-centre 2400, max(2300, 2100) = 2300. A min of
        // all three would return 2100.
        assertEquals(2300.0, rule.simpleRibEffectiveSpanMm(2000.0, 300.0, 400.0, 400.0), 1e-9)
        // clear 8000, h 300, 400 mm supports each side: centre-to-centre 8800, max(8300, 8400) = 8400. A min of
        // all three would return 8300.
        assertEquals(8400.0, rule.simpleRibEffectiveSpanMm(8000.0, 300.0, 400.0, 400.0), 1e-9)
        // The cap still binds when it falls below both: clear 6000, h 350, 250 mm supports -> 6250.
        assertEquals(6250.0, rule.simpleRibEffectiveSpanMm(6000.0, 350.0, 250.0, 250.0), 1e-9)
    }

    @Test fun `the span basis is asked and the clear span becomes the effective span`() {
        // ECP 203-2025 6-2-1-1-1(a): the greater of clear + h and 1.05 clear, capped at centre-to-centre.
        // Clear 6000 on 250 mm supports, h 350: max(6350, 6300) = 6350, capped at 6250 = 6250 mm, so the X rib
        // needs more steel than the 6000 mm centre-to-centre default. This case alone cannot tell the printed rule
        // from a min of all three, because the cap binds below both candidates; the test above pins the difference.
        val c2c = engine.design(beam)
        val noWidth = engine.design(beam.copy(spanBasis = WaffleSlabDesign.SpanBasis.CLEAR))
        assertNull(noWidth.ribDesign)
        assertTrue(noWidth.warnings.any { it.contains("6-2-1-1-1") })
        val clear = engine.design(beam.copy(spanBasis = WaffleSlabDesign.SpanBasis.CLEAR, supportWidthMm = 250.0))
        assertEquals(5, clear.ribDesign!!.flexureReinforcement.bars)
        assertEquals(4, c2c.ribDesign!!.flexureReinforcement.bars)
        assertTrue(clear.codeNotes.any { it.contains("effective span") && it.contains("6250.0") })
        assertTrue(c2c.codeNotes.any { it.contains("centre-to-centre") })
    }

    @Test fun `900 mm rib spacing is inside the ECP 6-2-3 limit but its topping is not`() {
        // ECP 203-2025 6-2-3 item 1 allows the rib spacing up to 1500 mm, so 900 mm is legal and gets no row.
        // Item 2 needs the topping to reach max(e/12, 50) with e = 900 - 150 = 750, so the topping row asks for
        // 62.5 mm and the 50 mm topping fails it.
        val r = engine.design(beam.copy(ribSpacing = 900.0))
        assertTrue(r.safetyChecks.none { it.name.contains("Rib spacing") })
        val topping = r.safetyChecks.first { it.name.startsWith("Topping") }
        assertEquals(62.5, topping.limit, 1e-9)
        assertFalse(topping.passed)
        assertTrue(r.warnings.any { it.contains("e/12 = 62.5") })
    }

    @Test fun `rib spacing above 1500 mm gets its row with the clause`() {
        val r = engine.design(beam.copy(ribSpacing = 1600.0))
        val row = r.safetyChecks.first { it.name.contains("Rib spacing") }
        assertEquals(1600.0, row.calculated, 1e-9)
        assertEquals(1500.0, row.limit, 1e-9)
        assertFalse(row.passed)
        assertTrue(row.name.contains("6-2-3"))
        assertTrue(r.warnings.any { it.contains("6-2-3") && it.contains("1500") })
    }

    @Test fun `a narrow rib against a deep slab gets the rib width row`() {
        // t = 650 mm, so 6-2-3 item 3 needs max(t/4 = 162.5 mm, 100 mm) and the 150 mm rib fails it.
        val r = engine.design(beam.copy(ribHeight = 600.0))
        val row = r.safetyChecks.first { it.name.contains("Rib width") }
        assertEquals(150.0, row.calculated, 1e-9)
        assertEquals(162.5, row.limit, 1e-9)
        assertFalse(row.passed)
        assertTrue(row.name.contains("6-2-3"))
    }

    @Test fun `both ribs carry the shear demand and the steel area a reader needs`() {
        // Inside the ECP 4-2-2-1-6(د)(2) limit (h 250 mm), hand_check.py: X Vu 20.16 kN, 5 bars = 565 mm2;
        // Y Vu 10.40 kN, 3 bars = 339 mm2 (the 226 mm2 once written here was 2 bars and never the engine's design).
        val r = engine.design(beam.copy(ribHeight = 250.0))
        assertEquals(20.16, r.ribDesign!!.shearDemandKn, 0.01)
        assertEquals(10.40, r.ribDesignY!!.shearDemandKn, 0.01)
        assertEquals(565.0, r.ribDesign!!.flexureReinforcement.providedArea, 1.0)
        assertEquals(339.0, r.ribDesignY!!.flexureReinforcement.providedArea, 1.0)
        // At the 300 mm default the rib is outside the limit, so no shear demand is printed.
        val deep = engine.design(beam)
        assertTrue(deep.ribDesign!!.shearDemandKn.isNaN())
        assertEquals(339.0, deep.ribDesignY!!.flexureReinforcement.providedArea, 1.0)
    }

    @Test fun `the note says the topping flange was left out of the flexural capacity`() {
        val r = engine.design(beam)
        assertTrue(r.codeNotes.any { it.contains("topping flange is ignored") })
    }

    @Test fun `page utilization is demand over resistance, not a minimum check ratio`() {
        // Topping 50 mm sits exactly on its minimum, which used to force the page to 100.0 percent while the ribs were at 99.1.
        // Inside the shear limit (5000 x 6250, h 250, hand_check.py): X rib 93.9 percent, Y rib 86.3, page = the larger.
        val r = engine.design(beam.copy(lx = 5000.0, ly = 6250.0, ribHeight = 250.0))
        assertTrue(r.safetyChecks.all { it.passed })
        assertEquals(0.939, r.utilizationRatio, 0.002)
        // At the 300 mm default the rib shows its flexure ratio 99.1 percent, shear being withheld; the page is not accepted.
        val d = engine.design(beam)
        assertEquals(0.991, d.ribDesign!!.utilizationRatio, 0.002)
        // The page ratio is the real larger rib ratio, never raised; the failure is carried by the assessment and the clause row.
        assertEquals(0.991, d.utilizationRatio, 0.002)
        assertEquals("FAIL", d.assessment)
    }

    @Test fun `concrete-only shear is withheld when the rib is deeper than the clause allows`() {
        // ECP 203-2025 4-2-2-1-6(د)(2): limit = max(250, 2.5 ts, stem/2) = max(250, 125, 75) = 250 mm, so the 300 mm default is already outside it.
        val inside = engine.design(beam.copy(ribHeight = 250.0))
        assertTrue(inside.ribDesign!!.shearReinforcement.concreteShearCapacity.isFinite())
        assertTrue(inside.ribDesign!!.shearReinforcement.isSafe)
        val deep = engine.design(beam)
        val rib = deep.ribDesign!!
        assertTrue(rib.shearReinforcement.concreteShearCapacity.isNaN())
        assertFalse(rib.shearReinforcement.isSafe)
        assertFalse(rib.isSafe)
        assertTrue(deep.hasFailedChecks)
        assertEquals("FAIL", deep.assessment)
        assertTrue(deep.safetyChecks.any { it.name.contains("4-2-2-1-6") && !it.passed })
        assertTrue(deep.warnings.any { it.contains("4-2-2-1-6") && it.contains("Next step") })
        assertTrue(deep.codeNotes.any { it.contains("Next step") })
    }

    @Test fun `a failing rib shows its real ratio, not one raised to 100 percent`() {
        // 6000 x 7500, h 250 (hand_check.py): the X rib fails the Mumax limit while its flexure ratio is 99.0 percent.
        val r = engine.design(beam.copy(ribHeight = 250.0))
        assertFalse(r.ribDesign!!.isSafe)
        assertEquals(0.990, r.ribDesign!!.utilizationRatio, 0.002)
        assertEquals(0.871, r.ribDesignY!!.utilizationRatio, 0.002)
    }

    @Test fun `the failure-marker flag is set where the ratio is a stand-in and only there`() {
        // Real ratios: the default and the passing case are not markers, and the ratio values are untouched.
        assertFalse(engine.design(beam).utilizationIsFailureMarker)
        assertFalse(engine.design(beam).ribDesign!!.utilizationIsFailureMarker)
        assertFalse(engine.design(beam.copy(lx = 5000.0, ly = 6250.0, ribHeight = 250.0)).utilizationIsFailureMarker)
        // Not assessed results carry 0.0, which must never print as a percentage.
        val none = engine.design(WaffleSlabInput())
        assertEquals(0.0, none.utilizationRatio, 0.0)
        assertTrue(none.utilizationIsFailureMarker)
        assertTrue(engine.design(beam.copy(liveLoad = 6.0)).utilizationIsFailureMarker)
        assertTrue(SBCWaffleSlabDesign().design(beam).utilizationIsFailureMarker)
        assertTrue(ACIWaffleSlabDesign().design(beam).utilizationIsFailureMarker)
        // Head not inside the column zone: the fixed 2.0 stand-in is flagged, a real ratio is not.
        val outside = WaffleHeadCalc.punching(WaffleHeadCalc.Code.ECP, 30.0, 300.0, 400.0, 350.0, 100.0)
        assertEquals(2.0, outside.utilizationRatio, 0.0)
        assertTrue(outside.utilizationIsFailureMarker)
        val inside = WaffleHeadCalc.punching(WaffleHeadCalc.Code.ECP, 30.0, 1500.0, 400.0, 350.0, 100.0)
        assertFalse(inside.utilizationIsFailureMarker)
        // Shear not computed (no Shear object): the rib's 2.0 stand-in is flagged.
        val noShear = com.civileg.app.domain.calculations.base.WaffleRibCalc.design(
            com.civileg.app.domain.calculations.beam.BeamBarLayout.Code.ECP, com.civileg.app.domain.calculations.beam.BeamBarLayout.DIAMETERS,
            com.civileg.app.domain.calculations.base.WaffleRibCalc.ecpFlex(30.0, 400.0, 150.0),
            150.0, 250.0, 600.0, 6000.0, 10.0, 25.0, 0.0,
            { d, asCalc -> 100.0 }, null, "shear not computed", mutableListOf(), mutableListOf())
        assertTrue(noShear.utilizationIsFailureMarker)
    }

    @Test fun `overstressed rib is not accepted by inventing a solid extension`() {
        // h 250 mm is inside the concrete-only limit, but Mu is past what any layout carries: flexure is refused, the 36 kN shear demand
        // (statics: 10 kN/m2 x 1.2 m x 6 m / 2) is still reported, and the rib is not accepted.
        val r = engine.designRib(30.0,400.0,150.0,250.0,1200.0,6000.0,10.0,LoadCombination.DEAD_LIVE)
        assertEquals(36.0, r.shearDemandKn, 0.01)
        assertFalse(r.flexureIsSafe)
        assertFalse(r.isSafe)
        assertFalse(r.shearReinforcement.isSafe)
        // At 300 mm the shear is withheld, never replaced by a number; the rib is still not accepted.
        val deep = engine.designRib(30.0,400.0,150.0,300.0,1200.0,6000.0,10.0,LoadCombination.DEAD_LIVE)
        assertFalse(deep.shearReinforcement.isSafe)
        assertTrue(deep.shearReinforcement.concreteShearCapacity.isNaN())
        assertFalse(deep.isSafe)
    }
}
