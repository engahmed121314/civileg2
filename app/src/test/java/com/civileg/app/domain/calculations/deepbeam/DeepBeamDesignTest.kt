package com.civileg.app.domain.calculations.deepbeam

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import kotlin.math.atan
import kotlin.math.tan

class DeepBeamDesignTest {

    private lateinit var design: DeepBeamDesign

    @Before
    fun setup() {
        design = DeepBeamDesign()
    }

    private fun input(
        code: DeepBeamCode = DeepBeamCode.ECP,
        span: Double = 2.0,
        width: Double = 300.0,
        depth: Double = 1000.0,
        fcu: Double = 30.0,
        fy: Double = 400.0,
        dead: Double = 10.0,
        live: Double = 10.0,
        point: Double = 0.0,
        providedTie: Double = 0.0,
        providedStirrup: Double = 157.0,
        spacing: Double = 150.0,
        continuous: Boolean = false
    ) = DeepBeamInput(
        code = code,
        span = span,
        width = width,
        depth = depth,
        fcu = fcu,
        fy = fy,
        deadLoad = dead,
        liveLoad = live,
        pointLoad = point,
        providedTieArea = providedTie,
        providedStirrupArea = providedStirrup,
        stirrupSpacing = spacing,
        isContinuous = continuous
    )

    // ── Classification ────────────────────────────────────────────────

    @Test
    fun `ECP simply supported beam is classified as deep`() {
        val result = design.design(input())
        assertTrue(result.isDeepBeam)
        assertEquals(2.0, result.spanToDepthRatio, 1e-9)
        assertEquals(4.0, result.spanToDepthLimit, 1e-9)
    }

    @Test
    fun `the ACI limit is four on a simple and a continuous span alike`() {
        // ACI 318 9.9.1.1 (a) has no continuity branch: clear span not more than 4h, full stop. The 2.5 this used to
        // return for a continuous span was ECP 6-3-2-2's simplified-design limit wearing an ACI chip.
        assertEquals(4.0, DeepBeamDesign.spanToDepthLimit(DeepBeamCode.ACI, false), 1e-9)
        assertEquals(4.0, DeepBeamDesign.spanToDepthLimit(DeepBeamCode.ACI, true), 1e-9)

        val deep = design.design(input(code = DeepBeamCode.ACI, span = 3.0, depth = 800.0))
        assertTrue(deep.isDeepBeam)   // 3.75 <= 4.0

        val continuous = design.design(
            input(code = DeepBeamCode.ACI, span = 3.0, depth = 800.0, continuous = true)
        )
        assertTrue(continuous.isDeepBeam)   // the same 3.75, and continuity does not move the limit

        // The negative half: above 4.0 nothing is deep, continuous or not.
        assertFalse(design.design(input(code = DeepBeamCode.ACI, span = 3.6, depth = 800.0)).isDeepBeam)   // 4.5
    }

    @Test
    fun `SBC uses the explicit ACI-base screening assumptions and reports local amendment limitation`() {
        val sbc = design.design(input(code = DeepBeamCode.SBC, providedTie = 1200.0))
        val aci = design.design(input(code = DeepBeamCode.ACI, providedTie = 1200.0))

        assertEquals(DeepBeamDesign.spanToDepthLimit(DeepBeamCode.ACI, false),
            DeepBeamDesign.spanToDepthLimit(DeepBeamCode.SBC, false), 1e-9)
        // This used to assert SBC's factored load equals ACI's exactly. That held only because both codes took
        // 1.2D + 1.6L; SBC 304 Table 5.3.1 Eq 5.3.1b is 1.4D + 1.7L, so on the same inputs (self-weight 7.5,
        // dead 10, live 10) SBC is 1.4 x 17.5 + 1.7 x 10 = 41.5 against ACI's 1.2 x 17.5 + 1.6 x 10 = 37.0.
        assertEquals(37.0, aci.factoredLoad, 1e-9)
        assertEquals(41.5, sbc.factoredLoad, 1e-9)
        assertEquals(aci.strutCapacity, sbc.strutCapacity, 1e-9)
        assertTrue(sbc.notes.any { it.contains("SBC 304 local amendments are not independently modeled") })

        // The card prints the pair and the clause behind factoredLoad. Without this the number on the sheet has no
        // visible source, and the pair is the one fact that moved when SBC stopped taking ACI's factors.
        assertEquals("1.4D + 1.7L", sbc.loadPair)
        assertEquals("1.2D + 1.6L", aci.loadPair)
        val loadNote = sbc.notes.first { it.startsWith("Factored load") }
        assertTrue(loadNote.contains("1.4D + 1.7L = 41.50 kN/m"))
        assertTrue(loadNote.contains("SBC 304 Table 5.3.1, Eq 5.3.1b"))
        assertTrue(loadNote.contains("المعادلة 5.3.1ب"))
        // The note names the clause and no edition: the pair is what the row is for, and an edition year on a
        // printed line is a separate rule this note must not break.
        assertFalse(loadNote.contains("2018"))
        assertFalse(loadNote.contains("2025"))
        assertFalse(loadNote.contains("304-CR"))
    }

