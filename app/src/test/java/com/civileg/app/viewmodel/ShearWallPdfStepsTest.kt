package com.civileg.app.viewmodel

import com.civileg.app.domain.ShearWallInput
import com.civileg.app.domain.WallType
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.StepStatus
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The shear wall page shows its steps and the PDF prints the same list. Both read one source, so a step the
 * engine did not compute (a wall whose shear was never checked) cannot be on the page and missing from the report.
 */
class ShearWallPdfStepsTest {
    private val engine = CalculatorEngine(mockk(relaxed = true))

    @Test fun `the PDF methodology carries exactly the steps the screen card shows`() {
        for (code in DesignCode.values()) for (t in WallType.values()) {
            val res = engine.designShearWall(ShearWallInput(wallType = t), code)
            assertEquals("$code $t", res.calculationSteps, shearWallPdfSteps(res))
            assertTrue("$code $t", shearWallPdfSteps(res).isNotEmpty())
        }
    }

    @Test fun `an unchecked wall keeps its warning step in the report`() {
        // ECP ordinary wall: no in-plane shear clause is implemented for it, so step 4 carries the engine's own
        // sentence with a warning status. It must reach the report, and it must carry no NaN and no verdict.
        val res = engine.designShearWall(ShearWallInput(), DesignCode.ECP)
        val step = shearWallPdfSteps(res).first { it.stepNumber == 4 }
        assertEquals(StepStatus.WARNING, step.status)
        assertFalse(step.result, step.result.contains("NaN"))
    }
}
