package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.base.SBCWaffleReview
import com.civileg.app.domain.calculations.base.WaffleSlabDesign
import com.civileg.app.domain.calculations.base.WaffleSlabDesign.WaffleSlabInput
import com.civileg.app.domain.calculations.ecp.ECPWaffleSlabDesign
import com.civileg.app.domain.entities.EdgeCondition
import com.civileg.app.domain.entities.SlabSupportConditions
import com.civileg.app.domain.entities.SlabType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Every row name the waffle page can emit has a display-name entry in LocalizedCheckNames.kt, and the string behind
 * it exists in values and in values-ar. The names are collected by running the engines over inputs that make each
 * row appear, not from a defaults run. The PDF keeps the English engine names (ADR-005/009), so this covers the screen.
 */
class WaffleRowNamesTest {
    private val page = WaffleSlabInput(supportCase = WaffleSlabDesign.SupportCase.ON_BEAMS)
    private val ecp = ECPWaffleSlabDesign()

    /** [rel] is relative to the src folder, e.g. "main/res/values/x.xml". The failure names every path tried. */
    private fun res(rel: String): File {
        val tried = listOf(File("src/$rel"), File("app/src/$rel"))
        return tried.firstOrNull { it.exists() } ?: error("resource $rel not found, tried: ${tried.map { it.absolutePath }}")
    }

    private fun emittedNames(): Set<String> {
        val names = linkedSetOf<String>()
        val inputs = listOf(
            page,
            page.copy(ribSpacing = 1200.0, toppingThickness = 100.0),
            page.copy(ribSpacing = 1600.0, ribWidth = 90.0),
            page.copy(ribSpacing = 700.0),
            page.copy(toppingThickness = 40.0),
            page.copy(ribHeight = 200.0),
            page.copy(ribHeight = 340.0, toppingThickness = 60.0, ribWidth = 120.0),
            page.copy(lx = 5000.0, ly = 5000.0, liveLoad = 2.0)
        )
        for (i in inputs) runCatching { ecp.design(i).safetyChecks.forEach { names.add(it.name) } }
        for (aci in listOf(false, true)) {
            for ((w, s) in listOf(150.0 to 600.0, 90.0 to 900.0, 150.0 to 1000.0)) {
                val slab = SlabType.Waffle(350.0, w, 300.0, s, 6.0, 7.5,
                    SlabSupportConditions(
                        EdgeCondition.SIMPLY_SUPPORTED,
                        EdgeCondition.SIMPLY_SUPPORTED,
                        EdgeCondition.SIMPLY_SUPPORTED,
                        EdgeCondition.SIMPLY_SUPPORTED))
                val r = SBCWaffleReview.evaluate(slab, 30.0, 420.0, aci)
                r.geometryChecks.forEach { names.add(it.name + " (" + it.source + ")") }
            }
        }
        return names
    }

    @Test
    fun `every emittable waffle row name resolves to a string in English and Arabic`() {
        val kt = res("main/java/com/civileg/app/ui/compose/components/LocalizedCheckNames.kt").readText()
        val map = Regex("\"((?:[^\"\\\\]|\\\\.)*)\" to R\\.string\\.(\\w+)").findAll(kt).associate { it.groupValues[1] to it.groupValues[2] }
        val en = Regex("name=\"(\\w+)\"").findAll(res("main/res/values/waffle_scope.xml").readText()).map { it.groupValues[1] }.toList()
        val ar = Regex("name=\"(\\w+)\"").findAll(res("main/res/values-ar/waffle_scope.xml").readText()).map { it.groupValues[1] }.toList()
        val names = emittedNames()
        assertTrue("the enumeration found too few names: $names", names.size >= 12)
        val unmapped = names.filter { it !in map }
        assertTrue("row names with no display entry: $unmapped", unmapped.isEmpty())
        for (n in names) {
            val key = map.getValue(n)
            assertTrue("$key missing in values for '$n'", key in en || res("main/res/values/strings.xml").readText().contains("name=\"$key\""))
            assertTrue("$key missing in values-ar for '$n'", key in ar || res("main/res/values-ar/strings.xml").readText().contains("name=\"$key\""))
        }
        assertEquals("duplicate keys in values/waffle_scope.xml", en.size, en.toSet().size)
        assertEquals("duplicate keys in values-ar/waffle_scope.xml", ar.size, ar.toSet().size)
    }

    @Test
    fun `the Mumax row names the clause and no section, in both languages`() {
        val en = res("main/res/values/waffle_scope.xml").readText()
        val ar = res("main/res/values-ar/waffle_scope.xml").readText()
        for (axis in listOf("x", "y")) {
            val e = Regex("name=\"wfc_rib_${axis}_mumax\">([^<]*)<").find(en)!!.groupValues[1]
            val a = Regex("name=\"wfc_rib_${axis}_mumax\">([^<]*)<").find(ar)!!.groupValues[1]
            // The row used to say "web alone, flange not counted" while the ceiling it carries is the flexure
            // model's own, which on the ECP page is the 6-3-1-8 flange. The name now carries the clause and the
            // note beside it says which section the ceiling is on, so a name that claims a section must not survive.
            assertTrue(e.contains("Mu &lt;= Mumax (ECP 203 Eq 4-4, Table 4-1)"))
            assertFalse(e.contains("web alone"))
            assertFalse(e.contains("flange not counted"))
            assertTrue(a.contains("Mu ≤ Mumax (ECP"))
            assertFalse(a.contains("الجذع وحده"))
            // The references carry U+200E on both sides so their digits hold the written order on screen.
            // This test has always checked the visible text, so it compares with the marks removed, and the
            // marks themselves are pinned on the next four lines rather than ignored.
            val visible = a.replace("\u200e", "")
            assertTrue(visible.contains("ECP 203 Eq 4-4, Table 4-1"))
            assertTrue(a.contains("\u200e203\u200e"))
            assertTrue(a.contains("\u200e4-4\u200e"))
            assertTrue(a.contains("\u200e4-1\u200e"))
        }
    }
}
