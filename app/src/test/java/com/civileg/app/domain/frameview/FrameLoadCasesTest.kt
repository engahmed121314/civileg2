package com.civileg.app.domain.frameview

import com.civileg.app.domain.calculations.FrameAnalysisEngine
import com.civileg.app.domain.entities.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The LOAD CASES card reads two things that come from different places: the loads the modeler entered, and the
 * combinations the settings list. The run behind the screen solves a third list of its own. These tests pin what the card
 * says about each, and that the two lists agree in a real solve - in both directions, because a combination listed but not
 * solved is a row with nothing behind it, and one solved but not listed is a result the page hides.
 */
class FrameLoadCasesTest {

    // The settings' own default is the ECP combination set whatever the design code, so a code switch is two fields: the
    // page's view model re-defaults the list when the code changes, and a test that only sets the code would be testing
    // ECP combinations under an SBC name.
    private fun sbc() = FrameAnalysisSettings(
        designCode = DesignCode.SBC,
        loadCombinations = FrameAnalysisSettings.defaultLoadCombinations(DesignCode.SBC)
    )
    private fun ecp() = FrameAnalysisSettings(designCode = DesignCode.ECP)

    // ══════════════════════════════════════════════════════════════════════
    // The case rows
    // ══════════════════════════════════════════════════════════════════════

    @Test
    fun `case rows group the loads by the label they were entered under`() {
        val memberLoads = listOf(
            MemberLoad(memberId = 1, loadType = MemberLoadType.UDL, value = 12.0, loadCase = "DL"),
            MemberLoad(memberId = 2, loadType = MemberLoadType.PointLoad, value = 30.0, position = 1.5, loadCase = "LL"),
            MemberLoad(memberId = 2, loadType = MemberLoadType.UDL, value = 5.0, loadCase = "WL")
        )
        val nodalLoads = listOf(NodalLoad(nodeId = 3, fx = 8.0, loadCase = "WL"))

        val rows = FrameLoadCases.caseRows(memberLoads, nodalLoads, ecp())

        assertEquals(listOf("DL", "LL", "WL"), rows.map { it.loadCase })
        assertEquals(listOf("Member 1: Uniform Distributed Load 12 kN/m"), rows[0].loads)
        assertEquals(listOf("Member 2: Point Load 30 kN at 1.5 m"), rows[1].loads)
        assertEquals(listOf("Member 2: Uniform Distributed Load 5 kN/m", "Node 3: Fx 8 kN"), rows[2].loads)
    }

    @Test
    fun `one case entered in two spellings is one case, shown in the first spelling`() {
        val memberLoads = listOf(
            MemberLoad(memberId = 1, value = 4.0, loadCase = "DL"),
            MemberLoad(memberId = 2, value = 6.0, loadCase = " dl ")
        )

        val rows = FrameLoadCases.caseRows(memberLoads, emptyList(), ecp())

        assertEquals(1, rows.size)
        assertEquals("DL", rows.single().loadCase)
        assertEquals(2, rows.single().loads.size)
    }

    @Test
    fun `no loads entered is no rows, not an empty case`() {
        assertTrue(FrameLoadCases.caseRows(emptyList(), emptyList(), ecp()).isEmpty())
    }

    @Test
    fun `a case no listed combination uses says so`() {
        val settings = FrameAnalysisSettings(designCode = DesignCode.SBC).copy(
            loadCombinations = listOf(LoadCombinationFrame("1.4DL only", 1.4, 0.0, 0.0))
        )

        val rows = FrameLoadCases.caseRows(
            listOf(MemberLoad(memberId = 1, value = 4.0, loadCase = "LL")), emptyList(), settings
        )

        assertTrue(rows.single().entersNoCombination)
    }

    @Test
    fun `a case a combination does use is not marked`() {
        val rows = FrameLoadCases.caseRows(
            listOf(MemberLoad(memberId = 1, value = 4.0, loadCase = "LL")), emptyList(), sbc()
        )

        assertFalse(rows.single().entersNoCombination)
    }

