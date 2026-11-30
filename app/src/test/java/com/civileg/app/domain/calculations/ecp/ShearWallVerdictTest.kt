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

/**
 * Hand calcs (ECP 203-2025): ductile 6-8-3-3-1/2 printed p.6-91 (0.25 %, bars >= 10, s <= 200);
 * ordinary Table 6-14 printed p.6-62 (fy >= 350: 0.45 %), 6-5-2-2-1 (s <= 250), 6-5-2-2-2 (horizontal).
 */
class ShearWallLayoutTest {
    private val engine = ECPShearWall()

    @Test
    fun ductileLayout() {
        // As/m total = 0.0025 x 300 x 1000 = 750 -> 375 per curtain; 10 mm @ 200 = 78.54 x 5 = 392.7 >= 375
        val r = engine.designWall(ShearWallInput(wallType = WallType.SPECIAL, wallLength = 4000.0, wallThickness = 300.0))
        assertEquals(10, r.verticalReinforcement.diameter)
        assertEquals(200, r.verticalReinforcement.spacing)
        // per curtain floor(3950/200)+1 = 20 -> 40 bars
        assertEquals(40, r.verticalReinforcement.bars)
        assertEquals(0.0025 * 300.0 * 4000.0, r.verticalReinforcement.requiredArea, 1e-6)
        assertEquals(10, r.horizontalReinforcement.diameter)
        assertEquals(200, r.horizontalReinforcement.spacing)
    }

    @Test
    fun ordinaryLayoutFy400() {
        // 0.0045 x 300 x 1000 = 1350 -> 675 per curtain; 14 mm @ 250 = 615.8 < 675; 16 mm @ 250 = 804 >= 675
        val r = engine.designWall(ShearWallInput(wallType = WallType.ORDINARY, wallLength = 4000.0, wallThickness = 300.0, fy = 400.0))
        assertEquals(16, r.verticalReinforcement.diameter)
        assertEquals(250, r.verticalReinforcement.spacing)
        assertEquals(32, r.verticalReinforcement.bars) // floor(3950/250)+1 = 16 per curtain
        // horizontal: fyv 250 < 350 -> 0.30 % -> 900/m -> 450 per curtain; s <= min(15x16, 200) = 200;
        // 10 mm @ 200 = 392.7 < 450; 12 mm @ 200 = 565.5 >= 450
        assertEquals(12, r.horizontalReinforcement.diameter)
        assertEquals(200, r.horizontalReinforcement.spacing)
    }

    @Test
    fun ordinaryThinWallFailsMinThickness() {
        val r = engine.designWall(ShearWallInput(wallType = WallType.ORDINARY, wallThickness = 100.0))
        assertEquals(ShearWallVerdict.FAIL, r.verdict)
    }

    @Test
    fun unlistedGradeIsUnassessed() {
        val r = engine.designWall(ShearWallInput(wallType = WallType.ORDINARY, fy = 300.0, fyv = 300.0))
        assertTrue(r.unassessed.any { it.startsWith("Vertical steel minimum") })
        assertTrue(r.unassessed.any { it.startsWith("Horizontal steel minimum") })
        val ok = engine.designWall(ShearWallInput(wallType = WallType.ORDINARY, fy = 400.0, fyv = 240.0))
        assertTrue(ok.unassessed.none { it.startsWith("Vertical steel minimum") || it.startsWith("Horizontal steel minimum") })
    }
}
