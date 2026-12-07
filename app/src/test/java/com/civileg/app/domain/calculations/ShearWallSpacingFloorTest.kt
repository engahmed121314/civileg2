package com.civileg.app.domain.calculations

import com.civileg.app.domain.*
import com.civileg.app.domain.calculations.aci.ACIShearWall
import com.civileg.app.domain.calculations.sbc.SBCShearWall
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.PI

/**
 * The horizontal-bar loop in both shear wall engines used to read its acceptance test off a spacing it
 * had already clamped into the accepted range, so the test could not fail. On the wall below, Phi8 needs
 * 50.2655 / 0.75 = 67.02 mm to provide the minimum ratio of 0.0025 x 300 = 0.75 mm2/mm; the loop coerced
 * that to its 75 mm floor, accepted the bar, and the wall was reported at 0.6702 mm2/mm, 10.6 per cent
 * under the minimum the same function had just computed.
 *
 * Every expected number here is derived from the engine's own formula and its own returned Vc, not from
 * what the engine currently returns: the wall is ACIShearWallTest's default input (Lw 4000, bw 300,
 * fcu 30, fyv 250, Nu 5000), Vu 800 for the case where a diameter can meet the minimum at a buildable
 * spacing, and a Vu high enough that none can. That Vu is not the same on both engines once each reads the
 * strength the page asks for: the SBC wall takes Vc = 1159.9 kN here and reaches the floor at Vu 3000, while
 * the ACI wall takes Vc = 2057.8 kN and needs Vu above 0.75 x (2.68 x 250 x 3200 / 1000 + 2057.8) = 3151.3 kN
 * before the floor is the answer. The ACI case therefore uses 3600 kN, where the requirement is
 * (3600 / 0.75 - 2057.8) x 1000 / (250 x 3200) = 3.4278 mm2/mm, well above the largest bar at the floor.
 */
class ShearWallSpacingFloorTest {

    private val fyv = 250.0
    private val d = 0.8 * 4000.0          // 3200 mm
    private val minRatio = 0.0025 * 300.0 // 0.75 mm2/mm, the engine's RHO_H_MIN x bw

    private fun input(shearForce: Double) = ShearWallInput(
        wallType = WallType.ORDINARY,
        wallLength = 4000.0,
        wallThickness = 300.0,
        wallHeight = 3000.0,
        numberOfStories = 10,
        axialLoad = 5000.0,
        shearForce = shearForce,
        bendingMoment = 3000.0,
        fcu = 30.0,
        fy = 400.0,
        fyv = fyv,
        clearCover = 25.0
    )

    // ── Vu = 800 kN: Phi8 is rejected at the floor, Phi10 at 104.72 mm provides the minimum ──

    @Test
    fun aci_phi8CannotMeetTheMinimumAtTheFloor_phi10Does() {
        val (vc, vs) = ACIShearWall().calculateShearStrength(input(800.0))
        // The ratio this section needs, from the engine's own Vc: Vs required is nominal here, so
        // (Vu / 0.75 - Vc) x 1000 / (fyv x d), never below the minimum.
        val required = maxOf((800.0 / 0.75 - vc) * 1000.0 / (fyv * d), minRatio)
        assertEquals("the minimum ratio governs this wall", minRatio, required, 1e-9)

        val provided = vs * 1000.0 / (fyv * d)
        assertTrue("provided ratio $provided mm2/mm must reach the engine's minimum $required", provided >= required - 1e-9)
        assertEquals("Vs at the minimum ratio, kN", 600.0, vs, 0.01)

        // Phi8 at the 75 mm floor is the bar that used to be accepted: 0.67021 mm2/mm, 10.6 per cent short.
        assertEquals("Phi8 at 75 mm, mm2/mm", 0.670207, PI * 64.0 / 4.0 / 75.0, 1e-6)
        // The smallest diameter that clears the floor is Phi10 at 104.72 mm, and that is the spacing the
        // ratio implies.
        assertEquals("Phi10 spacing for the minimum ratio, mm", 104.72, PI * 100.0 / 4.0 / provided, 0.01)
        assertTrue("that spacing is buildable", PI * 100.0 / 4.0 / provided >= 75.0)
    }

    @Test
    fun sbc_phi8CannotMeetTheMinimumAtTheFloor_phi10Does() {
        val (vc, vs) = SBCShearWall().calculateShearStrength(input(800.0))
        // SBC sizes against the factored demand: (Vu - 0.75 Vc) x 1000 / (0.75 x fyv x d).
        val required = maxOf((800.0 - 0.75 * vc) * 1000.0 / (0.75 * fyv * d), minRatio)
        assertEquals("the minimum ratio governs this wall", minRatio, required, 1e-9)

        val provided = vs * 1000.0 / (fyv * d)
        assertTrue("provided ratio $provided mm2/mm must reach the engine's minimum $required", provided >= required - 1e-9)
        assertEquals("Vs at the minimum ratio, kN", 600.0, vs, 0.01)
        assertEquals("Phi10 spacing for the minimum ratio, mm", 104.72, PI * 100.0 / 4.0 / provided, 0.01)
    }

    // ── Vu = 3000 kN: no diameter meets the minimum at the floor ──
    // The loop must not settle on the smallest bar. It reports the largest bar at the floor, Phi16 at
    // 75 mm = 2.68083 mm2/mm, and the Vs it returns is short of what the section needs rather than equal
    // to a minimum the section does not reach.

    @Test
    fun aci_noDiameterMeetsTheMinimum_largestBarAtTheFloorIsReported() {
        val (vc, vs) = ACIShearWall().calculateShearStrength(input(3600.0))
        val required = maxOf((3600.0 / 0.75 - vc) * 1000.0 / (fyv * d), minRatio)
        assertTrue("this wall needs more than the largest bar at the floor provides", required > 2.68)

        val provided = vs * 1000.0 / (fyv * d)
        assertEquals("Phi16 at the 75 mm floor, mm2/mm", 2.680826, provided, 1e-5)
        assertEquals("Vs for Phi16 at 75 mm, kN", 2144.66, vs, 0.01)
        assertTrue("the returned Vs is short of the requirement, not equal to it", provided < required)
    }

    @Test
    fun sbc_noDiameterMeetsTheMinimum_largestBarAtTheFloorIsReported() {
        val (vc, vs) = SBCShearWall().calculateShearStrength(input(3000.0))
        val required = maxOf((3000.0 - 0.75 * vc) * 1000.0 / (0.75 * fyv * d), minRatio)
        assertTrue("this wall needs more than the largest bar at the floor provides", required > 2.68)

        val provided = vs * 1000.0 / (fyv * d)
        assertEquals("Phi16 at the 75 mm floor, mm2/mm", 2.680826, provided, 1e-5)
        assertEquals("Vs for Phi16 at 75 mm, kN", 2144.66, vs, 0.01)
        assertTrue("the returned Vs is short of the requirement, not equal to it", provided < required)
    }
}
