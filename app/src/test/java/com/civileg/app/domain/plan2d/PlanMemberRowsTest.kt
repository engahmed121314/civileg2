package com.civileg.app.domain.plan2d

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The card's rows: four states, and no numbers at all for a beam nobody designed. */
class PlanMemberRowsTest {

    private fun beam(mark: String, storey: Int = 1, i: Int = 0, j: Int = 0, toI: Int = 1, toJ: Int = 0) =
        PlanLoadPath.BeamRow(
            mark = mark, storeyId = storey, fromI = i, fromJ = j, toI = toI, toJ = toJ,
            lengthMm = 4500.0, slabDeadKn = 20.0, slabLiveKn = 5.0, deadKn = 40.0, liveKn = 12.5
        )

    private fun fingerprint(dead: Double = 40.0, live: Double = 12.5, width: Double = 250.0, depth: Double = 600.0, code: String = "ECP") =
        MemberDesign.Fingerprint(dead, live, width, depth, code)

    private fun design(
        verdict: MemberDesign.Verdict,
        utilization: Double? = null,
        fp: MemberDesign.Fingerprint = fingerprint()
    ) = MemberDesign.Stored(
        result = MemberDesign.BeamResult(
            mark = "B1", widthMm = 250.0, depthMm = 600.0, spanM = 4.5, verdict = verdict,
            reason = if (verdict == MemberDesign.Verdict.DESIGNED_INCOMPLETE) "EXPOSURE" else null,
            utilization = utilization, steelKg = null, concreteM3 = null
        ),
        designedAtMs = 1_700_000_000_000L,
        fingerprint = fp
    )

    private val keyOf: (PlanLoadPath.BeamRow) -> String = { b ->
        MemberDesign.beamKey(b.storeyId, b.fromI, b.fromJ, b.toI, b.toJ)
    }

    @Test
    fun aBeamWithNoEntryIsNotDesignedAndHasNoNumbers() {
        val rows = PlanMemberRows.build(listOf(beam("B1")), emptyMap(), keyOf)
        assertEquals(1, rows.size)
        assertEquals(MemberDesign.Verdict.NOT_DESIGNED, rows[0].verdict)
        assertFalse(rows[0].hasNumbers)
        assertNull(rows[0].utilization)
        assertNull(rows[0].reason)
        assertNull(rows[0].designedAtMs)
    }

    @Test
    fun aDesignIsFoundByItsGeometryNotByItsMark() {
        val b = beam("B1")
        // The same geometry under a different mark still finds its design: the mark is not the identity.
        val rows = PlanMemberRows.build(listOf(b.copy(mark = "B99")), mapOf(keyOf(b) to design(MemberDesign.Verdict.DESIGNED_SAFE, 0.8)), keyOf)
        assertEquals("B99", rows[0].mark)
        assertEquals(MemberDesign.Verdict.DESIGNED_SAFE, rows[0].verdict)
        assertTrue(rows[0].hasNumbers)
    }

    @Test
    fun anIncompleteDesignKeepsItsReasonAndIsNotAFailure() {
        val b = beam("B1")
        val rows = PlanMemberRows.build(listOf(b), mapOf(keyOf(b) to design(MemberDesign.Verdict.DESIGNED_INCOMPLETE)), keyOf)
        assertEquals(MemberDesign.Verdict.DESIGNED_INCOMPLETE, rows[0].verdict)
        assertEquals("EXPOSURE", rows[0].reason)
        assertFalse(rows[0].hasNumbers)
        assertTrue(rows[0].verdict != MemberDesign.Verdict.DESIGNED_UNSAFE)
    }

    @Test
    fun aDesignMadeOnTheSameInputsIsNotStale() {
        val b = beam("B1")
        val rows = PlanMemberRows.build(
            listOf(b), mapOf(keyOf(b) to design(MemberDesign.Verdict.DESIGNED_SAFE, 0.8)), keyOf, { fingerprint() }
        )
        assertFalse(rows[0].stale)
    }

    @Test
    fun aLoadChangeUnderTheSameGeometryMakesTheDesignStale() {
        val b = beam("B1")
        // Same nodes, same key: only the live load moved, which is exactly the case the key cannot see.
        val rows = PlanMemberRows.build(
            listOf(b), mapOf(keyOf(b) to design(MemberDesign.Verdict.DESIGNED_SAFE, 0.8)), keyOf,
            { fingerprint(live = 20.0) }
        )
        assertEquals(MemberDesign.Verdict.DESIGNED_SAFE, rows[0].verdict)
        assertTrue(rows[0].stale)
        assertEquals(12.5, rows[0].fingerprint?.liveKn ?: 0.0, 0.0)
        assertEquals(20.0, rows[0].currentFingerprint?.liveKn ?: 0.0, 0.0)
    }

    @Test
    fun aSectionChangeMakesTheDesignStaleAndACodeChangeDoesToo() {
        val b = beam("B1")
        val bySection = PlanMemberRows.build(
            listOf(b), mapOf(keyOf(b) to design(MemberDesign.Verdict.DESIGNED_SAFE)), keyOf, { fingerprint(depth = 700.0) }
        )
        assertTrue(bySection[0].stale)
        val byCode = PlanMemberRows.build(
            listOf(b), mapOf(keyOf(b) to design(MemberDesign.Verdict.DESIGNED_SAFE)), keyOf, { fingerprint(code = "ACI") }
        )
        assertTrue(byCode[0].stale)
    }

    @Test
    fun aChangeBelowThePrintedPrecisionIsTheSameDesign() {
        val b = beam("B1")
        val rows = PlanMemberRows.build(
            listOf(b), mapOf(keyOf(b) to design(MemberDesign.Verdict.DESIGNED_SAFE)), keyOf,
            { fingerprint(dead = 40.0 + MemberDesign.LOAD_TOLERANCE_KN / 2.0) }
        )
        assertFalse(rows[0].stale)
    }

    @Test
    fun withNoInputsToCompareAgainstNothingIsClaimed() {
        val b = beam("B1")
        val rows = PlanMemberRows.build(listOf(b), mapOf(keyOf(b) to design(MemberDesign.Verdict.DESIGNED_SAFE)), keyOf)
        assertFalse(rows[0].stale)
        assertNull(rows[0].currentFingerprint)
    }

    @Test
    fun theSpanIsTheBeamsOwnLengthInMetres() {
        val rows = PlanMemberRows.build(listOf(beam("B1")), emptyMap(), keyOf)
        assertEquals(4.5, rows[0].spanM, 1e-9)
    }
}
