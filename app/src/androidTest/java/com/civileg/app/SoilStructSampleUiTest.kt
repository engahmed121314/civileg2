package com.civileg.app

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runners.model.Statement

/**
 * Soil-structure page. Inputs and expected values are the page owner's device-run script
 * (docs/page-evidence.json, page "soilstruct"); every number below comes from that script or from its
 * hand calculation (e = M/P, q = P/A (1 +/- 6e/L), FS = P (L/2) / M). Nothing is invented here.
 * Expectations are soft (SampleKit.soft): a mismatch is written to failures.txt and shown in the CI
 * page-evidence table, and the frames, dumps and PDFs are still produced and published.
 * Unchanged fields in every run: thickness 500, gamma 18, phi 30, fcu 25, fy 360, embedment 1500, column 500 x 500.
 * Folder: soilstruct. Case ids: R1..R8 as in the script.
 */
class SoilStructSampleUiTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    /** After any ending, including a JUnit timeout, the steps the harness recorded go to logcat. */
    @get:Rule val hangGuard: TestRule = TestRule { base: Statement, _: Description ->
        object : Statement() { override fun evaluate() {
            try { base.evaluate() } finally { android.util.Log.e("SampleKit", "stepsSeen=" + k.seenSteps.joinToString(",")) }
        } }
    }
    private val k by lazy { SampleKit(rule, "soilstruct").also { it.soft = true } }
    private val calc = "حساب"
    private val pdf = "تصدير تقرير PDF برو (3 قطاعات)"

    private fun inputs(l: String, b: String, p: String, m: String, q: String, h: String = "") {
        k.setField("طول الأساس (mm)", l); k.setField("عرض الأساس (mm)", b)
        k.setField("حمل العمود (kN)", p)
        if (m.isEmpty()) k.clearField("العزم (kN.m)") else k.setField("العزم (kN.m)", m)
        k.setField("سعة التربة المسموحة (kPa)", q)
        if (h.isEmpty()) k.clearField("القوة الأفقية H (kN) - اختياري، لفحص الانزلاق") else k.setField("القوة الأفقية H (kN) - اختياري، لفحص الانزلاق", h)
    }
    /** S = the drawn sheet card, R = result rows with notes and warnings, plus a full dump. */
    private fun run(case: String) {
        k.currentCase = case
        val before = k.screenTexts()
        k.tapClickable(k.L(calc))
        k.waitTextChanged(before)
        runCatching { k.scrollTo(k.L("الرسم الهندسي لتفاعل المنشأ مع التربة")); k.shot("$case-S") }
        runCatching { k.scrollTo(k.L("النتيجة النهائية")); k.shot("$case-R") }
        k.dump("$case-result")
    }

    @Test(timeout = 720_000) fun soilStructureCases() {
        k.open("home_soil_structure") // Design Hub card (added with the hub patch); SampleKit.openFromHome is the fallback if a page is Home-tab-only again
        k.step("setup") {
            k.setField("سماكة الأساس (mm)", "500"); k.setField("الوزن النوعي للتربة (kN/m³)", "18")
            k.setField("زاوية الاحتكاك (درجة)", "30"); k.setField("مقاومة الخرسانة fcu (MPa)", "25")
            k.setField("إجهاد الخضوع fy (MPa)", "360"); k.setField("عمق الدفن (mm)", "1500")
            k.setField("عرض العمود للرسم فقط (mm)", "500"); k.setField("عمق العمود للرسم فقط (mm)", "500")
        }
        k.step("R1-pass") {
            inputs("3000", "2000", "1200", "50", "300"); run("R1")
            k.expect("R1", "36.00", "1.38", "تحقق فحص ضغط التربة وعدم الشد فقط، والاستقرار الكلي غير مكتمل")
            k.expectAbsent("R1", "عامل الأمان الانزلاق", "Settlement", "settlement")
        }
        k.step("R2-change-qall") {
            k.setField("سعة التربة المسموحة (kPa)", "150"); run("R2")
            k.expect("R2", "0.69", "غير آمن: فشل فحص ضغط التربة أو عدم الشد")
            k.expectAbsent("R2", "غير مكتمل")
        }
        k.step("R3-change-H") {
            k.setField("سعة التربة المسموحة (kPa)", "300"); k.setField("القوة الأفقية H (kN) - اختياري، لفحص الانزلاق", "1000"); run("R3")
            k.expect("R3", "عامل الأمان الانزلاق", "0.69", "غير مكتمل")
            k.clearField("القوة الأفقية H (kN) - اختياري، لفحص الانزلاق"); run("R3b")
            k.expectAbsent("R3b", "عامل الأمان الانزلاق")
        }
        k.step("R4-outside-kern") { inputs("3000", "2000", "600", "420", "300"); run("R4"); k.expect("R4", "2.14", "1.20", "غير آمن"); k.expectAbsent("R4", "غير مكتمل") }
        k.step("R5-boundary") {
            inputs("3000", "2000", "1200", "600", "500"); run("R5"); k.expect("R5", "3.00", "1.25")
            k.setField("العزم (kN.m)", "601"); run("R5b"); k.expect("R5b", "غير آمن")
        }
        k.step("R6-geometry") { inputs("4000", "2000", "1200", "50", "300"); run("R6"); k.expect("R6", "48.00") }
        k.step("R6b-column") {
            k.setField("عرض العمود للرسم فقط (mm)", "300"); k.setField("عمق العمود للرسم فقط (mm)", "700"); run("R6b"); k.expect("R6b", "48.00")
        }
        k.step("R7-bad-input") {
            k.setField("عرض العمود للرسم فقط (mm)", "500"); k.setField("عمق العمود للرسم فقط (mm)", "500")
            k.clearField("حمل العمود (kN)"); run("R7a")
            k.expect("R7a", "أدخل أرقامًا صحيحة في كل الحقول (العزم والقوة الأفقية والتماسك والمياه الجوفية اختيارية)")
            k.setField("حمل العمود (kN)", "1200"); run("R7b"); k.expectAbsent("R7b", "أدخل أرقامًا صحيحة")
            k.clearField("العزم (kN.m)"); run("R7c")
            k.setField("العزم (kN.m)", "50")
            k.setField("تماسك التربة c (kPa) - اختياري، للرسم فقط", "abc"); run("R7d")
            k.expect("R7d", "أدخل أرقامًا صحيحة في كل الحقول (العزم والقوة الأفقية والتماسك والمياه الجوفية اختيارية)")
            k.clearField("تماسك التربة c (kPa) - اختياري، للرسم فقط"); run("R7e")
        }
        k.step("R8-pdf") {
            inputs("3000", "2000", "1200", "50", "300"); run("R8a")
            k.export("R8-ssi-1", k.L(pdf))
            k.setField("سعة التربة المسموحة (kPa)", "150"); run("R8b"); k.export("R8-ssi-2-unsafe", k.L(pdf))
            k.setField("سعة التربة المسموحة (kPa)", "300")
            k.setField("تماسك التربة c (kPa) - اختياري، للرسم فقط", "25")
            k.setField("عمق المياه الجوفية تحت سطح الأرض (m) - اختياري، للرسم فقط", "2")
            run("R8c"); k.export("R8-ssi-3-cohesion-gwt", k.L(pdf))
        }
        k.finish()
    }
}
