package com.civileg.app.ui.compose.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The suffixed check names, and the rule that stops the suffix from staying English behind an Arabic name.
 *
 * The list below is the sweep: every suffixed check name the app emits today, with the engine that emits it. A
 * suffixed name the rule cannot read fails the first test instead of reaching an Arabic sheet as
 * "حديد التسليح - Footing 1".
 */
class LocalizedCheckNamesTest {

    private val emittedSuffixedNames = listOf(
        "Soil Bearing - Footing 1",       // CalculatorEngine, the two pads of a strap or combined footing
        "Soil Bearing - Footing 2",
        "Punching Shear - Footing 1",
        "Punching Shear - Footing 2",
        "Flexure Steel - Footing 1",
        "Flexure Steel - Footing 2",
        "Flexure - Top",                  // CalculatorEngine, beam flexure, one row per face
        "Flexure - Bottom"
    )

    @Test
    fun everySuffixedNameTheAppEmitsIsTranslatedInBothHalves() {
        emittedSuffixedNames.forEach { name ->
            val tokens = checkNameTokens(name)
            assertTrue("$name has no translation", tokens != null)
            val literals = tokens!!.filterIsInstance<CheckNameToken.Literal>().map { it.text }
            literals.forEach { literal ->
                // Only the separator, a joining space, and a footing number may survive as engine text.
                assertTrue(
                    "$name leaves '$literal' in English",
                    literal == " - " || literal == " " || literal.matches(Regex(" \\d+"))
                )
            }
            assertTrue("$name resolves to no string resource", tokens.any { it is CheckNameToken.Resource })
        }
    }

    @Test
    fun theSuffixIsTranslatedNotJustTheBaseName() {
        val tokens = checkNameTokens("Soil Bearing - Footing 1")!!
        // base, separator, footing word, " 1"
        assertEquals(4, tokens.size)
        assertTrue(tokens[0] is CheckNameToken.Resource)
        assertEquals(CheckNameToken.Literal(" - "), tokens[1])
        assertTrue(tokens[2] is CheckNameToken.Resource)
        assertEquals(CheckNameToken.Literal(" 1"), tokens[3])
    }

    @Test
    fun aFootingNumberIsKeptAsTheEngineWroteIt() {
        // The number has to match the pad on the drawing, so it is never renumbered or localised.
        val tokens = checkNameTokens("Punching Shear - Footing 12")!!
        assertEquals(listOf(" - ", " 12"), tokens.filterIsInstance<CheckNameToken.Literal>().map { it.text })
    }

    @Test
    fun aNameTheMapDoesNotKnowIsShownUnchanged() {
        assertNull(checkNameTokens("A check no engine emits"))
        assertNull(checkNameTokens("A check no engine emits - Footing 1"))
    }

    @Test
    fun theSoilBearingLabelIsNotTheBearingLabel() {
        // The map sent both engine names to the string whose value is "Bearing", so an English sheet read
        // "Bearing - Footing 1" for a check the engine calls "Soil Bearing".
        assertNotEquals(checkNameTokens("Bearing"), checkNameTokens("Soil Bearing"))
    }

    @Test
    fun anUnsuffixedNameStillResolves() {
        val tokens = checkNameTokens("Punching Shear")!!
        assertEquals(1, tokens.size)
        assertTrue(tokens[0] is CheckNameToken.Resource)
    }
}
