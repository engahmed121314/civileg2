// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import com.civileg.app.domain.entities.ConcreteSectionProps
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.FrameMaterialType
import com.civileg.app.domain.entities.FrameMember
import com.civileg.app.domain.entities.FrameMemberType
import com.civileg.app.domain.entities.MemberEndForces
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 *
 * Every minimum-steel number here comes from ECP 203-2025 Eq 4-9, 0.225*sqrt(fcu)/fy; the coefficient
 * before the correction was 0.26, so at fcu 25 and fy 400 the ratio is 0.0028125 against 0.00325, a factor
 * of 0.225/0.26 = 0.86538. That single factor is why several expectations in this file are 0.86538 of
 * their former value, with the bar picks following the smaller required area.
 * Frame beam top steel is sized for the support (end) moment, not as 0.4·As or 0.2·Asmin of the bottom steel.
 * Golden section: b250 h500, cover 50 -> d = 440, fcu 25, fy 400, end moments 150 and -120 kN·m, ECP.
 */
class ConcreteFrameTopSteelTest {

    private val member = FrameMember(
        id = 1, nodeI = 1, nodeJ = 2,
        materialType = FrameMaterialType.Concrete,
        memberType = FrameMemberType.Beam,
        concreteSection = ConcreteSectionProps(width = 250.0, depth = 500.0, fcu = 25.0, fy = 400.0, cover = 50.0),
        name = "B1"
    )

    @Test
    fun `top steel follows the end moment`() {
        // K = 150e6/(25·250·440²) = 0.12397, z = 440·(0.5 + √(0.25 − 0.12397/0.893)) = 366.7, As = 150e6/((400/1.15)·366.7) = 1176 mm².
        // Bar choice, worked by hand from ECP 203-2025 7-3-3-1 item b: the clear distance is the greater of the bar
        // diameter and 1.5 x the 20 mm aggregate this path assumes, so 30 mm for every size from 12 to 25, and a
        // layer of width 250 - 2 x 40 = 170 mm holds n bars when n x dia + (n - 1) x 30 <= 170:
        //   dia 12: n = ceil(1176/113.1) = 11,  11x12 + 10x30 = 432  no
        //   dia 16: n = ceil(1176/201.1) = 6,    6x16 +  5x30 = 246  no
        //   dia 18: n = ceil(1176/254.5) = 5,    5x18 +  4x30 = 210  no
        //   dia 20: n = ceil(1176/314.2) = 4,    4x20 +  3x30 = 170  fits exactly, 4 x 314.2 = 1256.8 >= 1176
        //   dia 22: n = ceil(1176/380.1) = 4,    4x22 +  3x30 = 178  no
        //   dia 25: n = ceil(1176/490.9) = 3,    3x25 +  2x30 = 135  fits, 3 x 490.9 = 1472.7
        // The loop takes the first size whose layer fits, so 20 mm at four bars is the pick; 25 mm also satisfies the
        // clause and is not the first. What moved this case off 25 mm is the clear distance: the old flat 25 mm made
        // the layer test 170/(dia + 25) and let only three bars through, where the clause's own distance holds four.
        // Top steel is sized for the end moment on the same diameter: max(Asmin = 0.0028125 x 250 x 440 = 309.375,
        // 1176) = 1176, ceil(1176/314.2) = 4 bars = 1256.8 mm2.
        val r = ConcreteFrameDesign.designSingleMember(
            member, MemberEndForces(memberId = 1, mi_z = 150.0, mj_z = -120.0, fi_y = 100.0), null, DesignCode.ECP
        )
        assertEquals(20.0, r.barDia, 0.0)
        assertEquals(4, r.numBarsTop)
        assertEquals(1256.8, r.asTop, 0.5)
    }

    @Test
    fun `small end moment falls back to the minimum steel`() {
        // Mu = 10 kN·m: K = 10e6/(25·250·440²) = 0.00826, z = 0.95·440 = 418 cap (z formula gives 435.9), As = 10e6/((400/1.15)·418) = 68.8 mm².
        // 4-2-1-2-ح item 1: relief 1.3 x 68.8 = 89.44, under the Eq 4-9 cap 309.375 and under the 0.15% floor
        // 0.0015·250·440 = 165.0, so the floor governs at 165.0 (Eq 4-9 read as the minimum gave 309.375; the old
        // 0.26 coefficient gave 357.5).
        // Top target = max(165.0, 68.8) = 165.0 -> with Ø12 (113.1): n = 2, fits (170/37 = 4) -> top = ceil(165.0/113.1) = 2 bars (was 3).
        val r = ConcreteFrameDesign.designSingleMember(
            member, MemberEndForces(memberId = 1, mi_z = 10.0, mj_z = -8.0, fi_y = 20.0), null, DesignCode.ECP
        )
        assertEquals(12.0, r.barDia, 0.0)
        assertEquals(2, r.numBarsTop)
    }
}
