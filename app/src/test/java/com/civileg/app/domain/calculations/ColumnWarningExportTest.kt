// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.ecp.ECPColumn
import com.civileg.app.domain.entities.LoadCombination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Positive side of the sheet-language guard for the column family: a column the engine must warn about
 * still warns after the pair refactor, and what the sheet exports is English.
 */
class ColumnWarningExportTest {

    /** A 300 x 300 column under 3000 kN cannot take the steel within the code limit: it must warn. */
    @Test
    fun ecpColumnExportsItsWarningsInEnglish() {
        val res = ECPColumn(40.0).calculateReinforcement(
            fcu = 30.0, fy = 400.0, width = 300.0, depth = 300.0,
            axialLoad = 3000.0, momentX = 60.0, momentY = 0.0,
            loadCombination = LoadCombination.DEAD_LIVE, circular = false
        )
        assertTrue("the worked case must warn at all, or this test proves nothing", res.warnings.isNotEmpty())
        assertEquals("one English string per warning", res.warnings.size, res.warningsEn.orEmpty().size)

        val exported = exportWarnings(res.warnings, res.warningsEn)
        assertEquals("the export keeps every warning", res.warnings.size, exported.size)
        assertFalse(
            "no exported warning may carry Arabic characters: $exported",
            exported.any { warning -> warning.any { it.code in 0x0600..0x06FF } }
        )
    }
}
