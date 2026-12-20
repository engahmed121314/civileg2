package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.ecp.SteelDesignEngine.SteelGrade
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A slender refusal names the boundary that refused the section, not only the clause behind it.
 *
 * The steel page prints a refusal where a capacity would be. Before this, that line said the capacity needed
 * ECP 205 5.1.3.3 and nothing about which ratio had failed, so an engineer holding another code's table - the
 * first one to hand is usually AISC's - saw a section that table calls noncompact refused for no stated reason.
 *
 * The boundary named here is the ECP one the engine applied: Table 2.12c for the flange outstand, Table 2.12a
 * for the web. No other code's limit appears in the message.
 */
class SlenderRefusalDetailTest {

    private val engine = SteelDesignEngine()

    /** h = 300, b = 150, tf = 3.0, tw = 3.0: flange λf = (150 − 3)/(2×3) = 24.5, web λw = (300 − 6)/3 = 98.0. */
    private fun thinFlange() = SteelDesignEngine.SectionProperties(
        name = "thin flange",
        h = 300.0, b = 150.0, tw = 3.0, tf = 3.0,
        Ix = 5.0e7, Iy = 5.6e6,
        Zx = 3.0e5, Zy = 7.5e4,
        Sx = 2.8e5, Sy = 7.4e4,
        rx = 118.0, ry = 30.0,
        A = 2600.0, J = 5.0e4
    )

    /** IPE 300 dimensions: flange λf = (150 − 7.1)/(2×10.7) = 6.7, web λw = (300 − 21.4)/7.1 = 39.2. */
    private fun compact() = SteelDesignEngine.SectionProperties(
        name = "IPE 300",
        h = 300.0, b = 150.0, tw = 7.1, tf = 10.7,
        Ix = 8.356e7, Iy = 6.038e6,
        Zx = 5.571e5, Zy = 8.05e4,
        Sx = 5.571e5, Sy = 8.05e4,
        rx = 124.9, ry = 33.5,
        A = 5380.0, J = 3.09e5
    )

    @Test
    fun `the refusal states the flange ratio it failed and the limit it failed against`() {
        val msg = engine.slenderRefusalEn(thinFlange(), SteelGrade.ST37)
        assertTrue("must name the flange ratio: $msg", msg.contains("flange λf = 24.5"))
        assertTrue("must name the limit it failed against: $msg", msg.contains("λr = "))
        assertTrue("must name the ECP cell that owns the limit: $msg", msg.contains("ECP 205 Table 2.12c"))
    }

    @Test
    fun `the refusal numbers no clause it cannot point at a page for`() {
        val msg = engine.slenderRefusalEn(thinFlange(), SteelGrade.ST37)
        assertFalse("must not number a clause: $msg", msg.contains("5.1.3.3"))
        assertFalse("must not number a clause: $msg", msg.contains("ECP 205 6.2"))
    }

    @Test
    fun `the refusal does not name another code's limit`() {
        val msg = engine.slenderRefusalEn(thinFlange(), SteelGrade.ST37)
        assertFalse("must not cite AISC: $msg", msg.contains("AISC"))
        assertFalse("must not cite Table B4.1: $msg", msg.contains("B4.1"))
    }

    @Test
    fun `a section that is not slender carries no refusal`() {
        assertEquals("", engine.slenderRefusalEn(compact(), SteelGrade.ST37))
        assertEquals("", engine.slenderRefusalAr(compact(), SteelGrade.ST37))
    }

    @Test
    fun `the Arabic refusal carries the same numbers`() {
        val msg = engine.slenderRefusalAr(thinFlange(), SteelGrade.ST37)
        assertTrue("must name the flange ratio: $msg", msg.contains("λf = 24.5"))
        assertTrue("must name the ECP cell: $msg", msg.contains("جدول 2.12c"))
    }
}
