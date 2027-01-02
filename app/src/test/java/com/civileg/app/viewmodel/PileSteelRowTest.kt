package com.civileg.app.viewmodel

import com.civileg.app.domain.PileInput
import com.civileg.app.domain.PileType
import com.civileg.app.domain.calculations.ecp.ECPPileFoundation
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The two rows on the pile sheet that used to print numbers the engine did not compute.
 *
 * The settlement row is pinned by [PileSettlementRowTest]. This pins the other one: "Pile longitudinal steel
 * 0.00 / 0.00 PASS" - a pass formed from nothing, on a row whose cells held no measurement. A row with no computed
 * value cannot carry a verdict, so it carries none: informational prints INFO and stays out of the PASS/FAIL tally.
 *
 * The fixture is the page-artifact case's own: D1000, four piles, 2x2, axial 300 kN, DRIVEN.
 */
class PileSteelRowTest {

    private val result = ECPPileFoundation().designPile(
        PileInput(
            pileDiameter = 1000.0,
            numberOfPiles = 4,
            pileGroupPattern = "2x2",
            spacing = 3.0,
            axialLoad = 300.0,
            pileType = PileType.DRIVEN
        )
    )
    private val rows = pileSafetyChecks(result)

    @Test
    fun theSteelRowCarriesNoVerdict() {
        val steel = rows.single { it.name == "Pile longitudinal steel" }
        assertTrue(
            "a row with no computed value must not print PASS or FAIL",
            steel.informational
        )
    }

    @Test
    fun theSteelRowPrintsNoNumberItDidNotCompute() {
        val steel = rows.single { it.name == "Pile longitudinal steel" }
        assertTrue("no demand figure to print: ${steel.calculated}", steel.calculated.isNaN())
        assertTrue("no capacity figure to print: ${steel.limit}", steel.limit.isNaN())
    }

    @Test
    fun theSettlementRowIsNotInTheTableWhenItDidNotRun() {
        // Es and the allowable settlement are not entered on this fixture, so the check did not run and the table
        // has no settlement row to print a zero in. The reason travels on the sheet's Settlement result row instead.
        assertTrue(
            "no settlement row when the check did not run",
            rows.none { it.name == "Settlement" }
        )
        val text = pileResultsMap(result)["Settlement"].orEmpty()
        assertTrue("the result row carries the reason, not a number: $text", text.contains("not run"))
        assertTrue("and no millimetre value: $text", !text.contains("0.00 mm"))
    }
}
