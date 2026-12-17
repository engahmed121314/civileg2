package com.civileg.app.domain.calculations.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The suffix rule, pinned against the names the engines actually build.
 *
 * The eight suffixed names in CalculatorEngine are listed here by their real text: a position word is prose and is
 * localized, a member label is a mark and stays Latin in brackets, and a name whose head has no mapping assembles
 * to null so that no surface can fall back to English without saying so.
 */
class CheckNameRuleTest {

    /** Stands in for the caller's localized strings: "<key>" for a mapped head, "<Top>" for a position word. */
    private fun assemble(name: String, mapped: Set<String>): String? {
        val parsed = CheckNameRule.parse(name)
        val key = CheckNameRule.headKey(parsed)
        return CheckNameRule.assemble(
            parsed,
            head = if (key != null && key in mapped) "<$key>" else null,
            position = CheckNameRule.positionOf(parsed)?.let { "<$it>" },
            prefixes = CheckNameRule.prefixesOf(parsed).map {
                when (it) {
                    CheckName.Prefix.ASSUMPTION_FLAG -> "<flag>"
                    CheckName.Prefix.GEOMETRY_LIMIT -> "<geometry>"
                }
            }
        )
    }

    @Test
    fun aPositionWordIsLocalizedAndSetInBrackets() {
        assertEquals(CheckName.Position("Flexure", "Top"), CheckNameRule.parse("Flexure - Top"))
        assertEquals("<Flexure> (<Top>)", assemble("Flexure - Top", setOf("Flexure")))
        assertEquals("<Flexure> (<Bottom>)", assemble("Flexure - Bottom", setOf("Flexure")))
    }

    @Test
    fun aMemberLabelStaysLatinAndIsSetInBrackets() {
        assertEquals(CheckName.Member("Flexure Steel", "Footing 1"), CheckNameRule.parse("Flexure Steel - Footing 1"))
        assertEquals("<Flexure Steel> (Footing 1)", assemble("Flexure Steel - Footing 1", setOf("Flexure Steel")))
        assertEquals("<Soil Bearing> (Footing 2)", assemble("Soil Bearing - Footing 2", setOf("Soil Bearing")))
        assertEquals("<Punching Shear> (Footing 1)", assemble("Punching Shear - Footing 1", setOf("Punching Shear")))
    }

    @Test
    fun everySuffixedNameTheEnginesBuildParsesToItsOwnKind() {
        for (n in listOf(
            "Soil Bearing - Footing 1", "Soil Bearing - Footing 2",
            "Punching Shear - Footing 1", "Punching Shear - Footing 2",
            "Flexure Steel - Footing 1", "Flexure Steel - Footing 2"
        )) {
            assertEquals(n, true, CheckNameRule.parse(n) is CheckName.Member)
        }
        for (n in listOf("Flexure - Top", "Flexure - Bottom")) {
            assertEquals(n, true, CheckNameRule.parse(n) is CheckName.Position)
        }
    }

    @Test
    fun theHelperAndTheParserAgreeAboutTheSeparator() {
        assertEquals(CheckName.Member("Flexure Steel", "Footing 1"),
            CheckNameRule.parse(CheckNameRule.withLabel("Flexure Steel", "Footing 1")))
        assertEquals(CheckName.Position("Flexure", "Top"),
            CheckNameRule.parse(CheckNameRule.withPosition("Flexure", "Top")))
    }

    @Test
    fun anUnmappedHeadAssemblesToNullNotToEnglish() {
        assertNull("a head with no mapping must not fall back to English", assemble("Flexure - Top", emptySet()))
        assertNull("nor a member label", assemble("Flexure Steel - Footing 1", emptySet()))
        assertNull("nor a bare name", assemble("Settlement", emptySet()))
    }

    @Test
    fun theEnginesAffixesAreParsedOffAndPutBack() {
        assertEquals(CheckName.Prefixed(CheckName.Prefix.ASSUMPTION_FLAG, CheckName.Plain("Riser limit")),
            CheckNameRule.parse("Assumption/model flag: Riser limit"))
        assertEquals(CheckName.Prefixed(CheckName.Prefix.GEOMETRY_LIMIT, CheckName.Plain("Going limit")),
            CheckNameRule.parse("Geometry limit: Going limit"))
        assertEquals("<flag> <Riser limit>", assemble("Assumption/model flag: Riser limit", setOf("Riser limit")))
        assertEquals("<geometry> <Going limit>", assemble("Geometry limit: Going limit", setOf("Going limit")))
    }

    @Test
    fun aNameWithNoSuffixIsAPlainKey() {
        assertEquals(CheckName.Plain("Punching Shear"), CheckNameRule.parse("Punching Shear"))
        assertEquals("<Punching Shear>", assemble("Punching Shear", setOf("Punching Shear")))
    }
}
