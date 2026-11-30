package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.ShearWallInput
import com.civileg.app.domain.ShearWallVerdict
import com.civileg.app.domain.WallType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** ECP 203-2025 6-8-3-2 (printed p.6-90): bw >= hu/10, hu = clear storey height (user input). */
class ShearWallVerdictTest {
    private val engine = ECPShearWall()
    private val special = ShearWallInput(wallType = WallType.SPECIAL, wallLength = 4000.0, wallThickness = 300.0)

    @Test
    fun missingClearHeightIsUnassessedNotPass() {
        val r = engine.designWall(special.copy(clearHeight = null))
        assertTrue(r.unassessed.any { it.contains("hu") })
        assertFalse(r.isSafe)
        assertNotEquals(ShearWallVerdict.PASS, r.verdict)
        assertTrue(r.safetyChecks.none { it.name.startsWith("Thickness") })
    }

    @Test
    fun thickWallPassesThicknessCheck() {
        // hand calc: hu/10 = 3000/10 = 300 mm <= bw = 300 mm -> ratio 10.0 OK
        val r = engine.designWall(special.copy(clearHeight = 3000.0))
        val c = r.safetyChecks.first { it.name.startsWith("Thickness") }
        assertEquals(10.0, c.value, 1e-9)
        assertTrue(c.isSafe)
        assertTrue(r.unassessed.none { it.startsWith("Wall thickness") })
        // flexure/shear are not assessed, so the verdict can never be PASS
        assertEquals(ShearWallVerdict.INCOMPLETE, r.verdict)
    }

    @Test
    fun failedThicknessOutranksUnassessed() {
        // hu = 3000, bw = 250 -> hu/10 = 300 > 250 -> FAIL
        val r = engine.designWall(special.copy(wallThickness = 250.0, clearHeight = 3000.0))
        assertEquals(ShearWallVerdict.FAIL, r.verdict)
    }

    @Test
    fun ordinaryWallHasNoThicknessRow() {
        val r = engine.designWall(special.copy(wallType = WallType.ORDINARY, clearHeight = null))
        assertTrue(r.safetyChecks.none { it.name.startsWith("Thickness") })
        assertTrue(r.unassessed.none { it.startsWith("Wall thickness") })
    }

    @Test
    fun flexureAndShearAreNeverPassOrFailRows() {
        val r = engine.designWall(special.copy(clearHeight = 3000.0))
        assertTrue(r.safetyChecks.none { it.name.startsWith("Flexure") || it.name.startsWith("Axial") || it.name.startsWith("Shear") })
        assertTrue(r.unassessed.any { it.startsWith("Flexure") })
        assertTrue(r.unassessed.any { it.startsWith("Wall shear") })
    }
}
