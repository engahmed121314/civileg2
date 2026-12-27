// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.plan2d

import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The drawing description the page and the sheet share: axis names on both axes, one dimension per bay,
 * one legend row per placed type, a label per element, and nothing invented when the design gave no size.
 */
class PlanDrawingTest {

    private val col = ColumnTypeDef("CT1", "COL 300x600", 300.0, 600.0, 1200.0, 30.0, 400.0, DesignCode.ECP)
    private val ftg = FootingTypeDef("FT1", "FTG 2200", 800.0, 600.0, 150.0, 300.0, 600.0, 25.0, 400.0, DesignCode.ECP)
    private val base = PlanState(
        grid = GridSpec(listOf(5000.0, 4000.0), listOf(3000.0)),
        columnTypes = listOf(col),
        footingTypes = listOf(ftg)
    )
    private val colSizes = mapOf("CT1" to (300.0 to 600.0))
    private val ftgSizes = mapOf("FT1" to (2200.0 to 2200.0))

    private val placed = base
        .place(PlanElementKind.COLUMN, "CT1", 0, 0)
        .place(PlanElementKind.COLUMN, "CT1", 2, 1)
        .place(PlanElementKind.FOOTING, "FT1", 0, 0)

    private fun drawing(state: PlanState = placed, unconfirmed: Set<String> = emptySet()) =
        PlanDrawing.of(state, colSizes, ftgSizes, unconfirmed)

    @Test
    fun `axis names run A to Z then AA`() {
        assertEquals("A", PlanDrawing.axisLabel(0))
        assertEquals("Z", PlanDrawing.axisLabel(25))
        assertEquals("AA", PlanDrawing.axisLabel(26))
        assertEquals("AB", PlanDrawing.axisLabel(27))
    }

    @Test
    fun `one dimension per bay, in the spans the user entered`() {
        val d = drawing()
        assertEquals(listOf("5.00", "4.00"), d.xSpans.map { it.text })
        assertEquals(listOf(5000.0, 4000.0), d.xSpans.map { it.lengthMm })
        assertEquals(listOf("3.00"), d.ySpans.map { it.text })
        assertEquals(9000.0, d.xOverallMm, 0.001)
        assertEquals(3000.0, d.yOverallMm, 0.001)
    }

    @Test
    fun `axis names on both axes, one per line`() {
        val d = drawing()
        assertEquals(listOf("A", "B", "C"), d.xLabels)
        assertEquals(listOf("1", "2"), d.yLabels)
    }

    @Test
    fun `an element carries its mark, type and designed size`() {
        val d = drawing()
        val c1 = d.elements.first { it.mark == "C1" }
        assertEquals("C1 COL 300x600 300x600", c1.label)
        assertEquals(PlanElementKind.COLUMN, c1.kind)
        assertEquals(300.0 to 600.0, c1.sizeMm)
        assertTrue(c1.confirmed)
    }

    @Test
    fun `an element knows its node`() {
        val c2 = drawing().elements.first { it.mark == "C2" }
        assertEquals(2, c2.gridI)
        assertEquals(1, c2.gridJ)
    }

    @Test
    fun `the page puts the mark alone on an element`() {
        val d = drawing()
        assertEquals("C1", d.elements.first { it.mark == "C1" }.pageLabel)
        assertEquals("the sheet still carries type and size", "C1 COL 300x600 300x600", d.elements.first { it.mark == "C1" }.label)
        val failed = PlanDrawing.of(placed, emptyMap(), emptyMap()).elements.first { it.mark == "C1" }
        assertEquals("C1", failed.pageLabel)
    }

    @Test
    fun `no designed size means a failed label, never a guessed size`() {
        val d = PlanDrawing.of(placed, emptyMap(), emptyMap())
        val c1 = d.elements.first { it.mark == "C1" }
        assertNull(c1.sizeMm)
        assertEquals("C1 DESIGN FAILED", c1.label)
        assertTrue(!c1.confirmed)
        assertTrue("a failed element is not listed as unconfirmed", d.unconfirmedMarks.isEmpty())
    }

    @Test
    fun `an unconfirmed design is starred and named`() {
        val d = drawing(unconfirmed = setOf("C2"))
        val c2 = d.elements.first { it.mark == "C2" }
        assertTrue("label carries the star", c2.label.endsWith("*"))
        assertEquals(listOf("C2"), d.unconfirmedMarks)
    }

    @Test
    fun `the legend lists only placed types, with their marks and count`() {
        val d = drawing()
        assertEquals(2, d.legend.size)
        val footing = d.legend.first { it.kind == PlanElementKind.FOOTING }
        assertEquals("FTG 2200", footing.typeName)
        assertEquals(listOf("F1"), footing.marks)
        assertEquals("2200x2200", footing.sizeText)
        assertEquals(1, footing.count)
        val column = d.legend.first { it.kind == PlanElementKind.COLUMN }
        assertEquals(listOf("C1", "C2"), column.marks)
        assertEquals(2, column.count)
    }

