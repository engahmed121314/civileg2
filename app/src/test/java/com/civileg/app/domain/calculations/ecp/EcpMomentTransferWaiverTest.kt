package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.PanelType
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ECP 203-2025 6-2-5-7-2, hand-checked against the clause text (interior: both of live load <= 4 kN/m2 and adjacent
 * spans within 20%; edge: either of an edge beam >= 3 t deep or a cantilever >= span/4; nothing printed for corner).
 */
class EcpMomentTransferWaiverTest {
    private fun w(p: PanelType, live: Double = 3.0, diff: Double? = null, beam: Double? = null, cant: Double? = null, t: Double = 250.0, span: Double = 6000.0) =
        EcpMomentTransferWaiver.evaluate(p, live, diff, beam, cant, t, span)

    @Test
    fun `interior row - both conditions at their limits waive`() {
        // 4.0 <= 4 and 20 <= 20: neither is "above", so both hold.
        assertTrue(w(PanelType.INTERIOR, live = 4.0, diff = 20.0).applies)
    }

    @Test
    fun `interior row - either condition failing means no waiver`() {
        // Live 4.01 is above 4 although the spans are equal (0%).
        assertFalse(w(PanelType.INTERIOR, live = 4.01, diff = 0.0).applies)
        // Spans 7500 and 6000: (7500 - 6000) / 6000 = 25% is above 20%, with live 3 within 4.
        assertFalse(w(PanelType.INTERIOR, live = 3.0, diff = 25.0).applies)
    }

    @Test
    fun `interior row - an adjacent span that is not entered cannot satisfy the condition`() {
        val r = w(PanelType.INTERIOR, live = 3.0, diff = null)
        assertFalse(r.applies)
        assertTrue(r.basis.contains("adjacent spans are not entered"))
        assertTrue(r.basis.contains("live load 3 kN/m2 is within 4"))
    }

    @Test
    fun `edge row - the edge beam at exactly three slab thicknesses waives, one mm less does not`() {
        // 3 x 250 = 750 mm.
        assertTrue(w(PanelType.EDGE, beam = 750.0).applies)
        assertFalse(w(PanelType.EDGE, beam = 749.0).applies)
    }

    @Test
    fun `edge row - the cantilever at exactly a quarter of the span waives, one mm less does not`() {
        // 6000 / 4 = 1500 mm.
        assertTrue(w(PanelType.EDGE, cant = 1500.0).applies)
        assertFalse(w(PanelType.EDGE, cant = 1499.0).applies)
    }

    @Test
    fun `edge row - either alone is enough, neither entered is no waiver`() {
        assertTrue(w(PanelType.EDGE, beam = 100.0, cant = 1500.0).applies)
        assertTrue(w(PanelType.EDGE, beam = 750.0, cant = 0.0).applies)
        assertFalse(w(PanelType.EDGE).applies)
    }

    // ── The row the page and the report print ──────────────────────
    // The row must name every condition, the ones the page can supply with their values and the ones it cannot
    // with the fact that it has no such input, plus the beta that follows. A row that said only "waiver not taken"
    // would leave the reader unable to tell a failed condition from a missing input.

    @Test
    fun `the interior row names the value it checked and the input the page lacks`() {
        val row = EcpMomentTransferWaiver.statement(w(PanelType.INTERIOR, live = 3.0, diff = null), 1.15)
        assertTrue(row, row.startsWith("waiver not taken under ECP 203-2025 6-2-5-7-2"))
        assertTrue(row, row.contains("live load 3 kN/m2 is within 4"))
        assertTrue(row, row.contains("adjacent spans are not entered on this page"))
        assertTrue(row, row.contains("beta = 1.15 from Eq 6-25 is used"))
    }

    @Test
    fun `the edge row names both inputs the page does not collect`() {
        val row = EcpMomentTransferWaiver.statement(w(PanelType.EDGE), 1.30)
        assertTrue(row, row.contains("no edge beam depth is entered on this page"))
        assertTrue(row, row.contains("no cantilever slab beyond the column is entered on this page"))
        assertTrue(row, row.contains("beta = 1.30 from Eq 6-25 is used"))
    }

    @Test
    fun `the corner row says the clause prints no waiver for it`() {
        val row = EcpMomentTransferWaiver.statement(w(PanelType.CORNER), 1.50)
        assertTrue(row, row.contains("prints no waiver for it"))
        assertTrue(row, row.contains("beta = 1.50"))
    }

    @Test
    fun `the row follows the evaluation instead of always saying not taken`() {
        // Constructed directly: if the evaluation ever starts taking the waiver, the row must say so. Today every
        // page-supplied case has a null input, so evaluate() never returns true.
        val taken = EcpMomentTransferWaiver.Result(true, "interior column, both conditions met", "عمود داخلي، تحقق الشرطان")
        assertTrue(EcpMomentTransferWaiver.statement(taken, 1.15).startsWith("waiver taken under"))
        assertTrue(EcpMomentTransferWaiver.statement(w(PanelType.INTERIOR, live = 3.0, diff = null), 1.15)
            .startsWith("waiver not taken under"))
    }

    @Test
    fun `the arabic row carries the same three facts`() {
        val row = EcpMomentTransferWaiver.statementAr(w(PanelType.INTERIOR, live = 3.0, diff = null), 1.15)
        assertTrue(row, row.startsWith("لا يُؤخذ بالاستغناء عن البند ECP 203-2025 6-2-5-7-2"))
        assertTrue(row, row.contains("البحور المجاورة غير مُدخلة في هذه الصفحة"))
        assertTrue(row, row.contains("β = 1.15"))
    }

    @Test
    fun `corner row - nothing is printed, so every condition met still gives no waiver`() {
        val r = w(PanelType.CORNER, live = 1.0, diff = 0.0, beam = 5000.0, cant = 5000.0)
        assertFalse(r.applies)
        assertTrue(r.basis.contains("prints no waiver"))
    }
}
