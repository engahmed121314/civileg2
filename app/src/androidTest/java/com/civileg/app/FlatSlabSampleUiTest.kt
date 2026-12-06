package com.civileg.app

import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.core.os.LocaleListCompat
import org.junit.Rule
import org.junit.Test
import java.io.File

/**
 * Flat slab page evidence: three codes through three cases, every case writing a dump and a frame, and the page's own
 * PDF read back and asserted rather than merely produced.
 *
 * Each case writes into files/drawing-samples/flatslab, named after the case so a reader can tell which case produced
 * which file without opening this test: `<case>-result.txt` (the whole page's text), `<case>-viewall.png` (a viewport
 * frame), `<case>-defaults.txt` (the inputs the case did not set), and where the case exports a report `<case>.pdf`
 * plus `<case>-pdf.txt` (the PDF's own extracted text).
 *
 * Owner spec: CASE1 ECP/SBC/ACI at the default 250 mm, CASE2 at 150 mm (failing), CASE3 with the thickness changed
 * 250 -> 300 so the report's own numbers have to move with it.
 */
class FlatSlabSampleUiTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val k by lazy { SampleKit(rule, "flatslab") }

    /**
     * The inputs this test does not set. The page starts from FlatSlabInput's defaults
     * (app/src/main/java/com/civileg/app/domain/FlatSlabEntities.kt:22) and only the thickness is changed, so the
     * evidence names the rest instead of resting on them silently.
     */
    private val defaultsLine = "inputs not set by this test, page defaults from FlatSlabInput: panel INTERIOR, " +
        "method DDM, lx 6000 mm, ly 7500 mm, no drop, column 400x400 mm, fcu 30 MPa, fy 400 MPa, LL 3.0 kN/m2, " +
        "finish 2.0 kN/m2, floors 10, cover 25 mm, story 3.0 m; this test sets Slab Thk (mm) only"

    private fun design(case: String) {
        // Waiting on "PDF Report"/"FAIL" is satisfied by the previous case's screen, so the dump
        // could read a page that had not yet replaced the old result. Wait for the screen itself to
        // move, then dump; the dump walks to the end of the page, safety-check rows included.
        val before = k.screenTexts()
        k.tapClickable(k.L("Design Flat Slab"))
        k.waitTextChanged(before)
        k.toTop(); k.shot("$case-viewall"); k.dump("$case-result")
        File(k.out, "$case-defaults.txt").writeText(defaultsLine + "\n")
        k.notes += "$case: $defaultsLine"
    }

    /** The page's own PDF, read back as text with the same iText the app writes it with. */
    private fun pdfText(name: String): String {
        val f = File(k.out, "$name.pdf")
        if (!f.isFile || f.length() == 0L) {
            k.failures += "PDF $name: no file was written, so the page's own report is unverified"
            return ""
        }
        val sb = StringBuilder()
        runCatching {
            val doc = com.itextpdf.kernel.pdf.PdfDocument(com.itextpdf.kernel.pdf.PdfReader(f.absolutePath))
            for (i in 1..doc.numberOfPages) {
                sb.append(com.itextpdf.kernel.pdf.canvas.parser.PdfTextExtractor.getTextFromPage(doc.getPage(i)))
                    .append('\n')
            }
            doc.close()
        }.onFailure {
            k.failures += "PDF $name: could not be read (" + it.javaClass.simpleName + ": " + (it.message ?: "") + ")"
        }
        // Whitespace-normalised so a cell that wraps mid-value still reads as one string.
        val text = sb.toString().replace(Regex("\\s+"), " ")
        File(k.out, "$name-pdf.txt").writeText(text)
        return text
    }

    /** The report must carry each of these strings; a miss names the string and quotes the start of the report. */
    private fun pdfHas(name: String, text: String, vararg needles: String) {
        val missing = needles.filter { !text.contains(it) }
        if (missing.isNotEmpty()) {
            k.failures += "PDF $name: the report does not carry " + missing.joinToString(", ") +
                ". Its text starts: [" + text.take(700) + "]"
        }
        k.notes += "pdf $name: " + needles.joinToString(", ") + " present=" + (missing.size != needles.size) +
            " missing=" + missing.joinToString(", ")
    }

    /** The first number printed after a row label, so a report row can be read as a value. */
    private fun pdfNumber(name: String, text: String, label: String, unit: String? = null): Double? {
        var from = 0
        while (true) {
            val i = text.indexOf(label, from)
            if (i < 0) break
            val tail = text.substring(i + label.length, minOf(text.length, i + label.length + 48))
            val m = (unit?.let { Regex("[0-9]+(?:\\.[0-9]+)?\\s*" + it).find(tail) })
                ?: Regex("[0-9]+(?:\\.[0-9]+)?").find(tail)
            if (m != null) return Regex("[0-9]+(?:\\.[0-9]+)?").find(m.value)?.value?.toDoubleOrNull()
            from = i + label.length
        }
        k.failures += "PDF $name: no number after any \"" + label + "\" row"
        return null
    }

    /** The utilisation the page prints and the one its report prints must be the same number. */
    private fun utilisationMatches(name: String, screenDump: String, pdf: String) {
        val shown = Regex("[0-9]+%").findAll(screenDump).map { it.value }.toSet()
        if (shown.isEmpty()) {
            k.failures += "PDF $name: the page shows no percentage, so the report's utilisation cannot be tied to it"
            return
        }
        val shared = shown.filter { pdf.contains(it) }
        if (shared.isEmpty()) {
            k.failures += "PDF $name: none of the percentages the page shows (" + shown.joinToString(", ") +
                ") appears in the report"
        }
        k.notes += "pdf $name: page percentages " + shown.joinToString(", ") + " shared with the report " +
            shared.joinToString(", ")
    }

    @Test fun flatSlabOwnerCases() {
        k.open("home_flat_slab")
        k.step("1-ecp-default") {
            k.tapClickable(hasText("ECP 203")); k.tapClickable(hasText("INTERIOR"))
            k.setField("Slab Thk (mm)", "250"); design("case1-ecp")
            k.expect("case1-ecp", "مقطع الثقب على d/2 بعد منطقة التسليح",
                "10.06", "30.00", "Punching, concrete only (Eq 4-46): studs required", "Punching shear with studs (Eq 4-47)",
                "جدول حصر حديد البلاطة المسطحة")
            k.tapClickable((k.L("Plan View") or hasText("مسقط أفقي"))); k.shot("case1-ecp-plan"); k.tapClickable(k.L("View All"))
            k.export("case1-ecp", k.L("PDF Report"))
            val report = pdfText("case1-ecp")
            // The report echoes the inputs this case ran with and names the code it designed under: 250 mm, the
            // 6000 x 7500 panel, the 400 x 400 column, fcu 30 and fy 400, all of them the page's own defaults.
            pdfHas("case1-ecp", report, "ECP 203-2025", "250.0 mm", "6.0 m", "7.5 m", "400.0×400.0 mm", "30.0 MPa",
                "400.0 MPa")
            pdfHas("case1-ecp", report, "Utilization", "Punching Vu", "Deflection")
            utilisationMatches("case1-ecp", k.lastDump, report)
        }
        k.step("1-ar-frames") {
            runCatching {
                rule.runOnUiThread { AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags("ar")) }
                rule.activityRule.scenario.recreate(); rule.waitForIdle()
                // recreate restores the flat slab page (nav state saved); no open() needed
                k.tapClickable(k.L("Design Flat Slab"))
                k.waitVisible(k.L("Flat Slab Calculation Steps"), 30000)
                k.toTop(); k.shot("case1-ecp-ar-viewall"); k.dump("case1-ecp-ar-result")
                k.tapClickable((k.L("Plan View") or hasText("مسقط أفقي"))); k.shot("case1-ecp-ar-plan")
            }
            rule.runOnUiThread { AppCompatDelegate.setApplicationLocales(LocaleListCompat.getEmptyLocaleList()) }
            rule.activityRule.scenario.recreate(); rule.waitForIdle()
            k.open("home_flat_slab")
        }
        k.step("1-sbc") {
            k.tapClickable(hasText("SBC 304")); design("case1-sbc")
            k.expect("case1-sbc", "99%", "Utilization Ratio", "931.6 / 708.0 kN", "Table 22.6.5.2", "22.6.6", "22.6.8", "1.52", "20.83", "جدول حصر الحديد وكمية الحديد غير مُصدَرة")
            k.tapClickable((k.L("Plan View") or hasText("مسقط أفقي"))); k.shot("case1-sbc-plan"); k.tapClickable(k.L("View All"))
        }
        k.step("1-aci") {
            k.tapClickable(hasText("ACI 318")); design("case1-aci")
            k.expect("case1-aci", "99%", "931.6 / 708.0 kN", "1.52", "ACI 318-14 evaluated from SBC 304-CR-18 text")
        }
        k.step("2-ecp-unsafe") {
            k.tapClickable(hasText("ECP 203")); k.setField("Slab Thk (mm)", "150"); design("case2-ecp")
            k.expect("case2-ecp", "665.0 / 349.1", "FAIL", "238%", "71.42", "30.00")
            k.expectAbsent("case2-ecp", "the punching section d/2 beyond the reinforced zone")
            k.export("case2-ecp", k.L("PDF Report"))
            val failing = pdfText("case2-ecp")
            // The claims on the failing case are the utilisation it reports and the thickness it ran at. The absence
            // of the ACI sentence is only a guard on the wrong-code path: absence alone would also hold on a blank
            // report, which is why it is not the claim.
            pdfHas("case2-ecp", failing, "ECP 203-2025", "150.0 mm", "238%")
            if (failing.contains("ACI 318-14 evaluated from SBC 304-CR-18 text")) {
                k.failures += "PDF case2-ecp: the ECP report carries the ACI sentence, so the report names a code the " +
                    "page did not design under"
            }
            utilisationMatches("case2-ecp", k.lastDump, failing)
        }
        k.step("2-sbc") { k.tapClickable(hasText("SBC 304")); design("case2-sbc"); k.expect("case2-sbc", "813.6 / 314.3", "FAIL", "17.96", "20.83") }
        k.step("2-aci") { k.tapClickable(hasText("ACI 318")); design("case2-aci"); k.expect("case2-aci", "813.6 / 314.3", "FAIL", "17.96", "20.83") }
        k.step("3-ecp-pair") {
            k.tapClickable(hasText("ECP 203")); k.setField("Slab Thk (mm)", "250"); design("case3-ecp-250")
            k.expect("case3-ecp-250", "10.06")
            k.export("case3-ecp-250", k.L("PDF Report"))
            k.setField("Slab Thk (mm)", "300"); design("case3-ecp-300")
            k.expect("case3-ecp-300", "99%", "936.7 / 1017.3 kN", "6.23")
            k.export("case3-ecp-300", k.L("PDF Report"))
            val thin = pdfText("case3-ecp-250")
            val thick = pdfText("case3-ecp-300")
            pdfHas("case3-ecp-250", thin, "250.0 mm")
            pdfHas("case3-ecp-300", thick, "300.0 mm")
            // The input changed and the report has to say so in its own numbers: a thicker slab deflects less and
            // takes less steel. If either number does not move, that is a finding about the engine, not a test to
            // loosen, so it fails here by name with both values in the line.
            val dThin = pdfNumber("case3-ecp-250", thin, "Deflection", "mm")
            val dThick = pdfNumber("case3-ecp-300", thick, "Deflection", "mm")
            val sThin = pdfNumber("case3-ecp-250", thin, "Steel Wt (upper bound)", "kg")
            val sThick = pdfNumber("case3-ecp-300", thick, "Steel Wt (upper bound)", "kg")
            k.notes += "delta 250 -> 300 mm: deflection " + dThin + " -> " + dThick + " mm, steel weight " +
                sThin + " -> " + sThick + " kg"
            if (dThin != null && dThick != null && !(dThick < dThin)) {
                k.failures += "DELTA: the deflection did not fall when the slab went 250 -> 300 mm: " +
                    dThin + " -> " + dThick + " mm"
            }
            if (sThin != null && sThick != null && !(sThick < sThin)) {
                k.failures += "DELTA: the steel weight did not fall when the slab went 250 -> 300 mm: " +
                    sThin + " -> " + sThick + " kg"
            }
        }
        k.step("3-sbc") { k.tapClickable(hasText("SBC 304")); design("case3-sbc"); k.expect("case3-sbc", "99%", "995.1 / 945.5 kN", "0.43") }
        k.step("3-aci") { k.tapClickable(hasText("ACI 318")); design("case3-aci"); k.expect("case3-aci", "99%", "995.1 / 945.5 kN", "0.43") }
        k.finish()
    }
}
