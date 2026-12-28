package com.civileg.app.domain.calculations.base

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The stairs page shows Arabic, so an engine line that nobody has worded yet must not reach it.
 *
 * The wording lives in [StairNoteArabic] because the engine also feeds the English PDF and the sheet. That
 * separation has one failure mode: a check name or a reason added to the engine later would print in English
 * and nobody would notice until a user did. This test closes it for the surfaces the page prints today.
 *
 * It reads the lane for its check names and [stairStatics] for its case-model reasons. That is the whole
 * scope: the ACI and SBC stair lanes are
 * reached through CalculationFactory and no page shows them, so they are not read here and not worded in
 * [StairNoteArabic]. A second lane is a second test, not a wider regex.
 *
 * What this test deliberately does not cover, because the page does not print it: the engine's calculation
 * notes (`codeNotes.add`) and its failure descriptions (the sentence a failed check carries into the page's
 * suggestion line). Both are English today. They are named here so the gap is a known one, and
 * [theDeferredSurfacesAreStillTheOnesTheEngineHas] fails if a surface this list describes leaves the engine.
 */
class StairNoteArabicCoverageTest {

    private val ecpStaircase = "app/src/main/java/com/civileg/app/domain/calculations/ecp/ECPStaircase.kt"
    private val stairDesign = "app/src/main/java/com/civileg/app/domain/calculations/base/StaircaseDesign.kt"

    /**
     * Where the case-model reason is decided now. The statics moved out of the lane into this one file when the
     * model was routed once for every code: the lane builds the row from `statics.reason`, and the sentences are
     * constants here. The check names are still read from the lane; the reasons are read from this file, because
     * this is the file that chooses them.
     */
    private val stairStatics = "app/src/main/java/com/civileg/app/domain/calculations/stair/StairStatics.kt"

    /** The engine surfaces this test does not read, with the reason. A surface leaving the engine fails. */
    private val deferredSurfaces = mapOf(
        "codeNotes.add(" to "the calculation notes: the stairs page prints no notes block, so no reader sees them",
        "StairSafetyCheck(" to "read here for the name only; the check's description is a failure sentence, deferred"
    )

    /**
     * The repository root, found by walking up from the working directory. A Gradle unit test runs with its working
     * directory at the module (`app/`), not at the repository, so a path relative to the repository alone reads as a
     * missing file and takes every test that needs a source with it.
     */
    private val root: File = generateSequence(File(System.getProperty("user.dir"))) { it.parentFile }
        .firstOrNull { File(it, "app/src/main/java").isDirectory }
        ?: error("run from the repository: app/src/main/java not found above ${System.getProperty("user.dir")}")

    private fun read(path: String): String {
        val f = File(root, path)
        assertTrue("missing source: $path", f.exists())
        return f.readText()
    }

    /** Every string literal in an expression, in order. */
    private fun literalList(expression: String): List<String> =
        Regex("\"((?:[^\"\\\\]|\\\\.)*)\"").findAll(expression).map { it.groupValues[1] }.toList()

    /** The expression read as one string: `"a " + "b"` reads as "a b", which is what the engine builds. */
    private fun literals(expression: String): String = literalList(expression).joinToString("")

    /** The text of every `reason = <expr>` the statics file can put on the case-model row, constants resolved. */
    private fun caseModelReasons(source: String): List<String> {
        val constants = Regex("""const val ([A-Z][A-Z0-9_]*): String =((?:\s*"[^"]*"\s*\+?)+)""")
            .findAll(read(stairDesign) + read(stairStatics))
            .associate { it.groupValues[1] to literals(it.groupValues[2]) }
        // A reason may be a literal continued on the next line with a trailing `+`, so the expression runs to the
        // last line that does not end in one.
        return Regex("""\breason = ((?:[^\n]*\+\s*\n\s*)*[^\n,]*)""").findAll(source).mapNotNull { m ->
            val expr = m.groupValues[1].trim().trimEnd(',')
            literals(expr).trim().ifEmpty { constants[expr] }
        }.distinct().toList()
    }

    /**
     * Every name the engine can hand a check, one entry per name: a construction is read from `name =` up to the next
     * named argument, so a name chosen by an `if` is read on both branches, and one list per construction is returned
     * so [theScanReadsEveryConstructionInTheEngine] can hold the scan to the file.
     */
    private fun checkNamesPerConstruction(source: String): List<List<String>> =
        source.split("StairSafetyCheck(").drop(1).map { part ->
            val name = part.substringBefore("value =").substringAfter("name =", "")
            val list = if (name.contains("if (")) literalList(name) else listOf(literals(name))
            list.map { it.trim() }.filter { it.isNotEmpty() }
        }

