package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.base.WaffleSlabDesign
import com.civileg.app.domain.calculations.base.WaffleSlabDesign.SupportCase
import com.civileg.app.domain.calculations.base.WaffleSlabDesign.WaffleSlabInput
import com.civileg.app.domain.calculations.ecp.ECPWaffleSlabDesign
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import io.mockk.mockk
import org.junit.Test

/**
 * Scratch probe for the lane: prints the values the fifteen failures cannot show. Not an assertion test; it exists
 * only so the harness run can carry the numbers into the job log, and it is deleted before anything merges.
 */
class HarnessProbeTest {

    @Test
    fun probe() {
        println("PROBE-BEGIN")
        // 1) The shear contract case: what the wrapper now takes.
        val engine = CalculatorEngine(mockk(relaxed = true))
        for (code in DesignCode.entries) {
            val r = engine.designBeam(250.0, 600.0, 5.0, 25.0, 400.0, 15.0, 10.0, 16, code)
            println(
                "PROBE-SHEAR code=$code vu=${r.vu} stirrups=${r.stirrups.diameter}mm x${r.stirrups.numLegs}@${r.stirrups.spacing} " +
                    "bottom=${r.reinforcementBottom.numBars}x${r.reinforcementBottom.diameter} " +
                    "top=${r.reinforcementTop.numBars}x${r.reinforcementTop.diameter} shearCapacity=${r.shearCapacity}"
            )
        }
        // 2) The waffle ribs: the two default ribs and the h-250 rib.
        val engineW = ECPWaffleSlabDesign()
        val base = WaffleSlabInput(supportCase = SupportCase.ON_BEAMS)
        val cases = listOf("default" to base, "h250" to base.copy(ribHeight = 250.0))
        for ((name, input) in cases) {
            val res = engineW.design(input)
            val rib = res.ribDesign
            if (rib == null) {
                println("PROBE-RIB $name ribDesign=null assessment=${res.assessment}")
                continue
            }
            val f = rib.flexureReinforcement
            println(
                "PROBE-RIB $name requiredArea=${f.requiredArea} providedArea=${f.providedArea} " +
                    "bars=${f.bars} dia=${f.diameter} spacing=${f.spacing} ribEffectiveDepthMm=${rib.ribEffectiveDepthMm} " +
                    "momentKnM=${rib.momentKnM} momentLimitKnM=${rib.momentLimitKnM} " +
                    "flexureUtil=${rib.flexureUtilization} util=${rib.utilizationRatio} rows=${rib.rowsPerRow} safe=${rib.isSafe}"
            )
        }
        println("PROBE-END")
    }
}
