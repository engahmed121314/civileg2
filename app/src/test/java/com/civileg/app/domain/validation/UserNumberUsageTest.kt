package com.civileg.app.domain.validation

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A page that reads a typed value with String.toDoubleOrNull / toIntOrNull / toFloatOrNull does not
 * read Arabic digits, and the usual "?: default" after it turns that into a number the user never
 * typed. Page code uses parseUserDouble / parseUserInt / parseUserFloat. The scan covers every file
 * under the screens, view models and editor components; it lists the exact lines when it fails.
 */
class UserNumberUsageTest {
    private val plain = Regex("""\.(toDoubleOrNull|toFloatOrNull|toIntOrNull)\(\)""")
    private val roots = listOf(
        "src/main/java/com/civileg/app/ui/compose/screens",
        "src/main/java/com/civileg/app/viewmodel",
        "src/main/java/com/civileg/app/ui/compose/components/editor"
    )
    // Internal quality-engineer harness, not a user page.
    private val exempt = setOf("QualityEngineerScreen.kt", "QualityEngineerViewModel.kt")

    @Test fun noPageReadsTypedNumbersWithThePlainParsers() {
        val hits = ArrayList<String>()
        for (r in roots) {
            val dir = File(r)
            assertTrue("missing source dir $r (run from the app module)", dir.isDirectory)
            dir.walkTopDown().filter { it.isFile && it.extension == "kt" && it.name !in exempt }.forEach { f ->
                f.readLines().forEachIndexed { i, line ->
                    if (!line.trimStart().startsWith("//") && plain.containsMatchIn(line)) hits += "${f.path}:${i + 1}"
                }
            }
        }
        assertTrue("plain number parsers on user text:\n" + hits.joinToString("\n"), hits.isEmpty())
    }
}
