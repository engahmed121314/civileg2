// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.base.StairSupportCondition
import com.civileg.app.domain.calculations.base.StaircaseInput
import com.civileg.app.domain.calculations.base.StairType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Hand values for the ECP stair page, computed from the printed code, not from the engine.
 *
 * Case, the same one in every test here: straight flight, horizontal span 3.0 m, total rise 1.8 m,
 * width 1.2 m, waist 150 mm, dead 6.0 and live 4.0 kN/m2, fcu 25 MPa, fy 420 MPa, cover 25 mm
 * (ECP 203-2025 Table 2-21, interior), main bar 12 mm so d = 150 - 25 - 6 = 119 mm.
 *
 * ECP 203-2025 has no stairs clause: its structural-elements chapter covers slabs, columns and walls
 * and carries no stair heading. The flight is designed as an inclined one-way slab by analogy, which is
 * what the engine states on the page, and the clauses below are the slab clauses it is designed to.
 *
 * Every number is worked here from the clause and the arithmetic is written out, so a reviewer redoes
 * it and lands on the same figure. Nothing here is read from the engine.
 */
class ECPStaircaseHandValuesTest {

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

    private val result = ECPStaircase().designStaircase(input)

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
     * Load and moment. ECP 203-2025 §2-3-1: gamma_g = 1.4, gamma_q = 1.6 on the characteristic loads,
     * the dead and live loads being per square metre in plan as the page asks for them.
     *   w = 1.4 x 6.0 + 1.6 x 4.0 = 8.40 + 6.40 = 14.80 kN/m2
     * A 1 m wide strip of the flight simply supported on the horizontal span (statics, the model the
     * page states: "M = wL^2/8, V = wL/2 on the horizontal projection"):
     *   M = w L^2 / 8 = 14.80 x 3.0^2 / 8 = 133.20 / 8 = 16.65 kN.m per metre width
     */
    @Test
    fun `ECP stair straight flight span 3_0 m rise 1_8 m waist 150 fcu 25 fy 420 - design moment is 16_65 kNm per m`() {
        assertEquals("factored load in plan, 1.4 x 6.0 + 1.6 x 4.0 (ECP 203-2025 2-3-1)", 14.80, result.horizontalLoad, 1e-9)
        assertEquals("M = w L^2 / 8 = 14.80 x 9.0 / 8", 16.65, result.maxMoment, 1e-9)
    }

    /**
     * Shear demand, same load and the same statics:
     *   V = w L / 2 = 14.80 x 3.0 / 2 = 22.20 kN per metre width
     */
    @Test
    fun `ECP stair straight flight span 3_0 m rise 1_8 m waist 150 fcu 25 fy 420 - design shear is 22_20 kN per m`() {
        assertEquals("V = w L / 2 = 14.80 x 3.0 / 2", 22.20, result.maxShear, 1e-9)
    }

    /**
     * Shear capacity on the concrete-only basis a slab is designed to.
     *   q_cu = 0.16 sqrt(fcu / gamma_c), Eq. 4-29, gamma_c = 1.5
     *        = 0.16 sqrt(25 / 1.5) = 0.16 x 4.082483 = 0.653197 MPa
     *   Vc   = q_cu x b x d = 0.653197 x 1000 x 119 / 1000 = 77.73 kN per metre width
     * The demand is 22.20 kN/m, so the row passes, and it passes on concrete alone: §4-2-2-2 does not
     * allow links in a slab, so a failure here would be a thicker waist, not stirrups.
     */
    @Test
    fun `ECP stair straight flight span 3_0 m rise 1_8 m waist 150 fcu 25 fy 420 - concrete shear capacity is 77_73 kN per m from Eq 4-29`() {
        val qCu = 0.16 * Math.sqrt(25.0 / 1.5)
        assertEquals("q_cu = 0.16 sqrt(fcu / 1.5)", 0.653197, qCu, 1e-6)
        val vc = qCu * 1000.0 * 119.0 / 1000.0
        assertEquals("Vc = q_cu b d = 0.653197 x 1000 x 119", 77.73, vc, 0.01)
    }

