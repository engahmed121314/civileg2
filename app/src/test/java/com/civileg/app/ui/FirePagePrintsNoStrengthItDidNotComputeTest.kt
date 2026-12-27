// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.ui

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The fire page prints the gas temperature of the standard fire, and no strength it did not measure.
 *
 * It used to print three rows - concrete strength factor, reduced concrete strength, reduced steel strength - all
 * derived from the ISO 834 gas temperature fed into the material tables of EN 1992-1-2 (3.1 for concrete, 3.2 for
 * steel). Those tables are indexed by the temperature of the MATERIAL, and the gas temperature is the fire's, not the
 * member's: at sixty minutes the curve reads 945 °C and a member at 25 mm cover is nowhere near it. The rows are gone
 * from the page, the result and the locale, and this test is what stops them coming back by accident - a reader who
 * remembers them should find a reason, not a silent return.
 *
 * The quantity they would need is the temperature inside the section at the depth being counted, from a thermal
 * analysis (EN 1992-1-2 4.3.2) or from the temperature profiles of Annex A for a standard section (4.2.2). This app
 * collects cover and section size, not a thermal solution, so it reports neither.
 */
class FirePagePrintsNoStrengthItDidNotComputeTest {

    private fun source(path: String): String {
        val candidates = listOf(File("src/main/java/com/civileg/app/$path"), File("app/src/main/java/com/civileg/app/$path"))
        return (candidates.firstOrNull { it.isFile }
            ?: throw AssertionError("not found from " + File(".").absolutePath + ": $path")).readText()
    }

    private val screen by lazy { source("ui/compose/screens/AdvancedDesignScreen.kt") }
    private val design by lazy { source("domain/calculations/fireresistance/FireResistanceDesign.kt") }
    private val locale by lazy { source("ui/compose/screens/AdvancedLocale.kt") }

    @Test
    fun `the fire card prints the gas temperature and nothing derived from it`() {
        assertTrue(
            "the fire card must name the temperature for what it is",
            screen.contains("ResultRow(\"ISO 834 gas temperature\"")
        )
        listOf(
            "Concrete strength factor",
            "Reduced concrete strength",
            "Reduced steel strength"
        ).forEach { label ->
            assertTrue(
                "the fire card prints \"$label\" again: the gas temperature is not the member's temperature, and a " +
                    "reduced strength derived from it is a number that does not mean what its label says",
                !screen.contains("ResultRow(\"$label\"")
            )
        }
    }

    @Test
    fun `the result carries no strength claim`() {
        listOf(
            "reducedConcreteStrengthMPa",
            "reducedSteelStrengthMPa",
            "reducedCapacityIndex"
        ).forEach { field ->
            assertTrue(
                "the fire result carries $field again: nothing in this module can compute a section temperature to " +
                    "justify it",
                !design.contains("val $field")
            )
        }
    }

    @Test
    fun `the locale names the gas temperature and keeps no orphan label`() {
        assertTrue(
            "the Arabic label for the gas temperature is missing",
            locale.contains("\"ISO 834 gas temperature\"")
        )
        listOf(
            "Reduced concrete strength",
            "Reduced steel strength",
            "Concrete strength factor"
        ).forEach { label ->
            assertTrue(
                "the locale still translates \"$label\", a row that no longer exists",
                !locale.contains("\"$label\" to")
            )
        }
    }
}
