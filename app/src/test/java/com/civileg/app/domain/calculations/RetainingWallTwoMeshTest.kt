// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.utils.BbsGenerator
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ECP 203 6-5-2-6 makes the reinforcement of a wall two meshes, one on each face, with the vertical ratio of
 * 6-5-2-6-1 (Table 6-14: 0.15 per cent per face at fy >= 350 with fcu <= 30, and 0.40 per cent across the two faces)
 * and the horizontal ratio of 6-5-2-6-2. The clause prints no thickness threshold and no exemption, and a cantilever
 * stem is a wall under 6-5-1's definition, so the ECP stem is designed as two meshes and the schedule and the sheet
 * carry both. ACI 318 and SBC 304 11.7.2.3 print the two-layer rule WITH the exemption for basement walls and
 * cantilever retaining walls, so those engines design one mesh per direction and must keep saying so.
 *
 * The engine is reached through CalculatorEngine, which is the path the page uses, and its result type is the one
 * BbsGenerator schedules. Dimensions are metres, as the engine takes them.
 */
class RetainingWallTwoMeshTest {

    private val engine = CalculatorEngine(mockk(relaxed = true))

    private fun result(code: DesignCode) = engine.designRetainingWall(
        height = 4.0, soilDensity = 18.0, frictionAngle = 30.0, surcharge = 10.0,
        fcu = 30.0, fy = 400.0, preferredDiameter = 16, code = code
    )

    @Test
    fun theEcpStemIsDesignedAsTwoMeshes() {
        val r = result(DesignCode.ECP)
        val inner = r.stemInnerMesh
        assertNotNull("the ECP stem must carry a second mesh", inner)
        val t = r.stemThickness      // mm: the actual concrete section, not b x d
        val innerArea = inner!!.area
        assertTrue(
            "inner mesh $innerArea mm2/m must meet Table 6-14's 0.15% of b x t = ${0.0015 * 1000.0 * t}",
            innerArea >= 0.0015 * 1000.0 * t - 1e-6
        )
        val twoFaces = innerArea + r.stemReinforcement.area
        assertTrue(
            "both faces $twoFaces mm2/m must meet 0.40% of b x t = ${0.004 * 1000.0 * t}",
            twoFaces >= 0.004 * 1000.0 * t - 1e-6
        )
    }

    @Test
    fun theScheduleCarriesTheSecondMeshAndBothHorizontalFaces() {
        val r = result(DesignCode.ECP)
        val rows = BbsGenerator.generateRetainingWallBbs("RW-1", r, wallLengthM = 6.0)
        val inner = rows.firstOrNull { it.barMark == "06" }
        assertNotNull("the schedule must carry the inner mesh as its own row", inner)
        assertEquals(
            "the inner row is the engine's own inner bar",
            r.stemInnerMesh!!.diameter, inner!!.diameter
        )

        val horizontal = rows.first { it.barMark == "02" }
        val stemHeightMm = r.height * 1000.0 - r.baseThicknessMm
        val spacing = r.stemDistribution!!.spacing
        val layersPerFace = (((stemHeightMm - 2.0 * r.coverMm) / spacing).toInt() + 1).coerceAtLeast(1)
        assertEquals(
            "6-5-2-6-2 puts the horizontal mesh on each face, so the row counts both",
            layersPerFace * 2, horizontal.count
        )
    }

    @Test
    fun theCodesThatExemptACantileverWallDesignOneMesh() {
        listOf("ACI" to DesignCode.ACI, "SBC" to DesignCode.SBC).forEach { (label, code) ->
            val r = result(code)
            assertNull("$label exempts a cantilever retaining wall, so it designs no second mesh", r.stemInnerMesh)
            val rows = BbsGenerator.generateRetainingWallBbs("RW-1", r, wallLengthM = 6.0)
            assertTrue("$label schedule must carry no inner-mesh row", rows.none { it.barMark == "06" })
        }
    }
}
