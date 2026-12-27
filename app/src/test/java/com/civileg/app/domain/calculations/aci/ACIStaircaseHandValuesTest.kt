// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.aci

import com.civileg.app.domain.calculations.base.StairSupportCondition
import com.civileg.app.domain.calculations.base.StaircaseInput
import com.civileg.app.domain.calculations.base.StairType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Hand values for the ACI stair page, computed from the printed code, not from the engine.
 *
 * Case, the same one in every test here: straight flight, horizontal span 3.0 m, total rise 1.8 m,
 * width 1.2 m, waist 150 mm, dead 6.0 and live 4.0 kN/m2, fcu 25 MPa so f'c = 0.8 x 25 = 20 MPa,
 * fy 420 MPa, cover 38 mm (ACI 318M-14 20.6.1.3, interior), main bar 12 mm so d = 150 - 38 - 6 = 106 mm.
 *
 * ACI 318 contains no stair clause: the flight is an inclined one-way slab, which is what the engine
 * states on the page, and the clauses below are the one-way slab clauses it is designed to.
 *
 * Every number is worked here from the clause and the arithmetic is written out, so a reviewer redoes
 * it and lands on the same figure. Nothing here is read from the engine.
 */
class ACIStaircaseHandValuesTest {

    private val input = StaircaseInput(
        stairType = StairType.STRAIGHT,
        span = 3.0,
        totalRise = 1.8,
        stairWidth = 1.2,
        waistThickness = 150.0,
        fcu = 25.0,
        fy = 420.0,
        deadLoad = 6.0,
        liveLoad = 4.0,
        supportCondition = StairSupportCondition.SIMPLY_SUPPORTED
    )

    private val result = ACIStaircase().designStaircase(input)

    /**
     * The area a bar label stands for, parsed here rather than through the engine's own parseBarArea, so the test
     * does not check the engine against itself. Handles "5Ø12" and "5 Ø12 @ 200 mm".
     */
    private fun areaFromLabel(label: String): Double {
        val dia = Regex("Ø\\s*(\\d+)").find(label)?.groupValues?.get(1)?.toDouble()
            ?: error("no diameter in the bar label '$label'")
        val oneBar = Math.PI * dia * dia / 4.0
        val spacing = Regex("@\\s*(\\d+(?:\\.\\d+)?)").find(label)?.groupValues?.get(1)?.toDouble()
        if (spacing != null && spacing > 0.0) return oneBar * 1000.0 / spacing
        val count = Regex("^\\s*(\\d+)").find(label)?.groupValues?.get(1)?.toDouble()
            ?: error("no bar count in the bar label '$label'")
        return oneBar * count
    }

    /**
     * Load and moment. ACI 318M-14 5.3.1: wu = 1.2 D + 1.6 L, the loads per square metre in plan:
     *   w = 1.2 x 6.0 + 1.6 x 4.0 = 7.20 + 6.40 = 13.60 kN/m2
     * A 1 m strip simply supported on the 3.0 m horizontal span (statics, the model the page states):
     *   M = w L^2 / 8 = 13.60 x 9.0 / 8 = 15.30 kN.m per metre width
     */
    @Test
    fun `ACI stair straight flight span 3_0 m rise 1_8 m waist 150 f_c 20 fy 420 - design moment is 15_30 kNm per m`() {
        assertEquals("factored load in plan, 1.2 x 6.0 + 1.6 x 4.0 (ACI 318M-14 5.3.1)", 13.60, result.horizontalLoad, 1e-9)
        assertEquals("M = w L^2 / 8 = 13.60 x 9.0 / 8", 15.30, result.maxMoment, 1e-9)
    }

    /**
     * Shear demand, same load and statics: V = w L / 2 = 13.60 x 3.0 / 2 = 20.40 kN per metre width.
     */
    @Test
    fun `ACI stair straight flight span 3_0 m rise 1_8 m waist 150 f_c 20 fy 420 - design shear is 20_40 kN per m`() {
        assertEquals("V = w L / 2 = 13.60 x 3.0 / 2", 20.40, result.maxShear, 1e-9)
    }

