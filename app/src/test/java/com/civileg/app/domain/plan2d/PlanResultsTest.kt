package com.civileg.app.domain.plan2d

import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What the results tab states about a placed element, and where each number comes from.
 *
 * The failures this guards: a verdict or a utilization the design did not produce; a zero printed where the page measured
 * nothing; an element borrowing the design of another element of the same type; and bars shown under an element whose
 * page has not designed it.
 */
class PlanResultsTest {

    private fun plan(): PlanState = PlanState(
        grid = GridSpec(listOf(5000.0, 5000.0), listOf(4000.0, 4000.0)),
        storeys = listOf(Storey(1, 3000.0, 600.0)),
        columnTypes = listOf(ColumnTypeDef("CT1", "CT1", 300.0, 600.0, 1200.0, 30.0, 400.0, DesignCode.ECP))
    )

    private fun rows(vararg marks: String): List<ResultRowInput> =
        marks.map { ResultRowInput(it, PlanElementKind.COLUMN, "CT1") }

    @Test
    fun `a saved passing design reads as safe, with the utilization and code it measured`() {
        val s = plan().place(PlanElementKind.COLUMN, "CT1", 0, 0).linkDesign(1, 77L)
        val results = s.results(rows("C1"), emptyList(), mapOf(77L to DesignFacts(true, 0.83, true, "ECP 203")))

        val r = results.single()
        assertEquals(ResultVerdict.SAFE, r.verdict)
        assertEquals(0.83, r.utilization!!, 0.0)
        assertEquals("ECP 203", r.code)
        assertEquals(77L, r.designId)
        assertTrue(r.hasDesign)
    }

    @Test
    fun `a saved failing design reads as not safe and keeps its own numbers`() {
        val s = plan().place(PlanElementKind.COLUMN, "CT1", 0, 0).linkDesign(1, 78L)
        val r = s.results(rows("C1"), emptyList(), mapOf(78L to DesignFacts(false, 1.42, true, "SBC 304"))).single()

        assertEquals(ResultVerdict.NOT_SAFE, r.verdict)
        assertEquals(1.42, r.utilization!!, 0.0)
    }

    @Test
    fun `a design that measured no utilization claims none, rather than printing zero`() {
        val s = plan().place(PlanElementKind.COLUMN, "CT1", 0, 0).linkDesign(1, 79L)
        val r = s.results(rows("C1"), emptyList(), mapOf(79L to DesignFacts(true, null, false, "ACI 318"))).single()

        assertEquals(ResultVerdict.NOT_MEASURED, r.verdict)
        assertNull(r.utilization)
        assertEquals(RatioState.NOT_MEASURED, r.ratioState)
        assertEquals("ACI 318", r.code)
    }

    @Test
    fun `a legacy row keeps its number and says its provenance was not recorded`() {
        val s = plan().place(PlanElementKind.COLUMN, "CT1", 0, 0).linkDesign(1, 80L)
        // A row written before the record existed: neither measured nor a known stand-in, and its ratio may be a stand-in
        // the engine never measured. It is printed as unrecorded, never as measured.
        val r = s.results(rows("C1"), emptyList(), mapOf(80L to DesignFacts(true, 0.0, null, "ECP 203"))).single()

        assertEquals(RatioState.NOT_RECORDED, r.ratioState)
        assertEquals(0.0, r.utilization!!, 0.0)
        assertEquals(ResultVerdict.SAFE, r.verdict)
    }

