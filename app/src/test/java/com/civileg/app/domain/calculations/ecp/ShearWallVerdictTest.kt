// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.ShearWallInput
import com.civileg.app.domain.ShearWallVerdict
import com.civileg.app.domain.WallType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** ECP 203-2025 6-8-3-2: bw >= hu/10, hu = clear storey height (user input). */
class ShearWallVerdictTest {
    private val engine = ECPShearWall()
    private val special = ShearWallInput(wallType = WallType.SPECIAL, wallLength = 4000.0, wallThickness = 300.0)

    @Test
    fun missingClearHeightIsUnassessedNotPass() {
        val r = engine.designWall(special.copy(clearHeight = null))
        assertTrue(r.unassessed.any { it.contains("hu") })
        // The absence below is over the checks list, which a wall that emitted nothing would satisfy: a special wall
        // still emits its flexure row (ECPShearWall.kt:130) and its cross-ties row (:278).
        assertTrue("the wall must emit its own rows: ${r.safetyChecks.map { it.name }}", r.safetyChecks.isNotEmpty())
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
        // Every ordinary wall gets the Table 6-14 total row (ECPShearWall.kt:242): the two absences below are about
        // a wall that was designed, not about an empty list.
        assertTrue(
            "the ordinary wall must emit its Table 6-14 total row: ${r.safetyChecks.map { it.name }}",
            r.safetyChecks.any { it.name.startsWith("Vertical steel, total of both faces") }
        )
        assertTrue(r.safetyChecks.none { it.name.startsWith("Thickness") })
        assertTrue(r.unassessed.none { it.startsWith("Wall thickness") })
    }

    @Test
    fun shearIsNeverPassOrFailRow() {
        val r = engine.designWall(special.copy(clearHeight = 3000.0))
        // none {} is true of an empty list: with hu entered the wall carries its thickness row (ECPShearWall.kt:288)
        // as well as flexure (:130), so the silence about an axial or shear row is a statement about a real design.
        assertTrue("the wall must emit its own rows: ${r.safetyChecks.map { it.name }}", r.safetyChecks.isNotEmpty())
        assertTrue(r.safetyChecks.none { it.name.startsWith("Axial") || it.name.startsWith("Shear") })
        assertTrue(r.unassessed.any { it.startsWith("Wall shear") })
        assertNotEquals(ShearWallVerdict.PASS, r.verdict)
    }
}
