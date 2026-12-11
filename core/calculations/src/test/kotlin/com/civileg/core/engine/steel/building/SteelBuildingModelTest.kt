package com.civileg.core.engine.steel.building

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * Pins the grid and levels of the reference building as the sixteen sheets state them,
 * and pins that every value a sheet draws comes out of the model rather than a literal
 * at the drawing site.
 *
 * The last test prints the model as a sheet would read it, which is the only view of the
 * model there is until the +0.00 plan is drawn from it.
 */
class SteelBuildingModelTest {

    private val model = SteelBuildingModel.referenceBuilding()

    @Test
    fun `long direction is five bays of 6600 from A to F`() {
        assertEquals(listOf("A", "B", "C", "D", "E", "F"), model.longDirection.labels)
        assertEquals(List(5) { 6600.0 }, model.longDirection.spacingsMm)
        assertEquals(
            listOf(0.0, 6600.0, 13200.0, 19800.0, 26400.0, 33000.0),
            model.longAxes.map { it.positionMm }
        )
        assertEquals(33000.0, model.overallLengthMm, 1e-9)
    }

    @Test
    fun `short direction is 6600 6000 6000 6000 6350 from 1 to 6`() {
        assertEquals(listOf("1", "2", "3", "4", "5", "6"), model.shortDirection.labels)
        assertEquals(listOf(6600.0, 6000.0, 6000.0, 6000.0, 6350.0), model.shortDirection.spacingsMm)
        assertEquals(
            listOf(0.0, 6600.0, 12600.0, 18600.0, 24600.0, 30950.0),
            model.shortAxes.map { it.positionMm }
        )
        assertEquals(30950.0, model.overallWidthMm, 1e-9)
    }

    @Test
    fun `six by six gives thirty-six column lines with unique marks`() {
        assertEquals(36, model.columnLines.size)
        assertEquals(36, model.columnLines.map { it.id }.toSet().size)
        assertEquals("A1", model.columnLines.first().id)
        assertEquals("F6", model.columnLines.last().id)
        val f6 = model.columnLine("F6")
        assertEquals(33000.0, f6.xMm, 1e-9)
        assertEquals(30950.0, f6.yMm, 1e-9)
        val d4 = model.columnLine("D4")
        assertEquals(19800.0, d4.xMm, 1e-9)
        assertEquals(18600.0, d4.yMm, 1e-9)
        assertEquals(6, model.columnLines.count { it.longAxis == "C" })
        assertEquals(6, model.columnLines.count { it.shortAxis == "4" })
    }

    @Test
    fun `a spacing between non-adjacent axes is the sum of the entered spacings`() {
        assertEquals(13200.0, model.longDirection.spacingMm("A", "C"), 1e-9)
        assertEquals(33000.0, model.longDirection.spacingMm("F", "A"), 1e-9)
        assertEquals(19800.0, model.longDirection.spacingMm("D", "A"), 1e-9)
        assertEquals(24350.0, model.shortDirection.spacingMm("2", "6"), 1e-9)
        assertEquals(6350.0, model.shortDirection.spacingMm("5", "6"), 1e-9)
    }

    @Test
    fun `levels run from the base at -5150 to +24900 in six steps of 4150`() {
        assertEquals(
            listOf(-5150.0, 0.0, 4150.0, 8300.0, 12450.0, 16600.0, 20750.0, 24900.0),
            model.levelsMm
        )
        assertEquals(-5150.0, model.foundationBaseMm, 1e-9)
        assertEquals(24900.0, model.topLevelMm, 1e-9)
        assertEquals(
            listOf("+0.00", "+4.150", "+8.300", "+12.450", "+16.600", "+20.750", "+24.900"),
            model.levels.drop(1).map { it.tag }
        )
        assertEquals("-5.150", model.levels.first().tag)
        assertEquals(8300.0, model.level("+8.300").elevationMm, 1e-9)
        assertEquals(6, model.levelsMm.zipWithNext().count { (a, b) -> b - a == 4150.0 })
    }

    @Test
    fun `plan bounds are the overall dimensions the chains add up to`() {
        val bounds = model.planBoundsMm
        assertEquals(0.0, bounds.minXMm, 1e-9)
        assertEquals(0.0, bounds.minYMm, 1e-9)
        assertEquals(33000.0, bounds.widthMm, 1e-9)
        assertEquals(30950.0, bounds.heightMm, 1e-9)
    }

