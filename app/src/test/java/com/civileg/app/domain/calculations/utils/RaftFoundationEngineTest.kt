package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.calculations.utils.RaftFoundationEngine.Column
import com.civileg.app.domain.calculations.utils.RaftFoundationEngine.Input
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Hand checks. Raft 6000 x 3000, h 600, cover 50, two columns 400 x 400 at x = 1000 and 5000 (y = 1500), Pu 1200, Ps 800 each.
 * Factored pressure qu = 2400 / 18 = 133.33 kPa, one band 3 m wide: w = 400 kN/m, equilibrium scale alpha = 1.
 * M(x) = 400 x^2 / 2 - 1200 (x - 1)+ (x in m):
 *   at the column centre x = 1: 200 kN.m; at the faces x = 0.8 / 1.2: 128 / 48 kN.m; at mid-span x = 3: 1800 - 2400 = -600 kN.m (tension at top).
 * ACI and SBC cut the design moment at the column face (SBC 304-CR-2018 9.4.2.1): max(128, 48) = 128 kN.m; ECP keeps the
 *   centre-line moment 200 kN.m (no ECP raft clause for the moment section is read; the centre line is the larger moment).
 * One-way shear at d + c/2 = 0.54 + 0.2 = 0.74 m (ECP d = 600 - 50 - 10 = 540): V(1.74) = 400 x 1.74 - 1200 = -504 kN.
 * Punching, d = 600 - 50 - 20 = 530, interior: critical box 930 x 930, bo = 3720, net = 1200 - 133.33 x 0.8649 = 1084.7 kN, 0.5502 MPa.
 *
 * ECP 203-2025 6-7-5-2 rigidity, same raft (B 6000, L 3000, h 600, fcu 25): Ec = 4400 sqrt(25) = 22000 MPa.
 *   x direction (strip length B, width L): I_B = (3000 x 600^3 / 12) / 6000 = 9.0e6 mm3, Kr = 22000 x 9.0e6 / (Esoil x 3000^3) = 7.333 / Esoil.
 *   y direction (strip length L, width B): I_B = (6000 x 600^3 / 12) / 3000 = 3.6e7 mm3, Kr = 22000 x 3.6e7 / (Esoil x 6000^3) = 3.667 / Esoil.
 *   Esoil 5: Kr 1.467 / 0.733, both >= 0.5. Esoil 10: 0.733 / 0.367, condition (a) fails. Esoil 20: 0.367 / 0.183, fails.
 *   beta = (K x 1000 x b / (4 Ec I))^(1/4) is the same in both directions here (3/(4 x 1.188e9) = 6/(4 x 2.376e9) = 6.313e-10):
 *   K 20000 kN/m3: beta = (2e7 x 6.313e-10)^(1/4) = 0.3352 1/m, 1.75/beta = 5221 mm > mean column spacing 4000 mm (one line in y): condition (b) met.
 *   K 200000 kN/m3: beta = 0.5961 1/m, 1.75/beta = 2936 mm < 4000 mm: condition (b) fails.
 */
class RaftFoundationEngineTest {
    private fun cols(pu: Double = 1200.0, ps: Double = 800.0) = listOf(
        Column(1000.0, 1500.0, 400.0, 400.0, pu, ps),
        Column(5000.0, 1500.0, 400.0, 400.0, pu, ps)
    )

    private fun input(code: DesignCode, columns: List<Column> = cols()) = Input(
        raftWidthMm = 6000.0, raftLengthMm = 3000.0, thicknessMm = 600.0, columns = columns,
        soilAllowableKpa = 150.0, fcu = 25.0, fy = 360.0, code = code, coverMm = 50.0
    )

    @Test fun ecpStripMomentsAreAtTheColumnCentreAndTopAtMidSpan() {
        // 6-7-5-2 selects the method before there is a strip design to read: Esoil 5 MPa gives Kr 1.467 / 0.733,
        // RIGID by condition (a) (the hand check is in ecpKrNeedsBothDirections).
        val r = RaftFoundationEngine.design(input(DesignCode.ECP).copy(esoilMpa = 5.0))
        assertNull(r.stripRefusal)
        val x = r.strips.first { it.axis == RaftFoundationEngine.Axis.X }
        assertEquals(1.0, x.pressureScale, 1e-6)
        assertEquals(200.0, x.mBottomKnM, 0.5)
        assertEquals(600.0, x.mTopKnM, 0.5)
        assertEquals(504.0, x.vMaxKn, 0.5)
        assertTrue(x.bottom.astRequired > 0 && x.top.astRequired > 0)
    }

