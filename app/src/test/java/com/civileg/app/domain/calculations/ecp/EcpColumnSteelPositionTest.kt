// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.ColumnPlacement
import com.civileg.app.domain.calculations.ColumnPosition
import com.civileg.app.domain.entities.ColumnEndConditions
import com.civileg.app.domain.entities.ColumnType
import com.civileg.app.domain.entities.ConnectedSlabType
import com.civileg.app.domain.entities.EndCondition
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/**
 * ECP 203-2025's maximum longitudinal steel for a column is a function of where the column sits: 4 per cent of Ag for an
 * interior column, 5 per cent at an edge and 6 per cent at a corner (EcpColumnRules.maxSteelRatio, the rule the repo
 * records without a table number, so none is asserted here). The advanced column page has collected that position for
 * years, because the punching perimeter needs it, and the steel ceiling ignored it: every column was sized against the
 * interior 4 per cent, so a corner column holding 5.5 per cent was reported as a section to enlarge and told its steel
 * exceeded a limit the code does not apply to it.
 *
 * These tests are on the live path, designAdvancedColumn, at inputs where the provided steel lands between the interior
 * and the corner ceiling. Each fails on the tree before the position reached the ceiling.
 */
class EcpColumnSteelPositionTest {

    private val engine = ECPAdvancedColumn()

    /** 400 x 400 at fcu 30, fy 420, Pu 3800 kN: 5.5 per cent of Ag provided, between the 4 per cent and the 6. */
    private fun design(position: ColumnPosition) = engine.designAdvancedColumn(
        columnType = ColumnType.Rectangular(400.0, 400.0),
        fcu = 30.0, fy = 420.0, axialLoad = 3800.0,
        momentX = 0.0, momentY = 0.0, unsupportedLength = 3.0,
        endConditions = ColumnEndConditions(EndCondition.FIXED, EndCondition.FIXED),
        connectedSlab = ConnectedSlabType.FLAT, hasCap = false, inventory = null,
        loadCombination = LoadCombination.DEAD_LIVE,
        columnPlacement = ColumnPlacement(position)
    )

    @Test
    fun `an interior column is held to the interior ceiling and the verdict names it`() {
        val interior = design(ColumnPosition.INTERIOR)
        val limit = EcpColumnRules.maxSteelRatio(EcpColumnRules.Position.MIDDLE) * 100.0
        assertTrue(
            "the interior ceiling is 4 per cent: $limit",
            abs(limit - 4.0) < 1e-9
        )
        assertTrue(
            "the verdict names the ceiling and the position it belongs to: ${interior.reinforcementResult.warnings}",
            interior.reinforcementResult.warnings.any { it.contains("4.0%") && it.contains("interior column") }
        )
        assertTrue(
            "and the result states the basis it was formed at: ${interior.codeNotes}",
            interior.codeNotes.any { it.contains("interior column") && it.contains("4% of Ag") }
        )
    }

    @Test
    fun `a corner column is not held to the interior ceiling`() {
        val corner = design(ColumnPosition.CORNER)
        assertFalse(
            "5.5 per cent of Ag is inside a corner column's 6 per cent: ${corner.reinforcementResult.warnings}",
            corner.reinforcementResult.warnings.any { it.contains("4.0%") || it.contains("interior column") }
        )
        assertTrue(
            "the result states the corner ceiling it used: ${corner.codeNotes}",
            corner.codeNotes.any { it.contains("corner column") && it.contains("6% of Ag") }
        )
    }

    @Test
    fun `an edge column sits between the two`() {
        val edge = design(ColumnPosition.EDGE)
        assertTrue(
            "the edge ceiling is 5 per cent of Ag: ${edge.codeNotes}",
            edge.codeNotes.any { it.contains("edge column") && it.contains("5% of Ag") }
        )
    }

    @Test
    fun `the axial capacity behind the biaxial check is formed at the position's ceiling`() {
        // 5.5 per cent of Ag: the interior clamp is 4, the corner clamp is 6, so Po - and through alpha_n the
        // interaction factor - differ between the two positions. Both were formed at 4 before.
        val ast = 0.055 * 400.0 * 400.0
        val type = ColumnType.Rectangular(400.0, 400.0)
        val interior = engine.checkBiaxialAtActualSteel(
            type, 3000.0, 60.0, 60.0, 30.0, 420.0, ast, EcpColumnRules.Position.MIDDLE
        )
        val corner = engine.checkBiaxialAtActualSteel(
            type, 3000.0, 60.0, 60.0, 30.0, 420.0, ast, EcpColumnRules.Position.CORNER
        )
        assertTrue(
            "the two positions do not form the same capacity: ${interior.formula} against ${corner.formula}",
            abs(interior.interactionFactor - corner.interactionFactor) > 1e-6
        )
    }
}
