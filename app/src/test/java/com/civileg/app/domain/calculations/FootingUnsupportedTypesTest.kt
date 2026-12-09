package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import io.mockk.mockk
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** Footing types without a real engine path must be refused, never answered with an isolated-pad result. */
class FootingUnsupportedTypesTest {
    private val engine = CalculatorEngine(mockk(relaxed = true))

    private fun run(type: CalculatorEngine.FootingType, p2: Double = 0.0, distance: Double = 0.0) =
        engine.calculateFooting(type, 1200.0, 25.0, 400.0, 150.0, 300.0, 500.0, DesignCode.ECP, ps = 800.0, p2 = p2, distance = distance)

    @Test fun strapStripRaftAndPileCapAreRefused() {
        listOf(
            CalculatorEngine.FootingType.STRAP, CalculatorEngine.FootingType.STRIP,
            CalculatorEngine.FootingType.RAFT, CalculatorEngine.FootingType.PILE_CAP
        ).forEach { t ->
            val e = assertThrows(IllegalArgumentException::class.java) { run(t) }
            val m = e.message.orEmpty()
            // The refusal has to be the type's own. A steel-grade refusal is an IllegalArgumentException too, so a bare
            // "something threw" assertion would be satisfied by the wrong refusal entirely.
            assertTrue(t.name + ": the message names the type, got: " + m, m.contains(t.displayNameEn))
            assertTrue(t.name + ": the message says the type is not designed here, got: " + m,
                m.contains("not supported") || m.contains("page"))
            assertFalse(t.name + ": the refusal must not be the steel-grade refusal, got: " + m,
                m.contains("Table 4-1"))
        }
    }

    @Test fun combinedWithoutSecondColumnIsRefusedNotDesignedAsIsolated() {
        val e1 = assertThrows(IllegalArgumentException::class.java) { run(CalculatorEngine.FootingType.COMBINED) }
        assertTrue("combined: the message asks for the second column, got: " + e1.message,
            e1.message.orEmpty().contains("second column"))
        assertFalse("combined: the refusal must not be the steel-grade refusal", e1.message.orEmpty().contains("Table 4-1"))
        val e2 = assertThrows(IllegalArgumentException::class.java) {
            run(CalculatorEngine.FootingType.COMBINED, p2 = 1000.0)
        }
        assertTrue("combined with P2 only: the message asks for the distance, got: " + e2.message,
            e2.message.orEmpty().contains("distance"))
    }

    @Test fun isolatedStillDesigns() {
        val r = run(CalculatorEngine.FootingType.ISOLATED)
        assertTrue(r.width > 0 && r.length > 0)
    }
}
