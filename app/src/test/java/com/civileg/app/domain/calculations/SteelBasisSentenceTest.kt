package com.civileg.app.domain.calculations

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The three sentences that describe what a figure does and does not include, and the state of a row that has no figure.
 *
 * The weight sentence used to read "(PARTIAL, APPROXIMATE: <basis>; plate-model areas, excludes connections, bracing and
 * undesigned members)". A closed exclusion list beside a number is a promise of completeness: if the engine leaves out a
 * fourth thing, the sentence has already told the reader it is in the figure. The wording here names the basis as the
 * boundary and says "including", so the common omissions are named without claiming the list is the whole of them. The
 * capitals are gone because a status word beside a number is a verdict the reader has to interpret; the sentence states
 * why instead.
 *
 * The other two sentences carry no such risk: each describes the page's own state and says nothing about the
 * engineering. They are pinned so that a later edit has to be deliberate.
 *
 * The "(entered, not checked)" label is not in this patch: master already carries it as
 * steel_entered_not_checked, used by the purlins row. This test only holds the page to using that resource instead of
 * a literal, and leaves the writer's own Arabic wording alone.
 */
class SteelBasisSentenceTest {

    private fun res(rel: String): File {
        val tried = listOf(File("src/$rel"), File("app/src/$rel"))
        return tried.firstOrNull { it.exists() } ?: error("file $rel not found, tried: ${tried.map { it.absolutePath } }")
    }

    private fun stringValue(xml: String, key: String): String? =
        Regex("""<string name="${Regex.escape(key)}">([^<]*)</string>""").find(xml)?.groupValues?.get(1)

    private val english = mapOf(
        "steel_weight_basis_sentence" to
            "Approximate: plate-model areas only, from %1\$s. Anything outside that basis, including connections, " +
            "bracing and undesigned members, is not in this figure.",
        "steel_purlins_not_designed" to "Purlins: not designed (no section entered)",
        "steel_bom_unavailable" to "Bill of materials unavailable: run the warehouse analysis first."
    )

    private val arabic = mapOf(
        "steel_weight_basis_sentence" to
            "تقريبي: مساحات نموذج الألواح فقط، حسب %1\$s. أي بند خارج هذا الأساس - ومنه الوصلات والتدعيمات " +
            "والأعضاء غير المصممة - غير داخل في هذا الرقم.",
        "steel_purlins_not_designed" to "المدادات: غير مصممة (لم يُدخل قطاع)",
        "steel_bom_unavailable" to "جدول الكميات غير متاح: شغّل تحليل المستودع أولاً."
    )

    @Test
    fun everySentenceIsAStringResourceWithTheRuledWording() {
        val values = res("main/res/values/strings.xml").readText(charset = Charsets.UTF_8)
        val ar = res("main/res/values-ar/strings.xml").readText(charset = Charsets.UTF_8)
        english.forEach { (key, text) ->
            assertEquals("$key must carry the ruled English", text, stringValue(values, key))
            assertEquals("$key must carry the ruled Arabic", arabic[key], stringValue(ar, key))
        }
    }

    @Test
    fun theWeightSentenceNamesABasisAndNotAClosedList() {
        val values = res("main/res/values/strings.xml").readText(charset = Charsets.UTF_8)
        val ar = res("main/res/values-ar/strings.xml").readText(charset = Charsets.UTF_8)
        val en = stringValue(values, "steel_weight_basis_sentence")!!
        val arText = stringValue(ar, "steel_weight_basis_sentence")!!
        // The boundary is the basis, and the omissions are examples inside it.
        assertTrue("the English sentence must say what is outside the basis", en.contains("outside that basis"))
        assertFalse("the English sentence must not claim a closed exclusion list", en.contains("excludes"))
        assertTrue("the English sentence must name the common omissions as examples", en.contains("including"))
        assertTrue("the Arabic sentence must name the boundary too", arText.contains("خارج هذا الأساس"))
        assertTrue("the Arabic sentence must name the omissions as examples", arText.contains("ومنه"))
        // The basis is the engine's descriptor and rides as a placeholder in both languages.
        assertTrue("English must interpolate the basis", en.contains("%1\$s"))
        assertTrue("Arabic must interpolate the basis", arText.contains("%1\$s"))
        // Both name the same three common omissions.
        listOf("connections", "bracing", "undesigned").forEach {
            assertTrue("English must name $it", en.contains(it))
        }
        listOf("الوصلات", "التدعيمات", "الأعضاء غير المصممة").forEach {
            assertTrue("Arabic must name $it", arText.contains(it))
        }
    }

    @Test
    fun theShoutedStatusWordIsGoneFromThePage() {
        val page = res("main/java/com/civileg/app/ui/compose/screens/SteelDesignScreen.kt")
            .readText(charset = Charsets.UTF_8)
        assertFalse("PARTIAL, APPROXIMATE is back", page.contains("PARTIAL, APPROXIMATE"))
        assertFalse("the closed exclusion list is back", page.contains("excludes connections, bracing"))
        listOf(
            "R.string.steel_weight_basis_sentence",
            "R.string.steel_entered_not_checked",
            "R.string.steel_purlins_not_designed",
            "R.string.steel_bom_unavailable"
        ).forEach { assertTrue("the page must use $it", page.contains(it)) }
        assertTrue("the weight sentence still receives the engine's basis",
            page.contains("stringResource(R.string.steel_weight_basis_sentence, res.weightBasis)"))
    }
}
