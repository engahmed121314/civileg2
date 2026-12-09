package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.ColumnPosition
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ECP 203-2025 6-4-7 item (ب): the maximum longitudinal steel is 4 per cent of the concrete section for a middle
 * column, 5 for an edge column, 6 for a corner column, and the lap-splice region may not exceed 8 per cent.
 *
 * The four figures are one position rule, so they live in one function that also returns the note the page prints,
 * and a caller that never asked where the column sits gets a bound plus a note that says so, not a silent 4 per cent.
 */
class EcpMaxSteelRuleTest {
    private fun rule(position: EcpColumnRules.Position?, atLap: Boolean?) = EcpColumnRules.maxSteelRule(position, atLap)

    @Test fun `each position carries its own figure`() {
        assertEquals(0.04, rule(EcpColumnRules.Position.MIDDLE, false).ratio, 1e-12)
        assertEquals(0.05, rule(EcpColumnRules.Position.EDGE, false).ratio, 1e-12)
        assertEquals(0.06, rule(EcpColumnRules.Position.CORNER, false).ratio, 1e-12)
    }

    @Test fun `a lap splice allows 8 per cent whatever the position`() {
        for (p in EcpColumnRules.Position.values()) {
            assertEquals(0.08, rule(p, true).ratio, 1e-12)
            assertTrue(rule(p, true).note.contains("8 per cent"))
        }
    }

    @Test fun `an unentered position says so instead of reading as the position figure`() {
        val r = rule(null, null)
        assertEquals(0.04, r.ratio, 1e-12)
        assertFalse(r.positionKnown)
        assertTrue(r.note.contains("position was not entered"))
        assertTrue(r.note.contains("not this column's limit"))
    }

    @Test fun `an unknown lap state says the 8 per cent allowance was not applied`() {
        val r = rule(EcpColumnRules.Position.EDGE, null)
        assertEquals(0.05, r.ratio, 1e-12)
        assertTrue(r.positionKnown)
        assertTrue(r.note.contains("8 per cent"))
        assertTrue(r.note.contains("not applied"))
    }

    @Test fun `the app's position input maps to the clause's three positions`() {
        assertEquals(EcpColumnRules.Position.MIDDLE, EcpColumnRules.positionOf(ColumnPosition.INTERIOR))
        assertEquals(EcpColumnRules.Position.EDGE, EcpColumnRules.positionOf(ColumnPosition.EDGE))
        assertEquals(EcpColumnRules.Position.CORNER, EcpColumnRules.positionOf(ColumnPosition.CORNER))
    }

    @Test fun `the engine applies the figure it is given and prints the note`() {
        // 250 x 250, fcu 25, fy 400, Pu 1806.5625 kN: Eq 4-12-a needs 4859 mm2, which is 7.8 per cent of 62500 mm2 -
        // above all three position figures and inside the 8 per cent of a lap splice.
        val unasked = ECPColumn().calculateReinforcement(25.0, 400.0, 250.0, 250.0, 1806.5625, 0.0, 0.0, LoadCombination.DEAD_LIVE)
        assertEquals(4859.0, unasked.astRequired, 1.0)
        assertTrue(unasked.warnings.any { it.contains("4.0% steel limit") })
        assertTrue(unasked.codeNotes.any { it.contains("position was not entered") })

        val corner = ECPColumn().calculateReinforcement(25.0, 400.0, 250.0, 250.0, 1806.5625, 0.0, 0.0,
            LoadCombination.DEAD_LIVE, circular = false, position = EcpColumnRules.Position.CORNER)
        assertEquals(4859.0, corner.astRequired, 1.0)
        assertTrue(corner.warnings.any { it.contains("6.0% steel limit") })
        assertTrue(corner.codeNotes.any { it.contains("6 per cent, a corner column") })

        // At a lap splice the same section is allowed 8 per cent, and the search runs past every position figure.
        // The P-M diagram cannot fit this section at any steel the clause allows, so the reported requirement there is
        // the cap itself, which is why this pins that the search went above 6 per cent rather than a demand figure.
        val atLap = ECPColumn().calculateReinforcement(25.0, 400.0, 250.0, 250.0, 1806.5625, 0.0, 0.0,
            LoadCombination.DEAD_LIVE, circular = false, position = EcpColumnRules.Position.MIDDLE, atLap = true)
        assertTrue(atLap.astRequired > 0.06 * 62500.0)
        // The section still cannot carry the load, so the warning stays - but it quotes the figure that applied, and
        // that figure is the lap allowance, not the position figure the same column would be held to away from a lap.
        assertTrue(atLap.warnings.any { it.contains("8.0% steel limit") })
        assertTrue(atLap.codeNotes.any { it.contains("at a lap splice") })
    }
}
