package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.calculations.sbc.SBCJointStrength.BeamEnd
import com.civileg.app.domain.calculations.sbc.SBCJointStrength.Direction
import com.civileg.app.domain.calculations.sbc.SBCJointStrength.Layer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Nominal strengths for SBC 304-CR-18 18.7.3.2. The beam values are checked against hand algebra; the column values are the
 * equilibrium solution at the given axial force, and the pure compression strength is checked against 22.4.2.2.
 */
class SBCJointStrengthTest {

    private val a20 = Math.PI * 100.0   // area of one 20 mm bar, mm2
    private val a16 = Math.PI * 64.0    // area of one 16 mm bar, mm2

    /** 3 x 20 mm bars, d = 540 mm, b = 300 mm, f'c = 25 MPa, fy = 420 MPa: a = As fy / (0.85 f'c b) = 62.09 mm. */
    @Test
    fun beamSaggingSinglyReinforcedMatchesHandAlgebra() {
        val end = BeamEnd(300.0, 600.0, topBars = emptyList(), bottomBars = listOf(Layer(60.0, 3.0 * a20)))
        val mn = SBCJointStrength.beamSaggingKnM(end, 25.0, 420.0)!!
        // Mn = As fy (d - a/2) = 942.478 x 420 x (540 - 31.05) = 201.46 kN.m
        assertEquals(201.46, mn, 0.5)
    }

    @Test
    fun slabBarsInTensionRaiseHoggingStrength() {
        val bare = BeamEnd(300.0, 600.0, topBars = listOf(Layer(60.0, 3.0 * a20)), bottomBars = listOf(Layer(60.0, 3.0 * a16)))
        val withSlab = bare.copy(slabTopBars = listOf(Layer(45.0, 4.0 * a16)))
        val without = SBCJointStrength.beamHoggingKnM(bare, 25.0, 420.0)!!
        val with = SBCJointStrength.beamHoggingKnM(withSlab, 25.0, 420.0)!!
        assertTrue("slab steel in tension must add to Mnb, got $with vs $without", with > without)
    }

    @Test
    fun beamEndWithoutTensionSteelHasNoStrength() {
        val end = BeamEnd(300.0, 600.0, topBars = emptyList(), bottomBars = emptyList())
        assertNull(SBCJointStrength.beamSaggingKnM(end, 25.0, 420.0))
        assertNull(SBCJointStrength.beamHoggingKnM(end, 25.0, 420.0))
    }

    /** 400 x 400, 8 x 20 mm bars in three layers; Po = 0.85 f'c (Ag - As) + fy As = 4151.6 kN. */
    @Test
    fun columnStrengthIsNullAbovePureCompression() {
        val layers = listOf(Layer(60.0, 3.0 * a20), Layer(200.0, 2.0 * a20), Layer(340.0, 3.0 * a20))
        assertNull(SBCJointStrength.nominalMomentKnM(400.0, 400.0, 25.0, 420.0, layers, 4300.0))
        val atZero = SBCJointStrength.nominalMomentKnM(400.0, 400.0, 25.0, 420.0, layers, 0.0)!!
        val atPu = SBCJointStrength.nominalMomentKnM(400.0, 400.0, 25.0, 420.0, layers, 1500.0)!!
        assertTrue("Mn grows with axial compression up to the balanced point, got $atZero then $atPu", atPu > atZero)
        assertEquals(162.96, atZero, 0.5)
        assertEquals(271.72, atPu, 0.5)
    }

    @Test
    fun beamSumAddsBothSidesInTheSwayDirection() {
        val left = BeamEnd(300.0, 600.0, topBars = listOf(Layer(60.0, 3.0 * a20)), bottomBars = listOf(Layer(60.0, 3.0 * a16)))
        val right = left.copy()
        val rightSway = SBCJointStrength.beamSumKnM(left, right, swayRight = true, fcPrime = 25.0, fy = 420.0)!!
        val leftSway = SBCJointStrength.beamSumKnM(left, right, swayRight = false, fcPrime = 25.0, fy = 420.0)!!
        // sway right: left sagging + right hogging; sway left: left hogging + right sagging
        assertEquals(
            SBCJointStrength.beamSaggingKnM(left, 25.0, 420.0)!! + SBCJointStrength.beamHoggingKnM(right, 25.0, 420.0)!!,
            rightSway, 1e-9
        )
        assertEquals(
            SBCJointStrength.beamHoggingKnM(left, 25.0, 420.0)!! + SBCJointStrength.beamSaggingKnM(right, 25.0, 420.0)!!,
            leftSway, 1e-9
        )
    }

    @Test
    fun jointRatioTakesTheWeakerDirection() {
        val ratio = SBCJointStrength.jointRatio(listOf(Direction(500.0, 100.0), Direction(400.0, 200.0)))!!
        assertEquals(400.0 / (1.2 * 200.0), ratio, 1e-9)
        assertNull(SBCJointStrength.jointRatio(listOf(Direction(500.0, 0.0))))
    }
}
