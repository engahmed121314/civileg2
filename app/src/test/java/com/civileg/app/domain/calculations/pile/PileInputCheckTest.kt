package com.civileg.app.domain.calculations.pile

import com.civileg.app.domain.SoilType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The pile page's input check.
 *
 * Before this, a blank field was filled with a default before the design ran - cu 50 kPa, phi 30 degrees, gamma 18
 * kN/m3, water table 5 m, embedment 1.5 m, safety factor 3, cap cover 75 mm, column 400x400 mm - and the Design
 * button only checked six of its fields. Clearing the undrained strength on a clay design therefore designed on
 * 50 kPa and printed a sheet that looked computed. The rules below are the engine's own guards, restated where the
 * page can name the field it refuses.
 *
 * Label ids here are arbitrary integers: the check carries a label id and never resolves it, which is what lets it
 * run on the JVM.
 */
class PileInputCheckTest {

    private val diameter = 1
    private val axial = 2
    private val phi = 3
    private val count = 4
    private val ecc = 5

    @Test
    fun `a blank field is refused and carries no value`() {
        val r = PileInputCheck.check(listOf(PileField(diameter, "", PileField.Rule.POSITIVE)))
        assertEquals(listOf(diameter), r.refused)
        assertNull(r.values[0])
    }

    @Test
    fun `a blank field is not read as zero`() {
        // The whole point: zero is a number the user can mean (no lateral load), a blank is not a number at all.
        val r = PileInputCheck.check(listOf(PileField(axial, "   ", PileField.Rule.NON_NEGATIVE)))
        assertEquals(listOf(axial), r.refused)
        assertNull(r.values[0])
    }

    @Test
    fun `text that is not a number is refused`() {
        for (raw in listOf("abc", "12mm", "-", "1,5", "NaN", "Infinity")) {
            val r = PileInputCheck.check(listOf(PileField(diameter, raw, PileField.Rule.POSITIVE)))
            assertEquals("raw=$raw", listOf(diameter), r.refused)
        }
    }

    @Test
    fun `a positive field refuses zero and negative numbers`() {
        assertEquals(listOf(diameter), PileInputCheck.check(listOf(PileField(diameter, "0", PileField.Rule.POSITIVE))).refused)
        assertEquals(listOf(diameter), PileInputCheck.check(listOf(PileField(diameter, "-5", PileField.Rule.POSITIVE))).refused)
        assertEquals(emptyList<Int>(), PileInputCheck.check(listOf(PileField(diameter, "600", PileField.Rule.POSITIVE))).refused)
    }

    @Test
    fun `a non-negative field accepts zero, because zero is a load the user can mean`() {
        val r = PileInputCheck.check(listOf(PileField(axial, "0", PileField.Rule.NON_NEGATIVE)))
        assertTrue(r.refused.isEmpty())
        assertEquals(0.0, r.values[0]!!, 0.0)
    }

    @Test
    fun `an eccentricity keeps its sign`() {
        val r = PileInputCheck.check(listOf(PileField(ecc, "-0.35", PileField.Rule.ANY)))
        assertTrue(r.refused.isEmpty())
        assertEquals(-0.35, r.values[0]!!, 0.0)
    }

    @Test
    fun `the pile count must be a whole number of at least one`() {
        assertEquals(listOf(count), PileInputCheck.check(listOf(PileField(count, "4.5", PileField.Rule.WHOLE_AT_LEAST_ONE))).refused)
        assertEquals(listOf(count), PileInputCheck.check(listOf(PileField(count, "0", PileField.Rule.WHOLE_AT_LEAST_ONE))).refused)
        val ok = PileInputCheck.check(listOf(PileField(count, "4", PileField.Rule.WHOLE_AT_LEAST_ONE)))
        assertTrue(ok.refused.isEmpty())
        assertEquals(4.0, ok.values[0]!!, 0.0)
    }

    @Test
    fun `the friction angle is bounded at both ends`() {
        // 0 and 45 are the engine's own limits (InputGuard.inRange), so both ends are inclusive and 45.1 is refused.
        assertTrue(PileInputCheck.check(listOf(PileField(phi, "0", PileField.Rule.DEGREES_0_TO_45))).refused.isEmpty())
        assertTrue(PileInputCheck.check(listOf(PileField(phi, "45", PileField.Rule.DEGREES_0_TO_45))).refused.isEmpty())
        assertEquals(listOf(phi), PileInputCheck.check(listOf(PileField(phi, "45.1", PileField.Rule.DEGREES_0_TO_45))).refused)
        assertEquals(listOf(phi), PileInputCheck.check(listOf(PileField(phi, "-0.1", PileField.Rule.DEGREES_0_TO_45))).refused)
    }

