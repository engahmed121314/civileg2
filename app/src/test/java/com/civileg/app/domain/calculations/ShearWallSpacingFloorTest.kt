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
 * spacing, and Vu 3000 for the case where none can.
 *
 * The ACI cases use a special wall. An ordinary ACI wall now returns null from calculateShearStrength,
 * because no ACI 318 print is held for that expression, and the bar loop this test pins is reached on a
 * ductile wall. The wall type does not enter the engine's Vc, so the numbers are the ones the ordinary
 * wall used to give. The SBC cases stay on an ordinary wall: 11.5.4.6 row (a) is printed for one.
 */
class ShearWallSpacingFloorTest {

    private val fyv = 250.0
    private val d = 0.8 * 4000.0          // 3200 mm
    private val minRatio = 0.0025 * 300.0 // 0.75 mm2/mm, the engine's RHO_H_MIN x bw

    private fun input(shearForce: Double, wallType: WallType = WallType.ORDINARY) = ShearWallInput(
        wallType = wallType,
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
        val aciShear = ACIShearWall().calculateShearStrength(input(800.0, WallType.SPECIAL))
            ?: fail("a special wall still returns the engine's own form")
        val vc = aciShear.first
        val vs = aciShear.second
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
        val sbcShear = SBCShearWall().calculateShearStrength(input(800.0))
            ?: fail("SBC 304 11.5.4.6 row (a) is printed for a wall, so the value must be present")
        val vc = sbcShear.first
        val vs = sbcShear.second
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
        val aciShear = ACIShearWall().calculateShearStrength(input(3000.0, WallType.SPECIAL))
            ?: fail("a special wall still returns the engine's own form")
        val vc = aciShear.first
        val vs = aciShear.second
        val required = maxOf((3000.0 / 0.75 - vc) * 1000.0 / (fyv * d), minRatio)
        assertTrue("this wall needs more than the largest bar at the floor provides", required > 2.68)

        val provided = vs * 1000.0 / (fyv * d)
        // as provided = pi x 16^2 / 4 / 75 = 201.06193 / 75 = 2.680826 mm2/mm;
        // the Vs line below is 2.680826 x 250 x 3200 / 1000 = 2144.66 kN
        assertEquals("Phi16 at the 75 mm floor, mm2/mm", 2.680826, provided, 1e-5)
        assertEquals("Vs for Phi16 at 75 mm, kN", 2144.66, vs, 0.01)
        assertTrue("the returned Vs is short of the requirement, not equal to it", provided < required)
    }

    @Test
    fun sbc_noDiameterMeetsTheMinimum_largestBarAtTheFloorIsReported() {
        val sbcShear = SBCShearWall().calculateShearStrength(input(3000.0))
            ?: fail("SBC 304 11.5.4.6 row (a) is printed for a wall, so the value must be present")
        val vc = sbcShear.first
        val vs = sbcShear.second
        val required = maxOf((3000.0 - 0.75 * vc) * 1000.0 / (0.75 * fyv * d), minRatio)
        assertTrue("this wall needs more than the largest bar at the floor provides", required > 2.68)

        val provided = vs * 1000.0 / (fyv * d)
        // as provided = pi x 16^2 / 4 / 75 = 201.06193 / 75 = 2.680826 mm2/mm;
        // the Vs line below is 2.680826 x 250 x 3200 / 1000 = 2144.66 kN
        assertEquals("Phi16 at the 75 mm floor, mm2/mm", 2.680826, provided, 1e-5)
        assertEquals("Vs for Phi16 at 75 mm, kN", 2144.66, vs, 0.01)
        assertTrue("the returned Vs is short of the requirement, not equal to it", provided < required)
    }
}
