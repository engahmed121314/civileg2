package com.civileg.app.domain.calculations

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The admixture chips and the mix total line, and the identifier behind each chip.
 *
 * The chip label is display; the value it selects is not. admixtureType carries the admixture name into the mix
 * calculation, so the three names stay exactly as the engine knows them and only the word on the chip is a resource.
 * That is the same shape as the seismic code names: a value that leaves the screen is an identifier, whatever it looks
 * like on screen.
 */
class ConcreteMixLabelsTest {

    private fun res(rel: String): File {
        val tried = listOf(File("src/$rel"), File("app/src/$rel"))
        return tried.firstOrNull { it.exists() } ?: error("file $rel not found, tried: ${tried.map { it.absolutePath } }")
    }

    private fun page(): String =
        res("main/java/com/civileg/app/ui/compose/screens/ConcreteMixScreen.kt").readText(charset = Charsets.UTF_8)

    private fun stringValue(xml: String, key: String): String? =
        Regex("""<string name="${Regex.escape(key)}">([^<]*)</string>""").find(xml)?.groupValues?.get(1)

    private val keys = mapOf(
        "mix_admixture_water_reducer" to "Water Reducer",
        "mix_admixture_plasticizer" to "Plasticizer",
        "mix_admixture_superplasticizer" to "Superplasticizer"
    )

    @Test
    fun everyChipWordIsAStringResourceWithBothLanguages() {
        val values = res("main/res/values/strings.xml").readText(charset = Charsets.UTF_8)
        val arabic = res("main/res/values-ar/strings.xml").readText(charset = Charsets.UTF_8)
        keys.forEach { (key, english) ->
            assertEquals("$key must carry what the chip printed", english, stringValue(values, key))
            val ar = stringValue(arabic, key)
            assertTrue("$key is missing from values-ar", ar != null && ar.isNotBlank())
            assertTrue("$key's Arabic must differ from its English", ar != english)
        }
        val ar = stringValue(arabic, "mix_total_line")
        assertTrue("the total line is missing from values-ar", ar != null && ar.contains("%1\$s"))
        assertTrue("the total line keeps its unit", ar!!.contains("kg/m³"))
    }

    @Test
    fun theChipShowsTheResourceAndStillSelectsTheEngineName() {
        val p = page()
        keys.forEach { (key, english) ->
            assertTrue("the chip must use R.string.$key", p.contains("R.string.$key"))
            // The value is the pair's first element, which stays the engine's name.
            assertTrue("the chip must still select \"$english\"", p.contains("\"$english\" to R.string.$key"))
        }
        assertTrue("the chip label must come from the resource", p.contains("label = { AppText(stringResource(labelRes)"))
        assertTrue("the selected admixture is still the engine's name",
            p.contains("selectedAdmixture = adm"))
        assertFalse("the chip label is an English literal again", p.contains("label = { AppText(adm,"))
    }

    @Test
    fun theTotalLineIsAResourceAndKeepsItsNumber() {
        val p = page()
        assertTrue("the total line must use the resource",
            p.contains("stringResource(R.string.mix_total_line, \"%.0f\".format(Locale.US, total))"))
        assertFalse("the total line is an English literal again", p.contains("\"Total: \${\"%.0f\".format(Locale.US, total)} kg/m³"))
    }
}
