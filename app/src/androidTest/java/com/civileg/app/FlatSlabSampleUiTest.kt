package com.civileg.app

import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.core.os.LocaleListCompat
import org.junit.Rule
import org.junit.Test
import java.io.File

/** Flat slab owner spec (post drawing-patch): CASE1 ECP/SBC/ACI defaults, CASE2 t=150, CASE3 t 250->300. Frames per case, PDFs for ECP default and ECP failing. */
class FlatSlabSampleUiTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val k by lazy { SampleKit(rule, "flatslab") }

    private fun design(case: String) {
        // Waiting on "PDF Report"/"FAIL" is satisfied by the previous case's screen, so the dump
        // could read a page that had not yet replaced the old result. Wait for the screen itself to
        // move, then dump; the dump now walks to the end of the page, safety-check rows included.
        val before = k.screenTexts()
        k.tapClickable(k.L("Design Flat Slab"))
        k.waitTextChanged(before)
        k.toTop(); k.shot("$case-viewall"); k.dump("$case-result")
        k.shotCard("$case-results", k.L("Utilization Ratio"))
        k.shotCard("$case-boq", k.R_("fs_boq_title"))
    }

    /**
     * The page's own PDF, read back as text with the same iText the app writes it with.
     *
     * SampleKit.export copies the file the app wrote to `<name>.pdf` under the sample folder, and this reads that
     * copy: the text compared below is the report's own text, not a string this test expected it to contain.
     */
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

    /** Writes a one-line note beside the case's files; SampleKit keeps failures, not notes, and a lost note is a lost finding. */
    private fun note(name: String, line: String) {
        File(k.out, "$name-utilisation.txt").writeText(line + "\n")
    }

    /**
     * The page's governing utilisation and the report's own utilisation field: the same printed number, or neither.
     *
     * The page prints the governing ratio inside the gauge, and no other text on it is a bare percentage: every other
     * percentage sits inside a longer sentence or a table cell (the punching note's "U (governing) = 80%", a steel
     * area "71.42"). A check that asked "does the report contain any percentage the page shows" therefore passed on a
     * number from a different row: 80% on the punching row, 99% in the report, two quantities that were never the
     * same field and never had to agree.
     *
     * Three states, no tolerance in any of them:
     * - the page drew the gauge: its printed number must equal the report's Utilization value, exactly;
     * - the page drew the reason instead (FlatSlabScreen prints res.notAssessedReason and no gauge when it is set):
     *   the report must carry no utilisation at all, because a result the page declines to score has no governing
     *   ratio to report;
     * - the page shows neither a gauge nor a reason: nothing here can be read as a pass, so it fails by name.
     *
     * Whole numbers are compared, not integer parts: both surfaces print one decimal, and comparing the integer part
     * would pass while they disagreed by up to a tenth. The comparison is field to field, never a literal like 99 or
     * 80, because which check governs the headline ratio is allowed to change without breaking this test.
     */
    private fun utilisationMatches(name: String, screenDump: String, pdf: String) {
        val gauge = gaugePercent(screenDump)
        // The engine's reason is bilingual: "Not assessed: ..." in English, "غير مُقيَّم: ..." in Arabic. Reading
        // only the English prefix would report every Arabic run as "neither a gauge nor a reason".
        val reasonShown = screenDump.lineSequence().any {
            val l = it.trim()
            l.startsWith("Not assessed") || l.contains("غير مُقيَّم")
        }
        val reported = reportPercent(pdf)
        if (gauge == null) {
            if (!reasonShown) {
                k.failures += "PDF $name: the page shows neither a utilisation gauge nor a reason it has none, so " +
                    "the report's utilisation cannot be tied to anything"
                return
            }
            if (reported != null) {
                k.failures += "PDF $name: the page declined to score this result - it printed its reason and no gauge " +
                    "- but the report prints a utilisation of " + reported
            }
            note(name, "pdf $name: page shows a reason and no gauge; report utilisation=" + (reported ?: "none"))
            return
        }
        if (reported == null) {
            k.failures += "PDF $name: the page draws a gauge reading " + gauge + " and the report carries no " +
                "Utilization row"
            return
        }
        val shown = percentValue(gauge)
        val inReport = percentValue(reported)
        if (shown == null || inReport == null || shown != inReport) {
            k.failures += "PDF $name: the gauge reads " + gauge + " and the report's Utilization row reads " + reported
        }
        note(name, "pdf $name: gauge " + gauge + ", report utilisation " + reported)
    }

    /**
     * The gauge's own percentage as printed ("99.3%"), or null when the page drew no gauge.
     *
     * The dump is one entry per text node, not one line per drawn row: SampleKit.allTexts reads each node's Text
     * list and joins the entries with newlines, so the gauge arrives as two entries - the number, then its
     * "Utilization Ratio" label - even though SafetyStatusCard draws them as one unit inside the ring. Assuming one
     * merged line is what failed on CI: the label was there, the number was on the entry before it, and the matcher
     * found neither.
     *
     * So the label is the anchor that proves a gauge is on the page, and the number is the bare percentage entry
     * drawn beside it. The label is the part that matters for correctness: nothing else on this page carries it, so
     * the punching row's "U (governing) = 80%" cannot be read as the gauge.
     */
    private fun gaugePercent(dump: String): String? {
        val lines = dump.lineSequence().map { it.trim() }.toList()
        val bare = Regex("^[0-9]+(?:\\.[0-9]+)?%$")
        val labelAt = lines.indexOfFirst { it.contains("Utilization Ratio") }
        if (labelAt < 0) return null
        // The number is drawn above its label, so it is the nearest bare percentage entry within a few of them.
        for (i in labelAt - 1 downTo maxOf(0, labelAt - 3)) {
            if (bare.matches(lines[i])) return lines[i]
        }
        return null
    }

    /**
     * The report's utilisation as printed, read from its own Utilization row (FlatSlabViewModel builds that row from
     * res.utilizationRatio). Null when the report carries no such row.
     *
     * Deliberately not a scan for "any percentage in the report": that is the defect this replaces.
     */
    private fun reportPercent(pdf: String): String? {
        val label = "Utilization"
        val i = pdf.indexOf(label)
        if (i < 0) return null
        val tail = pdf.substring(i + label.length, minOf(pdf.length, i + label.length + 48))
        return Regex("[0-9]+(?:\\.[0-9]+)?%").find(tail)?.value
    }

    private fun percentValue(printed: String): Double? = printed.removeSuffix("%").toDoubleOrNull()

    /**
     * The page must print a governing utilisation - the field, not a number this test names.
     *
     * Naming the number here is what made these cases fragile: the headline ratio on ECP is res.utilizationRatio,
     * which check governs it has already changed once, and a case that only reads the page has no report to tie the
     * value to. The field-to-field tie stays in utilisationMatches, where a report exists.
     */
    private fun expectGauge(case: String) {
        if (gaugePercent(k.lastDump) == null) {
            k.failures += "EXPECT $case: the page prints no utilisation gauge"
        }
    }

    /**
     * A case that fails must show a governing ratio above 100%. That is the meaning of the verdict rather than an
     * expected value, so it survives the ratio itself moving.
     */
    private fun expectGaugeAbove(case: String, floor: Double) {
        val printed = gaugePercent(k.lastDump)
        val value = printed?.let { percentValue(it) }
        if (value == null) {
            k.failures += "EXPECT $case: the page prints no utilisation gauge"
        } else if (value <= floor) {
            k.failures += "EXPECT $case: the failing case shows a utilisation of " + (printed ?: "no gauge") +
                ", not above $floor%"
        }
    }

    @Test fun flatSlabOwnerCases() {
        k.open("home_flat_slab")
        k.step("1-ecp-default") {
            k.tapClickable(hasText("ECP 203")); k.tapClickable(hasText("INTERIOR"))
            k.setField("Slab Thk (mm)", "250"); design("1")
            k.expect("1",
                "10.06", "30.00", "Punching, concrete only (Eq 4-46): studs required", "Punching shear with studs (Eq 4-47)",
                "جدول حصر حديد البلاطة المسطحة")
            k.tapClickable((k.L("Plan View") or hasText("مسقط أفقي"))); k.shot("1-plan"); k.tapClickable(k.L("View All"))
            k.export("1-ecp-default", k.L("PDF Report"))
            utilisationMatches("1-ecp-default", k.lastDump, pdfText("1-ecp-default"))
        }
        k.step("1-ar-frames") {
            runCatching {
                rule.runOnUiThread { AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags("ar")) }
                rule.activityRule.scenario.recreate(); rule.waitForIdle()
                // recreate restores the flat slab page (nav state saved); no open() needed
                k.tapClickable(k.L("Design Flat Slab"))
                k.waitVisible(k.L("Flat Slab Calculation Steps"), 30000)
                k.toTop(); k.shot("1-ar-viewall"); k.dump("1-ar-result")
                k.tapClickable((k.L("Plan View") or hasText("مسقط أفقي"))); k.shot("1-ar-plan")
            }
            rule.runOnUiThread { AppCompatDelegate.setApplicationLocales(LocaleListCompat.getEmptyLocaleList()) }
            rule.activityRule.scenario.recreate(); rule.waitForIdle()
            k.open("home_flat_slab")
        }
        k.step("1-sbc") {
            k.tapClickable(hasText("SBC 304")); design("1s")
            k.expect("1s", "Utilization Ratio", "931.6 / 708.0 kN", "Table 22.6.5.2", "22.6.6", "22.6.8", "1.52", "20.83", "جدول حصر الحديد وكمية الحديد غير مُصدَرة")
            expectGauge("1s")
            k.tapClickable((k.L("Plan View") or hasText("مسقط أفقي"))); k.shot("1s-plan"); k.tapClickable(k.L("View All"))
        }
        k.step("1-aci") {
            k.tapClickable(hasText("ACI 318")); design("1a")
            k.expect("1a", "931.6 / 708.0 kN", "1.52", "ACI 318-14 evaluated from SBC 304-CR-18 text")
            expectGauge("1a")
        }
        k.step("2-ecp-unsafe") {
            k.tapClickable(hasText("ECP 203")); k.setField("Slab Thk (mm)", "150"); design("2")
            k.expect("2", "665.0 / 349.1", "FAIL", "71.42", "30.00")
            expectGaugeAbove("2", 100.0)
            k.expectAbsent("2", "the punching section d/2 beyond the reinforced zone")
            k.export("2-ecp-failing", k.L("PDF Report"))
            utilisationMatches("2-ecp-failing", k.lastDump, pdfText("2-ecp-failing"))
        }
        k.step("2-sbc") { k.tapClickable(hasText("SBC 304")); design("2s"); k.expect("2s", "813.6 / 314.3", "FAIL", "17.96", "20.83") }
        k.step("2-aci") { k.tapClickable(hasText("ACI 318")); design("2a"); k.expect("2a", "813.6 / 314.3", "FAIL", "17.96", "20.83") }
        k.step("3-ecp-pair") {
            k.tapClickable(hasText("ECP 203")); k.setField("Slab Thk (mm)", "250"); design("3a"); k.expect("3a", "10.06")
            k.setField("Slab Thk (mm)", "300"); design("3b"); k.expect("3b", "936.7 / 1017.3 kN", "6.23"); k.shot("3b-viewall")
            expectGauge("3b")
        }
        k.step("3-sbc") {
            k.tapClickable(hasText("SBC 304")); design("3s")
            k.expect("3s", "995.1 / 945.5 kN", "0.43"); expectGauge("3s")
        }
        k.step("3-aci") {
            k.tapClickable(hasText("ACI 318")); design("3ac")
            k.expect("3ac", "995.1 / 945.5 kN", "0.43"); expectGauge("3ac")
        }
        k.finish()
    }
}
