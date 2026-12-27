package com.civileg.app.domain.calculations.steel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The steel warehouse page shows Arabic, so an engine line nobody has worded yet must not reach it.
 *
 * Two engine files feed the page: the warehouse design in CalculatorEngine, and WarehouseBracing for the bracing
 * block. This test reads the sentences those two choose from a set - the "not designed" list, the recommendations,
 * the footing and bracing refusals, the takeoff row kinds and the check verdict words - and requires each to be
 * worded. It does not read the bracing calculation lines: every one is assembled from numbers as it is built, so
 * there is no sentence to translate, and [theDeferredSurfacesAreStillTheOnesTheEngineHas] fails if one stops looking
 * like a calculation line.
 *
 * The working directory is walked up to the repository, because a Gradle unit test runs with its working directory at
 * the module (app/), not at the repository.
 */
class SteelNoteArabicCoverageTest {

    private val bracing = "app/src/main/java/com/civileg/app/domain/calculations/steel/WarehouseBracing.kt"
    private val engine = "app/src/main/java/com/civileg/app/domain/calculations/utils/CalculatorEngine.kt"

    private val root: File = generateSequence(File(System.getProperty("user.dir"))) { it.parentFile }
        .firstOrNull { File(it, "app/src/main/java").isDirectory }
        ?: error("run from the repository: app/src/main/java not found above ${System.getProperty("user.dir")}")

    private fun read(path: String): String {
        val f = File(root, path)
        assertTrue("missing source: $path", f.exists())
        return f.readText()
    }

    /** The block that starts at [marker], up to the brace that closes it. */
    private fun block(source: String, marker: String): String {
        val start = source.indexOf(marker)
        assertTrue("block \"$marker\" left its file", start >= 0)
        var depth = 0
        var i = source.indexOf('{', start)
        val from = i
        while (i < source.length) {
            when (source[i]) {
                '{' -> depth++
                '}' -> { depth--; if (depth == 0) return source.substring(from, i + 1) }
            }
            i++
        }
        return source.substring(from)
    }

    /**
     * `add("…")` / `add("…".format(…))`: a whole sentence, not a fragment being concatenated. A sentence with a value
     * interpolated at the source (`${"%.2f".format(x)}`) cannot be read back from the literal, so it is not returned
     * here; it is listed in [interpolatedSamples] with the text it can carry.
     */
    private fun addedSentences(source: String): List<String> =
        Regex("""add\(\s*"((?:[^"\\]|\\.)*)"\s*\)?""").findAll(source)
            .map { it.groupValues[1] }
            .filter { !it.trimEnd().endsWith("+") && !it.contains("${'$'}{") }
            .distinct().toList()

    /** Sentences the engine assembles with a number at the source, with the text each can carry. */
    private val interpolatedSamples = listOf(
        "Rafter flexure utilisation 1.23 exceeds 1.0: increase the rafter section",
        "Rafter shear utilisation 1.23 exceeds 1.0: increase the rafter section",
        "Column axial utilisation 1.23 exceeds 1.0: increase the column section",
        "Column shear utilisation 1.23 exceeds 1.0: increase the column section"
    )

