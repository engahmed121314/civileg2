package com.civileg.app.ui.compose.components

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The fallback, tested as a rule rather than on a device.
 *
 * The check rows print [localizedCheckName], which is a composable and cannot be called from a JVM test. Its resolution
 * and its fallback are therefore [resolveCheckName], and this test holds the rule that matters: a name the map does not
 * hold comes back as the engine's own English. A checklist row that disappears because nobody translated it is worse
 * than an English row on an Arabic screen, and the four QC rows that were wired to this map on 18 Dec are the reason
 * the rule needs to be pinned.
 */
class LocalizedCheckNameFallbackTest {
    /** Two mapped names and nothing else: everything else in this test is unmapped by construction. */
    private val map = mapOf("OT FS" to 101, "Sliding FS" to 102)
    private fun lookup(name: String): Int? = map[name]
    private fun translate(id: Int): String = "ar-$id"

    private fun resolve(name: String) = resolveCheckName(name, ::lookup, ::translate)

    @Test fun `a mapped name is translated`() {
        assertEquals("ar-101", resolve("OT FS"))
    }

    @Test fun `a name with no map entry falls back to the engine's English, not to a blank`() {
        val unmapped = "QC checklist row nobody has translated yet"
        assertEquals(unmapped, resolve(unmapped))
    }

    @Test fun `a mapped name keeps its element suffix in English`() {
        assertEquals("ar-101 - Footing 1", resolve("OT FS - Footing 1"))
    }

    @Test fun `an unmapped name keeps its suffix rather than losing the row`() {
        assertEquals("Unmapped check - Footing 2", resolve("Unmapped check - Footing 2"))
    }

    @Test fun `an empty name stays empty rather than becoming a resource`() {
        assertEquals("", resolve(""))
    }
}