    @Test
    fun `the ECP limit is four, and continuity does not change it`() {
        // ECP 203 6-3-2-1 (أ) Eq 6-28 is L/d not more than 4.0. The 2.0 this used to return for a continuous span is not
        // in that clause or in 6-3-2-2, which gives 1.25 and 2.5 for the SIMPLIFIED DESIGN route.
        assertEquals(4.0, DeepBeamDesign.spanToDepthLimit(DeepBeamCode.ECP, false), 1e-9)
        assertEquals(4.0, DeepBeamDesign.spanToDepthLimit(DeepBeamCode.ECP, true), 1e-9)

        val simplySupported = design.design(input(span = 1.8, depth = 800.0))
        assertTrue(simplySupported.isDeepBeam)   // 2.25

        val continuous = design.design(input(span = 1.8, depth = 800.0, continuous = true))
        assertTrue(continuous.isDeepBeam)   // the same 2.25

        // A member between the old 2.5 and the clause's 4.0 is deep, which is the behaviour this changes.
        assertTrue(design.design(input(span = 3.0, depth = 800.0, continuous = true)).isDeepBeam)   // 3.75
        assertFalse(design.design(input(span = 4.0, depth = 800.0)).isDeepBeam)                     // 5.0
    }

    @Test
    fun `companion classification helper matches design result`() {
        assertTrue(DeepBeamDesign.isDeepBeam(2.0, 1000.0))
        assertFalse(DeepBeamDesign.isDeepBeam(6.0, 400.0))
    }

    // ── Loads ─────────────────────────────────────────────────────────

    @Test
    fun `self weight and ECP factored loads are correct`() {
        val result = design.design(input())
        assertEquals(7.5, result.selfWeight, 1e-9)          // 0.3 × 1.0 × 25
        assertEquals(40.5, result.factoredLoad, 1e-9)       // 1.4 × 17.5 + 1.6 × 10
        assertEquals(20.25, result.factoredMoment, 1e-9)    // wu·L²/8
        assertEquals(40.5, result.factoredShear, 1e-9)      // wu·L/2
    }

    @Test
    fun `ACI uses a dead load factor of one point two`() {
        val result = design.design(input(code = DeepBeamCode.ACI))
        assertEquals(37.0, result.factoredLoad, 1e-9)       // 1.2 × 17.5 + 1.6 × 10
    }

    @Test
    fun `point load is factored and added to shear`() {
        val result = design.design(input(point = 100.0))
        assertEquals(120.5, result.factoredShear, 1e-9)     // 40.5 + 1.6 × 100 / 2
    }

    // ── Strut-and-tie ─────────────────────────────────────────────────

    @Test
    fun `strut angle and tie force follow the geometry`() {
        val result = design.design(input())
        val theta = atan(950.0 / 1000.0)                    // (h − cover − 10) / (L/2)
        assertEquals(Math.toDegrees(theta), result.strutAngleDeg, 1e-9)
        assertEquals(40.5 / tan(theta), result.tieForce, 1e-6)
        assertEquals(40.5 / kotlin.math.sin(theta), result.strutForce, 1e-6)
    }

