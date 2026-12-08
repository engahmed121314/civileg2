package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.ShearWallInput
import com.civileg.app.domain.WallType
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The coupling beam shear is the beam's own demand from the analysis, entered by the engineer. The page never
 * derives it from a proportion of the wall shear, and an absent value is reported as unassessed rather than
 * defaulted.
 */
class SBCShearWallCouplingDemandInputTest {
    private val wall = SBCShearWall()

    private fun input(shear: Double?) = ShearWallInput(
        wallType = WallType.COUPLED,
        wallLength = 4000.0, wallThickness = 300.0, wallHeight = 3000.0, numberOfStories = 10,
        axialLoad = 5000.0, shearForce = 800.0, bendingMoment = 3000.0,
        fcu = 30.0, fy = 400.0, fyv = 250.0, clearCover = 25.0,
        couplingBeamLength = 2000.0, couplingBeamHeight = 800.0, couplingBeamClearSpan = 1500.0,
        couplingBeamShear = shear
    )

    @Test
    fun withoutAnEnteredShearTheRowSaysSo() {
        val note = wall.designWall(input(null)).unassessed.first { it.startsWith("Coupling beam") }
        assertTrue(note, note.contains("no coupling beam shear was entered"))
    }

    @Test
    fun anEnteredShearIsReportedWithItsValue() {
        val note = wall.designWall(input(175.0)).unassessed.first { it.startsWith("Coupling beam") }
        assertTrue(note, note.contains("175.0 kN"))
    }
}
