package com.civileg.app.ui.compose.components.drawings

import org.junit.Assert.assertEquals
import org.junit.Test

class ColumnCrossTieTest {
    // Hand: 125 mm spacing, corners 60 and 435. Bar 185 is 125 from 60, bar 310 is 125 from the far corner 435: nothing to tie.
    @Test fun spacing125NeedsNoCrossTie() {
        assertEquals(emptyList<Double>(), columnCrossTieAt(listOf(60.0, 185.0, 310.0, 435.0)))
    }

    // Hand: spacing 100, corners 60 and 660. 260 is 200 from 60 and 400 from 660 -> tied; 460 is 200 from 260 and 200 from 660 -> tied.
    // 160, 360 and 560 are each 100 mm from a tied bar.
    @Test fun spacing100OnA600SideTiesTwoBars() {
        assertEquals(listOf(260.0, 460.0), columnCrossTieAt(listOf(60.0, 160.0, 260.0, 360.0, 460.0, 560.0, 660.0)))
    }

    @Test fun cornersOnlyNeedsNone() {
        assertEquals(emptyList<Double>(), columnCrossTieAt(listOf(40.0, 260.0)))
    }
}