    @Test
    fun `strut angle decreases as span increases`() {
        val shortSpan = design.design(input(span = 1.5))
        val longSpan = design.design(input(span = 2.5))
        assertTrue(shortSpan.strutAngleDeg > longSpan.strutAngleDeg)
    }

    @Test
    fun `minimum tie reinforcement is the 9_6_1_2 minimum on bw d`() {
        // ECP, fcu = 30 MPa, fy = 400 MPa, b = 300 mm, h = 1000 mm, cover 40 mm: d = 1000 - 40 - 10 = 950 mm.
        // 0.25*sqrt(30)/400 = 0.003423 and 1.4/400 = 0.0035, so 1.4/fy governs.
        // minimum = 0.0035 * 300 * 950 = 997.5 mm2 (the old 0.0025*b*h gave 750 mm2)
        val result = design.design(input())
        assertEquals(997.5, result.minimumReinforcement, 1e-6)
        assertEquals(0.0, result.tieAreaProvided, 1e-9)
        assertFalse(result.isSafe)
    }

    @Test
    fun `minimum tie reinforcement is governed by concrete strength at high fcu`() {
        // ECP, fcu = 45 MPa, fy = 400 MPa, b = 300 mm, d = 950 mm.
        // 0.25*sqrt(45)/400 = 0.0041926 beats 1.4/400 = 0.0035, so the strength term governs.
        // minimum = 0.0041926 * 300 * 950 = 1194.9 mm2
        val result = design.design(input(fcu = 45.0))
        assertEquals(1194.9, result.minimumReinforcement, 0.05)
    }

    @Test
    fun `provided tie area is reported when larger than the minimum`() {
        val result = design.design(input(providedTie = 1200.0))
        assertEquals(1200.0, result.tieAreaProvided, 1e-9)
    }

    // ── Safety checks ─────────────────────────────────────────────────

    @Test
    fun `well proportioned deep beam is safe`() {
        val result = design.design(input(providedTie = 1200.0))
        assertTrue(result.isSafe)
        // DeepBeamDesign builds its checks as one unconditional listOf of eight entries: classification, strut
        // force, tie reinforcement, minimum reinforcement, distributed transverse Av, distributed spacing, shear
        // capacity and node bearing. Every result therefore carries eight, and all { it.passed } is true of an
        // empty list, so the count is asserted before the absence.
        assertEquals("the design emits its eight checks", 8, result.checks.size)
        assertTrue(result.checks.all { it.passed })
        assertTrue(result.warnings.isEmpty())
    }

    @Test
    fun `insufficient tie reinforcement makes the design unsafe`() {
        val result = design.design(input(providedTie = 50.0))
        assertFalse(result.isSafe)
        assertTrue(result.warnings.isNotEmpty())
    }

    @Test
    fun `shallow beam is not a deep beam and is unsafe`() {
        val result = design.design(input(span = 6.0, depth = 400.0))
        assertFalse(result.isDeepBeam)
        assertFalse(result.isSafe)
        assertTrue(result.warnings.any { it.contains("not classified") })
    }

    // ── Distributed web steel ─────────────────────────────────────────

    @Test
    fun `the distributed minimum is a section total and carries its clause`() {
        val result = design.design(input(code = DeepBeamCode.SBC))
        // 0.0025 x 300 mm x 1000 = 750 mm2 per metre, the same requirement in both directions.
        assertTrue(result.notes.any { it.contains("9.9.3.1") && it.contains("750") && it.contains("not per face") })
        assertTrue(result.notes.any { it.contains("neither counts toward the other") })
    }

    @Test
    fun `a section with no distributed steel fails the web check`() {
        val result = design.design(input(code = DeepBeamCode.SBC, providedStirrup = 0.0))
        assertFalse(result.isSafe)
        assertTrue(result.warnings.any { it.contains("Distributed transverse steel") })
        assertFalse(result.checks.first { it.name == "Distributed transverse steel Av" }.passed)
    }

