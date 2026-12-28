package com.civileg.app.domain.calculations.sbc

import com.civileg.app.domain.entities.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The one-way kind on the SBC advanced page must use its own inputs. It used to return a 5.0 x 5.0 m flat plate with a 400 mm column. */
class SBCOneWaySlabTest {
    private val engine = SBCAdvancedSlab()

    private fun run(
        h: Double = 150.0, span: Double = 3.0, width: Double = 2.0, end: EdgeCondition = EdgeCondition.SIMPLY_SUPPORTED,
        dead: Double = 4.0, live: Double = 2.0, fc: Double = 25.0, fy: Double = 420.0,
        combo: LoadCombination = LoadCombination.DEAD_LIVE,
        twoSpans: Boolean? = null, adjacentWithin20: Boolean? = null
    ) = engine.designSlab(
        SlabType.OneWay(h, span, width, end, twoSpans, adjacentWithin20),
        fc, fy, dead, live, null, combo, SBCAdvancedSlab.SbcCoverRow.NOT_EXPOSED_SLAB_DIA_36_AND_SMALLER, 1.15
    )

    @Test
    fun simpleSpan_goldenVector() {
        // wu = 1.4*4 + 1.7*2 = 9.0 kN/m2 (SBC 304 Table 5.3.1 Eq 5.3.1b), M+ = 9*3^2/8 = 10.125 kN.m/m, d = 150 - 20 - 5 = 125 mm.
        // As from flexure = 218 mm2/m is below As,min = 0.0018*1000*150 = 270 mm2/m (Table 7.6.1.1), so As,min governs.
        val r = run()
        assertEquals(270.0, r.flexureResult.requiredReinforcement, 0.5)
        assertTrue(r.flexureResult.providedReinforcement >= r.flexureResult.requiredReinforcement)
        assertTrue(r.flexureResult.barSpacing <= 300.0)
        assertEquals(3000.0 / 20.0 * (0.4 + 420.0 / 700.0), r.flexureResult.minThickness, 1e-9)
        assertTrue(r.flexureResult.isSafe)
        // Vu at d: 9*3/2 - 9*0.125 = 12.375 kN/m
        assertEquals(12.375, r.shearCheck.appliedShear, 0.01)
        // Not the old fabricated 5 x 5 m flat plate: volume is span*width*h
        assertEquals(3.0 * 2.0 * 0.150, r.concreteVolume, 1e-9)
        assertTrue(r.punchingShearCheck == null)
    }

    @Test
    fun spanSensitivity_momentGrowsWithSpanSquared() {
        // Heavy load so flexure, not As,min, governs.
        val a = run(h = 250.0, span = 3.0, dead = 8.0, live = 5.0)
        val b = run(h = 250.0, span = 5.0, dead = 8.0, live = 5.0)
        assertTrue(b.flexureResult.requiredReinforcement > a.flexureResult.requiredReinforcement)
        assertTrue(b.shearCheck.appliedShear > a.shearCheck.appliedShear)
        assertTrue(b.flexureResult.codeNotes.any { it.contains("Mu+ = " + String.format(java.util.Locale.US, "%.2f", (1.4 * 8.0 + 1.7 * 5.0) * 25.0 / 8.0)) })
    }

    @Test
    fun inputChange_everyInputMovesTheResult() {
        val base = run(h = 200.0, span = 4.0, dead = 6.0, live = 4.0)
        assertTrue(run(h = 200.0, span = 4.0, dead = 9.0, live = 4.0).flexureResult.requiredReinforcement > base.flexureResult.requiredReinforcement)
        assertTrue(run(h = 200.0, span = 4.0, dead = 6.0, live = 7.0).flexureResult.requiredReinforcement > base.flexureResult.requiredReinforcement)
        assertEquals(4.0 * 3.0 * 0.200, run(h = 200.0, span = 4.0, width = 3.0, dead = 6.0, live = 4.0).concreteVolume, 1e-9)
        assertTrue(run(h = 250.0, span = 4.0, dead = 6.0, live = 4.0).concreteVolume > base.concreteVolume)
        // fy changes the minimum steel ratio and the thickness limit
        assertTrue(run(h = 200.0, span = 4.0, dead = 6.0, live = 4.0, fy = 500.0).flexureResult.minThickness > base.flexureResult.minThickness)
    }

