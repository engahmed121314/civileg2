package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Test

/** The spacing verdict stays separate from capacity, and still gates the result. */
class BeamSpacingRowTest {
    private val engine = CalculatorEngine(mockk(relaxed = true))

    @Test fun spacingFailureHasItsOwnRowAndStillFailsOverallResult() {
        // Small effective depth makes the table spacing limit tighter than the
        // existing 50 mm app floor. Zero demand keeps capacity independent.
        val result = engine.designBeam(
            width = 250.0, height = 120.0, span = 1.0, fcu = 30.0, fy = 400.0,
            deadLoad = 0.0, liveLoad = 0.0, preferredDiameter = 12,
            code = DesignCode.ACI, customMoment = 0.0, customShear = 0.0,
            autoIncludeSelfWeight = false
        )
        val spacing = result.safetyChecks.single { it.name == "Stirrup Spacing" }
        val capacity = result.safetyChecks.single { it.name == "Shear Capacity" }
        assertEquals(false, spacing.isSafe)
        assertEquals(true, capacity.isSafe)
        assertEquals(false, result.isSafe)
        assertEquals(result.stirrups.spacing, spacing.value, 1e-8)
        assertEquals(result.stirrups.requiredSpacing, spacing.limit, 1e-8)
        assertEquals(50.0, result.stirrups.spacing, 1e-8)
    }
}
