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
            val factory=com.civileg.app.domain.calculations.CalculationFactory.getBeamDesign(code).calculateShearReinforcement(25.0,400.0,250.0,d,r.vu,0.0,com.civileg.app.domain.entities.LoadCombination.DEAD_LIVE)
            val avPerMm=r.stirrups.numLegs*kotlin.math.PI*r.stirrups.diameter*r.stirrups.diameter/4.0/r.stirrups.spacing
            assertEquals(factory.providedShearReinforcement/1000.0,avPerMm,1e-9)
            val vc=if(code==DesignCode.ECP) 0.12*kotlin.math.sqrt(25.0/1.5)*250.0*d/1000.0 else factory.concreteShearCapacity
            val vs=avPerMm*(if(code==DesignCode.ECP) 400.0/1.15 else 400.0)*d/1000.0
            val phi=if(code==DesignCode.ECP) 1.0 else 0.75
            val max=r.vu/factory.utilizationRatio
            assertEquals(minOf(phi*(vc+vs),max),r.shearCapacity,1e-8)
            assertTrue(r.shearCapacity<1000.0)
            assertTrue(r.stirrups.description.contains("${r.stirrups.diameter} mm"))
            val extreme=engine.designBeam(250.0,600.0,5.0,25.0,400.0,1500.0,1000.0,16,code)
            assertFalse(extreme.isSafe)
        }
    }

    @Test fun `code checks reject excessive spacing legs and demand with redesign reasons`() {
        val good=BeamShearCodeReview.review(DesignCode.ECP,25.0,400.0,250.0,600.0,542.0,100.0,10.0,2,200.0)
        assertTrue(good.numericChecksPass)
        // The verdict needs both halves: every row the review prints passed, and every caveat the case left open was
        // answered. A design that meets every printed row but never declared its link steel is still open, and the
        // review says which questions it is waiting on.
        assertFalse("an undeclared case keeps the verdict open", good.codeAcceptanceComplete)
        assertTrue("an undeclared case names the caveats it is waiting on", good.unresolved.isNotEmpty())
        // Counted, not just "some": an ECP case has exactly three caveats (link steel, gravity applicability, detailing),
        // and the cylinder-strength caveat is not one of them. If a fourth existed, or one of these were satisfied by
        // the fixture rather than by a declaration, this number would not be 3 and the reachability case below would be
        // passing for a reason other than the one it claims.
        assertEquals("an ECP case waits on exactly its three caveats", 3, good.unresolved.size)
        val answered=BeamShearCodeReview.review(DesignCode.ECP,25.0,400.0,250.0,600.0,542.0,100.0,10.0,2,200.0,
            declared=BeamShearCodeReview.CaseDeclarations(
                linkSteelIsHighGradeDeformed=true,
                gravityNoTorsionNoSeismic=true,
                detailingFromCaseData=true))
        // Same numbers, same code, only the three declarations differ, so the acceptance below is reachable because the
        // questions were answered and for no other reason.
        assertTrue("a case that answered every caveat accepts the code", answered.codeAcceptanceComplete)
        assertTrue("an answered case has no caveat left to print", answered.unresolved.isEmpty())
        val bad=BeamShearCodeReview.review(DesignCode.ECP,25.0,400.0,450.0,600.0,542.0,5000.0,6.0,2,250.0)
        assertTrue(bad.checks.count { !it.passed }>=4)
        assertTrue(bad.checks.filterNot { it.passed }.all { it.redesign.isNotBlank() })
        assertFalse("a failed row must keep the verdict open", bad.codeAcceptanceComplete)
        val spacing=BeamShearCodeReview.review(DesignCode.ACI,25.0,400.0,250.0,600.0,200.0,100.0,10.0,2,150.0)
        assertFalse(spacing.checks.first { it.name.contains("spacing") }.passed)
        assertTrue("an ACI case that did not declare a cylinder strength says so", spacing.unresolved.any { it.contains("cylinder") })
        assertFalse("and its verdict stays open for that reason", spacing.codeAcceptanceComplete)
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
