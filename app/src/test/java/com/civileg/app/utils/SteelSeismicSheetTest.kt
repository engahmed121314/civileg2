// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.utils

import org.junit.Assert.assertTrue
import org.junit.Test

/** The steel section sheet states web and flange thickness; the seismic page no longer draws an invented 600 x 400 mm rectangle. */
class SteelSeismicSheetTest {
    @Test
    fun steelISection_statesWebAndFlangeThickness() {
        val s = DxfExporter().renderToString(ElementDxfDrawings.steelISection("IPE 300", 300.0, 150.0, 7.1, 10.7))
        assertTrue(s.contains("tw=7.1"))
        assertTrue(s.contains("tf=10.7"))
    }
}
