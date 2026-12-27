// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A footing whose bar diameter never settles against the effective depth is refused, and nothing downstream shows it.
 *
 * What is asserted and how, because the difference matters:
 *
 *  - the refusal pair is on the result and the result is not safe: a real assertion on the type;
 *  - the drawing and the save both read the refusal before doing anything: source guards, because both live in a view
 *    model that needs an Android graph and a repository to construct, and this lane cannot run either;
 *  - the engine sets the pair at one construction site, and only the isolated design's: a source guard, same reason.
 *
 * What is NOT asserted: an engine run that actually oscillates. Finding geometry that does needs a run over real pages,
 * which this lane cannot do, and a test that cannot fail on the unpatched engine would prove nothing. That gap is named
 * here rather than hidden behind the guards.
 */
class FootingDiameterRefusalTest {

    // The Gradle test task's working directory is the module, not the repository root, so a path written from the
    // root is not where the file is. Try the root-relative path, the module-relative one and one level up, the way
    // the other source-reading tests in this repo do, and name all three when none of them is there.
    private fun source(rel: String): String {
        val candidates = listOf(File(rel), File("app/$rel"), File("../$rel"))
        val found = candidates.firstOrNull { it.isFile }
            ?: error("none of these is a file: " + candidates.joinToString { it.path } +
                " (working directory " + File(".").absolutePath + ")")
        return found.readText()
    }

    private fun refused() = CalculatorEngine.FootingResult(
        type = CalculatorEngine.FootingType.ISOLATED,
        width = 2000.0, length = 2200.0, thickness = 500.0,
        soilPressure = 180.0, allowablePressure = 200.0,
        reinforcementBottom = CalculatorEngine.ReinforcementBar(numBars = 10, diameter = 16, spacing = 150.0),
        isSafe = false, code = DesignCode.ECP,
        concreteVolume = 2.2, steelWeight = 180.0, cost = 0.0,
        refusalEn = "refused in five passes",
        refusalAr = "\u0645\u0631\u0641\u0648\u0636 \u0628\u0639\u062f \u062e\u0645\u0633 \u0645\u062d\u0627\u0648\u0644\u0627\u062a"
    )

    @Test
    fun `a refused result carries both sentences and is not safe`() {
        val r = refused()
        assertNotNull(r.refusalEn)
        assertNotNull(r.refusalAr)
        assertFalse(r.isSafe)
    }

    @Test
    fun `the drawing refuses a refused result`() {
        val s = source("app/src/main/java/com/civileg/app/viewmodel/FootingViewModel.kt")
        val body = s.substringAfter("fun buildDxfDrawing()").substringBefore("fun saveFooting")
        assertTrue("buildDxfDrawing must read the refusal before drawing", body.contains("refusalEn"))
    }

    @Test
    fun `the save refuses a refused result`() {
        val s = source("app/src/main/java/com/civileg/app/viewmodel/FootingViewModel.kt")
        val body = s.substringAfter("fun saveFooting(").substringBefore("fun buildDxfDrawing")
        assertTrue("saveFooting must read the refusal before saving", body.contains("refusalEn"))
        assertTrue(
            "and it must not reach the repository with a refused result",
            body.indexOf("refusalEn") < body.indexOf("saveFootingDesign")
        )
    }

    @Test
    fun `the engine sets the refusal once, on the isolated design`() {
        val s = source("app/src/main/java/com/civileg/app/domain/calculations/ecp/ECPFooting.kt")
        assertEquals(
            "one refusal site, the isolated design's five-pass loop",
            1,
            Regex("refusalEn = if \\(stable\\) null else").findAll(s).count()
        )
        assertEquals(
            "and only that design keys isSafe on the loop's flag; the raft has no diameter iteration",
            1,
            Regex("isSafe = stable &&").findAll(s).count()
        )
    }

    @Test
    fun `the adapter copies the refusal onto the result the screen reads`() {
        val s = source("app/src/main/java/com/civileg/app/domain/calculations/utils/CalculatorEngine.kt")
        assertTrue("the isolated adapter must carry the pair", s.contains("refusalEn = res.refusalEn"))
        assertTrue("and so must the combined one", s.contains("refusalEn = combinedRes.refusalEn"))
    }
}
