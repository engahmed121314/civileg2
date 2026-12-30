package com.civileg.app.domain.calculations

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The post-tensioned page's four bilingual field labels are string resources now, and the case that types into them
 * matches both languages.
 *
 * Why this test exists: the page used to hold "\u2066Span (m) / \u2067البحر\u2069\u2069" as a literal and resolve it at
 * runtime, which put the label outside the app's string resources and therefore outside the translation map the page
 * cases match against. In the language the app actually ships in - Arabic, the fallback in LocaleHelper.getLocale when
 * nothing is stored - no case could find the field at all. A page that cannot be found by its own label is a page that
 * cannot be tested in that language, which is how this reached the matrix as a failure.
 */
class PostTensionedLabelsTest {

    private fun res(rel: String): File {
        val tried = listOf(File("src/$rel"), File("app/src/$rel"))
        return tried.firstOrNull { it.exists() } ?: error("file $rel not found, tried: ${tried.map { it.absolutePath }}")
    }

    /** The label the case types, to the resource key that must carry it. */
    private val caseLabels = mapOf(
        "Span (m)" to "pt_label_span",
        "Width (mm)" to "pt_label_width",
        "Depth (mm)" to "pt_label_depth",
        "Cover (mm)" to "pt_label_cover"
    )

    /**
     * Every label the page prints in a result card or an input field, to the resource key that must carry it.
     * The size is asserted below: a label that reaches the page without a key here is how the English-only row
     * got in to begin with.
     */
    private val printedLabels = mapOf(
        "fcu (MPa)" to "pt_label_fcu",
        "fy (MPa)" to "pt_label_fy",
        "fpk (MPa)" to "pt_label_fpk",
        "fp0.1k (MPa)" to "pt_label_fp01k",
        "Dead (kN/m)" to "pt_label_dead",
        "Live (kN/m)" to "pt_label_live",
        "Required force" to "pt_row_required_force",
        "Jacking force" to "pt_row_jacking_force",
        "Initial stress" to "pt_row_initial_stress",
        "Effective stress" to "pt_row_effective_stress",
        "Eccentricity" to "pt_row_eccentricity",
        "Tendons" to "pt_row_tendons",
        "Elastic shortening" to "pt_row_elastic_shortening",
        "Creep" to "pt_row_creep",
        "Shrinkage" to "pt_row_shrinkage",
        "Relaxation" to "pt_row_relaxation",
        "Friction" to "pt_row_friction",
        "Anchorage slip" to "pt_row_anchorage_slip",
        "Total losses" to "pt_row_total_losses",
        "Transfer top" to "pt_row_transfer_top",
        "Transfer bottom" to "pt_row_transfer_bottom",
        "Service top" to "pt_row_service_top",
        "Service bottom" to "pt_row_service_bottom",
        "Transfer safe" to "pt_row_transfer_safe",
        "Service safe" to "pt_row_service_safe",
        "Mu required" to "pt_row_mu_required",
        "Flexure utilization" to "pt_row_flexure_utilization",
        "Shear capacity" to "pt_row_shear_capacity",
        "Shear required" to "pt_row_shear_required",
        "Stirrups" to "pt_row_stirrups",
        "Bursting force" to "pt_row_bursting_force",
        "Spalling force" to "pt_row_spalling_force",
        "Bursting steel" to "pt_row_bursting_steel",
        "Provide" to "pt_row_provide",
        "Dead load" to "pt_row_dead_load",
        "Live load" to "pt_row_live_load",
        "Prestress (upward)" to "pt_row_prestress_upward",
        "Long-term" to "pt_row_long_term",
        "Total" to "pt_row_total",
        "Allowable" to "pt_row_allowable",
        "Safe" to "pt_row_safe",
        "Concrete" to "pt_row_concrete",
        "Mild steel" to "pt_row_mild_steel",
        "PT tendons" to "pt_row_pt_tendons",
        "Ducts" to "pt_row_ducts",
        "Anchorages" to "pt_row_anchorages",
        "Grout" to "pt_row_grout",
    )

    /**
     * Symbols and units stay Latin in both languages by design, which is AdvancedLocale's own rule, so these
     * four carry the same text in values-ar. Every other label has to differ, or the Arabic file says nothing.
     */
    private val latinByDesign = setOf("pt_label_fcu", "pt_label_fy", "pt_label_fpk", "pt_label_fp01k")

    private fun stringValue(xml: String, key: String): String? =
        Regex("""<string name="${Regex.escape(key)}">([^<]*)</string>""").find(xml)?.groupValues?.get(1)

    @Test
    fun everyBilingualLabelIsAStringResourceWithBothLanguages() {
        val values = res("main/res/values/strings.xml").readText(charset = Charsets.UTF_8)
        val arabic = res("main/res/values-ar/strings.xml").readText(charset = Charsets.UTF_8)
        caseLabels.forEach { (english, key) ->
            assertEquals("$key must carry the label the case types", english, stringValue(values, key))
            val ar = stringValue(arabic, key)
            assertTrue("$key is missing from values-ar", ar != null && ar.isNotBlank())
            assertTrue("$key's Arabic must differ from its English", ar != english)
        }
    }

