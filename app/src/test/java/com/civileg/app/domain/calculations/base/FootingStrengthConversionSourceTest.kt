// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.base

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The footing page shows the other basis for the strength the user entered, and it does not compute that conversion
 * itself.
 *
 * The field carries whichever strength the selected code states - fcu under ECP, f'c under ACI and SBC - used as
 * entered. Ahmed's order of 7 December: one field, a name that states its basis, and the conversion shown under it.
 * The basis line was already there; the number was not. It must come from the engine's own 0.8, because two
 * conversions of one number in two files is how the same concrete gets two strengths on two surfaces.
 */
class FootingStrengthConversionSourceTest {

    private fun source(rel: String): String {
        val tried = listOf(File("src/main/java/$rel"), File("app/src/main/java/$rel"))
        return tried.firstOrNull { it.exists() }?.readText()
            ?: error("$rel not found; tried ${tried.joinToString { it.absolutePath }}")
    }

    @Test
    fun `the page reads the engine's conversion instead of writing its own`() {
        val page = source("com/civileg/app/ui/compose/screens/FootingScreen.kt")
        assertTrue(
            "FootingScreen does not show the other basis from ConcreteStrength.cylinderFromCube",
            page.contains("ConcreteStrength.cylinderFromCube(")
        )
        assertTrue(
            "FootingScreen does not show the other basis from ConcreteStrength.cubeFromCylinder",
            page.contains("ConcreteStrength.cubeFromCylinder(")
        )
        assertFalse(
            "FootingScreen carries its own 0.8 conversion beside the engine's",
            page.contains("* 0.8") || page.contains("0.8 *")
        )
    }
}