    private fun checkNames(source: String): List<String> = checkNamesPerConstruction(source).flatten().distinct()

    /** The name as the card prints it: the engine's kind prefix in front of the row name. */
    private fun displayedNames(source: String): List<String> =
        checkNames(source).map { StairCheckKind.fromName(it).prefix + it }

    @Test
    fun theScanReadsEveryConstructionInTheEngine() {
        val source = read(ecpStaircase)
        val perConstruction = checkNamesPerConstruction(source)
        assertEquals(
            "safety-check constructions in $ecpStaircase that this test could not read a name from",
            perConstruction.size, perConstruction.count { it.isNotEmpty() }
        )
        assertTrue("no safety-check names found in $ecpStaircase", checkNames(source).size >= 16)
        // Four stair types share the "implemented model" sentence, so the distinct reasons are fewer than the
        // assignments; five is every distinct sentence the engine can put on the case-model row today.
        // Four is every distinct sentence the statics can put on the case-model row today: the implemented
        // model, the flight fallback when no support is declared, the continuity refusal, and the refusal of a
        // support condition declared for a cantilever or spiral step. It was five while the reasons lived in the
        // lane and each flight case had its own sentence; the two flight sentences merged into one that says the
        // same thing, and "no analysis model is implemented for <type>" became unreachable when every type was
        // routed to a step or a flight model. The floor is the count of sentences that can reach the page, not
        // the count the engine happened to have before the refactor.
        assertTrue("case-model reasons not read from $stairStatics", caseModelReasons(read(stairStatics)).size >= 4)
    }

    @Test
    fun everyCheckNameAndReasonTheEcpPagePrintsIsWorded() {
        val source = read(ecpStaircase)
        for (name in displayedNames(source)) {
            val arabic = StairNoteArabic.checkName(name)
            assertTrue("safety-check name reaches the page in English: \"$name\" ($ecpStaircase)", arabic != name)
            assertTrue("safety-check name worded as itself: \"$name\"", arabic.isNotBlank())
        }
        for (reason in caseModelReasons(read(stairStatics))) {
            val arabic = StairNoteArabic.reason(reason)
            assertTrue("case-model reason reaches the page in English: \"$reason\" ($ecpStaircase)", arabic != reason)
            assertTrue("case-model reason worded as itself: \"$reason\"", arabic.isNotBlank())
        }
    }

    @Test
    fun aWordedLineKeepsItsNumbers() {
        val source = read(ecpStaircase)
        val pairs = displayedNames(source).map { it to StairNoteArabic.checkName(it) } +
            caseModelReasons(read(stairStatics)).map { it to StairNoteArabic.reason(it) }
        for ((english, arabic) in pairs) {
            assertEquals(
                "numbers changed between the engine line and its Arabic: \"$english\" -> \"$arabic\"",
                Regex("\\d+").findAll(english).map { it.value }.toList(),
                Regex("\\d+").findAll(arabic).map { it.value }.toList()
            )
        }
    }

    @Test
    fun noWordedLineCarriesAnEditionYearOrAPageNumber() {
        val source = read(ecpStaircase)
        val arabic = displayedNames(source).map { StairNoteArabic.checkName(it) } +
            caseModelReasons(source).map { StairNoteArabic.reason(it) }
        for (line in arabic) {
            assertTrue("edition year in a printed Arabic line: \"$line\"", !Regex("\\b(19|20)\\d{2}\\b").containsMatchIn(line))
            assertTrue("page number in a printed Arabic line: \"$line\"", !Regex("(?i)\\b(p|pp|page)\\.?\\s*\\d+").containsMatchIn(line))
        }
    }

    @Test
    fun anUnwordedLineIsReturnedUnchangedRatherThanInvented() {
        val unworded = "A check nobody has worded yet"
        assertEquals(unworded, StairNoteArabic.checkName(unworded))
        assertEquals(unworded, StairNoteArabic.reason(unworded))
    }

    @Test
    fun aBlankLineIsDropped() {
        assertEquals(null, StairNoteArabic.note("   "))
        assertNotNull(StairNoteArabic.note("Shear Capacity"))
    }

    @Test
    fun theDeferredSurfacesAreStillTheOnesTheEngineHas() {
        val source = read(ecpStaircase)
        for ((marker, why) in deferredSurfaces) {
            assertTrue("deferred surface \"$marker\" left $ecpStaircase: $why", source.contains(marker))
        }
    }
}
