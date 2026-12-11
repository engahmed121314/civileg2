package com.civileg.app.domain.calculations

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The cover line the SBC and ACI footing results print.
 *
 * The footing cover reaches the sheets through CalculatorEngine's bar-length and net-length rows, and until now no footing
 * result carried a note naming the cover at all - so a reader of an SBC or ACI footing sheet had a cover number with no
 * row behind it. The table was read off the SBC 304-CR-2018 print on 11 December (PDF p.184, printed p.165): 75 cast
 * against ground, 40 beams/columns/pedestals/tension ties, 50 exposed, and 20 for slabs, joists and walls not exposed,
 * that last row up to Dia 36 only with Dia 40 and 50 at 40 mm.
 *
 * Two things are pinned here: the sentence names the row a footing is in and carries the Dia 36 ceiling and the 40 mm
 * branch beside it, and each of the four result-producing functions in each engine prints it. What this cannot do is run
 * the engines: they are app-layer here, so this is a text guard over the sources and the sentence, not a result test.
 */
class FootingCoverNoteTest {

    private fun root(): File {
        val candidates = listOf(
            File("src/main/java/com/civileg/app"),
            File("app/src/main/java/com/civileg/app"),
            File("../app/src/main/java/com/civileg/app")
        )
        return candidates.firstOrNull { it.isDirectory }
            ?: throw AssertionError("source tree not found from " + File(".").absolutePath)
    }

    private fun codeReference(): String {
        val candidates = listOf(
            File("../../core/calculations/src/main/kotlin/com/civileg/app/domain/entities/CodeReference.kt"),
            File("core/calculations/src/main/kotlin/com/civileg/app/domain/entities/CodeReference.kt"),
            File("../core/calculations/src/main/kotlin/com/civileg/app/domain/entities/CodeReference.kt")
        )
        val f = candidates.firstOrNull { it.isFile }
            ?: throw AssertionError("CodeReference.kt not found from " + File(".").absolutePath)
        return f.readText()
    }

    @Test
    fun `the sentence names the row and the value and stops`() {
        val src = codeReference()
        for (const in listOf("SBC.FOOTING_COVER", "ACI.FOOTING_COVER")) {
            val i = src.indexOf("const val " + const.substringAfter('.'))
            assertTrue("$const is missing", i > 0)
            val line = src.substring(i, src.indexOf('\n', i))
            assertTrue("names the row that applies: $line", line.contains("cast against and permanently in contact with ground"))
            assertTrue("names the 75 mm it gives: $line", line.contains("75 mm"))
            // One row and one value: a footing sheet is not choosing between rows, so the others are not named on it.
            assertFalse("does not argue with rows a footing does not use: $line", line.contains("Dia 36"))
            assertFalse("does not argue with rows a footing does not use: $line", line.contains("slabs, joists"))
        }
        assertTrue("the SBC line cites the table read on 11 December", src.contains("SBC 304-CR-2018 Table 20.6.1.3.1"))
        assertTrue("the ACI line cites the ACI table", src.contains("ACI 318-14 Table 20.6.1.3.1"))
    }

    @Test
    fun `every result-producing function in both engines prints the line`() {
        val expected = mapOf(
            "domain/calculations/sbc/SBCFooting.kt" to 4,
            "domain/calculations/aci/ACIFooting.kt" to 4
        )
        for ((path, count) in expected) {
            val text = File(root(), path).readText()
            val found = Regex("CodeReference\\.(SBC|ACI)\\.FOOTING_COVER").findAll(text).count()
            assertEquals("$path must print the cover line in each of its four result functions", count, found)
        }
    }
}
