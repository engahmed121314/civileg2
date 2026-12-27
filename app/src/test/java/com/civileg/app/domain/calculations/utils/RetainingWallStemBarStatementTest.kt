// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.utils

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The stem steel is re-selected at the diameter the page passes (16 mm) and that object is what is drawn, weighed and
 * printed. Two things were missing: the object's own description carried the engine's different arrangement, and
 * nothing on the page said which diameter the selection ran at - the page has no field for it.
 */
class RetainingWallStemBarStatementTest {

    private val root: File = generateSequence(File(System.getProperty("user.dir"))) { it.parentFile }
        .firstOrNull { File(it, "app/src/main/java").isDirectory }
        ?: error("cannot find the repository root from ${System.getProperty("user.dir")}")

    private val engine = File(root, "app/src/main/java/com/civileg/app/domain/calculations/utils/CalculatorEngine.kt").readText()

    @Test
    fun theBarObjectDescribesTheArrangementItCarries() {
        assertTrue("the description must name the bars this object holds, not the engine's other arrangement",
            engine.contains("description = \"\${preferredCount}\\u00D8\$preferredDiameter\""))
        assertTrue("and it must not carry the engine's string inside a different arrangement",
            !engine.contains("description = res.stemMainRebar"))
    }

    @Test
    fun theResultCarriesTheDiameterTheSelectionRanAt() {
        assertTrue("the result must record the diameter, so the page can state it",
            engine.contains("stemPreferredDiameterMm = preferredDiameter"))
        assertTrue("and it must default to 0 for a result that did not run that path",
            engine.contains("val stemPreferredDiameterMm: Int = 0"))
    }
}
