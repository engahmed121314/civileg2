package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.ShearWallInput
import com.civileg.app.domain.ShearWallVerdict
import com.civileg.app.domain.WallType
import com.civileg.app.domain.calculations.shearwall.ShearWallNoteArabic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sqrt

/**
 * ECP 203-2025 6-8-3-4 item (ج): the maximum flexural resistance of a wall is not less than the greater of the
 * cracking resistance and the moments applied to the section. Half of that was checked (Mu <= Mn); this covers the
 * other half, Mcr, from 4-3-1 Eq 4-71 on the gross rectangular section: f_ctr = 0.6 sqrt(fcu) for fy <= 500
 * (Eq 4-71-b) and 0.37 sqrt(fcu) above it (Eq 4-71-c), Ig = bw Lw^3 / 12, y_t = Lw / 2, Mcr = f_ctr Ig / y_t.
 *
 * Hand check on the measured wall, 4000 x 300, fcu 30, fy 400: f_ctr = 3.2863 N/mm2, Ig = 1.6e12 mm4,
 * y_t = 2000 mm, Mcr = 2629.1 kN.m. That wall's Mn is 7800.6 kN.m and its Mu is 3000 kN.m, so the floor is Mu.
 * The 6000 x 300 wall at fcu 60, fy 400, Pu 100 kN has Mn 7626.1 kN.m against Mcr 8365.6 kN.m and fails.
 */
class ECPWallCrackingMomentTest {
    private val engine = ECPShearWall()

    private val measured = ShearWallInput(
        wallType = WallType.SPECIAL, wallLength = 4000.0, wallThickness = 300.0, wallHeight = 3000.0,
        numberOfStories = 10, axialLoad = 2000.0, shearForce = 800.0, bendingMoment = 3000.0,
        fcu = 30.0, fy = 400.0, fyv = 400.0, clearHeight = 2800.0, shearDepth = 3200.0,
        endBarCount = 12, endBarDiameter = 16.0, endZoneLength = 800.0
    )

    /** 6000 x 300, fcu 60, fy 400, Pu 100 kN, Mu 1 kN.m: minimum vertical steel, and Mn lands under Mcr. */
    private val slender = ShearWallInput(
        wallType = WallType.ORDINARY, wallLength = 6000.0, wallThickness = 300.0, numberOfStories = 1,
        axialLoad = 100.0, bendingMoment = 1.0, shearForce = 5.0, fcu = 60.0, fy = 400.0, fyv = 400.0
    )

    private fun row(input: ShearWallInput) =
        engine.designWall(input).safetyChecks.firstOrNull { it.name.startsWith("Flexural resistance >=") }

    @Test
    fun theMeasuredWallReportsItsCrackingMomentAgainstTheGreaterFloor() {
        val r = engine.designWall(measured)
        assertEquals(2629.1, engine.crackingMomentKn(measured), 1.0)
        assertEquals(7800.6, r.momentCapacity, 1.0)
        val row = row(measured)!!
        assertEquals(7800.6, row.value, 1.0)
        // Mu is 3000 kN.m and Mcr is 2629.1 kN.m, so the greater of the two, and the floor the row reports, is Mu.
        assertEquals(3000.0, row.limit, 1.0)
        assertTrue(row.isSafe)
        val note = r.codeNotes.first { it.startsWith("Cracking moment") }
        assertTrue(note, note.contains("Eq 4-71-b") && note.contains("Mcr = 2629.1") && note.contains("7800.6"))
    }

    @Test
    fun theCrackingStressTakesItsBranchFromTheSteelGradeNotTheConcrete() {
        assertEquals(0.6 * sqrt(30.0), engine.fCtr(measured), 1e-9)
        // The printed bound is fy <= 500 on Eq 4-71-b, so 500 itself is the 0.6 branch and 501 is not.
        assertEquals(0.6 * sqrt(30.0), engine.fCtr(measured.copy(fy = 500.0)), 1e-9)
        assertEquals(0.37 * sqrt(30.0), engine.fCtr(measured.copy(fy = 501.0)), 1e-9)
        assertEquals(0.37 * sqrt(30.0), engine.fCtr(measured.copy(fy = 600.0)), 1e-9)
        assertTrue(engine.fCtrClause(measured).contains("4-71-b"))
        assertTrue(engine.fCtrClause(measured.copy(fy = 600.0)).contains("4-71-c"))
        // The wrong branch understates Mcr by 38 per cent: the floor would move from 2629.1 to 1621.3 kN.m.
        assertEquals(1621.3, engine.crackingMomentKn(measured.copy(fy = 501.0)), 1.0)
    }

    @Test
    fun theCrackingMomentIsThePrintedFormulaOnTheGrossSection() {
        for (input in listOf(measured, slender, measured.copy(wallLength = 1200.0, wallThickness = 150.0))) {
            val bw = input.wallThickness
            val lw = input.wallLength
            val fCtr = (if (input.fy > 500.0) 0.37 else 0.6) * sqrt(input.fcu)
            val handMcr = fCtr * (bw * lw * lw * lw / 12.0) / (lw / 2.0) / 1.0e6
            assertEquals("Lw=$lw bw=$bw", handMcr, engine.crackingMomentKn(input), 1e-6)
        }
    }

    @Test
    fun aWallWhoseMnSitsBelowMcrFailsTheRowAndWithItTheVerdict() {
        val r = engine.designWall(slender)
        val flexure = r.safetyChecks.first { it.name.startsWith("Flexure Mu <= Mn") }
        assertTrue("the applied moment is carried", flexure.isSafe)
        val row = r.safetyChecks.first { it.name.startsWith("Flexural resistance >=") }
        assertEquals(7626.1, row.value, 1.0)
        assertEquals(8365.6, row.limit, 1.0)
        assertFalse("Mn sits below Mcr, so the 6-8-3-4 floor is not met", row.isSafe)
        assertEquals(ShearWallVerdict.FAIL, r.verdict)
    }

    @Test
    fun theCapacityIsNotClampedToTheFloor() {
        // The row reports Mn as the section gives it and the floor beside it; it never raises or lowers Mn.
        val r = engine.designWall(slender)
        assertEquals(7626.1, r.momentCapacity, 1.0)
        assertEquals(r.momentCapacity, row(slender)!!.value, 1e-9)
        assertEquals(8365.6, engine.crackingMomentKn(slender), 1.0)
    }

    @Test
    fun aFlangedWallGetsNoCrackingRowBecauseTheFlexureRefuses() {
        val flanged = measured.copy(flangeThickness = 150.0, flangeWidth = 900.0)
        val r = engine.designWall(flanged)
        assertNull("the flanged section has no flexure result to compare", row(flanged))
        assertTrue(r.codeNotes.none { it.startsWith("Cracking moment") })
        assertTrue("nothing claims the flanged wall's flexure", !r.flexuralOk)
    }

    @Test
    fun theCrackingNoteAndItsRowAreWordedInArabic() {
        val r = engine.designWall(measured)
        val note = r.codeNotes.first { it.startsWith("Cracking moment") }
        val ar = ShearWallNoteArabic.note(note)
        assertNotNull(ar)
        assertTrue(ar!!, ar.contains("عزم التشقق") && ar.contains("2629.1") && ar.contains("7800.6"))
        assertTrue(ar, ar.contains("6-8-3-4") && ar.contains("4-71"))
        val arRow = ShearWallNoteArabic.checkName("Flexural resistance >= greater of Mcr and Mu (6-8-3-4)")
        assertTrue(arRow, arRow.contains("Mcr") && arRow.contains("6-8-3-4"))
    }
}