    @Test
    fun `self weight gets its own row with the dead loads, because the run carries it`() {
        val rows = FrameLoadCases.caseRows(
            listOf(MemberLoad(memberId = 1, value = 4.0, loadCase = "DL")),
            emptyList(),
            FrameAnalysisSettings(includeSelfWeight = true)
        )

        assertEquals(listOf("DL", "Self weight"), rows.map { it.loadCase })
        assertTrue(rows[1].loads.single().contains("Added by the analysis"))
    }

    @Test
    fun `self weight is not listed when the run does not add it`() {
        val rows = FrameLoadCases.caseRows(
            listOf(MemberLoad(memberId = 1, value = 4.0, loadCase = "DL")), emptyList(), ecp()
        )

        assertEquals(listOf("DL"), rows.map { it.loadCase })
    }

    // ══════════════════════════════════════════════════════════════════════
    // The combination rows
    // ══════════════════════════════════════════════════════════════════════

    @Test
    fun `combination rows are written from the stored factors, not parsed out of the name`() {
        val combo = LoadCombinationFrame(name = "anything at all", dlFactor = 1.2, llFactor = 1.6, wlFactor = 0.0)
        val settings = FrameAnalysisSettings().copy(loadCombinations = listOf(combo))

        val row = FrameLoadCases.combinationRows(settings, null).single()

        assertEquals("1.2 DL + 1.6 LL", row.factors)
        assertEquals("anything at all", row.name)
    }

    @Test
    fun `every listed combination gets a row, in the order the settings hold them`() {
        val settings = sbc()
        val rows = FrameLoadCases.combinationRows(settings, null)

        assertEquals(settings.loadCombinations.map { it.name }, rows.map { it.name })
    }

    @Test
    fun `the SBC special-check row says the check is required and not performed`() {
        val special = FrameLoadCases.combinationRows(sbc(), null)
            .single { it.notes.any { note -> note.contains("special check") } }

        val note = special.notes.joinToString(" ")
        assertTrue(note.contains("does not perform that check"))
        assertFalse(note.contains("was checked"))
        assertFalse(note.contains("has been verified"))
    }

    @Test
    fun `the other SBC combinations carry no special-check note`() {
        val settings = sbc()
        val solved = FrameAnalysisResult(
            isSolved = true,
            combinationSolves = settings.loadCombinations.map { CombinationSolve(combination = it.name) }
        )
        val rows = FrameLoadCases.combinationRows(settings, solved)
        val others = rows.filter { !it.notes.any { note -> note.contains("special check") } }

        assertEquals(rows.size - 1, others.size)
        assertTrue(others.all { row -> row.notes.isEmpty() })
    }

    @Test
    fun `a listed combination the run did not solve is marked, and says so`() {
        val settings = ecp()
        val listed = settings.loadCombinations
        val solved = FrameAnalysisResult(
            isSolved = true,
            combinationSolves = listOf(CombinationSolve(combination = listed[0].name))
        )

        val rows = FrameLoadCases.combinationRows(settings, solved, enteredCases = listOf("DL", "LL"))

        assertTrue(rows[0].solvedInThisRun)
        assertFalse(rows[1].solvedInThisRun)
        assertTrue(rows[1].notes.single().contains("returned no result"))
        assertFalse(rows[2].solvedInThisRun)
    }

    @Test
    fun `a combination whose factors zero out every entered load says there was nothing to solve`() {
        val rows = FrameLoadCases.combinationRows(sbc(), null, enteredCases = listOf("LL"))
        val windOnly = rows.single { it.factors == "0.9 DL + 1 WL" }

        assertTrue(windOnly.notes.any { it.contains("nothing to solve") })
    }

    // ══════════════════════════════════════════════════════════════════════
    // The seam between the list and the run
    // ══════════════════════════════════════════════════════════════════════

