package com.civileg.app.domain.calculations

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The one-way shear row of the isolated footing page.
 *
 * All three engines computed one-way shear in both directions and folded it into isSafe, and the number reached the page
 * only as a warning string: a footing that failed it showed a red warning line under a card of green rows, and nothing on
 * the card said which check failed. The row now carries the governing direction's numbers.
 *
 * This is a text guard, not a behavioural test: the engines are app-layer and cannot be compiled here. It catches the row
 * being removed or an engine being left out; it cannot tell whether the numbers in the row are the right ones.
 */
class FootingOneWayShearRowTest {

    private val engines = listOf(
        "domain/calculations/ecp/ECPFooting.kt",
        "domain/calculations/aci/ACIFooting.kt",
        "domain/calculations/sbc/SBCFooting.kt"
    )

    private fun mainRoot(): File {
        val candidates = listOf(
            File("src/main/java/com/civileg/app"),
            File("app/src/main/java/com/civileg/app"),
            File("../app/src/main/java/com/civileg/app")
        )
        return candidates.firstOrNull { it.isDirectory }
            ?: throw AssertionError("source tree not found from " + File(".").absolutePath)
    }

    @Test
    fun `every isolated footing engine reports its one-way shear as a check`() {
        engines.forEach { path ->
            val text = File(mainRoot(), path).readText()
            assertTrue(
                "$path must compute the governing section through the shared helper",
                text.contains("governingOneWayShear(")
            )
            assertTrue(
                "$path must carry it as the check and the direction, or the page has the number only as a warning",
                text.contains("oneWayShearCheck = oneWay.check") &&
                    text.contains("oneWayShearDirection = oneWay.direction")
            )
        }
    }

    @Test
    fun `the shared helper takes the governing direction and passes only when both do`() {
        val helper = File(mainRoot(), "domain/calculations/base/FootingOneWayShear.kt").readText()
        assertTrue(helper, helper.contains("val governsX = ux >= uy"))
        assertTrue("the row must pass only when both directions pass", helper.contains("val safe = vuX <= vcX && vuY <= vcY"))
    }

    @Test
    fun `the page builds the row and names it with the string that already exists`() {
        val engine = File(mainRoot(), "domain/calculations/utils/CalculatorEngine.kt").readText()
        assertTrue("the isolated footing result must carry the row", engine.contains("res.oneWayShearCheck?.let { check ->"))
        assertTrue(
            "the row name must be the one LocalizedCheckNames already maps, or it prints in English on an Arabic page",
            engine.contains("\"One-Way Shear\"")
        )
        val names = File(mainRoot(), "ui/compose/components/LocalizedCheckNames.kt").readText()
        assertTrue("One-Way Shear has no localized name", names.contains("\"One-Way Shear\" to R.string.check_one_way_shear"))
    }

    @Test
    fun `the row says which direction it reports`() {
        // The direction rides beside the mapped name as a bare letter, so the Arabic page needs no new string.
        val engine = File(mainRoot(), "domain/calculations/utils/CalculatorEngine.kt").readText()
        assertTrue(
            "the row name must carry the governing direction",
            engine.contains("\"One-Way Shear (\${res.oneWayShearDirection})\"")
        )
        val result = File(mainRoot(), "domain/calculations/base/FootingDesign.kt").readText()
        assertTrue("the result must carry the direction", result.contains("val oneWayShearDirection: String"))
        val helper = File(mainRoot(), "domain/calculations/base/FootingOneWayShear.kt").readText()
        assertTrue(
            "the helper must return the direction it reported",
            helper.contains("GoverningOneWayShear(check, if (governsX) \"X\" else \"Y\")")
        )
        // And the localization keeps the bracket while translating the base name.
        val names = File(mainRoot(), "ui/compose/components/LocalizedCheckNames.kt").readText()
        assertTrue(
            "the localized name must keep the (X)/(Y) bracket and translate the base",
            names.contains("directionSuffix") && names.contains("(X|Y)")
        )
    }
}