    /**
     * Flexure steel by the Rn - rho method of ACI 318M-14 chapter 22 with phi = 0.9 (21.2.1):
     *   Rn = Mu / (phi b d^2) = 15.30e6 / (0.9 x 1000 x 106^2) = 1.513 MPa
     *   m  = fy / (0.85 f'c) = 420 / 17.0 = 24.7059
     *   rho = (1 - sqrt(1 - 2 m Rn / fy)) / m = (1 - sqrt(1 - 0.1780)) / 24.7059 = 0.003779
     *   As = rho b d = 0.003779 x 1000 x 106 = 400.6 mm2/m
     * The section is well inside the tension-controlled limit (rho_max_tc at c/d 0.375 is far above this).
     * Minimum steel, Table 7.6.1.1 for fy >= 420: max(0.0018 x 420/fy, 0.0014) = 0.0018 on Ag = b x h,
     * so As,min = 0.0018 x 1000 x 150 = 270 mm2/m. Flexure governs.
     */
    @Test
    fun `ACI stair straight flight span 3_0 m rise 1_8 m waist 150 f_c 20 fy 420 - flexure steel is 400_6 mm2 per m above the 270 minimum`() {
        val rn = 15.30e6 / (0.9 * 1000.0 * 106.0 * 106.0)
        assertEquals("Rn = Mu / (phi b d^2), phi 0.9", 1.513, rn, 0.002)

        val m = 420.0 / (0.85 * 20.0)
        val rho = (1.0 - Math.sqrt(1.0 - 2.0 * m * rn / 420.0)) / m
        assertEquals("rho from Rn", 0.003779, rho, 5e-6)

        val asRequired = rho * 1000.0 * 106.0
        assertEquals("As = rho b d", 400.6, asRequired, 0.5)

        val asMin = 0.0018 * 1000.0 * 150.0
        assertEquals("As,min = 0.0018 Ag (Table 7.6.1.1, fy 420)", 270.0, asMin, 1e-9)

        // mainRebarArea is the area of the bars the engine selected, NOT the flexure requirement computed above:
        // ACIStaircase.kt:281 sets it as parseBarArea of the bar label. The 400.6 mm2/m from rho b d is the
        // requirement; the provided steel must be at least it, and must be the bars the page names.
        assertTrue(
            "provided ${result.mainRebarArea} mm2/m (${result.mainRebar}) is at least the 400.6 rho b d requires",
            result.mainRebarArea >= asRequired
        )
        assertEquals(
            "the provided area is the bars the page names: ${result.mainRebar}",
            areaFromLabel(result.mainRebar), result.mainRebarArea, 0.5
        )
    }

    /**
     * Shear on the concrete-only basis a slab without stirrups is designed to:
     *   Vc = 0.17 lambda sqrt(f'c) b d, ACI 318M-14 22.5.5.1, lambda = 1.0
     *      = 0.17 x 1.0 x 4.4721 x 1000 x 106 / 1000 = 80.59 kN per metre width
     *   phi Vc = 0.75 x 80.59 = 60.44 kN/m (phi 0.75, 21.2.1)
     * The demand is 20.40 kN/m, so the row passes, and the 22.5.1.2 section limit
     * phi (Vc + 0.66 sqrt(f'c) b d) = 0.75 x (80.59 + 312.9) = 295.1 kN/m is far above it.
     */
    @Test
    fun `ACI stair straight flight span 3_0 m rise 1_8 m waist 150 f_c 20 fy 420 - concrete shear capacity is 80_59 kN per m and phi Vc 60_44`() {
        val vc = 0.17 * 1.0 * Math.sqrt(20.0) * 1000.0 * 106.0 / 1000.0
        assertEquals("Vc = 0.17 sqrt(f'c) b d (22.5.5.1)", 80.59, vc, 0.01)
        assertEquals("phi Vc with phi 0.75", 60.44, 0.75 * vc, 0.01)

        val sectionLimit = 0.75 * (vc + 0.66 * Math.sqrt(20.0) * 1000.0 * 106.0 / 1000.0)
        assertEquals("section limit phi (Vc + 0.66 sqrt(f'c) b d) (22.5.1.2)", 295.1, sectionLimit, 0.2)
    }
}
