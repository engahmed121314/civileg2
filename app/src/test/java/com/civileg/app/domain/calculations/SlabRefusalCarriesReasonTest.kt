package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import io.mockk.mockk
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A refusal reaches the page as a refusal, not only as a warning string.
 *
 * The waffle design refuses a slab carried directly on columns (this page's support case), and the reason
 * used to survive only as a "Not designed: ..." warning among the others, while the result card printed a
 * ratio and 0.000 m3 of concrete for a design that was never produced. SlabResult now carries the reason and
 * the card and the report print it in place of the verdict and the quantities.
 */
class SlabRefusalCarriesReasonTest {
    private val engine = CalculatorEngine(mockk(relaxed = true))

    private fun slab(type: CalculatorEngine.SlabType, code: DesignCode = DesignCode.ECP) = engine.designSlab(
        lx = 6.0, ly = 6.0, deadLoad = 4.0, liveLoad = 3.0,
        fcu = 30.0, fy = 360.0, ts = 300.0, preferredDiameter = 16,
        code = code, type = type, columnSize = 500.0
    )

    @Test fun refusedWaffleCarriesTheEnginesReason() {
        val reason = slab(CalculatorEngine.SlabType.WAFFLE).refusalReason
        assertNotNull("a waffle on columns is refused and must say why", reason)
        assertTrue("reason '$reason' must name the case", reason!!.contains("columns"))
    }

    @Test fun designedSolidSlabCarriesNoRefusal() {
        assertNull(slab(CalculatorEngine.SlabType.SOLID).refusalReason)
    }
}
