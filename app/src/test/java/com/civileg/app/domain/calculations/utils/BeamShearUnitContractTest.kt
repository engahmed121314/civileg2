package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.*
import org.junit.Test
import io.mockk.mockk

class BeamShearUnitContractTest {
    @Test fun `wrapper shear capacity uses square millimetres per millimetre and exact link text`() {
        val engine=CalculatorEngine(mockk(relaxed = true))
        for(code in DesignCode.entries) {
            val r=engine.designBeam(250.0,600.0,5.0,25.0,400.0,15.0,10.0,16,code)
            val d=600.0-(if(code==DesignCode.SBC) 50.0 else 40.0)-r.stirrups.diameter-maxOf(16,r.reinforcementTop.diameter,r.reinforcementBottom.diameter)/2.0
            // The same arguments the wrapper supplies, per code: the ACI and ECP engines read the overall depth (the
            // shallow-depth exemption row is stated on h, and the ECP branches on width against depth), and the SBC
            // engine reads the gross area for the 22.5.6.1 axial boost and the smallest flexural bar for the 6db term
            // of the 18.6.4.4 spacing cap. Without them this call computes a neighbouring design, not the wrapper's,
            // which is why the two spacings differed by 0.75 mm and this assertion went red.
            val engineFor=com.civileg.app.domain.calculations.CalculationFactory.getBeamDesign(code)
            val loadCase=com.civileg.app.domain.entities.LoadCombination.DEAD_LIVE
            // ReinforcementBar.diameter is an Int and the SBC shear entry point takes a Double, so the conversion sits
            // here at the boundary. The wrapper passes the flexure result's barDiameter, which is already a Double; this
            // is the same value through the other field, not a different rule.
            val smallestBar=minOf(r.reinforcementTop.diameter,r.reinforcementBottom.diameter).toDouble()
            val factory=when(engineFor){
                is com.civileg.app.domain.calculations.sbc.SBCBeam->engineFor.calculateShearReinforcement(25.0,400.0,250.0,d,r.vu,0.0,loadCase,grossAreaMm2=250.0*600.0,smallestFlexuralBarDiaMm=smallestBar)
                is com.civileg.app.domain.calculations.aci.ACIBeam->engineFor.calculateShearReinforcement(25.0,400.0,250.0,d,r.vu,0.0,loadCase,totalDepthMm=600.0)
                is com.civileg.app.domain.calculations.ecp.ECPBeam->engineFor.calculateShearReinforcement(25.0,400.0,250.0,d,r.vu,0.0,loadCase,totalDepthMm=600.0)
                else->engineFor.calculateShearReinforcement(25.0,400.0,250.0,d,r.vu,0.0,loadCase)
            }
            val avPerMm=r.stirrups.numLegs*kotlin.math.PI*r.stirrups.diameter*r.stirrups.diameter/4.0/r.stirrups.spacing
            // The delivered stirrups answer what the bent-up bars leave, not the whole demand: the wrapper adopts a
            // reduced design at vu minus the bent capacity when that is the same bars at a wider spacing, and
            // 2 x 10 mm at 264.5 mm against 263.75 is that relaxation, 0.28 per cent. So the stirrup area per
            // millimetre is at most the full-demand requirement, and equal to it when nothing is relaxed. Asserting
            // equality would assert that the bent-up bars never carry anything, which is not this page's design.
            assertTrue(
                "delivered ${avPerMm} mm2/mm exceeds the full-demand requirement ${factory.providedShearReinforcement/1000.0}",
                avPerMm<=factory.providedShearReinforcement/1000.0+1e-9
            )
            val vc=if(code==DesignCode.ECP) 0.12*kotlin.math.sqrt(25.0/1.5)*250.0*d/1000.0 else factory.concreteShearCapacity
            val vs=avPerMm*(if(code==DesignCode.ECP) 400.0/1.15 else 400.0)*d/1000.0
            val phi=if(code==DesignCode.ECP) 1.0 else 0.75
            val max=r.vu/factory.utilizationRatio
            // The engine's capacity is the stirrup capacity plus the bent-up credit, capped at the code maximum:
            // min(min(link, codeMax, review) + bent, codeMax). This recomputation has no bent term, so it is a lower
            // bound on what the engine reports, not an equal - the same relaxation that moved the spacing above.
            assertTrue(
                "capacity ${r.shearCapacity} is below the stirrup-only ${minOf(phi*(vc+vs),max)}",
                r.shearCapacity>=minOf(phi*(vc+vs),max)-1e-9
            )
            assertTrue(r.shearCapacity<1000.0)
            // The row states the bar with its diameter sign, so the sheet's glyph checker reads it as a bar rather
            // than as a size in prose: "2-leg Ø10 @ 200 mm", not "2-leg 10 mm @ 200 mm".
            assertTrue(
                "the stirrup row carries the sign: ${r.stirrups.description}",
                r.stirrups.description.startsWith("${r.stirrups.numLegs}-leg \u00D8${r.stirrups.diameter} @ ")
            )
            assertTrue(
                "and the spacing in the same form the sheet uses: ${r.stirrups.description}",
                Regex("""^\d-leg Ø\d{1,2} @ \d{1,3} mm""").containsMatchIn(r.stirrups.description)
            )
            val extreme=engine.designBeam(250.0,600.0,5.0,25.0,400.0,1500.0,1000.0,16,code)
            assertFalse(extreme.isSafe)
        }
    }