    @Test
    fun `an axis chain with the wrong number of spacings is refused`() {
        try {
            AxisChain(labels = listOf("A", "B", "C"), spacingsMm = listOf(6600.0))
            fail("expected the chain to be refused")
        } catch (expected: IllegalArgumentException) {
            assertTrue(expected.message!!.contains("spacings"))
        }
    }

    @Test
    fun `a repeated axis label is refused`() {
        try {
            AxisChain(labels = listOf("A", "A", "B"), spacingsMm = listOf(6600.0, 6600.0))
            fail("expected the chain to be refused")
        } catch (expected: IllegalArgumentException) {
            assertTrue(expected.message!!.contains("repeat"))
        }
    }

    @Test
    fun `a zero or negative spacing is refused`() {
        try {
            AxisChain(labels = listOf("A", "B"), spacingsMm = listOf(0.0))
            fail("expected the chain to be refused")
        } catch (expected: IllegalArgumentException) {
            assertTrue(expected.message!!.contains("positive"))
        }
    }

    @Test
    fun `levels out of order or without the ground floor are refused`() {
        try {
            SteelBuildingModel(
                model.longDirection,
                model.shortDirection,
                listOf(0.0, 4150.0, 4150.0)
            )
            fail("expected the model to be refused")
        } catch (expected: IllegalArgumentException) {
            assertTrue(expected.message!!.contains("ascending"))
        }
        try {
            SteelBuildingModel(model.longDirection, model.shortDirection, listOf(-5150.0, 4150.0))
            fail("expected the model to be refused")
        } catch (expected: IllegalArgumentException) {
            assertTrue(expected.message!!.contains("+0.00"))
        }
    }

    @Test
    fun `asking for an axis or a level the model does not hold is refused`() {
        try {
            model.columnLine("G1")
            fail("expected the lookup to be refused")
        } catch (expected: IllegalArgumentException) {
            assertNotNull(expected.message)
        }
        try {
            model.level("+30.000")
            fail("expected the lookup to be refused")
        } catch (expected: IllegalArgumentException) {
            assertNotNull(expected.message)
        }
    }

    @Test
    fun `print the model as a sheet reads it`() {
        println(modelReadOut(model))
    }

    private fun modelReadOut(m: SteelBuildingModel): String {
        val out = StringBuilder()
        out.appendLine()
        out.appendLine("STEEL BUILDING MODEL - reference building, sixteen sheets of 7 Dec 2026")
        out.appendLine("Units mm. Elevations from +0.00. Nothing here is a design result.")
        out.appendLine()
        out.appendLine("LONG DIRECTION (X)   axes ${m.longDirection.labels.joinToString(" ")}")
        out.appendLine("  spacings  " + m.longDirection.spacingsMm.joinToString("  ") { fmt(it) })
        out.appendLine("  positions " + m.longAxes.joinToString("  ") { "${it.label}@${fmt(it.positionMm)}" })
        out.appendLine("  overall   ${fmt(m.overallLengthMm)}")
        out.appendLine()
        out.appendLine("SHORT DIRECTION (Y)  axes ${m.shortDirection.labels.joinToString(" ")}")
        out.appendLine("  spacings  " + m.shortDirection.spacingsMm.joinToString("  ") { fmt(it) })
        out.appendLine("  positions " + m.shortAxes.joinToString("  ") { "${it.label}@${fmt(it.positionMm)}" })
        out.appendLine("  overall   ${fmt(m.overallWidthMm)}")
        out.appendLine()
        out.appendLine("LEVELS  (base ${m.levels.first().tag}, top ${m.levels.last().tag})")
        m.levels.forEach { level ->
            out.appendLine("  ${level.tag}   ${fmt(level.elevationMm)}")
        }
        out.appendLine()
        out.appendLine("COLUMN LINES  ${m.columnLines.size}")
        m.shortAxes.reversed().forEach { row ->
            val cells = m.longAxes.joinToString(" ") { col ->
                m.columnLines.first { it.longAxis == col.label && it.shortAxis == row.label }.id.padEnd(4)
            }
            out.appendLine("  ${row.label.padEnd(2)} $cells")
        }
        out.appendLine("      " + m.longAxes.joinToString(" ") { it.label.padEnd(4) })
        return out.toString()
    }

    private fun fmt(mm: Double): String {
        val rounded = Math.round(mm).toLong()
        return if (rounded == mm.toLong()) rounded.toString() else mm.toString()
    }
}
