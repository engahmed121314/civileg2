package com.civileg.app.domain.calculations

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The rebar tool's chip strips, its schedule heading and the "N bars" row.
 *
 * Same shape as the mix page and the seismic codes: the chip word is display, the value behind it is an identifier.
 * "Tension" and "Compression" pick LapType, and "Beam", "Slab" and "Column" pick which set of inputs the schedule shows,
 * so those strings stay exactly as the code compares them and only the word on the chip is a resource. The heading used
 * to print the identifier itself, which is the one place the value reached the screen; it now prints the same resource
 * the chip shows.
 */
class RebarToolLabelsTest {

    private fun res(rel: String): File {
        val tried = listOf(File("src/$rel"), File("app/src/$rel"))
        return tried.firstOrNull { it.exists() } ?: error("file $rel not found, tried: ${tried.map { it.absolutePath } }")
    }

    private fun page(): String =
        res("main/java/com/civileg/app/ui/compose/screens/RebarToolScreen.kt").readText(charset = Charsets.UTF_8)

    private fun stringValue(xml: String, key: String): String? =
        Regex("""<string name="${Regex.escape(key)}">([^<]*)</string>""").find(xml)?.groupValues?.get(1)

    @Test
    fun theTwoNewWordsAreResourcesWithBothLanguages() {
        val values = res("main/res/values/strings.xml").readText(charset = Charsets.UTF_8)
        val arabic = res("main/res/values-ar/strings.xml").readText(charset = Charsets.UTF_8)
        mapOf("rebar_lap_tension" to "Tension", "rebar_lap_compression" to "Compression").forEach { (key, en) ->
            assertEquals("$key must carry what the chip printed", en, stringValue(values, key))
            val ar = stringValue(arabic, key)
            assertTrue("$key is missing from values-ar", ar != null && ar.isNotBlank())
            assertTrue("$key's Arabic must differ", ar != en)
        }
        assertEquals("the bars row keeps its count", "%1\$d bars", stringValue(values, "rebar_bars_count"))
        assertTrue("the bars row in Arabic keeps the placeholder", stringValue(arabic, "rebar_bars_count")!!.contains("%1\$d"))
    }

    @Test
    fun theChipsShowResourcesAndStillSelectIdentifiers() {
        val p = page()
        assertTrue("the lap chips pair each word with its resource",
            p.contains("\"Tension\" to R.string.rebar_lap_tension"))
        assertTrue("the element chips pair each word with its resource",
            p.contains("\"Beam\" to R.string.beam, \"Slab\" to R.string.slab, \"Column\" to R.string.column"))
        assertFalse("a chip prints the identifier again", p.contains("label = { AppText(t) }"))
        // The identifiers still drive the behaviour.
        assertTrue("the lap type is still compared to its identifier", p.contains("lapType == t"))
        assertTrue("the lap type still becomes a LapType", p.contains("if (lapType == \"Tension\") LapType.TENSION"))
        assertTrue("the element type still picks the input set", p.contains("when (elementType) {"))
    }

    @Test
    fun theHeadingPrintsTheLabelNotTheIdentifier() {
        val p = page()
        assertFalse("the heading prints the identifier again",
            p.contains("AppText(\"\${elementType} \${stringResource(R.string.rebar_schedule_inputs)}\""))
        assertTrue("the heading resolves a label", p.contains("stringResource(elementLabelRes)"))
        assertTrue("the label is chosen from the same resources the chips use",
            p.contains("\"Slab\" -> R.string.slab") && p.contains("\"Column\" -> R.string.column"))
    }

    @Test
    fun theBarsRowIsAResource() {
        val p = page()
        assertTrue("the bars row must use the resource",
            p.contains("stringResource(R.string.rebar_bars_count, r.quantity)"))
        assertFalse("the bars row is an English literal again", p.contains("\"\${r.quantity} bars\""))
    }
}
