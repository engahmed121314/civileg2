package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.calculations.utils.CalculatorEngine.SupportType
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The factored design moments were extracted into CalculatorEngine.beamActions so the crack-width check could take a
 * service moment from the same geometry. This test writes the old expressions out by hand, term for term, and asserts
 * the function returns them exactly - not approximately - for every support type over a table of spans and loads.
 *
 * If any case differs, the extraction changed a design number and the patch stops.
 */
class BeamActionsTest {

    private val spans = listOf(1.5, 2.0, 3.0, 4.25, 6.0, 8.0, 12.0)
    private val loads = listOf(0.5, 3.0, 12.75, 40.0, 105.5)

    private fun assertSameForAll(action: (Double, Double) -> Unit) {
        for (l in spans) for (w in loads) action(l, w)
    }

    @Test
    fun `simply supported and roller hinged match the old expressions`() {
        assertSameForAll { l, w ->
            val expected = CalculatorEngine.BeamActions(0.0, w * l * l / 8.0, w * l / 2.0)
            assertEquals(expected, CalculatorEngine.beamActions(w, l, SupportType.HINGED_HINGED))
            assertEquals(expected, CalculatorEngine.beamActions(w, l, SupportType.ROLLER_HINGED))
        }
    }

    @Test
    fun `fixed fixed matches the old expressions`() {
        assertSameForAll { l, w ->
            val expected = CalculatorEngine.BeamActions(w * l * l / 12.0, w * l * l / 24.0, w * l / 2.0)
            assertEquals(expected, CalculatorEngine.beamActions(w, l, SupportType.FIXED_FIXED))
        }
    }

    @Test
    fun `fixed hinged matches the old expressions`() {
        assertSameForAll { l, w ->
            val expected = CalculatorEngine.BeamActions(
                w * l * l / 8.0, 9.0 * w * l * l / 128.0, 5.0 * w * l / 8.0
            )
            assertEquals(expected, CalculatorEngine.beamActions(w, l, SupportType.FIXED_HINGED))
        }
    }

    @Test
    fun `cantilever matches the old expressions`() {
        assertSameForAll { l, w ->
            val expected = CalculatorEngine.BeamActions(w * l * l / 2.0, 0.0, w * l)
            assertEquals(expected, CalculatorEngine.beamActions(w, l, SupportType.CANTILEVER))
        }
    }
}