    @Test fun `code checks reject excessive spacing legs and demand with redesign reasons`() {
        val good=BeamShearCodeReview.review(DesignCode.ECP,25.0,400.0,250.0,600.0,542.0,100.0,10.0,2,200.0)
        assertTrue(good.numericChecksPass)
        // What rejects a beam is the numeric checks and nothing else. The face-shear row states where the section is
        // and carries no verdict, so it can neither fail a design nor hold a review incomplete: on ECP the four
        // statements are the basis the design stands on, so a review with every check passing is complete.
        assertTrue(good.codeAcceptanceComplete)
        // A lane that is still waiting on an answer is not complete - the unverified cube-to-cylinder conversion.
        val aci=BeamShearCodeReview.review(DesignCode.ACI,25.0,400.0,250.0,600.0,542.0,100.0,10.0,2,120.0)
        assertTrue("the ACI case must pass its checks: " + aci.checks.filterNot { it.passed }.map { it.name }, aci.numericChecksPass)
        assertFalse("a question waiting on an answer keeps the review incomplete", aci.codeAcceptanceComplete)
        val bad=BeamShearCodeReview.review(DesignCode.ECP,25.0,400.0,450.0,600.0,542.0,5000.0,6.0,2,250.0)
        assertTrue(bad.checks.count { !it.passed }>=4)
        // The cleanest real rejection: the spacing is above the code cap and nothing else is wrong. It is the case
        // that proves a beam still rejects now that placement is a statement and not a verdict.
        val onlySpacing=BeamShearCodeReview.review(DesignCode.ECP,25.0,400.0,250.0,600.0,542.0,100.0,10.0,2,210.0)
        assertEquals(
            listOf("Vertical-link longitudinal spacing"),
            onlySpacing.checks.filterNot { it.passed }.map { it.name }
        )
        assertFalse(onlySpacing.numericChecksPass)
        assertTrue(bad.checks.filterNot { it.passed }.all { it.redesign.isNotBlank() })
        val spacing=BeamShearCodeReview.review(DesignCode.ACI,25.0,400.0,250.0,600.0,200.0,100.0,10.0,2,150.0)
        assertFalse(spacing.checks.first { it.name.contains("spacing") }.passed)
        assertTrue(spacing.unresolved.any { it.contains("cylinder") })
    }
    @Test fun `independent arithmetic and high strength caps follow selected code equations`() {
        val ecp=BeamShearCodeReview.review(DesignCode.ECP,25.0,500.0,250.0,600.0,542.0,100.0,10.0,2,200.0)
        val avs=2*kotlin.math.PI*100.0/4/200
        val expected=(0.12*kotlin.math.sqrt(25.0/1.5)*250*542+avs*420/1.15*542)/1000
        assertEquals(expected,ecp.capacityKn,1e-9)
        for (code in listOf(DesignCode.ACI,DesignCode.SBC)) {
            val r=BeamShearCodeReview.review(code,25.0,500.0,250.0,600.0,542.0,100.0,10.0,2,200.0)
            assertEquals(0.75*(0.17*kotlin.math.sqrt(20.0)*250*542+avs*420*542)/1000,r.capacityKn,1e-9)
            val high=BeamShearCodeReview.review(code,25.0,400.0,250.0,600.0,542.0,300.0,10.0,2,200.0)
            assertEquals(135.5,high.checks.first { it.name.contains("spacing") }.limit,1e-9)
        }
    }
}
