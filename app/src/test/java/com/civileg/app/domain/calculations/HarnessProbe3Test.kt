package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.base.WaffleSlabDesign.SupportCase
import com.civileg.app.domain.calculations.base.WaffleSlabDesign.WaffleSlabInput
import com.civileg.app.domain.calculations.ecp.ECPWaffleSlabDesign
import org.junit.Test

/**
 * Scratch probe 3 for the lane: the one case the first two probes did not print, and the one inferred value in the
 * patch. Prints only; asserts nothing. Deleted before anything merges.
 */
class HarnessProbe3Test {

    @Test
    fun probe3() {
        println("PROBE3-BEGIN")
        val page = WaffleSlabInput(supportCase = SupportCase.ON_BEAMS)
        val ecp = ECPWaffleSlabDesign()

        // WaffleHandNumbersTest > "Rib with bars still gets its Mumax row ...": defaults, rib spacing 1200, topping 100.
        val r = ecp.design(page.copy(ribSpacing = 1200.0, toppingThickness = 100.0))
        println(
            "PROBE3-RIBWITHBARS input supportCase=ON_BEAMS ribSpacing=1200 topping=100 lx=" + page.lx +
                " ly=" + page.ly + " ribWidth=" + page.ribWidth + " ribHeight=" + page.ribHeight +
                " fcu=" + page.fcu + " fy=" + page.fy + " cover=" + page.clearCover +
                " live=" + page.liveLoad + " dead=" + page.deadLoad
        )
        val y = r.ribDesignY
        if (y == null) {
            println("PROBE3-RIBWITHBARS Y=null")
        } else {
            val f = y.flexureReinforcement
            println(
                "PROBE3-RIBWITHBARS Y requiredArea=" + f.requiredArea + " providedArea=" + f.providedArea +
                    " bars=" + f.bars + " dia=" + f.diameter + " spacing=" + f.spacing +
                    " ribEffectiveDepthMm=" + y.ribEffectiveDepthMm + " momentKnM=" + y.momentKnM +
                    " momentLimitKnM=" + y.momentLimitKnM + " rows=" + y.rowsPerRow +
                    " flexureUtil=" + y.flexureUtilization + " safe=" + y.isSafe
            )
        }

        // The default ON_BEAMS case the lane already has: the Y rib's diameter, which the DXF bar strings inferred.
        val d = ecp.design(page)
        val dx = d.ribDesign
        val dy = d.ribDesignY
        println(
            "PROBE3-DEFAULT X dia=" + (dx?.flexureReinforcement?.diameter) + " bars=" + (dx?.flexureReinforcement?.bars) +
                " providedArea=" + (dx?.flexureReinforcement?.providedArea) + " rows=" + (dx?.rowsPerRow)
        )
        println(
            "PROBE3-DEFAULT Y dia=" + (dy?.flexureReinforcement?.diameter) + " bars=" + (dy?.flexureReinforcement?.bars) +
                " providedArea=" + (dy?.flexureReinforcement?.providedArea) + " rows=" + (dy?.rowsPerRow)
        )
        println("PROBE3-END")
    }
}