    @Test
    fun endCondition_continuousAddsSupportTopBars() {
        // The two span conditions of SBC 304-CR-18 6.5.1 are stated here: without them the table is refused and the
        // member gets the single-span treatment, which has no support moment to place top bars for.
        val ss = run(h = 200.0, span = 4.0, dead = 6.0, live = 4.0)
        val cont = run(h = 200.0, span = 4.0, dead = 6.0, live = 4.0, end = EdgeCondition.CONTINUOUS, twoSpans = true, adjacentWithin20 = true)
        assertEquals(0, ss.reinforcementLayout.topBars.numberOfBars)
        assertTrue(cont.reinforcementLayout.topBars.numberOfBars > 0)
        assertTrue(cont.reinforcementLayout.topBars.length > 4000.0 / 3.0)
        // 1.15 wu ln/2 at the first interior support
        assertTrue(cont.shearCheck.appliedShear > ss.shearCheck.appliedShear)
        val fixed = run(h = 200.0, span = 4.0, dead = 6.0, live = 4.0, end = EdgeCondition.FIXED)
        assertTrue(fixed.reinforcementLayout.topBars.numberOfBars > 0)
    }

    @Test
    fun thinSlab_isNotAssessedForDeflectionAndNeverAcceptedAsExempt() {
        val r = run(h = 100.0, span = 5.0, dead = 3.0, live = 2.0)
        assertFalse(r.flexureResult.serviceabilityAssessed)
        val en = r.flexureResult.warningsEn.orEmpty()
        assertTrue("English warnings were $en",
            en.any { it.contains("7.3.2") && it.contains("24.2") && it.contains("is required") })
        // The state, not the verdict word: required, under the one-way member clause 7.3.2 and its 24.2.
        assertTrue(r.deflectionCheck!!.message.contains("check required"))
        assertTrue(r.deflectionCheck!!.message.contains("7.3.2"))
        assertFalse(r.deflectionCheck!!.message.contains("NOT ASSESSED"))
        assertEquals(false, r.flexureResult.serviceabilityCodeAcceptance)
    }

    @Test
    fun overloadedSection_failsWithNamedReason() {
        val r = run(h = 100.0, span = 6.0, dead = 20.0, live = 20.0)
        assertFalse(r.flexureResult.isSafe)
        assertTrue(r.flexureResult.failedCheckReasons!!.isNotEmpty())
        assertEquals(true, r.flexureResult.assessedFailure)
    }

    @Test
    fun deadLoadBelowSelfWeight_isWarned() {
        val r = run(h = 200.0, dead = 2.0)
        assertTrue(r.warningsEn.orEmpty().any { it.contains("self-weight") })
    }

    @Test
    fun unsupportedCombination_isRefusedNotAveraged() {
        val e = runCatching { run(combo = LoadCombination.DEAD_LIVE_WIND) }.exceptionOrNull()
        assertTrue(e is IllegalArgumentException)
    }

    @Test
    fun freeEnd_isRefusedAsCantilever() {
        val e = runCatching { run(end = EdgeCondition.FREE) }.exceptionOrNull()
        assertTrue(e is IllegalArgumentException)
    }

