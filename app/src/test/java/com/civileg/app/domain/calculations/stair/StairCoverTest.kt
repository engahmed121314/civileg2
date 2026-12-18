package com.civileg.app.domain.calculations.stair

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The cover is one number with three readers.
 *
 * The lanes choose it (ECP 203 Table 2-21 interior 25, ACI 318 38, SBC 304 40) and record it on the result; the sheet
 * draws the bars at it, the bar schedule cuts the hooks from it and the page reads it. These tests hold the record to
 * the lane's own constant for each code, so a lane that changes its cover cannot leave the sheet and the schedule
 * drawing the old one.
 */
class StairCoverTest {

    // designStaircase is an instance method (CalculatorEngine.kt:4255), not a static: the engine is built the way
    // EngineeringDetailExpansionTest.kt:198 builds it, one relaxed mock, and the design is reached through it.
    private val engine = CalculatorEngine(io.mockk.mockk(relaxed = true))

    private fun design(code: DesignCode): CalculatorEngine.StairResult =
        engine.designStaircase(
            type = CalculatorEngine.StairType.SINGLE_FLIGHT,
            span = 3.0, riser = 175.0, tread = 300.0,
            deadLoad = 1.5, liveLoad = 3.0, fcu = 25.0, fy = 400.0,
            preferredDiameter = 12, code = code, stairWidthMm = 1200.0
        )

    @Test
    fun eachLaneRecordsTheCoverItDesignedWith() {
        // The values are the lanes' own constants: ECPStaircase.COVER_INTERIOR, ACIStaircase.COVER_INTERIOR,
        // SBCStaircase.COVER_INTERIOR. They stay private to the lane that chooses them; this is the check that the
        // recorded value is the one the design used.
        assertEquals(25.0, design(DesignCode.ECP).coverMm, 1e-9)
        assertEquals(38.0, design(DesignCode.ACI).coverMm, 1e-9)
        assertEquals(40.0, design(DesignCode.SBC).coverMm, 1e-9)
    }

    @Test
    fun theReadersTakeTheRecordAndNotTheCode() {
        val result = design(DesignCode.ECP)
        assertEquals("a recorded cover is the one every reader uses", 25.0, StairCover.of(result), 1e-9)
        // A row saved before the field carries 0: the reconstruction is the lane's current default, and it is named as
        // a reconstruction rather than passed off as a record.
        val legacy = result.copy(coverMm = 0.0)
        assertEquals(25.0, StairCover.of(legacy), 1e-9)
        assertEquals(38.0, StairCover.forRowSavedBeforeTheField(DesignCode.ACI), 1e-9)
    }

    @Test
    fun theCageIsOneFormula() {
        // Height across the waist and length along the slope, the two numbers the sheet draws and the schedule cuts.
        assertEquals(110.0, StairCage.heightMm(160.0, 25.0), 1e-9)
        assertEquals(kotlin.math.hypot(300.0, 175.0) - 50.0, StairCage.lengthMm(300.0, 175.0, 25.0), 1e-9)
        // A cover larger than the member leaves nothing, never a negative length.
        assertEquals(0.0, StairCage.heightMm(40.0, 25.0), 1e-9)
    }
}
