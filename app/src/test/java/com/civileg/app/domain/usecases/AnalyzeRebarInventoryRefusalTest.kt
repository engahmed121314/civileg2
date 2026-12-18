package com.civileg.app.domain.usecases

import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.RebarGrade
import com.civileg.app.domain.entities.RebarInventory
import com.civileg.app.domain.entities.RebarStock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * An inventory with no stock lines is refused, not answered with a constructed bar.
 *
 * The analyzer used to fall back to a RebarStock(Ø16, 12 m, quantity 0, GRADE_420) and return a full result - bars,
 * weight, a cutting plan and a cost from a price nobody entered - for a user who HAD entered an inventory. Both
 * halves are pinned here: the refusal is the intended one and not a failure on some other input, and a real stock
 * still produces a populated result.
 */
class AnalyzeRebarInventoryRefusalTest {

    private val analyzer = AnalyzeRebarInventory()

    private fun inventory(bars: List<RebarStock>) = RebarInventory(projectId = 1, availableBars = bars)

    private val oneStock = RebarStock(
        diameter = 16.0, availableLength = 12.0, availableQuantity = 40,
        grade = RebarGrade.GRADE_420, costPerTon = 15000.0
    )

    @Test
    fun `an inventory with no stock lines is refused by name`() {
        val empty = inventory(emptyList())
        assertFalse("the predicate must agree with the refusal", analyzer.canAnalyse(empty))
        val thrown = try {
            analyzer.analyze(
                requiredArea = 1200.0, requiredLength = 60.0, inventory = empty,
                designCode = DesignCode.ECP, elementLength = 6.0
            )
            null
        } catch (e: IllegalArgumentException) {
            e
        }
        // The intended refusal, not an InputGuard failure on one of the other arguments: the message names the stock.
        assertTrue("it must throw the stock refusal, not something else", thrown != null)
        assertTrue(
            "and say what is missing: ${thrown?.message}",
            thrown!!.message!!.contains("No rebar stock has been entered")
        )
    }

    @Test
    fun `a real stock still produces a populated result`() {
        val real = inventory(listOf(oneStock))
        assertTrue("the predicate must agree with the analysis", analyzer.canAnalyse(real))
        val result = analyzer.analyze(
            requiredArea = 1200.0, requiredLength = 60.0, inventory = real,
            designCode = DesignCode.ECP, elementLength = 6.0
        )
        assertTrue("bars are required for a real demand", result.requiredBars > 0)
        assertTrue("and a weight follows", result.totalWeight > 0.0)
        assertEquals("the stock has 40 bars, so nothing extra is needed for 60 m of 6 m elements", 0, result.additionalBarsNeeded)
    }
}
