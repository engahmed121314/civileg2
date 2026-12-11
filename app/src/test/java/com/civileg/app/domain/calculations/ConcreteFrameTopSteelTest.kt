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
        // Bar choice (one layer, clear width 250 − 2·40 = 170, (dia + 25) per bar): Ø25 first fits 3 bars (170/50 = 3), 3·490.9 = 1472.7 mm².
        // Old top steel: max(0.2·Asmin, 0.4·1176 = 470.4) -> the section was detailed short of the demand.
        // New: max(Asmin, 1176) = 1176 -> ceil(1176/490.9) = 3 bars = 1472.7 mm².
        // Asmin itself is Eq 4-9 now: max(0.225·√25/400, 1.1/400) x 250 x 440 = 309.375 mm² (was 357.5).
        val r = ConcreteFrameDesign.designSingleMember(
            member, MemberEndForces(memberId = 1, mi_z = 150.0, mj_z = -120.0, fi_y = 100.0), null, DesignCode.ECP
        )
        assertEquals(25.0, r.barDia, 0.0)
        assertEquals(3, r.numBarsTop)
        assertEquals(1472.7, r.asTop, 0.5)
    }

    @Test
    fun `small end moment falls back to the minimum steel`() {
        // Mu = 10 kN·m: K = 10e6/(25·250·440²) = 0.00826, z = 0.95·440 = 418 cap (z formula gives 435.9), As = 10e6/((400/1.15)·418) = 68.8 mm².
        // Asmin = Eq 4-9 = max(0.225·√25/400, 1.1/400) x 250 x 440 = 309.375 mm² (was 357.5 under the stale 0.26).
        // Top target = max(309.375, 68.8) = 309.375 -> with Ø12 (113.1): 309.375/113.1 = 2.74, and 4 bars fit
        // across the 170 mm clear width (170/37 = 4), so the count is ceil(2.74) = 3 bars = 339.3 mm².
        val r = ConcreteFrameDesign.designSingleMember(
            member, MemberEndForces(memberId = 1, mi_z = 10.0, mj_z = -8.0, fi_y = 20.0), null, DesignCode.ECP
        )
        assertEquals(12.0, r.barDia, 0.0)
        assertEquals(3, r.numBarsTop)
    }
}