    @Test
    fun deflectionNote_carriesTheSameTwoThicknessesInBothLanguages() {
        // h = 120 mm is below Table 7.3.1.1 for a 3.0 m simple span: 3000/20 x (0.4 + 420/700) = 150 mm.
        // The note is therefore the "calculation required" one, and the Arabic twin must quote the same
        // two thicknesses the English does - one value behind both, not two sentences kept in step by hand.
        val r = run(h = 120.0, span = 3.0)
        val en = r.warningsEn.orEmpty()
        val ar = r.warnings
        val i = en.indexOfFirst { it.contains("Table 7.3.1.1 l/") }
        assertTrue("no deflection note in ${en.size} English warnings: $en", i >= 0)
        val enPair = Regex("""h = (\d+) mm < (\d+) mm""").find(en[i])
        val arPair = Regex("""h (\d+) مم أقل من (\d+) مم""").find(ar[i])
        assertTrue("English note: ${en[i]}", enPair != null)
        assertTrue("Arabic note: ${ar[i]}", arPair != null)
        assertEquals(listOf("120", "150"), enPair!!.groupValues.drop(1))
        assertEquals(enPair.groupValues.drop(1), arPair!!.groupValues.drop(1))
    }

    /**
     * SBC 304-CR-18 6.5.1's five conditions decide whether Table 6.5.2 may be used, and the page now settles each one.
     *
     * (a) prismatic and (b) uniformly distributed are true by construction. (c) L <= 3D is a load condition: the code's
     * own notation defines D as the effect of service dead load and L as the effect of service live load, so it is the
     * entered service live load against three times the entered service dead load, not a span against a depth. (d) and
     * (e) are not on the page, so they are stated or the table is refused - a single span the page cannot show to be
     * continuous is designed as a single span, never on coefficients it was not printed for.
     */
    @Test
    fun tableCoefficientsUsedOnlyWhenAllFiveConditionsHold() {
        // All five met: h 200, span 4.0, dead 6.0, live 4.0 (4.0 <= 3 x 6.0), two spans stated, adjacent within 20.
        val ok = run(h = 200.0, span = 4.0, dead = 6.0, live = 4.0, end = EdgeCondition.CONTINUOUS, twoSpans = true, adjacentWithin20 = true)
        assertTrue("the table must be used: " + ok.codeNotes.joinToString("; "), ok.codeNotes.any { it.contains("envelope of Table 6.5.2") })
        assertTrue(ok.codeNotes.any { it.contains("(c) L <= 3D, checked") })
        assertTrue(ok.reinforcementLayout.topBars.numberOfBars > 0)

        // (c) fails: live 20.0 against dead 6.0 is more than 3 x 6.0 = 18.0, so the table is refused and the member is
        // designed as a single span - no support moment, no top bars - and the refusal is said out loud.
        val heavyLive = run(h = 200.0, span = 4.0, dead = 6.0, live = 20.0, end = EdgeCondition.CONTINUOUS, twoSpans = true, adjacentWithin20 = true)
        assertTrue("the table must be refused: " + heavyLive.codeNotes.joinToString("; "), heavyLive.codeNotes.none { it.contains("envelope of Table 6.5.2") })
        assertTrue(heavyLive.codeNotes.any { it.contains("(c) L <= 3D fails") })
        // The conditions sentence has to agree with the refusal above it: it said "checked" while the note beside it
        // said the check failed, and it called (d) and (e) asserted for a member that had not stated them.
        assertTrue(
            "the conditions sentence must say (c) fails: " + heavyLive.codeNotes.joinToString("; "),
            heavyLive.codeNotes.any { it.contains("(c) L <= 3D, checked, fails") }
        )
        assertTrue(
            "and must not call it a pass: " + heavyLive.codeNotes.joinToString("; "),
            heavyLive.codeNotes.none { it.contains("(c) L <= 3D, checked, passes") }
        )
        assertTrue(heavyLive.codeNotes.any { it.contains("single span, M+ = wu l^2/8") })
        assertEquals(0, heavyLive.reinforcementLayout.topBars.numberOfBars)
        assertTrue(heavyLive.warningsEn.orEmpty().any { it.contains("Table 6.5.2 is refused") })

        // (d) and (e) unstated: refused, and the note names both.
        val unstated = run(h = 200.0, span = 4.0, dead = 6.0, live = 4.0, end = EdgeCondition.CONTINUOUS)
        assertTrue(unstated.codeNotes.any { it.contains("(d) at least two spans is not stated") })
        assertTrue(unstated.codeNotes.any { it.contains("(e) adjacent spans within 20 per cent is not stated") })
        assertTrue(
            "the conditions sentence must say (d) and (e) are not stated: " + unstated.codeNotes.joinToString("; "),
            unstated.codeNotes.any { it.contains("(d) at least two spans, NOT stated for this member") } &&
                unstated.codeNotes.any { it.contains("(e) adjacent spans within 20 per cent, NOT stated for this member") }
        )
        assertTrue(
            "and must not call them asserted: " + unstated.codeNotes.joinToString("; "),
            unstated.codeNotes.none { it.contains("asserted by the user") }
        )
        assertEquals(0, unstated.reinforcementLayout.topBars.numberOfBars)
        assertTrue(unstated.warningsEn.orEmpty().any { it.contains("Table 6.5.2 is refused") })

        // A span that states (d) and (e) but is marked SIMPLY_SUPPORTED is unaffected: the conditions only gate the table.
        val simple = run(h = 200.0, span = 4.0, dead = 6.0, live = 20.0)
        assertTrue(simple.warningsEn.orEmpty().none { it.contains("Table 6.5.2 is refused") })
    }