    @Test
    fun `a page that can save reports the element as his to design, and one that cannot says so`() {
        val s = PlanState(
            grid = GridSpec(listOf(5000.0, 5000.0), listOf(4000.0, 4000.0)),
            storeys = listOf(Storey(1, 3000.0, 600.0)),
            raftTypes = listOf(RaftTypeDef("RT1", "RT1", 12000.0, 9000.0, 600.0, 150.0, 25.0, 360.0, DesignCode.ECP)),
            hordiTypes = listOf(HordiTypeDef("HT1", "HT1", 4000.0, 150.0, 500.0, 250.0, 50.0, 10.0, 40.0, 30.0, 400.0, DesignCode.ECP))
        ).place(PlanElementKind.RAFT, "RT1", 0, 0).place(PlanElementKind.HORDI, "HT1", 0, 0)

        val results = s.results(
            listOf(
                ResultRowInput("R1", PlanElementKind.RAFT, "RT1"),
                ResultRowInput("H1", PlanElementKind.HORDI, "HT1")
            ),
            emptyList(), emptyMap()
        )
        // The raft page saves a design, so a raft with none is the engineer's to design: the row is his to fix.
        assertEquals(ResultVerdict.NOT_LINKED, results.first { it.mark == "R1" }.verdict)
        // The hordi page still cannot save one, so its row is a gap in the app and says so instead of blaming him.
        assertEquals(ResultVerdict.NOT_SAVEABLE, results.first { it.mark == "H1" }.verdict)
        // The two rows differ by the flag and nothing else, so pin the flag rather than the words it happens to produce.
        assertTrue(PlanElementKind.RAFT.pageCanSaveDesign())
        assertFalse(PlanElementKind.HORDI.pageCanSaveDesign())
        // And the kinds whose pages do save keep the state that is his to fix.
        assertTrue(PlanElementKind.COLUMN.pageCanSaveDesign())
        assertTrue(PlanElementKind.BEAM_X.pageCanSaveDesign())
    }

    @Test
    fun `an element with no saved design is not linked, and shows no bars`() {
        val s = plan().place(PlanElementKind.COLUMN, "CT1", 0, 0)
        val bars = listOf(BarInput("C1", 16, 8, 3200.0, 40.0))
        val r = s.results(rows("C1"), bars, emptyMap()).single()

        assertEquals(ResultVerdict.NOT_LINKED, r.verdict)
        assertNull(r.utilization)
        assertNull(r.code)
        assertNull(r.designId)
        assertFalse(r.hasReinforcement)
        // A design row for the element that the map does not carry is also not linked, not borrowed from elsewhere.
        val remembered = s.linkDesign(1, 500L)
        assertEquals(ResultVerdict.NOT_LINKED, remembered.results(rows("C1"), bars, mapOf(77L to DesignFacts(true, 0.5, true, "ECP"))).single().verdict)
    }

    @Test
    fun `bars are grouped by diameter for their own element only`() {
        val s = plan()
            .place(PlanElementKind.COLUMN, "CT1", 0, 0)
            .place(PlanElementKind.COLUMN, "CT1", 0, 1)
            .linkDesign(1, 10L)
            .linkDesign(2, 11L)
        val bars = listOf(
            BarInput("C1", 16, 8, 3200.0, 40.0),
            BarInput("C1", 16, 4, 3200.0, 20.0),
            BarInput("C1", 10, 20, 1200.0, 15.0),
            BarInput("C2", 20, 6, 4000.0, 60.0)
        )
        val designs = mapOf(10L to DesignFacts(true, 0.7, true, "ECP"), 11L to DesignFacts(true, 0.9, true, "ECP"))
        val results = s.results(rows("C1", "C2"), bars, designs)

        val c1 = results.first { it.mark == "C1" }
        assertEquals(listOf(10, 16), c1.reinforcement.map { it.diameterMm })
        val dia16 = c1.reinforcement.first { it.diameterMm == 16 }
        assertEquals(12, dia16.barCount)
        // Two entries of 4 bars and 8 bars, each 3.2 m: 12 bars x 3.2 m = 38.4 m.
        assertEquals(38.4, dia16.lengthM, 1e-9)
        assertEquals(60.0, dia16.weightKg, 1e-9)

        val c2 = results.first { it.mark == "C2" }
        assertEquals(listOf(20), c2.reinforcement.map { it.diameterMm })
        assertEquals(6, c2.reinforcement.single().barCount)
    }

    @Test
    fun `the result names the element's own design, not its type's`() {
        val s = plan()
            .place(PlanElementKind.COLUMN, "CT1", 0, 0)
            .place(PlanElementKind.COLUMN, "CT1", 0, 1)
            .linkDesign(1, 10L)
            .linkDesign(2, 11L)
        val designs = mapOf(10L to DesignFacts(true, 0.7, true, "ECP"), 11L to DesignFacts(false, 1.1, true, "SBC"))
        val results = s.results(rows("C1", "C2"), emptyList(), designs)

        assertEquals(10L, results[0].designId)
        assertEquals(0.7, results[0].utilization!!, 0.0)
        assertEquals(11L, results[1].designId)
        assertEquals(1.1, results[1].utilization!!, 0.0)
        assertEquals(ResultVerdict.NOT_SAFE, results[1].verdict)
    }
}