    @Test fun aciAndSbcUseTheMomentAtTheColumnFace() {
        // The 6-7-5-2 check selects the method for every code, so the soil modulus is entered before there is a strip
        // design to read: Esoil 5 MPa gives Kr 1.467 / 0.733, RIGID by condition (a) (the hand check is in
        // ecpKrNeedsBothDirectionsAndSpacingAloneCanMakeItRigid).
        val a = RaftFoundationEngine.design(input(DesignCode.ACI).copy(esoilMpa = 5.0))
        assertEquals(128.0, a.strips.first { it.axis == RaftFoundationEngine.Axis.X }.mBottomKnM, 0.5)
        assertEquals(600.0, a.strips.first { it.axis == RaftFoundationEngine.Axis.X }.mTopKnM, 0.5)
        // SBC 304-CR-2018 9.4.2.1 is the same face rule; the SBC run must cut at the face too (128, not 200).
        val s = RaftFoundationEngine.design(input(DesignCode.SBC).copy(esoilMpa = 5.0))
        assertEquals(128.0, s.strips.first { it.axis == RaftFoundationEngine.Axis.X }.mBottomKnM, 0.5)
        assertEquals(600.0, s.strips.first { it.axis == RaftFoundationEngine.Axis.X }.mTopKnM, 0.5)
    }

    @Test fun theSheetClaimsNoBarItDidNotDraw() {
        // The DXF draws only what the calculation produced. With the strip design withheld there are no bars, no marks, no
        // counts and no cut lengths on it, and its notes must not describe bars that are not there - nor carry an edition year.
        val withheld = RaftFoundationEngine.raftSheetNotes(RaftFoundationEngine.design(input(DesignCode.ECP)).rigidity, hasStrips = false)
        assertTrue("the sheet says the design is withheld: $withheld", withheld.any { it.contains("strip design is withheld") })
        assertTrue("and claims no bar mark or count", withheld.none { it.contains("Bottom bars under the columns") })
        assertTrue("no edition year on the sheet: $withheld", withheld.none { it.contains("203-2025") })
        val drawn = RaftFoundationEngine.raftSheetNotes(RaftFoundationEngine.design(input(DesignCode.ECP)).rigidity, hasStrips = true)
        assertTrue("a sheet with bars describes them", drawn.any { it.contains("Bottom bars under the columns") })
        assertTrue("and still carries no edition year", drawn.none { it.contains("203-2025") })
    }

    @Test fun everyCodeWithholdsTheScheduleUntilTheMethodIsSelected() {
        // The 6-7-5-2 check is what selects the method the strip design is produced by, and it runs for every code. While it
        // cannot run, no code has selected a method, so no code may print moments, steel, a schedule or a BOQ: an ACI or SBC
        // raft used to print all four under a note saying the condition was unconfirmed.
        for (code in listOf(DesignCode.ECP, DesignCode.ACI, DesignCode.SBC)) {
            val inp = input(code, listOf(
                Column(1000.0, 1000.0, 400.0, 400.0, 1200.0, 800.0),
                Column(5000.0, 2000.0, 400.0, 400.0, 1200.0, 800.0)
            )).copy(stockLengthMm = 6000.0)
            val r = RaftFoundationEngine.design(inp)
            assertEquals("$code: the condition cannot be settled without Esoil or K", RaftFoundationEngine.RigidStatus.NOT_ASSESSED, r.rigidity.status)
            assertTrue("$code: no strip design", r.strips.isEmpty())
            assertTrue("$code: no bar schedule", RaftTakeoff.bbs(inp, r).isEmpty())
            assertTrue("$code: no steel in the BOQ", RaftTakeoff.boq(inp, r).none { it.description.contains("Reinforcement steel") })
            assertTrue("$code: the note names the missing field", r.notes.any { it.contains("Esoil") })
            assertTrue("$code: and what entering it produces", r.notes.any { it.contains("releases the strip design") })
        }
    }

