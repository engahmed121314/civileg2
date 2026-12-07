package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import io.mockk.mockk
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The waffle slab result reports the rib design when there is one, and nothing when there is not.
 *
 * The waffle branch of designSlab builds its SlabResult with the rib's numbers (bars per rib, their diameter,
 * the rib spacing, the rib's design moment, the rib design's cost) instead of a 0 spacing / 0 diameter bar, a
 * 0.0 moment and a 0.0 cost. Those placeholders printed an empty main-steel line under its label and
 * "0.0 kN.m" in the Mx row, and the plan drawing took a zero bar.
 *
 * On the path this page takes today the rib design does not exist: the branch carries the slab on columns
 * (supportCase = ON_COLUMNS at CalculatorEngine, waffle branch) and ECPWaffleSlabDesign.design refuses
 * anything that is not ON_BEAMS, because a waffle carried directly on columns needs a drop panel and a
 * flat-slab analysis this page does not implement. So the rib-reporting lines in that branch are unreachable
 * until the path can design a rib, and what the tests below pin is the refusal shape: no bar, no moment, and
 * the page printing neither. WaffleScopeRegressionTest owns the ribDesign null / non-null contract itself.
 */
class WaffleResultCarriesRibDesignTest {
    private val engine = CalculatorEngine(mockk(relaxed = true))

    private fun waffle(code: DesignCode) = engine.designSlab(
        lx = 6.0, ly = 6.0, deadLoad = 4.0, liveLoad = 3.0,
        fcu = 30.0, fy = 360.0, ts = 300.0, preferredDiameter = 16,
        code = code, type = CalculatorEngine.SlabType.WAFFLE,
        columnSize = 500.0
    )

    @Test fun refusedWaffleCarriesNoBarOnEitherCode() {
        listOf(DesignCode.ECP, DesignCode.SBC).forEach { code ->
            val r = waffle(code)
            assertTrue("$code bar string '${r.reinforcementMain.barString}' must be empty",
                r.reinforcementMain.barString.isEmpty())
            assertTrue("$code secondary bar string '${r.reinforcementSecondary.barString}' must be empty",
                r.reinforcementSecondary.barString.isEmpty())
        }
    }

    @Test fun refusedWaffleCarriesNoMomentOnEitherCode() {
        listOf(DesignCode.ECP, DesignCode.SBC).forEach { code ->
            val r = waffle(code)
            assertTrue("$code moment ${r.momentX} must be absent", r.momentX.isNaN())
            assertTrue("$code momentY ${r.momentY} must be absent", r.momentY.isNaN())
        }
    }

    @Test fun refusalIsNotReportedAsSafe() {
        val r = waffle(DesignCode.ECP)
        assertTrue("a refused waffle must not read as safe", !r.isSafe)
        assertTrue("the refusal must reach the page as a warning", r.warnings.isNotEmpty())
    }
}
