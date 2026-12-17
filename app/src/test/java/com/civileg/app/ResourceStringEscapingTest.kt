package com.civileg.app

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * AAPT rejects a bare apostrophe and a bare ampersand in a string resource, and it accepts an unbalanced double
 * quote and silently drops the text after it. None of that shows up in a Kotlin compile, so it reaches CI as a
 * resource failure after the queue has already run. This test reads the two string files the app ships and fails
 * on each of those shapes, naming the string that carries it.
 *
 * A bare `<` cannot survive XML parsing, so it is checked only for completeness: a file that carries one does not
 * parse at all. Paired double quotes are allowed on purpose: several strings are written `" text"` to keep a
 * leading space, and AAPT strips the pair as delimiters.
 *
 * The authority is tools/guards/resource_strings_compile.py, which compiles these files with the pinned aapt2 the
 * build uses; run that before any push that touches res/. This test is not the guard: it covers only the shapes aapt
 * does not reject, an odd number of double quotes and a leading @ or ?, which reach the user without failing CI.
 */
class ResourceStringEscapingTest {

    private val files = listOf("main/res/values/strings.xml", "main/res/values-ar/strings.xml")

    @Test
    fun everyStringResourceIsEscapedForAapt() {
        val problems = mutableListOf<String>()
        for (rel in files) {
            // Comments are stripped before the scan: the test pulls <string> bodies out of the raw file, so a
            // commented-out <string> would read as live and a comment inside a body as part of that body. Measured
            // on both files this reads: 3999 strings in each, before and after, so no element is removed.
            val text = file(rel).readText()
                .replace(Regex("<!--.*?-->", RegexOption.DOT_MATCHES_ALL), "")
            val strings = Regex("<string name=\"([^\"]+)\"[^>]*>(.*?)</string>", RegexOption.DOT_MATCHES_ALL)
            for (m in strings.findAll(text)) {
                val name = m.groupValues[1]
                val body = m.groupValues[2]
                // Every apostrophe must be escaped, or AAPT fails the resource compile.
                var i = body.indexOf('\'')
                while (i >= 0) {
                    if (i == 0 || body[i - 1] != '\\') problems += "$rel:$name has an unescaped apostrophe"
                    i = body.indexOf('\'', i + 1)
                }
                // A bare ampersand that does not open an entity.
                if (Regex("&(?!(?:amp|lt|gt|quot|apos|#\\d+|#x[0-9a-fA-F]+);)").containsMatchIn(body)) {
                    problems += "$rel:$name has an unescaped ampersand"
                }
                // An odd number of quotes leaves one unpaired, and everything after it is dropped silently.
                if (body.count { it == '"' } % 2 != 0) {
                    problems += "$rel:$name has an odd number of double quotes"
                }
                // A leading @ or ? is read as a resource reference instead of text.
                val lead = body.trimStart()
                if (lead.startsWith("@") || lead.startsWith("?")) {
                    problems += "$rel:$name starts with a resource reference character"
                }
                if (body.contains("<")) problems += "$rel:$name has a bare less-than"
            }
        }
        assertTrue(problems.joinToString("\n"), problems.isEmpty())
    }

    private fun file(rel: String): File {
        val tried = listOf(File("src/$rel"), File("app/src/$rel"))
        return tried.firstOrNull { it.exists() }
            ?: error("resource $rel not found, tried: ${tried.map { it.absolutePath }}")
    }
}
