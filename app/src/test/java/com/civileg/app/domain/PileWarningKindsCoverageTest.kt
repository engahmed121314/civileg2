package com.civileg.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Every pile warning is written with its kind, at the site that writes it.
 *
 * This is a source check because the defect it guards against is a missing line, not a wrong value: a site that still
 * calls warnings.add(...) directly leaves its line without a kind, and the fail-open rule in partitionPileWarnings then
 * quietly files it as BUILDING. That is the safe direction for printing, and the wrong direction for the card, which
 * folds on kind - so the coverage has to be exact rather than fail-open.
 *
 * It fails on the commit before the conversion, where both engines still call warnings.add(...) thirteen and eleven
 * times. The counts are pinned so a site deleted in a refactor is caught as well as one left behind.
 */
class PileWarningKindsCoverageTest {

    private val root: File = generateSequence(File(System.getProperty("user.dir"))) { it.parentFile }
        .firstOrNull { File(it, "app/src/main/java").isDirectory }
        ?: error("no repository root above " + System.getProperty("user.dir"))

    private val engines = listOf(
        // 14 from the settlement assumption: the ECP engine now says what the settlement number is (one soil modulus
        // over the whole shaft, no consolidation term, no layered profile), and that line carries its kind like every
        // other. The census moved with the site rather than the site being folded into an existing one.
        "app/src/main/java/com/civileg/app/domain/calculations/ecp/ECPPileFoundation.kt" to 14,
        // 12 from the same settlement assumption on the SBC engine.
        "app/src/main/java/com/civileg/app/domain/calculations/sbc/SBCPileFoundation.kt" to 12
    )

    @Test
    fun `no pile warning is written without its kind`() {
        for ((path, expectedSites) in engines) {
            val source = File(root, path).readText()
            assertFalse(
                "$path still writes a warning directly, so that line has no kind",
                source.contains("warnings.add(") || source.contains("warnings.addAll(")
            )
            val sites = Regex("warningKinds\\.add(All|IfPresent)?\\(").findAll(source).count()
            assertEquals("$path: warning sites carrying a kind", expectedSites, sites)
            assertTrue(
                "$path must hand the kinds to the result",
                source.contains("warningKinds = warningKinds.kinds()")
            )
        }
    }

    @Test
    fun `the accumulator writes one kind per line it writes`() {
        val lines = mutableListOf<String>()
        val warnings = PileWarnings(lines)
        warnings.add("cap punching governs the thickness", PileWarningKind.BUILDING)
        warnings.addIfPresent(null, PileWarningKind.EXPLANATION)
        warnings.addIfPresent("settlement was not assessed", PileWarningKind.EXPLANATION)
        warnings.addAll(listOf("a", "b"), PileWarningKind.BUILDING)
        assertEquals(4, lines.size)
        assertEquals(4, warnings.kinds().size)
        assertEquals(
            listOf(
                PileWarningKind.BUILDING, PileWarningKind.EXPLANATION,
                PileWarningKind.BUILDING, PileWarningKind.BUILDING
            ),
            warnings.kinds()
        )
    }
}
