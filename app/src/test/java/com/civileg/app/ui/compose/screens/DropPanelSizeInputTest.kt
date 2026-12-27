// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.ui.compose.screens

import com.civileg.app.domain.calculations.aci.ACIAdvancedSlab
import com.civileg.app.domain.entities.LoadCombination
import com.civileg.app.domain.entities.SlabType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The one place the flat slab page's "Drop size (m)" field becomes the millimetres that
 * SlabType.FlatSlab carries. Every reader divides that field by 1000 to get metres back, so the
 * conversion is what makes the label, the default and the divisions agree.
 *
 * The three cases that matter: a normal metre entry, an empty field, and a value typed in the wrong
 * unit. The fourth is the Arabic-Indic digit, because the page normalises those everywhere else and a
 * conversion that bypassed that would break entry in the language the app is built for.
 */
class DropPanelSizeInputTest {

    @Test
    fun aMetreEntryBecomesMillimetres() {
        assertEquals(2000.0, dropPanelSizeMm("2.0"), 1e-9)
    }

    @Test
    fun thePageNormalisationAppliesBeforeTheConversion() {
        // A decimal comma and an Arabic-Indic digit both reach the function as 2 metres.
        assertEquals(2500.0, dropPanelSizeMm("2,5"), 1e-9)
        assertEquals(2000.0, dropPanelSizeMm("\u0662"), 1e-9)
    }

    @Test(expected = IllegalArgumentException::class)
    fun anEmptyFieldIsRefusedRatherThanReadAsZero() {
        // A drop panel that was not entered is not a 0 mm drop: the design must be refused, not run
        // without the drop the page asked for.
        dropPanelSizeMm("")
    }

    @Test
    fun aValueTypedInMillimetresIsRefusedByTheDesignRatherThanReadAsMetres() {
        // 2000 typed into a field labelled in metres is 2000 m, not 2 m. It must not be quietly
        // reinterpreted: it becomes 2,000,000 mm and the drop-edge section no longer fits the panel,
        // so the punching check refuses by name.
        val millimetres = dropPanelSizeMm("2000")
        assertEquals(2_000_000.0, millimetres, 1e-9)

        val result = ACIAdvancedSlab().designSlab(
            SlabType.FlatSlab(
                thickness = 200.0,
                dropPanelThickness = 300.0,
                dropPanelSize = millimetres,
                panelLength = 5.0,
                panelWidth = 6.0,
                columnSize = 400.0
            ),
            30.0, 420.0, 6.0, 4.0, null, LoadCombination.DEAD_LIVE
        )

        val punching = result.punchingShearCheck!!
        assertFalse("a 2000 m drop panel cannot pass a punching check on a 5 x 6 m panel", punching.isSafe)
        assertTrue(
            "the refusal must be named, not a silent zero: ${punching.warnings}",
            punching.warnings.any { it.contains("NOT ASSESSED") }
        )
    }
}
