package com.civileg.app.domain.calculations

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The two view-tab strips that were built from an English list literal now take their words from resources.
 *
 * The strip is a list of words handed to FilterChips and nothing else: the selected tab is the index, the drawing takes
 * that index, and no downstream code compares a tab to its name. That is what makes the change safe, and this test holds
 * it that way, because a strip whose label is also an identifier cannot be translated without changing behaviour.
 */
class TabStripLabelsTest {

    private fun res(rel: String): File {
        val tried = listOf(File("src/$rel"), File("app/src/$rel"))
        return tried.firstOrNull { it.exists() } ?: error("file $rel not found, tried: ${tried.map { it.absolutePath } }")
    }

    private fun stringValue(xml: String, key: String): String? =
        Regex("""<string name="${Regex.escape(key)}">([^<]*)</string>""").find(xml)?.groupValues?.get(1)

    private val keys = listOf(
        "strap_view_all", "strap_view_plan", "strap_view_section", "strap_view_detail",
        "seismic_view_all", "seismic_view_elevation", "seismic_view_spectrum", "seismic_view_forces"
    )

    @Test
    fun everyTabWordIsAStringResourceWithBothLanguages() {
        val values = res("main/res/values/strings.xml").readText(charset = Charsets.UTF_8)
        val arabic = res("main/res/values-ar/strings.xml").readText(charset = Charsets.UTF_8)
        keys.forEach { key ->
            val en = stringValue(values, key)
            val ar = stringValue(arabic, key)
            assertTrue("$key is missing from values", en != null && en.isNotBlank())
            assertTrue("$key is missing from values-ar", ar != null && ar.isNotBlank())
            assertTrue("$key's Arabic must differ from its English", ar != en)
        }
    }

    @Test
    fun neitherScreenBuildsItsStripFromAnEnglishList() {
        val strap = res("main/java/com/civileg/app/ui/compose/screens/StrapFootingScreen.kt")
            .readText(charset = Charsets.UTF_8)
        val seismic = res("main/java/com/civileg/app/ui/compose/screens/SeismicScreen.kt")
            .readText(charset = Charsets.UTF_8)
        assertFalse("the strap footing strip is an English list again",
            strap.contains("listOf(\"All\", \"Plan\", \"Section\", \"Detail\")"))
        assertFalse("the seismic strip is an English list again",
            seismic.contains("listOf(\"All\", \"Elevation\", \"Spectrum\", \"Forces\")"))
        listOf("strap_view_all", "strap_view_plan", "strap_view_section", "strap_view_detail").forEach {
            assertTrue("the strap footing strip must use R.string.$it", strap.contains("R.string.$it"))
        }
        listOf("seismic_view_all", "seismic_view_elevation", "seismic_view_spectrum", "seismic_view_forces").forEach {
            assertTrue("the seismic strip must use R.string.$it", seismic.contains("R.string.$it"))
        }
    }

    @Test
    fun theSelectedTabIsStillTheIndexAndNotTheWord() {
        val strap = res("main/java/com/civileg/app/ui/compose/screens/StrapFootingScreen.kt")
            .readText(charset = Charsets.UTF_8)
        val seismic = res("main/java/com/civileg/app/ui/compose/screens/SeismicScreen.kt")
            .readText(charset = Charsets.UTF_8)
        listOf(strap to "strap footing", seismic to "seismic").forEach { (page, name) ->
            assertTrue("the $name strip must still select by index", page.contains("selected = selectedViewMode == idx"))
            assertFalse("the $name strip must not compare a tab to its word", page.contains("label =="))
        }
    }
}
