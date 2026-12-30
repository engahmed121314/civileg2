package com.civileg.app.domain.calculations

import com.civileg.app.domain.ShearWallInput
import com.civileg.app.domain.WallType
import com.civileg.app.domain.calculations.ecp.ECPShearWall
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * ECP 203 6-8-3-7, the coupling beams between shear walls.
 *
 * The clause is banded on the clear span over the overall depth: at or above 4 the beam follows 6-8-2-3-1, at or
 * below 2 it takes two intersecting diagonal groups symmetric about midspan, and between the two either applies.
 * Each group holds at least 4 bars, and the shear stress is capped by Eq 6-66,
 * qu = 2 Asd fy sin(alpha) / (b d gamma_s) not above 0.7 sqrt(fcu / gamma_c).
 *
 * The shear demand is the engineer's value: the page cannot derive it, so a blank demand refuses the check rather
 * than passing it at zero, and an entered demand above the capacity fails.
 */
class ShearWallCouplingBeamTest {

    private fun wall(
        ln: Double = 1600.0,
        h: Double = 600.0,
        b: Double = 200.0,
        d: Double? = 1000.0,
        diagCount: Int? = 4,
        diagDia: Double? = 16.0,
        angle: Double? = 45.0,
        shear: Double? = 400.0,
        wallType: WallType = WallType.COUPLED
    ) = ShearWallInput(
        wallType = wallType,
        wallLength = 4000.0,
        wallThickness = 300.0,
        wallHeight = 3000.0,
        numberOfStories = 10,
        axialLoad = 5000.0,
        shearForce = 800.0,
        bendingMoment = 3000.0,
        fcu = 30.0,
        fy = 400.0,
        fyv = 250.0,
        clearCover = 25.0,
        couplingBeamLength = b,
        couplingBeamHeight = h,
        couplingBeamClearSpan = ln,
        couplingBeamShear = shear,
        couplingBeamEffectiveDepth = d,
        couplingDiagonalBarCount = diagCount,
        couplingDiagonalBarDiameter = diagDia,
        couplingDiagonalAngleDeg = angle
    )

    private val gammaC = 1.5
    private val gammaS = 1.15

    /** Eq 6-66 in N/mm2, from the print's own expression. */
    private fun qu(asd: Double, angleDeg: Double, b: Double, d: Double, fy: Double = 400.0) =
        2.0 * asd * fy * sin(Math.toRadians(angleDeg)) / (b * d * gammaS)

    private fun cap(fcu: Double = 30.0) = 0.7 * sqrt(fcu / gammaC)

    private fun row(res: com.civileg.app.domain.ShearWallResult, fragment: String) =
        res.safetyChecks.firstOrNull { it.name.contains(fragment) }

    @Test
    fun theBandIsReadFromTheClearSpanOverTheOverallDepth() {
        // 1600/600 = 2.67, between 2 and 4.
        val middle = ECPShearWall().designWall(wall(ln = 1600.0, h = 600.0))
        assertTrue(middle.codeNotes.any { it.contains("6-8-3-7 ج") })
        // 3000/600 = 5, at or above 4.
        val long = ECPShearWall().designWall(wall(ln = 3000.0, h = 600.0))
        assertTrue(long.codeNotes.any { it.contains("6-8-3-7 أ") })
        // 900/600 = 1.5, at or below 2.
        val short = ECPShearWall().designWall(wall(ln = 900.0, h = 600.0))
        assertTrue(short.codeNotes.any { it.contains("6-8-3-7 ب") })
    }

    @Test
    fun fewerThanFourDiagonalBarsPerGroupFailsTheClause() {
        val res = ECPShearWall().designWall(wall(diagCount = 2))
        val r = row(res, "Diagonal bars per group")
        assertNotNull(r)
        assertFalse(r!!.isSafe)
        assertEquals(4.0, r.limit, 1e-9)
    }

    @Test
    fun theStressCheckComparesEqSixSixtySixWithItsCap() {
        val res = ECPShearWall().designWall(wall())
        val r = row(res, "Eq 6-66")
        assertNotNull(r)
        val asd = 4 * PI * 16.0 * 16.0 / 4.0
        assertEquals(qu(asd, 45.0, 200.0, 1000.0), r!!.value, 1e-6)
        assertEquals(cap(), r.limit, 1e-6)
        assertTrue("4 dia 16 at 45 degrees is inside the cap", r.isSafe)
    }

    @Test
    fun anEnteredDemandAboveTheCapacityFailsTheRow() {
        // The cap on a 200 x 1000 beam is 0.7 sqrt(30/1.5) = 3.13 N/mm2, so 626 kN; 1000 kN is above it.
        val res = ECPShearWall().designWall(wall(shear = 1000.0))
        val r = row(res, "Coupling beam shear vs Eq 6-66")
        assertNotNull(r)
        assertEquals(1000.0, r!!.value, 1e-9)
        assertEquals(cap() * 200.0 * 1000.0 / 1000.0, r.limit, 1e-6)
        assertFalse(r.isSafe)
    }

