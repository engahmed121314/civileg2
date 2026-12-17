package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.base.SteelWaste
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * One home for the lap-and-waste factor a steel take-off carries.
 *
 * The BOQ applied five of these as local values inside the functions that compute each member - 5% slabs, 7% columns,
 * 8% footings, 8% combined footings, 8% pile caps, 10% beams - each with its reason in a trailing comment the reader of
 * a priced BOQ never sees. The numbers are unchanged by this object; what changed is that they are stated once, with
 * their sentence, and printed on the item.
 *
 * The first test pins the four factors. The second is the guard: it fails if a numeric waste factor appears anywhere in
 * main source outside SteelWaste.kt, which is what a fifth local decision looks like. The third proves the labels carry
 * the number they stand for, so an item cannot print "Incl. 5% waste" over a 10% figure.
 */
class SteelWasteRuleTest {

    private fun mainSources(): List<File> {
        val roots = listOf(File("src/main/java"), File("app/src/main/java"), File("../app/src/main/java"))
        val root = roots.firstOrNull { it.isDirectory }
            ?: throw AssertionError("could not find main sources from ${File(".").absolutePath}")
        return root.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
    }

    @Test
    fun theFactorsAreTheOnesTheBoqApplied() {
        assertEquals(1.05, SteelWaste.SLAB.factor, 1e-9)
        assertEquals(1.07, SteelWaste.COLUMN.factor, 1e-9)
        assertEquals(1.08, SteelWaste.FOOTING.factor, 1e-9)
        assertEquals(1.10, SteelWaste.BEAM.factor, 1e-9)
        assertEquals(listOf(5, 7, 8, 10), SteelWaste.all.map { it.percent })
    }

    @Test
    fun noLocalWasteFactorRemainsInMainSource() {
        val pattern = Regex("""wasteFactor\s*=\s*1\.\d""")
        val offenders = mainSources()
            .filter { it.name != "SteelWaste.kt" }
            .filter { file -> file.readText().lineSequence().any { pattern.containsMatchIn(it) } }
            .map { it.name }
        assertTrue(
            "a lap-and-waste factor is decided outside SteelWaste: $offenders",
            offenders.isEmpty()
        )
    }

    @Test
    fun aZeroQuantityCarriesNoPercentage() {
        assertEquals("", SteelWaste.suffix(0.0, SteelWaste.FOOTING))
        assertEquals("", SteelWaste.suffix(-1.0, SteelWaste.BEAM))
        assertEquals(", Incl. 8% waste, hooks and chair bars", SteelWaste.suffix(0.001, SteelWaste.FOOTING))
    }

    @Test
    fun everyLabelCarriesItsOwnPercentage() {
        SteelWaste.all.forEach { rule ->
            assertTrue(
                "the label '${rule.label}' does not state ${rule.percent}%",
                rule.label.contains("${rule.percent}%")
            )
        }
    }
}
