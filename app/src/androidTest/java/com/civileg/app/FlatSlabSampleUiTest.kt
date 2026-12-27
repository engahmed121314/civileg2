// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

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
        val reasonShown = screenDump.lineSequence().any { it.trim().startsWith("Not assessed") }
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
     * The gauge prints its percentage and, under it, its "Utilization Ratio" label. A dump records each text node on
     * its own line, so the gauge is the line that is a bare percentage; a merged semantics tree would put the two on
     * one line, which the second pattern accepts. Nothing else on this page starts with a percentage.
     */
    private fun gaugePercent(dump: String): String? {
        val line = dump.lineSequence().map { it.trim() }.firstOrNull {
            Regex("^[0-9]+(?:\\.[0-9]+)?%$").matches(it) ||
                Regex("^[0-9]+(?:\\.[0-9]+)?%\\s+Utilization").containsMatchIn(it)
        } ?: return null
        return Regex("^[0-9]+(?:\\.[0-9]+)?%").find(line)?.value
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
    /**
     * The live-load deflection row: present, naming the l/360 limit for this span, and under it.
     *
     * The value itself is deliberately NOT pinned. 24.2.2's number is the output of the Ie/Mcr/Ma chain, and a number
     * this test cannot derive by hand is a number it must not pin - pinning one is how the SBC pair came to be
     * expected on an ACI page in the first place. The exact values for 1a and 2a are owed to a hand-check of that
     * chain, tracked as its own row against the slab lane; until it lands, this asserts the meaning of the case
     * (the row exists and the deflection is under the limit) rather than a number nobody has verified. The value it
     * saw is written beside the case, so a move shows up in the artifact without failing the run.
     */
    private fun expectLiveDeflectionUnderLimit(case: String) {
        val line = k.lastDump.lineSequence().firstOrNull { it.contains("\u0394 = ") }
        if (line == null) {
            k.failures += "EXPECT $case: the page prints no live-deflection row"
            return
        }
        note("$case-deflection", line.trim())
        val numbers = Regex("([0-9]+\\.[0-9]+) mm").findAll(line).map { it.groupValues[1] }.toList()
        if (numbers.size < 2) {
            k.failures += "EXPECT $case: the deflection row is not readable as value vs limit: " + line.trim()
            return
        }
        val value = numbers[0].toDoubleOrNull()
        val limit = numbers[1].toDoubleOrNull()
        if (value == null || limit == null) {
            k.failures += "EXPECT $case: the deflection row is not readable: " + line.trim()
            return
        }
        if (limit != 20.83) {
            k.failures += "EXPECT $case: the deflection limit reads $limit mm, not l/360 = 20.83 mm for the 7.5 m span"
        }
        if (value > limit) {
            k.failures += "EXPECT $case: live deflection $value mm is over the $limit mm limit (" + line.trim() + ")"
        }
    }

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
            // 833.1 / 708.0 is the ACI 318 5.3.1 pair on this fixture, hand-computed: wu = 1.2 x 8.25 + 1.6 x 3.0 =
            // 14.70, q = 14.70 x 6.0 x 7.5 = 661.5 kN, Msc,X = 0.035 x 4.8 x 7.5 x 5.6^2 = 39.51 and Msc,Y =
            // 0.035 x 4.8 x 6.0 x 7.1^2 = 50.81 kN.m, d = 213 gives bo = 2452 and a corner stress of 1.5952 MPa, so
            // Vu = 1.5952 x 2452 x 213/1000 = 833.1 kN, against phi Vc = 0.75 x 0.33 sqrt(30) = 1.3556 MPa ->
            // 708.0 kN. The 931.6 this replaced was 1.4D + 1.7L, the SBC pair, on an ACI page.
            k.expect("1a", "833.1 / 708.0 kN", "ACI 318-14 evaluated from SBC 304-CR-18 text")
            expectLiveDeflectionUnderLimit("1a")
            expectGauge("1a")
        }
        k.step("2-ecp-unsafe") {
            k.tapClickable(hasText("ECP 203")); k.setField("Slab Thk (mm)", "150"); design("2")
            // Vu is the load side and does not involve the depth. Vc is the punching capacity at the mean of the two
            // directions' depths: X top phi16 gives 150 - 25 - 8 = 117, the phi20 below it gives 150 - 25 - 16 - 10 = 99,
            // so d = 108, bo = 4(400 + 108) = 2032, lambda_s = 1, qcup = 0.316 sqrt(20) = 1.4132 (Eq 4-46-c governs),
            // and Vc = 1.4132 x 2032 x 108 / 1000 = 310.1 kN. The old 349.1 was the same formula at d = 119, the
            // constant phi12/2 depth this branch replaced.
            k.expect("2", "665.0 / 310.1", "FAIL", "71.42", "30.00")
            expectGaugeAbove("2", 100.0)
            k.expectAbsent("2", "the punching section d/2 beyond the reinforced zone")
            k.export("2-ecp-failing", k.L("PDF Report"))
            utilisationMatches("2-ecp-failing", k.lastDump, pdfText("2-ecp-failing"))
        }
        k.step("2-sbc") { k.tapClickable(hasText("SBC 304")); design("2s"); k.expect("2s", "813.6 / 314.3", "FAIL", "17.96", "20.83") }
        k.step("2-aci") {
            k.tapClickable(hasText("ACI 318")); design("2a")
            // 735.3 / 314.3 on the same hand arithmetic: wu = 1.2 x 5.75 + 1.6 x 3.0 = 11.70, q = 526.5 kN,
            // d = 113 gives bo = 2052, Vu = 735.3 kN against phi Vc = 314.3 kN. The 813.6 was the SBC pair.
            k.expect("2a", "735.3 / 314.3", "FAIL", "20.83")
            expectLiveDeflectionUnderLimit("2a")
        }
        k.step("3-ecp-pair") {
            k.tapClickable(hasText("ECP 203")); k.setField("Slab Thk (mm)", "250"); design("3a"); k.expect("3a", "10.06")
            // Same arithmetic at 300 mm: X top phi12 gives 300 - 25 - 6 = 269, the phi14 below it gives
            // 300 - 25 - 12 - 7 = 256, so d = 262.5, bo = 4(400 + 262.5) = 2650, qcup = 1.4132 again, and
            // Vc = 1.4132 x 2650 x 262.5 / 1000 = 983.1 kN. The old 1017.3 was the phi12/2 constant at d = 269.
            k.setField("Slab Thk (mm)", "300"); design("3b"); k.expect("3b", "936.7 / 983.1 kN", "6.23"); k.shot("3b-viewall")
            expectGauge("3b")
        }
        k.step("3-sbc") {
            k.tapClickable(hasText("SBC 304")); design("3s")
            k.expect("3s", "995.1 / 945.5 kN", "0.43"); expectGauge("3s")
        }
        k.step("3-aci") {
            k.tapClickable(hasText("ACI 318")); design("3ac")
            // 886.3 / 945.5: wu = 1.2 x 9.50 + 1.6 x 3.0 = 16.20, q = 729.0 kN, d = 263 gives bo = 2652,
            // Vu = 886.3 kN against phi Vc = 945.5 kN. The 995.1 was the SBC pair.
            k.expect("3ac", "886.3 / 945.5 kN"); expectLiveDeflectionUnderLimit("3ac"); expectGauge("3ac")
        }
        k.finish()
    }
}
