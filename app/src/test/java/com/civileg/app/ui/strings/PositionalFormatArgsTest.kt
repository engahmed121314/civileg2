package com.civileg.app.ui.strings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * A string resource with more than one substitution must number them, in both languages.
 *
 * Android feeds a non-positional format its arguments in call order, so a translation that needs them in a
 * different order silently prints the wrong value in the wrong place. That is not a style point: the Arabic
 * sentence is written right to left and routinely reorders its parts. The build emits a warning for this; a
 * warning is not a check, and the run that carried the warning still passed.
 *
 * The two files must also agree on what each substitution IS: for every name present in both, the conversion
 * types (f, s, d ...) have to match as a set, so a translation cannot drop one placeholder or turn a number into
 * a string without this failing.
 */
class PositionalFormatArgsTest {

    private fun res(rel: String): File =
        listOf(File("src/$rel"), File("app/src/$rel")).firstOrNull { it.exists() }
            ?: error("resource $rel not found")

    private val entry = Regex("<string[^>]*name=\"([^\"]+)\"[^>]*>(.*?)</string>", RegexOption.DOT_MATCHES_ALL)

    // %[argument_index$][flags][width][.precision]conversion. The space flag is deliberately not in the flag set:
    // prose such as "0.80% of the required area" would otherwise read as a "% o" conversion.
    private val specifier = Regex("%(\\d+\\$)?[-#+0,(<]*\\d*(?:\\.\\d+)?[a-zA-Z]")

    private fun strings(path: String): Map<String, String> =
        entry.findAll(res(path).readText()).associate { it.groupValues[1] to it.groupValues[2] }

    private fun specs(body: String): List<String> =
        specifier.findAll(body).map { it.value }.filterNot { it.endsWith("%") }.toList()

    private fun conversion(spec: String): Char = spec.last()

    private val files = listOf("main/res/values/strings.xml", "main/res/values-ar/strings.xml")

    @Test
    fun `every string with more than one substitution numbers them`() {
        var examined = 0
        for (path in files) {
            val offenders = mutableListOf<String>()
            for ((name, body) in strings(path)) {
                val specs = specs(body)
                if (specs.size < 2) continue
                examined++
                val unnumbered = specs.filterNot { it.matches(Regex("%\\d+\\$.*")) }
                if (unnumbered.isNotEmpty()) offenders += "$name -> ${unnumbered.joinToString()} in \"$body\""
            }
            assertTrue("$path: non-positional substitutions: $offenders", offenders.isEmpty())
        }
        // A scan that matched nothing would pass while checking nothing: 88 strings carry two or more
        // substitutions in each file at the time this was written.
        assertTrue("only $examined multi-substitution strings were examined - the scan is broken", examined >= 40)
    }

    @Test
    fun `the two languages agree on what each substitution is`() {
        val en = strings(files[0])
        val ar = strings(files[1])
        val mismatched = en.keys.filter { it in ar }
            .map { it to (specs(en.getValue(it)).map(::conversion).sorted() to specs(ar.getValue(it)).map(::conversion).sorted()) }
            .filter { (_, types) -> types.first != types.second }
        assertEquals("substitution types differ between values and values-ar: $mismatched", emptyList<Pair<String, Pair<List<Char>, List<Char>>>>(), mismatched)
    }

    @Test
    fun `the slump limit row states its start, end and code in that order`() {
        // QualityEngineerScreen passes slumpRange.start, slumpRange.endInclusive, designCode.version.
        assertEquals(listOf("f", "f", "s"), specs(strings(files[0]).getValue("qc_concrete_check_slump_detail")).map(::conversion))
        assertEquals(listOf("f", "f", "s"), specs(strings(files[1]).getValue("qc_concrete_check_slump_detail")).map(::conversion))
        assertEquals(listOf("1", "2", "3"), specs(strings(files[0]).getValue("qc_concrete_check_slump_detail")).map { it.drop(1).takeWhile { c -> c != '$' } })
        assertEquals(listOf("1", "2", "3"), specs(strings(files[1]).getValue("qc_concrete_check_slump_detail")).map { it.drop(1).takeWhile { c -> c != '$' } })
    }
}