    /**
     * The two-way page's one-way strip says which basis its coefficients came from, and no two-way number moves.
     *
     * The two-way page delegates here when a panel acts one-way (ly > 2 lx), so a CONTINUOUS two-way panel was taking
     * Table 6.5.2's coefficients through a door built for a one-way member. This test holds both halves of the
     * decision: the strip keeps the coefficients it has always used, and its note states that they rest on the two-way
     * page's method and not on SBC 304-CR-18 6.5.1's conditions.
     */
    @Test
    fun twoWayStripKeepsItsCoefficientsAndPrintsTheirBasis() {
        val oneWayBasis = SBCOneWaySlab.design(
            SlabType.OneWay(200.0, 4.0, 2.0, EdgeCondition.CONTINUOUS, true, true),
            25.0, 420.0, 6.0, 4.0, LoadCombination.DEAD_LIVE, 20.0
        )
        val twoWayBasis = SBCOneWaySlab.design(
            SlabType.OneWay(200.0, 4.0, 2.0, EdgeCondition.CONTINUOUS),
            25.0, 420.0, 6.0, 4.0, LoadCombination.DEAD_LIVE, 20.0,
            basis = SBCOneWaySlab.Basis.TWO_WAY_STRIP
        )
        // Same coefficients, so the same design: the two-way strip's numbers did not move.
        assertEquals(
            oneWayBasis.flexureResult.requiredReinforcement,
            twoWayBasis.flexureResult.requiredReinforcement,
            1e-9
        )
        assertTrue(twoWayBasis.codeNotes.any { it.contains("envelope of Table 6.5.2") })
        // And it says where they came from, in its own words, without claiming the conditions hold.
        assertTrue(
            "the basis must be printed: " + twoWayBasis.codeNotes.joinToString("; "),
            twoWayBasis.codeNotes.any { it.contains("Basis: the two-way page's one-way strip") }
        )
        assertTrue(twoWayBasis.codeNotes.any { it.contains("are not settled for this strip") })
        assertTrue(twoWayBasis.codeNotes.none { it.contains("asserted by the user") })
        assertTrue(twoWayBasis.warningsEn.orEmpty().none { it.contains("Table 6.5.2 is refused") })
        // The one-way page names its own basis, so neither page can print coefficients with no basis line.
        assertTrue(oneWayBasis.codeNotes.any { it.contains("Basis: the one-way page") })
    }
}