    /**
     * Flexure steel. The section is singly reinforced: K = Mu / (fcu b d^2) = 16.65e6 / (25 x 1000 x 119^2)
     * = 0.04703, against K_max = Rmax / gamma_c = 0.186 / 1.5 = 0.124 with Rmax read off Table 4-1 for
     * fy 420 and gamma_c = 1.5 (Eq. 4-4).
     *
     * The required area comes from the equivalent rectangular block of 4-1-2-1 item 9 (a = 0.8 c) at the
     * design stresses fcu / gamma_c and fy / gamma_s, gamma_s = 1.15:
     *   a = d - sqrt(d^2 - 2 Mu gamma_c / (fcu b)) = 119 - sqrt(14161 - 1998.0) = 8.71 mm
     *   As = fcu b a gamma_s / (gamma_c fy) = 25 x 1000 x 8.71 x 1.15 / (1.5 x 420) = 397.5 mm2/m
     * Checked by equilibrium: C = fcu b a / gamma_c = 145.2 kN, T = As fy / gamma_s = 145.2 kN, and
     * C (d - a/2) = 16.65 kN.m, the design moment.
     *
     * Minimum steel for a slab or stair is 6-2-1-2-3 item 1, not Eq. 4-9: max(0.6/fy, 0.15% at fcu <= 30)
     * = max(0.001429, 0.0015) = 0.0015 on the actual concrete area Ac = b x h = 1000 x 150, so
     * As,min = 225 mm2/m. Flexure governs.
     */
    @Test
    fun `ECP stair straight flight span 3_0 m rise 1_8 m waist 150 fcu 25 fy 420 - flexure steel is 397_5 mm2 per m from the block, minimum 225`() {
        val k = 16.65e6 / (25.0 * 1000.0 * 119.0 * 119.0)
        assertEquals("K = Mu / (fcu b d^2)", 0.04703, k, 5e-5)
        assertEquals("K_max = Rmax / gamma_c = 0.186 / 1.5 (Table 4-1, Eq. 4-4)", 0.124, 0.186 / 1.5, 1e-9)

        val a = 119.0 - Math.sqrt(119.0 * 119.0 - 2.0 * 16.65e6 * 1.5 / (25.0 * 1000.0))
        assertEquals("block depth a = d - sqrt(d^2 - 2 Mu gamma_c / (fcu b))", 8.71, a, 0.01)
        val asRequired = 25.0 * 1000.0 * a * 1.15 / (1.5 * 420.0)
        assertEquals("As = fcu b a gamma_s / (gamma_c fy)", 397.5, asRequired, 0.5)

        val asMin = 0.0015 * 1000.0 * 150.0
        assertEquals("As,min = 0.15% of Ac at fcu 25 (6-2-1-2-3 item 1)", 225.0, asMin, 1e-9)

        // mainRebarArea is the area of the bars the engine selected, NOT the flexure requirement computed above:
        // ECPStaircase.kt:377 sets it as one bar's area x 1000 / spacing, and parseBarArea of the label on the auto
        // path. The 397.5 mm2/m from the block is the requirement; the provided steel must be at least it, and must
        // be the bars the page names. Comparing the requirement against this field is what made this test red: it
        // measured a requirement as if it were a provided area.
        assertTrue(
            "provided ${result.mainRebarArea} mm2/m (${result.mainRebar}) is at least the 397.5 the block requires",
            result.mainRebarArea >= asRequired
        )
        assertEquals(
            "the provided area is the bars the page names: ${result.mainRebar}",
            areaFromLabel(result.mainRebar), result.mainRebarArea, 0.5
        )
    }

    /**
     * Deflection and minimum waist, both on the span the member actually has: the horizontal projection
     * of 3.0 m, which is the span between supports. The waist is treated as a solid one-way slab, an
     * analogy the code requires because ECP 203 carries no stair clause.
     *
     * Table 4-10 (§4-3-1-3), solid slab simply supported: Ln/t is not to exceed 25, and for fy other than
     * 420 the tabulated value is divided by (0.40 + fy/700) (Eq. 4-81, note b):
     *   allowable = 25 / (0.40 + 420/700) = 25 / 1.00 = 25.0
     *   actual    = 3000 / 150 = 20.0   -> passes, so a computed deflection may be omitted.
     * Eq. 6-6a (§6-2-1-6), one-way slab: t >= a/35 = 3000/35 = 85.7 mm against the 150 mm waist.
     */
    @Test
    fun `ECP stair straight flight span 3_0 m rise 1_8 m waist 150 fcu 25 fy 420 - span over depth 20_0 against 25_0 from Table 4-10 and waist above a over 35`() {
        val allowable = 25.0 / (0.40 + 420.0 / 700.0)
        assertEquals("allowable Ln/t = 25 / (0.40 + fy/700)", 25.0, allowable, 1e-9)
        assertEquals("actual Ln/t = 3000 / 150", 20.0, 3000.0 / 150.0, 1e-9)

        val tableRow = result.safetyChecks.first { it.name.startsWith("Deflection (Table 4-10") }
        assertEquals("the row measures Ln/t on the horizontal span", 20.0, tableRow.value, 1e-9)
        assertEquals("against the Table 4-10 limit", 25.0, tableRow.limit, 1e-9)

        val waistRow = result.safetyChecks.first { it.name.startsWith("Waist >=") }
        assertEquals("Eq. 6-6a: t >= a/35 = 3000/35", 85.71, waistRow.limit, 0.01)
        assertEquals("the 150 mm waist is above it", 150.0, waistRow.value, 1e-9)
    }
}
