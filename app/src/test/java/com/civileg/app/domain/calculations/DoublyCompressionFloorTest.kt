package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.aci.ACIDoublyReinforcedBeam
import com.civileg.app.domain.calculations.ecp.ECPDoublyReinforcedBeam
import com.civileg.app.domain.calculations.sbc.SBCDoublyReinforcedBeam
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The compression-steel floor under the doubly reinforced engines.
 *
 * ECP 203 4-2-1-2-4-د prints five conditions under Eqs [4-6] and [4-7]. Condition 5 is "يجب", a requirement: in beams the
 * compression-side steel is not less than 1% of the tension steel. That floor is what these tests pin. ACI 318 is not in
 * the reference set and SBC 304-CR-18 prints no compression-steel condition, so in those two engines the same floor is the
 * app's rule and the note says so.
 *
 * The floor is solved, not iterated, because A's and the tension steel that balances it move together (As2 = A's fs'/fy):
 * A's >= 0.01 (As1 + A's fs'/fy)  <=>  A's >= 0.01 As1 / (1 - 0.01 fs'/fy).
 * So the defining relation of a floored design is As' = 0.01 (As1 + As2) exactly, and that is what the first assertion in
 * each test checks - independent of any number the engine prints.
 */
class DoublyCompressionFloorTest {

    private val eps = 1e-6

    // ---------------------------------------------------------------- ECP: the clause governs

    /**
     * Hand working, 250 x 500, fcu 30, fy 420, cover 50, Ø20 tension / Ø16 compression, Mu = 166 kN.m:
     *
     *  fs  = fy / 1.15 = 365.2 MPa,  fc = 0.67 x 30 / 1.5 = 13.4 MPa
     *  the section needs two tension rows, so d settles at 500 - 50 - 10 - 18 = 422 mm and d' = 50 + 8 = 58 mm
     *  As1 (the concrete's share at the balanced moment) = 12.8944 cm2 = 1289.44 mm2
     *  fs' at the balanced axis = 365.2 MPa, i.e. it yields, so fs'/fs = 1
     *  the excess moment alone asks for As' = 0.03 cm2 = 3 mm2
     *  the floor: As' >= 0.01 x 1289.44 / (1 - 0.01) = 13.0247 mm2 = 0.1302 cm2  ->  the floor is the larger, and it governs
     *  As2 = 13.0247 x 1 = 13.0247 mm2 = 0.1302 cm2
     *  check the clause: As' / (As1 + As2) = 13.0247 / (1289.44 + 13.02) = 0.0100  - exactly 1%, as the clause asks
     *
     * The moment's own answer (0.03 cm2) and the floored one (0.13 cm2) are both in the note, because a section carrying
     * more steel than its moment needs has to say why or the next engineer removes it.
     */
    @Test
    fun ecpFloorGovernsAndBothAnswersAreInTheNote() {
        val r = ECPDoublyReinforcedBeam().design(166.0, 250.0, 500.0, 30.0, 420.0, 50.0, 20, 16)

        assertEquals(12.8944, r.asTensionFromConcrete, 1e-3)
        assertEquals(0.1302, r.asCompression, 1e-3)
        assertEquals(0.1302, r.asTensionFromCompression, 1e-3)
        // the clause's own relation, not a number the engine prints
        assertEquals(0.01 * (r.asTensionFromConcrete + r.asTensionFromCompression), r.asCompression, eps)

        val note = r.warnings.single { it.startsWith("Compression steel raised") }
        assertEquals(
            "Compression steel raised from 0.03 cm2, the moment's requirement, to 0.13 cm2: ECP 203 4-2-1-2-4-د requires " +
                "compression-side steel of at least 1% of the tension steel, so the minimum governs here and not the moment.",
            note
        )
    }

    /**
     * Negative control, same section at Mu = 200 kN.m. The excess moment now asks for more compression steel than 1% of the
     * tension steel, so the moment governs and the floor must stay silent. A floor that fires on every doubly reinforced
     * section fails here.
     */
    @Test
    fun ecpMomentGovernsAndTheFloorIsSilent() {
        val r = ECPDoublyReinforcedBeam().design(200.0, 250.0, 500.0, 30.0, 420.0, 50.0, 20, 16)

        assertTrue("the moment asks for compression steel", r.asCompression > 0.0)
        assertFalse(
            "the floor must not fire when the moment's requirement is larger",
            r.warnings.any { it.startsWith("Compression steel raised") }
        )
        assertTrue(
            "the moment's answer is above the floor",
            r.asCompression > 0.01 * (r.asTensionFromConcrete + r.asTensionFromCompression)
        )
    }

    /**
     * The floor cannot rescue a section the engine has already refused. With d' deep enough that the compression steel is
     * under half of the tension steel's stress, the engine says the section is not a design and issues no compression steel;
     * a floor added there would print steel for a section it has just called too small.
     */
    @Test
    fun ecpFloorDoesNotFireOnARefusedSection() {
        val r = ECPDoublyReinforcedBeam().design(200.0, 250.0, 400.0, 30.0, 420.0, 110.0, 20, 16)

        assertTrue(
            "the engine refuses this section",
            r.warnings.any { it.startsWith("Section too small, not a design") }
        )
        assertEquals(0.0, r.asCompression, eps)
        assertFalse(
            "a refused section gets no floor note",
            r.warnings.any { it.startsWith("Compression steel raised") }
        )
    }

    // ---------------------------------------------------------------- ACI: the app's rule

    /**
     * Hand working, 250 x 500, fcu 30, fy 420, cover 40, Ø20/Ø16, Mu = 282 kN.m: As1 = 20.4885 cm2, the excess moment asks
     * for As' = 0.05 cm2, and 1% of the tension steel is 0.2068 cm2 - the floor governs, and the balancing tension steel is
     * As2 = 0.1943 cm2, so As' = 0.01 (As1 + As2) = 0.2068 cm2 exactly.
     *
     * The sentence must say this is the app's rule and not a clause of ACI 318: the reference set holds no printed ACI
     * compression-steel condition, so a clause number here would be invented.
     */
    @Test
    fun aciFloorGovernsAndTheSentenceSaysItIsTheAppsRule() {
        val r = ACIDoublyReinforcedBeam().design(282.0, 250.0, 500.0, 30.0, 420.0, 40.0, 20, 16)

        assertEquals(20.4885, r.asTensionFromConcrete, 1e-3)
        assertEquals(0.2068, r.asCompression, 1e-3)
        assertEquals(0.01 * (r.asTensionFromConcrete + r.asTensionFromCompression), r.asCompression, eps)

        val note = r.warnings.single { it.startsWith("Compression steel raised") }
        assertEquals(
            "Compression steel raised from 0.05 cm2, the moment's requirement, to 0.21 cm2: this app requires compression-side " +
                "steel of at least 1% of the tension steel in a doubly reinforced beam. That is the app's rule and not a clause " +
                "of ACI 318; the minimum governs here.",
            note
        )
    }

    /**
     * SBC reuses the ACI engine and passes its own code name, so the same floor must name SBC 304-CR and must not name ACI.
     * Hand working, 250 x 500, fcu 25 (f'c = 20 MPa, app rule), fy 420, cover 50, Mu = 183 kN.m: As1 = 13.6114 cm2, the
     * moment asks for 0.04 cm2, the floor asks for 0.1373 cm2 and governs; As' = 0.01 (As1 + As2) at 0.1373 cm2.
     */
    @Test
    fun sbcFloorGovernsAndTheSentenceNamesSbcAndNotAci() {
        val r = SBCDoublyReinforcedBeam().design(183.0, 250.0, 500.0, 25.0, 420.0, 50.0, 20, 16)

        assertEquals(13.6114, r.asTensionFromConcrete, 1e-3)
        assertEquals(0.1373, r.asCompression, 1e-3)
        assertEquals(0.01 * (r.asTensionFromConcrete + r.asTensionFromCompression), r.asCompression, eps)

        val note = r.warnings.single { it.startsWith("Compression steel raised") }
        assertEquals(
            "Compression steel raised from 0.04 cm2, the moment's requirement, to 0.14 cm2: this app requires compression-side " +
                "steel of at least 1% of the tension steel in a doubly reinforced beam. That is the app's rule and not a clause " +
                "of SBC 304-CR; the minimum governs here.",
            note
        )
    }

    // ---------------------------------------------------------------- ECP: the 4% is a preference

    /**
     * ECP 203 4-2-1-2-4-د condition 4 is "يُفضل", a preference: it is preferred that A's not exceed 4% of As. A preference is a
     * warning and not a refusal - the section stays a design. Hand working at Mu = 200 kN.m: A's = 2.5863 cm2, As = 15.4807 cm2,
     * 4% of As = 0.6192 cm2, so A's is 1.97 cm2 above the preference and the note says so in those words.
     */
    @Test
    fun ecpFourPercentIsAWarningAndNotARefusal() {
        val r = ECPDoublyReinforcedBeam().design(200.0, 250.0, 500.0, 30.0, 420.0, 50.0, 20, 16)

        assertEquals(2.5863, r.asCompression, 1e-3)
        assertEquals(15.4807, r.asRequired, 1e-3)
        assertTrue("the preference is exceeded", r.asCompression > 0.04 * r.asRequired)

        val note = r.warnings.single { it.startsWith("Compression steel A's") }
        assertEquals(
            "Compression steel A's = 2.59 cm2 is more than 4% of the tension steel As = 15.48 cm2. ECP 203 4-2-1-2-4-د " +
                "prefers that A's not exceed 4% of As; the clause states it as a preference, not a limit.",
            note
        )
        assertTrue("a preference is not a refusal: the section is still a design", r.isSafe)
    }

    /** ACI and SBC print no such preference, so neither engine carries the 4% note. */
    @Test
    fun aciAndSbcCarryNoFourPercentNote() {
        val a = ACIDoublyReinforcedBeam().design(389.0, 250.0, 500.0, 30.0, 420.0, 50.0, 20, 16)
        assertFalse(a.warnings.any { it.startsWith("Compression steel A's") })
        val s = SBCDoublyReinforcedBeam().design(240.0, 250.0, 500.0, 25.0, 420.0, 50.0, 20, 16)
        assertFalse(s.warnings.any { it.startsWith("Compression steel A's") })
    }
}