    @Test
    fun `the seam check names each direction separately`() {
        val listed = listOf("A", "B")
        val solved = listOf("B", "C")

        assertEquals(listOf("A"), FrameLoadCases.listedNotSolved(listed, solved))
        assertEquals(listOf("C"), FrameLoadCases.solvedNotListed(listed, solved))
    }

    @Test
    fun `a real run solves every combination the page lists and none it does not`() {
        val nodes = listOf(
            FrameNode(1, 0.0, 0.0, SupportType.Fixed),
            FrameNode(2, 0.0, 4.0, SupportType.Free),
            FrameNode(3, 6.0, 4.0, SupportType.Free),
            FrameNode(4, 6.0, 0.0, SupportType.Fixed)
        )
        val colSection = ConcreteSectionProps(300.0, 300.0, 25.0, 400.0, 50.0)
        val beamSection = ConcreteSectionProps(300.0, 500.0, 25.0, 400.0, 50.0)
        val members = listOf(
            FrameMember(1, 1, 2, FrameMaterialType.Concrete, FrameMemberType.Column, colSection, name = "LeftCol"),
            FrameMember(2, 2, 3, FrameMaterialType.Concrete, FrameMemberType.Beam, beamSection, name = "Beam"),
            FrameMember(3, 4, 3, FrameMaterialType.Concrete, FrameMemberType.Column, colSection, name = "RightCol")
        )
        val memberLoads = listOf(
            MemberLoad(memberId = 2, loadType = MemberLoadType.UDL, value = 12.0, loadCase = "DL"),
            MemberLoad(memberId = 2, loadType = MemberLoadType.UDL, value = 8.0, loadCase = "LL")
        )
        val nodalLoads = listOf(NodalLoad(nodeId = 2, fx = 6.0, loadCase = "WL"))
        val settings = ecp()

        val result = FrameAnalysisEngine.solveFrame(nodes, members, nodalLoads, memberLoads, settings)

        assertTrue(result.errorMessage ?: "", result.isSolved)
        val listed = settings.loadCombinations.map { it.name }
        val solved = result.combinationSolves.map { it.combination }

        val listedNotSolved = FrameLoadCases.listedNotSolved(listed, solved)
        assertTrue("listed but not solved: $listedNotSolved", listedNotSolved.isEmpty())
        val solvedNotListed = FrameLoadCases.solvedNotListed(listed, solved)
        assertTrue("solved but not listed: $solvedNotListed", solvedNotListed.isEmpty())
        assertEquals("the run keeps the settings' order", listed, solved)
    }

    @Test
    fun `the rows the card shows agree with the run it is drawn over`() {
        val nodes = listOf(
            FrameNode(1, 0.0, 0.0, SupportType.Pin),
            FrameNode(2, 6.0, 0.0, SupportType.Pin)
        )
        val members = listOf(
            FrameMember(
                1, 1, 2, FrameMaterialType.Concrete, FrameMemberType.Beam,
                ConcreteSectionProps(300.0, 500.0, 25.0, 400.0, 50.0)
            )
        )
        val memberLoads = listOf(
            MemberLoad(memberId = 1, loadType = MemberLoadType.UDL, value = 20.0, loadCase = "DL"),
            MemberLoad(memberId = 1, loadType = MemberLoadType.UDL, value = 10.0, loadCase = "LL")
        )
        val settings = sbc()

        val result = FrameAnalysisEngine.solveFrame(nodes, members, emptyList(), memberLoads, settings)

        assertTrue(result.errorMessage ?: "", result.isSolved)
        val cases = FrameLoadCases.caseRows(memberLoads, emptyList(), settings)
        val rows = FrameLoadCases.combinationRows(settings, result, cases.map { it.loadCase })

        // The special-check combination is listed and solved, so its only note is the one that says the check is not
        // performed - never a note about a missing result.
        val special = rows.single { it.notes.any { note -> note.contains("special check") } }
        assertTrue(special.solvedInThisRun)
        assertEquals(1, special.notes.size)
        assertTrue(rows.all { it.solvedInThisRun })
    }
}
