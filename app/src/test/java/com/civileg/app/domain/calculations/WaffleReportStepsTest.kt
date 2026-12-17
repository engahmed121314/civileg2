package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.aci.ACIWaffleSlabDesign
import com.civileg.app.domain.calculations.base.WaffleSlabDesign
import com.civileg.app.domain.calculations.base.WaffleSlabDesign.SupportCase
import com.civileg.app.domain.calculations.base.WaffleSlabDesign.WaffleSlabInput
import com.civileg.app.domain.calculations.ecp.ECPWaffleSlabDesign
import com.civileg.app.domain.calculations.sbc.SBCWaffleSlabDesign
import com.civileg.app.domain.entities.CodeProvisions
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

/**
 * The waffle report prints the calculation steps its engine actually ran, and no others.
 *
 * The PDF's "Calculation n" rows are the result's own codeNotes (WaffleSlabViewModel writes them straight through),
 * so what the report states is what the engine wrote. The generic reporter steps are switched off for this report
 * because the review runs no factored load, no moment coefficient, no shear and no deflection.
 *
 * ECP is the one waffle engine that forms a load, in WaffleBeamDesign.run, from CodeProvisions rather than from a
 * literal; SBC and ACI form none and must say nothing about one.
 */
class WaffleReportStepsTest {

    private fun input(code: DesignCode) = WaffleSlabInput(
        lx = 6000.0, ly = 6000.0, ribSpacing = 600.0, ribWidth = 120.0, ribHeight = 400.0,
        toppingThickness = 75.0, solidHeadSize = 1000.0, columnWidth = 400.0,
        fcu = 25.0, fy = 360.0, liveLoad = 3.0, deadLoad = 4.0, clearCover = 25.0,
        designCode = code, supportCase = SupportCase.ON_BEAMS
    )

    @Test
    fun `the SBC and ACI waffle reports state no load combination at all`() {
        val designs: List<Pair<WaffleSlabDesign, DesignCode>> = listOf(
            SBCWaffleSlabDesign() to DesignCode.SBC,
            ACIWaffleSlabDesign() to DesignCode.ACI
        )
        designs.forEach { (design, code) ->
            val r: WaffleSlabDesign.WaffleSlabResult = design.design(input(code))
            val printed = r.codeNotes + r.warnings
            // Neither engine forms a factored load, so neither may print one: the old default step read
            // "Wu = 1.4*DL + 1.6*LL" under a design-code label for a page that computed nothing.
            assertTrue("no Wu line may reach the report: $printed", printed.none { it.contains("Wu =") })
            assertTrue("no load-combination step may reach the report: $printed",
                printed.none { it.contains("Load Combination", ignoreCase = true) })
            assertTrue("no bare 1.4 factor may reach the report: $printed", printed.none { it.contains("1.4*") })
        }
    }

    @Test
    fun `the ECP waffle report states the combination its engine applied, from the code provisions`() {
        val r = ECPWaffleSlabDesign().design(input(DesignCode.ECP))
        val wu = r.codeNotes.firstOrNull { it.startsWith("Wu = ") }
        assertTrue("the ECP engine's own Wu line must reach the report: ${r.codeNotes}", wu != null)
        // The factors are the code's own, printed from CodeProvisions rather than from a literal in the line.
        val gravity = CodeProvisions.forCode(DesignCode.ECP)
        assertTrue(wu!!, wu.contains(String.format(Locale.US, "%.1f", gravity.loadFactorDead)))
        assertTrue(wu, wu.contains(String.format(Locale.US, "%.1f", gravity.loadFactorLive)))
        assertTrue(wu, wu.contains("ECP 203"))
        // And the self weight it carries is the engine's own, so the line is the computation that ran.
        assertTrue(wu, wu.contains("self weight"))
    }
}
