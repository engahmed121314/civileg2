package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.ecp.ECPSlab
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Step 4 of the solid slab page prints the expression the ECP engine sized the main steel with.
 * It printed "As = M / (0.87fy·j·d)", which ECPSlab does not compute: the engine uses fs = fy/gamma_s
 * with the K-method lever arm z, and the section minimum ratio on b x h where that governs. The
 * expected text is the engine's own constant, so the row cannot drift from the expression behind
 * the number beside it. SBC and ACI keep the ratio form their strip applies.
 */
class SlabMainSteelBasisTest {
    private val engine = CalculatorEngine(mockk(relaxed = true))

    private fun slab(code: DesignCode, lx: Double = 6.0, ly: Double = 6.0) =
        engine.designSlab(
            lx = lx, ly = ly, deadLoad = 4.0, liveLoad = 3.0,
            fcu = 30.0, fy = 360.0, ts = 220.0, preferredDiameter = 16,
            code = code, type = CalculatorEngine.SlabType.SOLID,
            dropPanelThickness = 280.0, columnSize = 500.0, prestressForce = 1500.0
        )

    @Test fun `ECP main steel prints the K-method basis its engine used`() {
        // 6 x 6 is a two-way panel and 6 x 9 is also two-way (long <= 2 x short); both directions come
        // from ECPSlab.designSlabStrip, so both carry the same recorded basis.
        for ((lx, ly) in listOf(6.0 to 6.0, 6.0 to 9.0)) {
            val step = slab(DesignCode.ECP, lx, ly).calculationSteps.first { it.stepNumber == 4 }
            assertEquals("$lx x $ly", ECPSlab.BASIS, step.formula)
            assertFalse("$lx x $ly", step.formula.contains("0.87fy"))
        }
    }

    @Test fun `SBC and ACI keep the ratio form their strip applies`() {
        for (code in listOf(DesignCode.SBC, DesignCode.ACI)) {
            val step = slab(code).calculationSteps.first { it.stepNumber == 4 }
            assertTrue("$code", step.formula.contains("Rn = Mu"))
            assertFalse("$code", step.formula.contains("0.87fy"))
        }
    }

    @Test fun `no solid slab step prints NaN`() {
        for (code in DesignCode.values()) {
            for (step in slab(code).calculationSteps) {
                assertFalse("$code step ${step.stepNumber}",
                    (step.formula + step.formulaWithValues + step.result).contains("NaN"))
            }
        }
    }
}
