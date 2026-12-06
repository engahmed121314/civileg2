package com.civileg.app.domain.calculations

import com.civileg.app.domain.ShearWallInput
import com.civileg.app.domain.WallType
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.StepStatus
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Steps 2 and 3 of the shear wall page print the method the selected engine runs.
 *
 * Hand read of the three paths, from the engines:
 *  - ECP (ECPShearWall.designWall): flexure by strain compatibility, 0.67 fcu/gamma_c over a = 0.8c, steel fy/gamma_s,
 *    and the demand is compared with Mn directly. The vertical steel is a minimum-steel layout,
 *    As = rho_min bw Lw over two curtains (designVerticalReinforcement); it is not the flexural steel.
 *  - ACI (ACIShearWall): As = (Mu/phi - Pu (d - Lw/2)) / (fy (d - a/2)) with a from 0.85 f'c bw a = As fy + Pu.
 *  - SBC (SBCShearWall.sbcFlexure): the smallest two-curtain layout with rho_l >= 0.0025 (11.6.2 a), then Mu <= phi Mn
 *    on that layout; the reported area is that minimum.
 *  - The one text the page printed for all three, "As = M / (0.87fy j d)", describes none of them.
 *
 * No engine number changes in this commit. This test pins the formula text, the code the engine itself reported in its
 * notes, and the rule that a flexure check which did not run is never printed as a failure.
 */
class ShearWallStepTextTest {

    private val engine = CalculatorEngine(mockk(relaxed = true))

    private fun steps(code: DesignCode, input: ShearWallInput = ShearWallInput()): Pair<List<String>, List<String>> {
        val res = engine.designShearWall(input, code)
        val two = res.calculationSteps.first { it.stepNumber == 2 }
        val three = res.calculationSteps.first { it.stepNumber == 3 }
        assertEquals("step 2 is the flexural demand row", "Flexural Demand", two.title)
        assertEquals("step 3 is the vertical steel row", "Vertical Reinforcement", three.title)
        return res.codeNotes to listOf(two.formula, two.result, two.status.name, three.formula)
    }

    @Test
    fun `ECP compares the demand with Mn and prints a minimum-steel vertical layout`() {
        val (notes, s) = steps(DesignCode.ECP)
        assertTrue(notes.toString(), notes.any { it.contains("ECP 203-2025") })
        assertTrue(s[0], s[0].contains("Mu ≤ Mn"))
        assertFalse("ECP applies no phi on the resistance: ${s[0]}", s[0].contains("φMn"))
        assertTrue(s[3], s[3].contains("ρmin·bw·Lw"))
        assertTrue(s[3], s[3].contains("minimum-steel layout"))
        assertFalse("the vertical bars are not the flexural steel: ${s[3]}", s[3].contains("M / "))
    }

    @Test
    fun `ACI prints the axial-flexural solution, or the distributed minimum when it could not run`() {
        val (notes, s) = steps(DesignCode.ACI)
        assertTrue(notes.toString(), notes.any { it.contains("ACI 318") })
        assertTrue(s[0], s[0].contains("φMn"))
        assertTrue("one of the two ACI vertical texts: ${s[3]}",
            s[3].contains("Pu·(d − Lw/2)") || s[3].contains("ρv,min·bw·Lw"))
        assertFalse("no lever arm of the form j d: ${s[3]}", s[3].contains("j·d"))
    }

    @Test
    fun `SBC prints the phi-reduced moment and the minimum layout it then checks`() {
        val (notes, s) = steps(DesignCode.SBC)
        assertTrue(notes.toString(), notes.any { it.contains("SBC 304") })
        assertTrue(s[0], s[0].contains("φMn"))
        assertTrue(s[3], s[3].contains("ρl,min·h·Lw"))
        assertTrue("SBC checks the layout as phi Mn: ${s[3]}", s[3].contains("Mu ≤ φMn"))
    }

    @Test
    fun `a flexure check that did not run is not printed as a failure`() {
        // SBC returns no flexural solution for a special wall: the concentrated end steel placement is not specified.
        val (_, s) = steps(DesignCode.SBC, ShearWallInput(wallType = WallType.SPECIAL))
        assertEquals("the row must warn, not fail: ${s[1]}", StepStatus.WARNING.name, s[2])
        assertFalse("an unrun check is not advice to add steel: ${s[1]}", s[1].contains("Increase reinforcement"))
        assertTrue("the row names the missing item: ${s[1]}", s[1].startsWith("Flexure"))
        assertTrue("and claims no capacity: ${s[1]}", s[1].contains("no moment capacity"))
    }

    @Test
    fun `no code still prints the retired formula`() {
        for (code in DesignCode.values()) {
            val (_, s) = steps(code)
            for (text in listOf(s[0], s[3])) {
                assertFalse("$code still prints the retired formula: $text", text.contains("0.87fy"))
            }
        }
    }
}