    @Test fun servicePressureAndPunchingMatchTheHandValues() {
        val r = RaftFoundationEngine.design(input(DesignCode.ECP))
        r.serviceCornerPressuresKpa.forEach { assertEquals(1600.0 / 18.0, it, 1e-6) }
        r.factoredCornerPressuresKpa.forEach { assertEquals(2400.0 / 18.0, it, 1e-6) }
        assertEquals(150.0 - 25.0 * 0.6, r.allowableNetKpa, 1e-9)
        val p = r.punching.first()
        assertEquals(0, p.sidesCritical)
        assertEquals(3720.0, p.perimeterMm, 1e-6)
        assertEquals(1084.7, p.netForceKn, 0.5)
        assertEquals(0.5502, p.appliedMpa, 0.005)
        assertEquals(1.290, p.capacityMpa, 0.005) // ECP 203-2025 Eq 4-46-c governs: 0.316 sqrt(25/1.5)
        val a = RaftFoundationEngine.design(input(DesignCode.ACI)).punching.first()
        assertEquals(1.2375, a.capacityMpa, 0.005) // 0.75 x 0.33 sqrt(25): f'c used as entered, SBC 304-CR-2018 22.6.5.2
    }

    @Test fun edgeColumnLosesTheSideOutsideTheRaft() {
        val edge = Column(300.0, 1500.0, 400.0, 400.0, 1200.0, 800.0)
        val r = RaftFoundationEngine.design(input(DesignCode.ECP, listOf(edge, Column(5000.0, 1500.0, 400.0, 400.0, 1200.0, 800.0))))
        val p = r.punching.first()
        assertEquals(1, p.sidesCritical)
        // x from 0 to 300 + 200 + 265 = 765: width 765, height 930; three sides: 2 x 765 + 930 = 2460
        assertEquals(2460.0, p.perimeterMm, 1e-6)
    }

    @Test fun codeNotesAreSourcedAndNothingIsLabeledNotComputed() {
        val ecp = RaftFoundationEngine.design(input(DesignCode.ECP))
        assertTrue(ecp.notes.any { it.contains("6-7-5-1") && it.contains("6-7-5-2") })
        val sbc = RaftFoundationEngine.design(input(DesignCode.SBC))
        assertTrue(sbc.notes.any { it.contains("13.3.4.1") && it.contains("13.3.4.3") })
        DesignCode.entries.forEach { c ->
            assertTrue(RaftFoundationEngine.design(input(c)).notes.none { it.contains("Not computed") })
        }
    }

    @Test fun lostContactIsAFailureNotASilentResult() {
        val r = RaftFoundationEngine.design(input(DesignCode.ECP, listOf(Column(600.0, 600.0, 400.0, 400.0, 1200.0, 800.0))))
        assertFalse(r.contactOk)
        assertFalse(r.isSafe)
    }

    @Test fun overStressedSoilFails() {
        val r = RaftFoundationEngine.design(input(DesignCode.ECP, cols(ps = 3000.0)))
        assertFalse(r.bearingOk)
        assertFalse(r.isSafe)
    }

    @Test fun inputsAreRejectedWithAMessage() {
        assertThrows(IllegalArgumentException::class.java) {
            RaftFoundationEngine.design(input(DesignCode.ECP, listOf(Column(100.0, 1500.0, 400.0, 400.0, 1200.0, 800.0))))
        }
        assertThrows(IllegalArgumentException::class.java) { RaftFoundationEngine.design(input(DesignCode.ECP, emptyList())) }
        assertThrows(IllegalArgumentException::class.java) { RaftFoundationEngine.design(input(DesignCode.ECP, cols(ps = 0.0))) }
    }

    @Test fun columnLinesAreGroupedWithinTheTolerance() {
        // Hand check: 1100 - 1000 = 100 < 500 mm and 5000 - 4900 = 100 < 500 mm, so two lines; each line is the mean of its group:
        // (1000 + 1100) / 2 = 1050 and (4900 + 5000) / 2 = 4950. (The old expectation rounded 1050 and 4950 to 1000 and 5000, which is wrong.)
        val lines = RaftFoundationEngine.groupLines(listOf(1000.0, 1100.0, 5000.0, 4900.0))
        assertEquals(2, lines.size)
        assertEquals(1050.0, lines[0], 1e-9)
        assertEquals(4950.0, lines[1], 1e-9)
    }