    @Test
    fun `a column with no footing is named`() {
        assertEquals(listOf("C2"), drawing().columnsWithoutFooting)
        assertEquals(emptyList<String>(), drawing(placed.distributeFootings("FT1")).columnsWithoutFooting)
    }

    @Test
    fun `extents cover the grid overhang and any element larger than the grid`() {
        val d = drawing()
        assertEquals(-PlanDrawing.GRID_OVERHANG_MM, d.minXMm, 0.001)
        assertEquals(9000.0 + PlanDrawing.GRID_OVERHANG_MM, d.maxXMm, 0.001)
        // A footing wider than twice the overhang reaches further out than the grid line ends do.
        val withBigFooting = PlanDrawing.of(placed, colSizes, mapOf("FT1" to (6000.0 to 6000.0)))
        assertEquals(-3000.0, withBigFooting.minXMm, 0.001)
        assertEquals(-3000.0, withBigFooting.minYMm, 0.001)
    }

    @Test
    fun `a seven by seven layout measures what the page has to read`() {
        val seven = PlanState(
            grid = GridSpec(List(6) { 5000.0 }, List(6) { 5000.0 }),
            columnTypes = listOf(col),
            footingTypes = listOf(ftg)
        ).fillColumns("CT1").distributeFootings("FT1")
        val d = PlanDrawing.of(seven, colSizes, ftgSizes)

        assertEquals(7, d.xLabels.size)
        assertEquals(7, d.yLabels.size)
        assertEquals(6, d.xSpans.size)
        assertEquals(6, d.ySpans.size)
        assertEquals(49, d.elements.count { it.kind == PlanElementKind.COLUMN })
        assertEquals(49, d.elements.count { it.kind == PlanElementKind.FOOTING })
        assertTrue(d.columnsWithoutFooting.isEmpty())
        assertEquals(30000.0, d.xOverallMm, 0.001)

        // A phone-width canvas at the worst density, 412 px wide and 420 px tall, with 76 px kept clear on
        // each side for the four label and dimension bands the drawing puts outside the plan. A real phone
        // draws it at about 2.6x these pixels, which is the case the simulator render shows.
        val fit = PlanDrawing.fitScale(d, 412f, 420f, 76f)
        val bayPx = 5000.0 * fit
        val columnPx = 300.0 * fit
        // These are the numbers the drawing rules are read from, not opinions: the whole 7x7 fits the box,
        // and even at this density a bay carries its number and its marks.
        assertTrue("fit scale must be positive", fit > 0f)
        assertTrue("the drawing fits the box width", d.widthMm.toFloat() * fit <= 412f)
        assertTrue("the drawing fits the box height", d.heightMm.toFloat() * fit <= 420f)
        assertTrue("a column at fit is a few pixels: $columnPx", columnPx < 6.0)

        // 8 sp of text, the size the drawing uses for dimensions and marks.
        val textPx = 8f
        assertTrue("a bay at fit still carries its dimension number: $bayPx",
            PlanDrawing.dimensionLabelsFit(d, bayPx.toFloat(), textPx))
        assertTrue("a bay at fit carries the element marks: $bayPx",
            PlanDrawing.elementLabelsFit(d, bayPx.toFloat(), textPx))
        // The sheet's own label (mark, type and size) is wider than a bay at that size, which is why the
        // page puts the mark alone on an element and leaves type and size to the legend.
        val sheetLabel = PlanDrawing.textWidthPx(d.elements.first().label, textPx)
        assertTrue("the sheet label is wider than a bay at fit: $sheetLabel > $bayPx", sheetLabel > bayPx)
    }

    @Test
    fun `a column designed away from the section he typed prints both sizes`() {
        // He types 300x600; the design returns 400x800. The board draws the designed rectangle, so the row prints the
        // designed size and the typed one beside it: one number never stands in for the other in silence.
        val state = PlanState(
            grid = GridSpec(listOf(5000.0), listOf(4000.0)),
            columnTypes = listOf(
                ColumnTypeDef("CT1", "CT1", 300.0, 600.0, 1200.0, 30.0, 400.0, com.civileg.app.domain.entities.DesignCode.ECP)
            ),
            elements = listOf(PlacedElement(1, PlanElementKind.COLUMN, "CT1", 0, 0))
        )

        val row = PlanDrawing.of(state, mapOf("CT1" to (400.0 to 800.0)), emptyMap()).legend.single()

        assertEquals("400x800", row.sizeText)
        assertEquals("300x600", row.typedText)
    }

    @Test
    fun `a column designed at the section he typed prints one size`() {
        val state = PlanState(
            grid = GridSpec(listOf(5000.0), listOf(4000.0)),
            columnTypes = listOf(
                ColumnTypeDef("CT1", "CT1", 300.0, 600.0, 1200.0, 30.0, 400.0, com.civileg.app.domain.entities.DesignCode.ECP)
            ),
            elements = listOf(PlacedElement(1, PlanElementKind.COLUMN, "CT1", 0, 0))
        )

        val row = PlanDrawing.of(state, mapOf("CT1" to (300.0 to 600.0)), emptyMap()).legend.single()

        assertEquals("300x600", row.sizeText)
        assertEquals("the same size is not printed twice", null, row.typedText)
    }
}
