package com.civileg.app.domain.calculations

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The boolean answers on the QC discipline forms are recorded evidence, not checks.
 *
 * The page collects twelve distinct boolean keys - leakTestResult, hydrostaticTest, cornerDetails, drainageLayer,
 * protectionLayer, liftingAnchors, transportDamage, drainageSystem, colorUniformity, safetySigns, fireExtinguishers,
 * firstAidKit - stores each with the inspection record, and no engine reads any of them. A switch labelled "Leak test
 * result" sitting beside an inspection that then prints pass or fail tells the inspector his answer was weighed. It
 * was not. The caption above the switches says so, and these tests hold both halves of that sentence: the caption is
 * on the page in both languages, and the keys really are absent from the engines.
 *
 * If someone later wires one of these answers into a verdict, [noBooleanAnswerFeedsAVerdict] fails. That failure is
 * the signal to change the caption and this test together, not to delete the assertion.
 */
class QcRecordedEvidenceLabelTest {

    private fun res(rel: String): File {
        val tried = listOf(File("src/$rel"), File("app/src/$rel"))
        return tried.firstOrNull { it.exists() } ?: error("file $rel not found, tried: ${tried.map { it.absolutePath } }")
    }

    private fun stringValue(xml: String, key: String): String? =
        Regex("""<string name="${Regex.escape(key)}">([^<]*)</string>""").find(xml)?.groupValues?.get(1)

    private val booleanKeys = listOf(
        "leakTestResult", "hydrostaticTest", "cornerDetails", "drainageLayer", "protectionLayer",
        "liftingAnchors", "transportDamage", "drainageSystem", "colorUniformity", "safetySigns",
        "fireExtinguishers", "firstAidKit"
    )

    @Test
    fun theCaptionIsAStringResourceInBothLanguages() {
        val values = res("main/res/values/strings.xml").readText(charset = Charsets.UTF_8)
        val ar = res("main/res/values-ar/strings.xml").readText(charset = Charsets.UTF_8)
        val en = stringValue(values, "qc_recorded_evidence_caption")
        val arText = stringValue(ar, "qc_recorded_evidence_caption")
        assertEquals(
            "the English caption must carry the ruled wording",
            "Recorded observations: kept with the inspection record and not part of the verdict below.",
            en
        )
        assertEquals(
            "the Arabic caption must carry the ruled wording",
            "ملاحظات مُسجَّلة: تُحفظ مع سجل الفحص ولا تدخل في النتيجة أدناه.",
            arText
        )
        // The claim that matters: the answer is not part of the verdict, said in both languages.
        assertTrue("the English caption must exclude the answers from the verdict", en!!.contains("not part of the verdict"))
        assertTrue("the Arabic caption must exclude the answers from the verdict", arText!!.contains("ولا تدخل في النتيجة"))
    }

    @Test
    fun thePagePrintsTheCaptionAboveTheBooleanRows() {
        val page = res("main/java/com/civileg/app/ui/compose/screens/QualityEngineerScreen.kt")
            .readText(charset = Charsets.UTF_8)
        assertTrue("the page must use the caption resource", page.contains("R.string.qc_recorded_evidence_caption"))
        // It is emitted at the first boolean field of the discipline, inside the same loop that renders the rows.
        assertTrue(
            "the caption must be tied to the first boolean field",
            page.contains("indexOfFirst { it.type == QcFieldType.BOOL }")
        )
        val captionAt = page.indexOf("R.string.qc_recorded_evidence_caption")
        val boolBranchAt = page.indexOf("QcFieldType.BOOL -> Row(")
        assertTrue("the caption must sit before the boolean branch", captionAt in 0 until boolBranchAt)
    }

    @Test
    fun noBooleanAnswerFeedsAVerdict() {
        val engines = listOf(
            res("main/java/com/civileg/app/utils/QualityControlEngine.kt"),
            res("main/java/com/civileg/app/utils/QualityControlEngineNew.kt")
        )
        engines.forEach { engine ->
            val text = engine.readText(charset = Charsets.UTF_8)
            booleanKeys.forEach { key ->
                assertFalse(
                    "${engine.name} reads $key; the caption and this test must change together",
                    text.contains("\"$key\"")
                )
            }
        }
    }
}
