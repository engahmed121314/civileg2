package com.civileg.shared.design

import com.civileg.shared.design.components.*
import com.civileg.shared.design.responsive.WindowSize
import kotlin.test.*

class DesignSystemTest {
    private fun dirOf(s: String): StrongDir {
        var r = StrongDir.Neutral
        s.forEachCodePointIndexed { _, cp, _ -> val d = strongDirOf(cp); if (d != StrongDir.Neutral) { r = d; false } else true }
        return r
    }

    @Test fun firstStrongArabic() = assertEquals(StrongDir.Rtl, dirOf("  12 الطول"))
    @Test fun firstStrongLatin() = assertEquals(StrongDir.Ltr, dirOf("700 x 700 mm"))
    @Test fun numbersOnlyAreNeutral() = assertEquals(StrongDir.Neutral, dirOf("123.4"))
    @Test fun arabicRangeMatchesJavaScript() {
        // Same set the Android code got from Character.UnicodeScript.ARABIC for the common blocks.
        assertTrue(isArabicScript('ع'.code)); assertTrue(isArabicScript(0xFEF5)); assertFalse(isArabicScript('A'.code))
    }
    @Test fun windowSizeFromContainer() {
        val a = WindowSize.fromContainer(360, 800); val b = WindowSize.fromContainer(800, 360)
        assertEquals(360, a.smallestWidthDp); assertFalse(a.isLandscape); assertTrue(b.isLandscape)
    }
}
