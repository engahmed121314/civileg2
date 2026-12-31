package com.civileg.app.domain.calculations

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The element-types tile prints its count, and no "+".
 *
 * The tile carried "$typeCount+" unconditionally, a "20+" affordance, so at zero it read "+0". The number behind it is
 * exact - HomeScreen counts `allDesigns.map { it.type }.distinct().size` - so the suffix was not reporting that more
 * types existed than could be shown; it was decorating an exact count with a claim that there were more. In the Arabic
 * RTL layout the plus is also placed before the digits, which is why zero read as a sign in front of a number.
 *
 * The fix is to print the bare count in both locales, the same form the other two tiles already use, so there is one
 * formatting path and no per-direction special case. This test holds that: no suffix on the types tile, the exact
 * count still behind it, and the row's other two tiles unchanged.
 */
class HomeTypesTileTest {

    private fun res(rel: String): File {
        val tried = listOf(File("src/$rel"), File("app/src/$rel"))
        return tried.firstOrNull { it.exists() } ?: error("file $rel not found, tried: ${tried.map { it.absolutePath } }")
    }

    private val screen by lazy {
        res("main/java/com/civileg/app/ui/compose/screens/HomeScreen.kt").readText(charset = Charsets.UTF_8)
    }

    @Test
    fun theTypesTilePrintsTheBareCount() {
        assertTrue("the types tile must print the count and nothing else",
            screen.contains("value = \"\$typeCount\","))
        assertFalse("no plus suffix may survive on the types tile", screen.contains("\"\$typeCount+\""))
    }

    @Test
    fun theCountBehindItIsExact() {
        // The reason the suffix was wrong rather than merely ugly: nothing is capped, so "N+" would claim more than N.
        assertTrue("the tile must still count distinct element types exactly",
            screen.contains("val uniqueTypes = allDesigns.map { it.type }.distinct().size"))
        assertTrue("and that exact count is what reaches the tile",
            screen.contains("typeCount = uniqueTypes"))
    }

    @Test
    fun theOtherTwoTilesKeepTheirForm() {
        assertTrue("the saved-designs tile stays a bare count", screen.contains("value = \"\$designCount\","))
        assertTrue("the codes tile stays a bare count", screen.contains("value = \"\$codeCount\","))
    }
}
