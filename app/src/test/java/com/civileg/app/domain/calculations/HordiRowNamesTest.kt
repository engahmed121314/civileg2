package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.utils.HordiRows
import com.civileg.app.domain.calculations.utils.HordiTopping
import com.civileg.app.domain.entities.DesignCode
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Every row name the hollow block path on the slabs page can emit has a display-name entry in LocalizedCheckNames.kt,
 * and the string behind it exists in values and in values-ar. Without this the Arabic screen shows English names, which
 * is how a new row quietly stops being translated.
 */
class HordiRowNamesTest {

    private fun res(rel: String): File {
        val tried = listOf(File("src/$rel"), File("app/src/$rel"))
        return tried.firstOrNull { it.exists() } ?: error("resource $rel not found, tried: ${tried.map { it.absolutePath }}")
    }

    private fun emittedNames(): Set<String> = linkedSetOf<String>().apply {
        addAll(HordiRows.numeric(420.0, 452.0, 38.5, 41.2).map { it.name })
        DesignCode.values().forEach { add(HordiTopping.rowName(it)) }
    }

    private fun stringNames(xml: String): Set<String> =
        Regex("""<string name="([^"]+)"""").findAll(xml).map { it.groupValues[1] }.toSet()

    @Test
    fun everyHordiRowNameHasADisplayNameAndBothLanguages() {
        val mapText = res("main/java/com/civileg/app/ui/compose/components/LocalizedCheckNames.kt").readText(charset = Charsets.UTF_8)
        val values = stringNames(res("main/res/values/strings.xml").readText(charset = Charsets.UTF_8))
        val arabic = stringNames(res("main/res/values-ar/strings.xml").readText(charset = Charsets.UTF_8))

        val names = emittedNames()
        assertTrue("no row names collected", names.size >= 5)

        names.forEach { name ->
            assertTrue("'$name' has no display-name entry in LocalizedCheckNames", mapText.contains("\"$name\" to R.string."))
            val key = Regex(""""${Regex.escape(name)}" to R\.string\.([A-Za-z0-9_]+)""")
                .find(mapText)?.groupValues?.get(1)
            assertTrue("'$name' maps to no resource key", key != null)
            assertTrue("$key is missing from values/strings.xml", values.contains(key))
            assertTrue("$key is missing from values-ar/strings.xml (Arabic would show English)", arabic.contains(key))
        }
    }
}