    @Test
    fun `the spacing cap is the lesser of d over five and 300 mm`() {
        // depth 1000, cover 40, bar allowance 10 gives d = 950, so d/5 = 190 mm governs over 300.
        val atCap = design.design(input(code = DeepBeamCode.SBC, providedStirrup = 157.0, spacing = 190.0))
        assertTrue(atCap.checks.first { it.name == "Distributed steel spacing s" }.passed)
        val overCap = design.design(input(code = DeepBeamCode.SBC, providedStirrup = 157.0, spacing = 250.0))
        assertFalse(overCap.checks.first { it.name == "Distributed steel spacing s" }.passed)
        assertTrue(overCap.warnings.any { it.contains("9.9.4.3") })
    }

    @Test
    fun `ECP takes its own ratio and its own spacing cap`() {
        // ECP 203 4-2-2-7-1 item ك: 0.0030 at fy <= 240, 0.0025 above, spacing capped at 200 mm.
        val lowFy = design.design(input(code = DeepBeamCode.ECP, fy = 240.0))
        assertTrue(lowFy.notes.any { it.contains("4-2-2-7-1") && it.contains("900") })
        assertTrue(
            "the ECP card names the two spacings separately: ${lowFy.notes}",
            lowFy.notes.any { it.contains("s_v and s_h") && it.contains("200") }
        )
        val highFy = design.design(input(code = DeepBeamCode.ECP, fy = 400.0))
        assertTrue(highFy.notes.any { it.contains("750") })
        val wideSpacing = design.design(input(code = DeepBeamCode.ECP, providedStirrup = 157.0, spacing = 250.0))
        assertFalse(wideSpacing.checks.first { it.name == "Distributed steel spacing s" }.passed)
        assertTrue(
            "the card says which steel-type branch the ratio came from: ${lowFy.notes}",
            lowFy.notes.any { it.contains("print's mild-steel branch") && it.contains("cannot be represented") }
        )
    }

    @Test
    fun `the grade note belongs to ECP alone`() {
        // SBC and ACI do not branch on a grade at all, so the sentence would be noise on their cards.
        val sbc = design.design(input(code = DeepBeamCode.SBC))
        assertFalse(sbc.notes.any { it.contains("cannot be represented") })
        val aci = design.design(input(code = DeepBeamCode.ACI))
        assertFalse(aci.notes.any { it.contains("cannot be represented") })
    }

    // ── Validation ────────────────────────────────────────────────────

    @Test
    fun `negative span is rejected`() {
        assertThrows(IllegalArgumentException::class.java) {
            design.design(input(span = -1.0))
        }
    }

    @Test
    fun `cover greater than depth is rejected`() {
        assertThrows(IllegalArgumentException::class.java) {
            design.design(input().copy(clearCover = 1200.0))
        }
    }

    @Test
    fun `zero concrete strength is rejected`() {
        assertThrows(IllegalArgumentException::class.java) {
            design.design(input(fcu = 0.0))
        }
    }

    @Test
    fun webRatioNoteSaysWhichSteelTypeBranchItTookAndWhichOneThePageCannotRepresent() {
        val mild = design.design(input(fy = 240.0))
        val mildNote = mild.notes.first { it.contains("4-2-2-7-1") }
        assertTrue(mildNote, mildNote.contains("0.0030 ratio is the print's mild-steel branch"))
        assertTrue(mildNote, mildNote.contains("240 MPa is mild steel, plain round on this page's grade list"))
        assertTrue(mildNote, mildNote.contains("A 240 MPa high-bond bar cannot be represented here"))
        assertTrue(mildNote, mildNote.contains("فرع الصلب الأملس"))
        assertTrue(mildNote, mildNote.contains("لا يمكن تمثيل قضيب 240 ميجاباسكال عالي الالتصاق"))
        assertFalse(mildNote, mildNote.contains("high-bond branch"))

        val highBond = design.design(input(fy = 400.0))
        val highNote = highBond.notes.first { it.contains("4-2-2-7-1") }
        assertTrue(highNote, highNote.contains("0.0025 ratio is the print's high-bond branch"))
        assertTrue(highNote, highNote.contains("400 MPa is high-bond steel, deformed on this page's grade list"))
        assertTrue(highNote, highNote.contains("فرع الصلب عالي الالتصاق"))
        assertFalse(highNote, highNote.contains("mild-steel branch"))
    }
}