    @Test
    fun thePageUsesTheResourcesAndHoldsNoBilingualLiteralForThem() {
        val page = res("main/java/com/civileg/app/ui/compose/screens/PostTensionedScreen.kt").readText(charset = Charsets.UTF_8)
        caseLabels.values.forEach { key ->
            assertTrue("the page must use R.string.$key", page.contains("R.string.$key"))
        }
        // The exact literal that put the label outside the resource files, in its runtime-parsed form.
        assertFalse("the bilingual span literal is back", page.contains("\u2066Span (m) / \u2067"))
        assertFalse("the bilingual cover literal is back", page.contains("\u2066Cover (mm) / \u2067"))
    }

    @Test
    fun theCaseHelperMatchesBothLanguages() {
        val case = res("androidTest/java/com/civileg/app/PageArtifactTest.kt").readText(charset = Charsets.UTF_8)
        assertTrue(
            "setFieldSub has to match through k.L, or it can only ever find an English page",
            case.contains("k.L(label, substring = true) and hasSetTextAction()")
        )
    }

    @Test
    fun everyPrintedLabelIsAStringResourceWithBothLanguages() {
        val values = res("main/res/values/strings.xml").readText(charset = Charsets.UTF_8)
        val arabic = res("main/res/values-ar/strings.xml").readText(charset = Charsets.UTF_8)
        assertEquals("the page prints this many labels", 47, printedLabels.size)
        printedLabels.forEach { (english, key) ->
            assertEquals("$key must carry the label the page prints", english, stringValue(values, key))
            val ar = stringValue(arabic, key)
            assertTrue("$key is missing from values-ar", ar != null && ar.isNotBlank())
            if (key in latinByDesign) {
                assertEquals("$key is a symbol or unit and stays Latin in both languages", english, ar)
            } else {
                assertTrue("$key's Arabic must differ from its English", ar != english)
            }
        }
    }

    @Test
    fun thePageUsesEveryPrintedLabelResourceAndHoldsNoLiteralForIt() {
        val page = res("main/java/com/civileg/app/ui/compose/screens/PostTensionedScreen.kt")
            .readText(charset = Charsets.UTF_8)
        printedLabels.forEach { (english, key) ->
            assertTrue("the page must use R.string.$key", page.contains("R.string.$key"))
            // The whole label, quoted, not a fragment of it: a copy of the page written over a fresh edit leaves the
            // literal beside the resource, and the resource assertions above still pass while it does.
            assertFalse("the literal \"$english\" is back beside the resource", page.contains("\"$english\""))
        }
        // phiMn is a symbol, Latin in both languages, so it is deliberately not a resource and not in the table.
        assertTrue("the phiMn row label stays a symbol", page.contains("ResultRow(\"\u03c6Mn\""))
    }

    @Test
    fun theTendonTypeNameIsResolvedThroughTheLocale() {
        val page = res("main/java/com/civileg/app/ui/compose/screens/PostTensionedScreen.kt")
            .readText(charset = Charsets.UTF_8)
        // The page used to print PTTendonType.description, which is English prose, as a value in the dropdown and in
        // the Tendons row. Both now resolve displayName, which AdvancedLocale.loc translates like the other enums.
        assertFalse("the tendon description is printed raw again", page.contains("tendonType.description"))
        assertTrue("the dropdown resolves the name", page.contains("display = { AdvancedLocale.loc(it.displayName) }"))
        assertTrue(
            "the Tendons row resolves the name",
            page.contains("\${AdvancedLocale.loc(result.input.tendonType.displayName)}")
        )
        val design = res("main/java/com/civileg/app/domain/calculations/base/posttensioned/PostTensionedDesign.kt")
            .readText(charset = Charsets.UTF_8)
        assertTrue("displayName defaults to the persisted description",
            design.contains("val displayName: String = description"))
    }


    @Test
    fun theTendonUnitIsAnIsolatedRun() {
        // A number that follows Arabic is an Arabic number by the bidi rules (UAX#9 W2), and the Latin unit beside it
        // can then reorder on an RTL line. The nine names isolate the unit so the order does not depend on context.
        val loc = res("main/java/com/civileg/app/ui/compose/screens/AdvancedLocale.kt").readText(charset = Charsets.UTF_8)
        listOf("9.5mm", "11.1mm", "12.7mm", "15.2mm", "18.0mm", "5mm", "7mm", "25mm", "32mm").forEach { unit ->
            assertTrue("$unit must be an isolated LTR run inside its Arabic name", loc.contains("\\u2066$unit\\u2069"))
        }
    }

}
