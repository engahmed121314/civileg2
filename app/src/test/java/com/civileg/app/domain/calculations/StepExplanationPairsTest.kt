package com.civileg.app.domain.calculations

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The engine says why a row was not computed in the same sentence that cites the clause, and that sentence reached an
 * Arabic card in English because no pair in the step localizer carried it.
 *
 * The twelve fragments here are the explanations a reader reads - "no provided steel, so there is no bar spacing to
 * limit", "the deep-beam path does not reach the spacing check", "torsion neglected". The clause that leads each
 * sentence stays Latin, because a clause number is a clause number in either language and a reader looks it up in the
 * print.
 *
 * Five things are checked, and each one can fail on its own: the engine still says the sentence (a pair cannot outlive
 * its sentence), the localizer pairs it, both locales carry the resource, the Arabic one reads Arabic, and a reference
 * that sits inside a paired sentence is still there and still held in written order.
 */
class StepExplanationPairsTest {

    private data class Explanation(val fragment: String, val resource: String, val engines: List<String>)

    private val explanations = listOf(
        Explanation(
            "no provided steel, so there is no bar spacing to limit",
            "stp_exp_no_steel_spacing", listOf("ACIAdvancedBeam.kt", "SBCAdvancedBeam.kt")
        ),
        Explanation(
            "no effective depth, so fs cannot be read from the moment",
            "stp_exp_no_effective_depth", listOf("ACIAdvancedBeam.kt", "SBCAdvancedBeam.kt")
        ),
        Explanation(
            "no service moment and no fy, so fs cannot be read",
            "stp_exp_no_service_moment", listOf("ACIAdvancedBeam.kt", "SBCAdvancedBeam.kt")
        ),
        Explanation(
            "the deep-beam path does not reach the spacing check",
            "stp_exp_deep_beam_spacing", listOf("SBCAdvancedBeam.kt")
        ),
        Explanation("torsion neglected", "stp_exp_torsion_neglected", listOf("ECPAdvancedBeam.kt")),
        Explanation(
            "Not checked: the flexure row is refused, so this member has no bar to anchor",
            "stp_exp_flexure_refused", listOf("ECPAdvancedBeam.kt")
        ),
        Explanation(
            "not assessed - this page supplies no available embedment, so there is nothing to compare the required length with",
            "stp_exp_no_embedment", listOf("ECPAdvancedBeam.kt")
        ),
        Explanation(
            "The length assumes a straight end (Table 4-7 alpha 1.00)",
            "stp_exp_straight_end_cap", listOf("ECPAdvancedBeam.kt")
        ),
        Explanation(
            "the length assumes a straight end (Table 4-7 alpha 1.00)",
            "stp_exp_straight_end", listOf("ECPAdvancedBeam.kt")
        ),
        Explanation("and no hook is checked", "stp_exp_no_hook", listOf("ECPAdvancedBeam.kt")),
        Explanation(
            "maximum crack width for the exposure class of the tension surface",
            "stp_exp_crack_width_exposure", listOf("CalculatorEngine.kt")
        ),
        Explanation("other clauses not compared", "stp_exp_other_clauses", listOf("CalculatorEngine.kt"))
    )

    /** Module-relative in Gradle's working directory, and repo-relative when run from the root. */
    private fun source(path: String): String {
        val roots = listOf("", "app/", "../app/", "../")
        val file = roots.map { File(it + path) }.firstOrNull { it.isFile }
            ?: throw AssertionError("could not find $path from ${File(".").absolutePath}")
        return file.readText()
    }

    /**
     * The engine writes some of these across a concatenation, so the sentence is not one literal in the file. Joining
     * literal-to-literal `" + "` runs is what makes the file say what the card receives; a concatenation with a
     * variable in it is left alone, and a fragment that only appears across one of those fails here, which is right.
     */
    private fun engineText(name: String): String {
        val path = "src/main/java/com/civileg/app/domain/calculations/" + when (name) {
            "CalculatorEngine.kt" -> "utils/" + name
            "ACIAdvancedBeam.kt" -> "aci/" + name
            "SBCAdvancedBeam.kt" -> "sbc/" + name
            "ECPAdvancedBeam.kt" -> "ecp/" + name
            else -> name
        }
        return Regex("\"\\s*\\+\\s*\"").replace(source(path), "")
    }

    private fun arabicValue(resource: String): String {
        val ar = source("src/main/res/values-ar/strings.xml")
        return Regex("name=\"$resource\"[^>]*>([^<]*)<").find(ar)?.groupValues?.get(1).orEmpty()
    }

    @Test
    fun everyPairIsASentenceTheEngineStillSays() {
        for (e in explanations) {
            for (engine in e.engines) {
                assertTrue(
                    "${e.resource}: the engine still says it - $engine",
                    engineText(engine).contains(e.fragment)
                )
            }
        }
    }

    @Test
    fun everyPairIsInTheLocalizer() {
        val card = source("src/main/java/com/civileg/app/ui/compose/components/common/CalculationStepsCard.kt")
        for (e in explanations) {
            assertTrue(
                "${e.resource} is paired in the card",
                card.contains("\"${e.fragment}\" to stringResource(R.string.${e.resource})")
            )
        }
    }

    @Test
    fun bothLocalesCarryTheResourceAndOnlyTheArabicOneIsArabic() {
        val en = source("src/main/res/values/strings.xml")
        for (e in explanations) {
            assertTrue("${e.resource} is in values", en.contains("name=\"${e.resource}\""))
            val arabic = arabicValue(e.resource)
            assertTrue("${e.resource} is in values-ar", arabic.isNotEmpty())
            assertTrue("${e.resource} reads Arabic", arabic.any { it in '\u0600'..'\u06FF' })
            assertFalse("${e.resource} is not left in English", arabic.contains(e.fragment))
        }
    }

    /**
     * The half that keeps the leading identifier Latin.
     *
     * A pair that starts with a code family or a clause marker would replace the identifier itself, so the sentence
     * would lose the one part a reader looks up in the print. A reference that sits *inside* the prose is a different
     * case and is allowed - the sentence has to read as Arabic around it - which is why this checks the start of the
     * key and not the whole of it, and why the next test checks that such a reference survives in place.
     */
    @Test
    fun noPairSwallowsTheIdentifierThatLeadsTheSentence() {
        val markers = listOf("ACI 318", "SBC 304", "ECP 203", "Eq 4-", "Table 4-", "Section 22.6")
        for (e in explanations) {
            for (marker in markers) {
                assertFalse(
                    "${e.resource} does not lead with '$marker'",
                    e.fragment.startsWith(marker)
                )
            }
        }
    }

    /**
     * A reference inside a paired sentence is kept, and kept in written order.
     *
     * This is the other half of the rule above, and it is the one that caught a real defect: "Table 4-7" was
     * translated into an Arabic sentence with its digits left bare, so the platform shaper drew them right to left -
     * the same fault the Arabic reference guard exists for. The reference stays in the string and is held in order by
     * the same mark the rest of the resources use.
     */
    @Test
    fun aReferenceInsideAPairedSentenceIsKeptAndHeldInOrder() {
        val reference = Regex("\\d+(?:-\\d+)+")
        for (e in explanations) {
            val refs = reference.findAll(e.fragment).map { it.value }.toList()
            if (refs.isEmpty()) continue
            val arabic = arabicValue(e.resource)
            for (r in refs) {
                assertTrue("${e.resource} keeps the reference $r", arabic.contains(r))
                assertTrue(
                    "${e.resource} holds $r in written order",
                    arabic.contains("\u200e$r\u200e")
                )
            }
        }
    }
}