    private fun ecp(esoil: Double? = null, k: Double? = null) =
        RaftFoundationEngine.design(input(DesignCode.ECP).copy(esoilMpa = esoil, subgradeKnM3 = k))

    @Test fun ecpKrNeedsBothDirectionsAndSpacingAloneCanMakeItRigid() {
        val a = ecp(5.0)
        assertEquals(1.467, a.rigidity.krX!!, 0.005)
        assertEquals(0.733, a.rigidity.krY!!, 0.005)
        assertEquals(RaftFoundationEngine.RigidStatus.RIGID, a.rigidity.status)
        assertEquals(a.checksOk, a.isSafe)
        // Kr fails (0.733 / 0.367) and K is blank: the check stays open with an input prompt, never SAFE
        val b = ecp(10.0)
        assertEquals(false, b.rigidity.krOk)
        assertEquals(RaftFoundationEngine.RigidStatus.NOT_ASSESSED, b.rigidity.status)
        assertFalse(b.isSafe); assertTrue(b.rigidity.needsK)
        // condition (b) alone: K 20000 gives 1.75/beta = 5221 > 4000
        val c = ecp(10.0, 20000.0)
        assertEquals(0.3352, c.rigidity.beta!!, 0.0005)
        assertEquals(5221.0, c.rigidity.spacingLimitMm!!, 5.0)
        assertEquals(4000.0, c.rigidity.meanSpacingMm!!, 1e-9)
        assertEquals(RaftFoundationEngine.RigidStatus.RIGID, c.rigidity.status)
    }

    @Test fun ecpNotRigidNeedsBothConditionsToFailAndBlankInputsPrompt() {
        val n = ecp(20.0, 200000.0)
        assertEquals(2936.0, n.rigidity.spacingLimitMm!!, 5.0)
        assertEquals(RaftFoundationEngine.RigidStatus.NOT_RIGID, n.rigidity.status)
        assertFalse(n.isSafe); assertTrue(n.checksOk)
        val none = ecp()
        assertEquals(RaftFoundationEngine.RigidStatus.NOT_ASSESSED, none.rigidity.status)
        assertFalse(none.isSafe); assertTrue(none.checksOk)
        // K alone can settle it: 5221 > 4000 is condition (b)
        assertEquals(RaftFoundationEngine.RigidStatus.RIGID, ecp(null, 20000.0).rigidity.status)
    }

    @Test fun aKnownNumericFailureOutranksRigidity() {
        val r = RaftFoundationEngine.design(input(DesignCode.ECP, cols(ps = 3000.0)).copy(esoilMpa = 5.0))
        assertFalse(r.checksOk); assertFalse(r.isSafe)
    }

    @Test fun everyCodeRunsTheCheckThatSelectsTheMethod() {
        // The 6-7-5-2 check is not ECP's alone: it is what selects the method the strip design is produced by, and this
        // engine produces that design for every code, so no code is exempt. It used to return NOT_REQUIRED for ACI and
        // SBC, which is why an ACI or SBC raft printed moments, steel, a schedule and a BOQ under a note saying the
        // condition was unconfirmed.
        DesignCode.entries.forEach { c ->
            val blank = RaftFoundationEngine.design(input(c))
            assertEquals("$c: unsettled, not exempt", RaftFoundationEngine.RigidStatus.NOT_ASSESSED, blank.rigidity.status)
            assertTrue("$c: the note names the criterion it waits on",
                blank.notes.any { it.startsWith("Rigidity (ECP 203 6-7-5-2)") })
            assertFalse("$c: the verdict cannot be safe", blank.isSafe)
            val rigid = RaftFoundationEngine.design(input(c).copy(esoilMpa = 5.0))
            assertEquals("$c: RIGID by condition (a)", RaftFoundationEngine.RigidStatus.RIGID, rigid.rigidity.status)
            assertNull("$c: the strip design is produced", rigid.stripRefusal)
            assertTrue("$c: with strips to design", rigid.strips.isNotEmpty())
        }
    }
}
