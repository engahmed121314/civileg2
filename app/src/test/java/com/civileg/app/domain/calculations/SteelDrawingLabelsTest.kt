package com.civileg.app.domain.calculations

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The words the steel page's drawings print, and the two accessibility descriptions beside them, are string resources
 * now, in both languages.
 *
 * Why the canvas titles are resolved above the draw lambda: a DrawScope is not a composable scope, so stringResource
 * cannot be called where the text is drawn. The titles are resolved in SteelFrameVisualizer and the lambda captures
 * them. This test holds that shape, because moving one back inside the lambda is a compile error only on a machine
 * that can build the app.
 */
class SteelDrawingLabelsTest {

    private fun res(rel: String): File {
        val tried = listOf(File("src/$rel"), File("app/src/$rel"))
        return tried.firstOrNull { it.exists() } ?: error("file $rel not found, tried: ${tried.map { it.absolutePath }}")
    }

    /** What the page printed, to the key that must carry it. The English page reads exactly as it did before. */
    private val drawingLabels = mapOf(
        "FRONT ELEVATION" to "steel_draw_front_elevation",
        "SIDE ELEVATION" to "steel_draw_side_elevation",
        "PLAN VIEW (Top)" to "steel_draw_plan_view",
        "3D PERSPECTIVE (Wireframe)" to "steel_draw_3d_perspective",
        "Menu" to "steel_drawing_menu",
        "X-bracing elevation" to "steel_bracing_elevation",
        "none" to "steel_none"
    )

    /** The four titles the canvas draws, to the value it now captures. */
    private val canvasTitles = mapOf(
        "FRONT ELEVATION" to "frontElevationTitle",
        "SIDE ELEVATION" to "sideElevationTitle",
        "PLAN VIEW (Top)" to "planViewTitle",
        "3D PERSPECTIVE (Wireframe)" to "perspectiveTitle"
    )


    /** The short status words the page prints where a value is absent or not computed. */
    private val statusWords = mapOf(
        "not designed" to "steel_not_designed",
        "not itemised" to "steel_not_itemised",
        "no section entered" to "steel_no_section_entered",
        "(PARTIAL)" to "steel_partial",
        "(entered, not checked)" to "steel_entered_not_checked"
    )

    private fun stringValue(xml: String, key: String): String? =
        Regex("""<string name="${Regex.escape(key)}">([^<]*)</string>""").find(xml)?.groupValues?.get(1)

    @Test
    fun everyDrawingLabelIsAStringResourceWithBothLanguages() {
        val values = res("main/res/values/strings.xml").readText(charset = Charsets.UTF_8)
        val arabic = res("main/res/values-ar/strings.xml").readText(charset = Charsets.UTF_8)
        drawingLabels.forEach { (english, key) ->
            assertEquals("$key must carry what the page printed", english, stringValue(values, key))
            val ar = stringValue(arabic, key)
            assertTrue("$key is missing from values-ar", ar != null && ar.isNotBlank())
            assertTrue("$key's Arabic must differ from its English", ar != english)
        }
    }

    @Test
    fun thePageUsesTheResourcesAndHoldsNoLiteralForThem() {
        val page = res("main/java/com/civileg/app/ui/compose/screens/SteelDesignScreen.kt")
            .readText(charset = Charsets.UTF_8)
        drawingLabels.forEach { (english, key) ->
            assertTrue("the page must use R.string.$key", page.contains("R.string.$key"))
            assertFalse("the literal \"$english\" is back beside the resource", page.contains("\"$english\""))
        }
    }

    @Test
    fun theCanvasTitlesAreResolvedOutsideTheDrawScope() {
        val page = res("main/java/com/civileg/app/ui/compose/screens/SteelDesignScreen.kt")
            .readText(charset = Charsets.UTF_8)
        canvasTitles.forEach { (english, holder) ->
            assertTrue("$holder must be resolved in the composable scope",
                page.contains("val $holder = stringResource("))
            assertTrue("the canvas must draw $holder", page.contains("drawText(text = $holder"))
            assertFalse("$english must not be drawn as a literal", page.contains("drawText(text = \"$english\""))
        }
    }

    @Test
    fun everyStatusWordIsAStringResourceWithBothLanguages() {
        val values = res("main/res/values/strings.xml").readText(charset = Charsets.UTF_8)
        val arabic = res("main/res/values-ar/strings.xml").readText(charset = Charsets.UTF_8)
        val page = res("main/java/com/civileg/app/ui/compose/screens/SteelDesignScreen.kt")
            .readText(charset = Charsets.UTF_8)
        statusWords.forEach { (english, key) ->
            assertEquals("$key must carry what the page printed", english, stringValue(values, key))
            val ar = stringValue(arabic, key)
            assertTrue("$key is missing from values-ar", ar != null && ar.isNotBlank())
            assertTrue("$key's Arabic must differ from its English", ar != english)
            assertTrue("the page must use R.string.$key", page.contains("R.string.$key"))
            assertFalse("the literal \"$english\" is back beside the resource", page.contains("\"$english\""))
        }
        // The one remaining English-only status word is a default inside a non-composable factory, not a page label.
        assertTrue("the connection factory still records its absence in words",
            page.contains("surfaceTreatment = \"not recorded\""))
    }

}
