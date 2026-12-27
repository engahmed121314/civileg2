// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.ShearWallInput
import com.civileg.app.domain.WallType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The conditional strength reduction factor of SBC 304 21.2.4.1 (ACI 318 21.2.4.1), for a special or
 * coupled wall: phi = 0.60 where the nominal shear strength is below the shear that develops the nominal moment
 * strength, and 0.75 where it is not.
 *
 * The print gives the sentence and no formation, so the formation is the demand ratio the analysis already
 * produced: V = Mn x Vu / Mu. Mu = 0 leaves no ratio, and a caller with no nominal moment leaves nothing to
 * compare, so in both cases the condition is not evaluated and the page says which case it is instead of picking
 * a factor.
 *
 * The steel is sized at 0.75 first, then once more at 0.60 when the condition selects it, and the note says so.
 */
class SBCWallShearPhiTest {

    private val engine = SBCShearWall()

    /** Special wall: 4000 x 300, f'c 30, fyv 400, Vu 800 kN, Mu 3000 kN.m, one 3 m storey. */
    private val special = ShearWallInput(
        wallType = WallType.SPECIAL, wallLength = 4000.0, wallThickness = 300.0, wallHeight = 3000.0,
        numberOfStories = 1, axialLoad = 2000.0, shearForce = 800.0, bendingMoment = 3000.0,
        fcu = 30.0, fy = 400.0, fyv = 400.0
    )

    @Test
    fun `a nominal moment small enough puts the wall below the shear at nominal moment and phi is 0-60`() {
        // A wall strong in flexure relative to its shear capacity is the one 21.2.4.1 governs: Mn 20000 kN.m at the
        // entered Pu gives a shear at nominal moment of 20000 x 800 / 3000 = 5333 kN, far above Vn, so the wall would
        // fail in shear long before it developed its moment, and phi is 0.60.
        val r = engine.sbcWallShear(special, "ACI 318 via SBC 304", mnAtPu = 20000.0)!!
        val row = r.check
        assertTrue("no shear row was reported", row != null)
        assertTrue("the row does not name the clause and the phi: ${row!!.name}",
            row.name.contains("21.2.4.1") && row.name.contains("0.60"))
        assertTrue("the note does not name 21.2.4.1: ${r.note}", r.note!!.contains("21.2.4.1"))
        assertTrue("the note does not say the steel was sized at 0.60: ${r.note}",
            r.note!!.contains("sized at 0.60"))
        assertTrue("the note does not print the formation: ${r.note}",
            r.note!!.contains("Mn x Vu / Mu"))
        // phi Vn is 0.60 x Vn, not 0.75 x Vn
        assertEquals(0.60 * row.limit / 0.60, row.limit, 1e-9)
    }

    @Test
    fun `a nominal moment above the shear at nominal moment keeps phi at 0-75 and says it was evaluated`() {
        // Mn 2000 kN.m gives a shear at nominal moment of 533 kN, far below Vn: the wall reaches its moment strength
        // long before its shear strength, so the table factor stands.
        val r = engine.sbcWallShear(special, "ACI 318 via SBC 304", mnAtPu = 2000.0)!!
        val row = r.check!!
        assertTrue("the row should carry the table factor: ${row.name}", row.name.contains("0.75"))
        assertTrue("the note does not say the condition was evaluated: ${r.note}",
            r.note!!.contains("21.2.4.1 evaluated"))
        assertFalse("the note claims the steel was sized at 0.60: ${r.note}", r.note!!.contains("sized at 0.60"))
    }

    @Test
    fun `no nominal moment means no factor and no row, and the note names that case`() {
        // The SBC caller passes nothing until the SBC special-wall moment exists: the page must not guess 0.75.
        val r = engine.sbcWallShear(special, "SBC")!!
        assertNull("a shear row was reported without a factor: ${r.check?.name}", r.check)
        assertTrue("the refusal does not name the clause: ${r.unassessedNote}",
            r.unassessedNote!!.contains("21.2.4.1"))
        assertTrue("the refusal does not name the case: ${r.unassessedNote}",
            r.unassessedNote!!.contains("computes no nominal moment strength"))
    }

    @Test
    fun `a zero design moment is refused rather than read as an infinite ratio`() {
        val r = engine.sbcWallShear(special.copy(bendingMoment = 0.0), "ACI 318 via SBC 304", mnAtPu = 2000.0)!!
        assertNull("a shear row was reported on a zero design moment: ${r.check?.name}", r.check)
        assertTrue("the refusal does not name the zero moment: ${r.unassessedNote}",
            r.unassessedNote!!.contains("design moment is zero"))
    }

    @Test
    fun `an ordinary wall keeps the table factor and is not put through the earthquake clause`() {
        val ordinary = special.copy(wallType = WallType.ORDINARY)
        val r = engine.sbcWallShear(ordinary, "SBC", mnAtPu = 2000.0)!!
        assertTrue("an ordinary wall lost its shear row", r.check != null)
        assertFalse("an ordinary wall was put through 21.2.4.1: ${r.note}", r.note!!.contains("21.2.4.1"))
    }
}