    @Test
    fun `a page with one bad field names that field and keeps the others`() {
        val r = PileInputCheck.check(
            listOf(
                PileField(diameter, "600", PileField.Rule.POSITIVE),
                PileField(axial, "", PileField.Rule.NON_NEGATIVE),
                PileField(phi, "30", PileField.Rule.DEGREES_0_TO_45)
            )
        )
        assertEquals(listOf(axial), r.refused)
        assertEquals(600.0, r.values[0]!!, 0.0)
        assertNull(r.values[1])
        assertEquals(30.0, r.values[2]!!, 0.0)
    }

    @Test
    fun `a page with two bad fields names both, in the order the page shows them`() {
        val r = PileInputCheck.check(
            listOf(
                PileField(diameter, "", PileField.Rule.POSITIVE),
                PileField(axial, "2000", PileField.Rule.NON_NEGATIVE),
                PileField(phi, "60", PileField.Rule.DEGREES_0_TO_45)
            )
        )
        assertEquals(listOf(diameter, phi), r.refused)
    }

    @Test
    fun `surrounding spaces are trimmed, not treated as text`() {
        val r = PileInputCheck.check(listOf(PileField(diameter, " 600 ", PileField.Rule.POSITIVE)))
        assertTrue(r.refused.isEmpty())
        assertEquals(600.0, r.values[0]!!, 0.0)
    }

    @Test
    fun `the soil type decides which strength the page shows`() {
        assertEquals(PileInputCheck.StrengthField.CU, PileInputCheck.strengthFieldFor(SoilType.CLAY))
        assertEquals(PileInputCheck.StrengthField.CU, PileInputCheck.strengthFieldFor(SoilType.ROCK))
        assertEquals(PileInputCheck.StrengthField.PHI, PileInputCheck.strengthFieldFor(SoilType.SAND))
    }

    @Test
    fun `a strength typed for one soil never reaches a design for another`() {
        // Both boxes hold a number, as they do after a soil switch: 80 kPa typed for clay, 31 degrees typed for sand.
        // Clay reads cu and passes phi as absent.
        val clay = PileInputCheck.strengthsFor(SoilType.CLAY, cuText = "80", phiText = "31", cuLabelRes = 1, phiLabelRes = 2)
        assertTrue(clay.refused.isEmpty())
        assertEquals(80.0, clay.cu!!, 0.0)
        assertEquals(0.0, clay.phi!!, 0.0)

        // Switched to sand with the same text in the boxes: phi is read, and the 80 that was typed for clay is not
        // carried into the design. This is the path where a hidden value would have become a live one.
        val sand = PileInputCheck.strengthsFor(SoilType.SAND, cuText = "80", phiText = "31", cuLabelRes = 1, phiLabelRes = 2)
        assertTrue(sand.refused.isEmpty())
        assertEquals(0.0, sand.cu!!, 0.0)
        assertEquals(31.0, sand.phi!!, 0.0)

        // And back: rock reads cu, and the 31 typed for sand does not travel into it.
        val rock = PileInputCheck.strengthsFor(SoilType.ROCK, cuText = "80", phiText = "31", cuLabelRes = 1, phiLabelRes = 2)
        assertTrue(rock.refused.isEmpty())
        assertEquals(80.0, rock.cu!!, 0.0)
        assertEquals(0.0, rock.phi!!, 0.0)
    }

    @Test
    fun `a soil switch with a blank in the box now shown refuses that field`() {
        // Sand was showing phi, the user cleared it, then switched to clay where cu is blank: cu is refused by name.
        val r = PileInputCheck.strengthsFor(SoilType.CLAY, cuText = "", phiText = "31", cuLabelRes = 1, phiLabelRes = 2)
        assertEquals(listOf(1), r.refused)
        assertNull(r.cu)
        assertEquals(0.0, r.phi!!, 0.0)
        // The same the other way: clay's cu is full, sand's phi is blank.
        val s = PileInputCheck.strengthsFor(SoilType.SAND, cuText = "80", phiText = "", cuLabelRes = 1, phiLabelRes = 2)
        assertEquals(listOf(2), s.refused)
        assertEquals(0.0, s.cu!!, 0.0)
        assertNull(s.phi)
    }

    @Test
    fun `valueOf answers one field at a time`() {
        assertEquals(75.0, PileInputCheck.valueOf(PileField(diameter, "75", PileField.Rule.POSITIVE))!!, 0.0)
        assertNull(PileInputCheck.valueOf(PileField(diameter, "", PileField.Rule.POSITIVE)))
    }
}
