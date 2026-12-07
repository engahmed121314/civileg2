package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import io.mockk.mockk
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * No slab page prints a punching verdict it did not compute.
 *
 * punchingSafe defaulted to true on SlabResult and no slab path ever assigned it, so the result card printed
 * "Punching: Safe" for every solid, hollow-block and waffle slab while nothing had checked punching at all.
 * The field is now null unless a path writes a verdict, and the card and the report print the row only then.
 */
class SlabPunchingVerdictAbsentTest {
    private val engine = CalculatorEngine(mockk(relaxed = true))

    private fun slab(type: CalculatorEngine.SlabType, code: DesignCode) = engine.designSlab(
        lx = 6.0, ly = 6.0, deadLoad = 4.0, liveLoad = 3.0,
        fcu = 30.0, fy = 360.0, ts = 300.0, preferredDiameter = 16,
        code = code, type = type, columnSize = 500.0
    )

    @Test fun solidSlabCarriesNoPunchingVerdict() {
        assertNull(slab(CalculatorEngine.SlabType.SOLID, DesignCode.ECP).punchingSafe)
    }

    @Test fun hollowBlockSlabCarriesNoPunchingVerdict() {
        assertNull(slab(CalculatorEngine.SlabType.HOLLOW_BLOCK, DesignCode.SBC).punchingSafe)
    }

    @Test fun waffleSlabCarriesOnlyTheVerdictItsDesignWrote() {
        // The waffle design writes no punching check on any code today; when it does, this becomes non-null.
        assertNull(slab(CalculatorEngine.SlabType.WAFFLE, DesignCode.ECP).punchingSafe)
    }
}
