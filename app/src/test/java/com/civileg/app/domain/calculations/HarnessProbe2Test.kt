package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.base.WaffleSlabDesign
import com.civileg.app.domain.calculations.base.WaffleSlabDesign.SupportCase
import com.civileg.app.domain.calculations.base.WaffleSlabDesign.WaffleSlabInput
import com.civileg.app.domain.calculations.ecp.ECPBeam
import com.civileg.app.domain.calculations.ecp.ECPWaffleSlabDesign
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Test

/**
 * Scratch probe 2 for the lane: the four cases the first probe did not print, and the values the assertions behind
 * each reported failure would read. Prints only; asserts nothing. Deleted before anything merges.
 */
class HarnessProbe2Test {

    private fun rows(r: WaffleSlabDesign.WaffleSlabResult, tag: String) {
        r.safetyChecks.forEach { c ->
            println("PROBE2-ROW $tag name='${c.name}' calculated=${c.calculated} limit=${c.limit} passed=${c.passed}")
        }
    }

    @Test
    fun probe2() {
        println("PROBE2-BEGIN")

        // 1) WaffleHandNumbersTest > A rib row is named ... : page defaults + ribHeight 250
        val page = WaffleSlabInput(supportCase = SupportCase.ON_BEAMS)
        val ecp = ECPWaffleSlabDesign()
        val open = ecp.design(page.copy(ribHeight = 250.0))
        val rib = open.ribDesign
        println(
            "PROBE2-ARIB input supportCase=ON_BEAMS ribHeight=250 lx=${page.lx} ly=${page.ly} ribSpacing=${page.ribSpacing} " +
                "ribWidth=${page.ribWidth} topping=${page.toppingThickness} live=${page.liveLoad} dead=${page.deadLoad} " +
                "fcu=${page.fcu} fy=${page.fy} cover=${page.clearCover}"
        )
        if (rib != null) {
            val f = rib.flexureReinforcement
            println(
                "PROBE2-ARIB requiredArea=${f.requiredArea} providedArea=${f.providedArea} bars=${f.bars} dia=${f.diameter} " +
                    "spacing=${f.spacing} ribEffectiveDepthMm=${rib.ribEffectiveDepthMm} momentKnM=${rib.momentKnM} " +
                    "momentLimitKnM=${rib.momentLimitKnM} flexureUtil=${rib.flexureUtilization} " +
                    "shearDemandKn=${rib.shearDemandKn} shearUtil=${rib.utilizationRatio} rows=${rib.rowsPerRow} safe=${rib.isSafe}"
            )
        }
        rows(open, "A250")

        // 2) WaffleScopeRegressionTest > page utilization ... : lx 5000 ly 6250 h 250
        val page2 = ecp.design(page.copy(lx = 5000.0, ly = 6250.0, ribHeight = 250.0))
        val rib2 = page2.ribDesign
        println("PROBE2-PAGE lx=5000 ly=6250 ribHeight=250 pageUtil=${page2.utilizationRatio} assessment=${page2.assessment} safe=${page2.isSafe}")
        if (rib2 != null) {
            println(
                "PROBE2-PAGE rib requiredArea=${rib2.flexureReinforcement.requiredArea} providedArea=${rib2.flexureReinforcement.providedArea} " +
                    "bars=${rib2.flexureReinforcement.bars} dia=${rib2.flexureReinforcement.diameter} d=${rib2.ribEffectiveDepthMm} " +
                    "momentKnM=${rib2.momentKnM} momentLimitKnM=${rib2.momentLimitKnM} flexureUtil=${rib2.flexureUtilization} " +
                    "shearDemandKn=${rib2.shearDemandKn} shearUtil=${rib2.utilizationRatio} rows=${rib2.rowsPerRow}"
            )
        }
        rows(page2, "PAGE")

        // 3) EcpWaffleFactorTest > ribSteelMatchesSingleFactoredKMethod
        val r3 = ECPWaffleSlabDesign().designRib(30.0, 400.0, 150.0, 300.0, 600.0, 6000.0, 10.0, LoadCombination.DEAD_LIVE)
        println("PROBE2-FACTOR input fcu=30 fy=400 bw=150 h=300 s=600 L=6000 wu=10 result=$r3")

        // 4) ECPBeamCapacityTest > utilization uses the stress block with gamma_c
        val r4 = ECPBeam().calculateFlexureReinforcement(
            fcu = 25.0, fy = 360.0, width = 250.0, effectiveDepth = 550.0, totalDepth = 600.0,
            designMoment = 200.0, loadCombination = LoadCombination.DEAD_LIVE
        )
        println("PROBE2-GAMMA input b=250 d=550 h=600 fcu=25 fy=360 Mu=200 result=$r4")

        println("PROBE2-END")
    }
}
