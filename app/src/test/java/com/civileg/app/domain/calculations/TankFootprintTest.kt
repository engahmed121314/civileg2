package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.base.TankFootprint
import com.civileg.app.domain.calculations.base.TankType
import com.civileg.app.domain.calculations.ecp.ECPTank
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The base slab's quantity is measured on the footprint the section drawing shows: the clear span plus one wall
 * thickness on each side, because the walls stand outside the clear span and are cast on the slab. The tank itself is
 * still the clear span, so capacity and water volume are unchanged - a page that used the slab's area for capacity
 * would overstate the tank by the ring under the walls.
 *
 * The same rule holds for every tank type. Ground, underground and the retired elevated case all stand their walls
 * outside the clear span on a slab that runs to their outer faces; the type changes what the base is designed for, which
 * the page states, not the area it occupies.
 */
class TankFootprintTest {

    @Test
    fun rectangularFootprintIsTheClearSpanPlusOneWallEachSide() {
        // 4.00 x 3.00 m clear, 300 mm wall: 4.60 x 3.60 = 16.56 m2, against the 12.00 m2 the inner footprint gave.
        assertEquals(16.56, TankFootprint.baseAreaM2(false, 4.0, 3.0, 0.30), 1e-9)
    }

    @Test
    fun circularFootprintIsADiscOfTheOuterDiameter() {
        // 4.00 m clear diameter, 250 mm wall: pi/4 x 4.50^2 = 15.90 m2. Measured as length x width it used to be 16.00
        // m2, the square the circle sits in, which is 27 per cent more concrete than the disc.
        assertEquals(Math.PI * 4.5 * 4.5 / 4.0, TankFootprint.baseAreaM2(true, 4.0, 4.0, 0.25), 1e-9)
        assertTrue("a disc is smaller than the square of the same span",
            TankFootprint.baseAreaM2(true, 4.0, 4.0, 0.25) < 4.0 * 4.0)
    }

    @Test
    fun rectangularTankConcreteIsTheWallRingPlusTheOuterSlab() {
        // 4.00 x 3.00 m clear, 3.00 m high, hW 2.70: wall 300 mm, base 250 mm.
        // Walls 2 x (4.00 + 3.00) x 3.00 x 0.30 = 12.60 m3; slab 4.60 x 3.60 x 0.25 = 4.14 m3; total 16.74 m3.
        val r = ECPTank().calculateTank(4000.0, 3000.0, 3000.0, 2700.0, 30.0, 420.0, TankType.RECTANGULAR_GROUND)
        assertEquals(300.0, r.wallThickness, 1e-9)
        assertEquals(250.0, r.baseThickness, 1e-9)
        assertEquals(16.74, r.concreteVolume, 1e-9)
        // The tank is still the clear span: 4.00 x 3.00 x 2.70.
        assertEquals(32.4, r.capacityM3, 1e-9)
    }

    @Test
    fun circularTankConcreteIsTheDiscNotTheSquare() {
        // 4.00 m clear diameter, 3.00 m high, hW 2.70: wall 250 mm, base 400 mm.
        // Walls 2 x pi x 2.00 x 3.00 x 0.25 = 9.4248 m3; slab pi/4 x 4.50^2 x 0.40 = 6.3617 m3; total 15.7865 m3.
        val r = ECPTank().calculateTank(4000.0, 4000.0, 3000.0, 2700.0, 30.0, 420.0, TankType.CIRCULAR_GROUND)
        assertEquals(250.0, r.wallThickness, 1e-9)
        assertEquals(400.0, r.baseThickness, 1e-9)
        assertEquals(15.787, r.concreteVolume, 0.002)
    }

    @Test
    fun thePageSaysWhichFootprintTheQuantityIsOn() {
        val r = ECPTank().calculateTank(4000.0, 3000.0, 3000.0, 2700.0, 30.0, 420.0, TankType.RECTANGULAR_GROUND)
        val notes = r.baseReinforcement.codeNotes
        assertTrue("the English line must name the outer faces and the area: $notes",
            notes.any { it.startsWith("Tank base quantity:") && it.contains("outer faces") && it.contains("16.56") })
        assertTrue("the Arabic line must be there too: $notes",
            notes.any { it.startsWith("قاعدة الخزان:") })
    }
}