    @Test
    fun aBlankDemandRefusesAndDoesNotPassAtZero() {
        val res = ECPShearWall().designWall(wall(shear = null))
        assertNull("no demand row is printed", row(res, "Coupling beam shear vs Eq 6-66"))
        assertTrue("the gap names the input: ${res.unassessed}",
            res.unassessed.any { it.contains("Coupling beam shear demand") && it.contains("not entered") })
    }

    @Test
    fun anEnteredDemandInsideTheCapacityPassesAndSaysWhoseValueItIs() {
        val res = ECPShearWall().designWall(wall(shear = 400.0))
        val r = row(res, "Coupling beam shear vs Eq 6-66")
        assertNotNull(r)
        assertTrue(r!!.isSafe)
        assertTrue("the note names the value as the engineer's: ${res.codeNotes}",
            res.codeNotes.any { it.contains("entered by the engineer") })
    }

    @Test
    fun atOrAboveFourTheDiagonalChecksDoNotRunBecauseTheClauseAsksForNone() {
        // 3000/600 = 5. 6-8-3-7 (أ) sends the beam to 6-8-2-3-1, whose items are the width-to-depth ratio, the
        // positive-to-negative capacity ratio, tension splices with hoops, the design shear from the plastic moments
        // and the hoop spacing: none of them is a diagonal bar, a group count or Eq 6-66. (د) governs only a beam
        // «يتم تسليحها باستخدام التسليح القطري», and this band is not offered that route.
        val res = ECPShearWall().designWall(wall(ln = 3000.0, h = 600.0, shear = 400.0))
        assertNull("no four-bars row in this band", row(res, "Diagonal bars per group"))
        assertNull("no Eq 6-66 row in this band", row(res, "Eq 6-66"))
        assertNull("no demand row in this band", row(res, "Coupling beam shear"))
        assertTrue("no diagonal refusal in this band: ${res.unassessed}",
            res.unassessed.none { it.contains("Coupling beam") })
        val note = res.codeNotes.first { it.contains("6-8-3-7 أ") }
        assertTrue("the note says why: $note", note.contains("ask for no diagonal reinforcement"))
        assertTrue("the note carries the ratio, not a format string: $note", note.contains("Ln/h = 5.00"))
    }

    @Test
    fun atOrBelowTwoTheDiagonalChecksStillRun() {
        // 900/600 = 1.5: (ب) requires the two intersecting diagonal groups, so (د) applies to this beam.
        val res = ECPShearWall().designWall(wall(ln = 900.0, h = 600.0))
        assertNotNull(row(res, "Diagonal bars per group"))
        assertNotNull(row(res, "Eq 6-66"))
    }

    @Test
    fun eachBandPrintsItsOwnSentenceWithItsOwnRatio() {
        // The three band notes are three separate strings chosen by the band, not one sentence with the ratio
        // interpolated into a fixed clause: a 1.2 beam must not be told it is at or above 4, and a 5.0 beam must
        // not be told it takes the diagonal groups.
        val short = ECPShearWall().designWall(wall(ln = 720.0, h = 600.0)).codeNotes
        assertTrue("1.2 takes (ب): $short", short.any { it.contains("6-8-3-7 ب") && it.contains("Ln/h = 1.20") })
        assertTrue("1.2 is not at or above 4: $short", short.none { it.contains("6-8-3-7 أ") })
        assertTrue("1.2 is not between 2 and 4: $short", short.none { it.contains("6-8-3-7 ج") })

        val middle = ECPShearWall().designWall(wall(ln = 1800.0, h = 600.0)).codeNotes
        assertTrue("3.0 takes (ج): $middle", middle.any { it.contains("6-8-3-7 ج") && it.contains("Ln/h = 3.00") })
        assertTrue(middle.none { it.contains("6-8-3-7 أ") || it.contains("6-8-3-7 ب") })

        val long = ECPShearWall().designWall(wall(ln = 3000.0, h = 600.0)).codeNotes
        assertTrue("5.0 takes (أ): $long", long.any { it.contains("6-8-3-7 أ") && it.contains("Ln/h = 5.00") })
        assertTrue(long.none { it.contains("6-8-3-7 ب") || it.contains("6-8-3-7 ج") })
    }

    @Test
    fun anOrdinaryWallGetsNoCouplingBeamRows() {
        val res = ECPShearWall().designWall(wall(wallType = WallType.ORDINARY))
        assertNull(row(res, "Coupling beam"))
        assertTrue(res.codeNotes.none { it.contains("Coupling beam (6-8-3-7") })
    }
}