    /** `reason = "…"`: a refusal the engine chose from a set. A reason built by concatenation is not one. */
    private fun bracingReasons(source: String): List<String> =
        Regex("""reason\s*=\s*"((?:[^"\\]|\\.)*)"""").findAll(source)
            .map { it.groupValues[1] }
            .filter { !it.trimEnd().endsWith("+") }
            .distinct().toList()

    private fun engineSentences(): List<String> =
        addedSentences(block(read(engine), "val notDesigned = buildList {")) +
            addedSentences(block(read(engine), "recommendations = buildList {")) +
            interpolatedSamples

    private fun bracingSentences(): List<String> = bracingReasons(read(bracing))

    @Test
    fun theScanReadsTheEngineAtAll() {
        val sentences = engineSentences()
        assertTrue("no sentences read from $engine", sentences.size >= 10)
        assertTrue("no reasons read from $bracing", bracingSentences().size >= 2)
    }

    @Test
    fun everyEngineSentenceThePagePrintsIsWorded() {
        for (sentence in engineSentences() + bracingSentences()) {
            val arabic = SteelNoteArabic.note(sentence)
            assertNotNull("blank line reached the page: \"$sentence\"", arabic)
            assertTrue("engine sentence reaches the page in English: \"$sentence\"", arabic != sentence)
        }
    }

    @Test
    fun aWordedLineKeepsItsNumbers() {
        for (sentence in engineSentences() + bracingSentences()) {
            val arabic = SteelNoteArabic.note(sentence) ?: continue
            assertEquals(
                "numbers changed between the engine line and its Arabic: \"$sentence\" -> \"$arabic\"",
                // Sorted, not in order: an Arabic sentence may put the same numbers in a different order, and that is
                // not a lost number. What this refuses is a number that changed or went missing.
                Regex("\\d+").findAll(sentence).map { it.value }.sorted().toList(),
                Regex("\\d+").findAll(arabic).map { it.value }.sorted().toList()
            )
        }
    }

    /**
     * A year or a page number the English line did not have. A year already in the engine's own text - the edition in
     * a standard's name, as in SBC 301-CR-2018 - is carried through, because dropping it would change the citation;
     * what is refused is a year or page number this object added.
     */
    @Test
    fun noWordedLineAddsAnEditionYearOrAPageNumber() {
        for (sentence in engineSentences() + bracingSentences()) {
            val arabic = SteelNoteArabic.note(sentence) ?: continue
            val yearsEn = Regex("\\b(19|20)\\d{2}\\b").findAll(sentence).map { it.value }.sorted().toList()
            val yearsAr = Regex("\\b(19|20)\\d{2}\\b").findAll(arabic).map { it.value }.sorted().toList()
            assertEquals("a year was added or lost in \"$arabic\"", yearsEn, yearsAr)
            assertTrue("page number in a printed Arabic line: \"$arabic\"", !Regex("(?i)\\b(p|pp|page)\\.?\\s*\\d+").containsMatchIn(arabic))
        }
    }

    @Test
    fun theTakeoffRowsKeepTheirSectionDesignation() {
        val source = read(engine)
        for (kind in listOf("Columns", "Rafters", "Purlins")) {
            assertTrue("the engine no longer builds a $kind takeoff row", source.contains("put(\"$kind ("))
            val key = "$kind (HEA 200)"
            val arabic = SteelNoteArabic.takeoffKey(key)
            assertTrue("takeoff row reaches the page in English: \"$key\"", arabic != key)
            assertTrue("the section designation was lost: \"$arabic\"", arabic.contains("HEA 200"))
        }
    }

    @Test
    fun theCheckVerdictWordsAreWorded() {
        assertEquals("ناجح", SteelNoteArabic.verdict("PASS"))
        assertEquals("غير ناجح", SteelNoteArabic.verdict("FAIL"))
        assertEquals("something else", SteelNoteArabic.verdict("something else"))
    }

    @Test
    fun theDeferredSurfacesAreStillTheOnesTheEngineHas() {
        val bracingSource = read(bracing)
        // The bracing calculation lines are assembled, not chosen: this fails if one becomes a fixed sentence that
        // this test is silently not reading.
        assertTrue("the bracing calculation lines changed shape", bracingSource.contains("lines += \"Brace length L = sqrt("))
        assertTrue("the bracing calculation lines changed shape", bracingSource.contains("lines += \"Angle to horizontal = atan("))
        // The bracing refusal built by joining reasons is assembled too.
        assertTrue(
            "the joined bracing refusal changed shape",
            bracingSource.contains("\"NOT ISSUED: \" + notIssuedReasons.joinToString")
        )
    }
}
