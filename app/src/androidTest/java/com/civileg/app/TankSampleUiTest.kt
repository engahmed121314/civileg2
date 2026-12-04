package com.civileg.app

import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.core.os.LocaleListCompat
import org.junit.Rule
import org.junit.Test
import java.io.File

/**
 * Tank page sample cases for the closure audit: five evidenced states.
 * 1 = ECP ground default: NOT ASSESSED, the honest and most important state.
 * 2 = ECP elevated + floor-support confirmed: the only fully assessed configuration.
 * 3 = circular. 4 = underground. 5 = stale: an input change after a result clears it.
 * Expected values are the ECP engine's own doubles (JVM run) put through the screen formats.
 *
 * Cases 6 and 7 are the tank design-notes sample: 6 is the 100 m3 sample tank whose numbers the
 * hand check in ECPGroundTankHandCheckTest pins (5.0 m side, 4.0 m water depth, wall 350 mm,
 * floor 500 mm, floor 8 dia 12/m, wall vertical 5 dia 12/m, Stage I floor 1.40/1.80 MPa,
 * Stage II floor 904.78/831.87 mm2/m), with the Arabic pass over the same sample; 7 changes only
 * the capacity to 50 m3 and asserts the dependent values move (floor 400 mm, 6 dia 12/m,
 * Stage II floor 678.58/641.85 mm2/m) - the input-change proof that every result follows the inputs.
 * Evidence shape (same as flatslab/strip on master): the default case exports the PDF its page
 * PNGs and text are derived from, the input-change case gives the before/after dump pair, and
 * finish() writes failures.txt.
 */
class TankSampleUiTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val k by lazy { SampleKit(rule, "tank") }

    private fun design(case: String) {
        // Same wait-the-screen-moved pattern as FlatSlabSampleUiTest: the previous case's result
        // satisfies any text wait, so capture texts first and wait for a change before dumping.
        val before = k.screenTexts()
        k.tapClickable(k.L("Design Tank Now"))
        k.waitTextChanged(before)
        k.toTop(); k.shot("$case-viewall"); k.dump("$case-result")
    }

    /** DXF lands in Documents/DXF/ (DxfQuickExport), one level below the dir SampleKit.export watches. */
    private fun exportDxf(name: String) {
        val dir = File(k.context.getExternalFilesDir(android.os.Environment.DIRECTORY_DOCUMENTS), "DXF")
        val existing = dir.listFiles()?.map { it.name }?.toSet() ?: emptySet()
        // The icon content description is R.string.drawing_export_dxf_desc, localized, so match it by resource.
        k.tapClickable(k.RD("drawing_export_dxf_desc"))
        val deadline = System.currentTimeMillis() + 30000
        var f: File? = null
        while (System.currentTimeMillis() < deadline) {
            f = dir.listFiles()?.filter { it.extension == "dxf" && it.name !in existing && it.length() > 100 }
                ?.maxByOrNull { it.lastModified() }
            if (f != null) break
            android.os.SystemClock.sleep(1000)
        }
        if (f == null) { k.failures += "EXPORT $name: no .dxf file appeared in Documents/DXF within 30s"; return }
        android.os.SystemClock.sleep(1500)
        f.copyTo(File(k.out, "$name.dxf"), overwrite = true)
    }

    @Test fun tankOwnerCases() {
        k.open("home_tank")
        k.step("1-ecp-ground-default") {
            // The tank screen renders the code row from R.string.design_code_ecp, so the chip reads "Egyptian Code"
            // in English and "الكود المصري" in Arabic - never "ECP 203". k.L matches either locale, as the raft and
            // strip samples already do.
            k.tapClickable(k.L("Egyptian Code"))
            design("1")
            k.expect("1", "Not assessed: outside the sourced scope",
                "350 mm", "250 mm", "31.4 kN/m²", "8Ø12", "10Ø10/m'",
                "Wall Shear", "70.32 / 228.26", "0.23 / 0.21",
                "Tank calculation steps", "23.275 m³", "2793.0 kg")
            k.export("1-ecp-ground", k.L("PDF Report"))
            exportDxf("1-ecp-ground")
        }
        k.step("2-ecp-elevated-confirmed") {
            k.tapClickable(k.L("Elevated Tank"))
            k.setField("Height (m)", "3.0")
            k.setField("Steel fy (MPa)", "350")
            k.setChecked(k.L("I confirm the floor is a slab carried on all four walls with equal fixity both ways (ECP elevated rectangular tank)"), true)
            design("2")
            k.expect("2", "Caution: Preliminary Design Only",
                "300 mm", "275 mm", "26.5 kN/m²", "7Ø12", "8Ø10/m'",
                "Floor Support Confirmation", "50.06 / 192.48", "173.38 / 200.00", "0.24 / 0.19",
                "Tank calculation steps")
            k.expectAbsent("2", "Not assessed: outside the sourced scope")
            k.export("2-ecp-elevated", k.L("PDF Report"))
        }
        k.step("3-ecp-circular") {
            k.tapClickable(k.L("Ground Tank"))
            k.tapClickable(k.L("Circular"))
            k.setField("Height (m)", "3.5")
            k.setField("Steel fy (MPa)", "400")
            design("3")
            k.expect("3", "Not assessed: outside the sourced scope",
                "300 mm", "450 mm", "31.4 kN/m²", "9Ø14",
                "Base One-Way Shear", "78.38 / 280.49")
            k.expectAbsent("3", "Wall Shear")
        }
        k.step("4-ecp-underground") {
            k.tapClickable(k.L("Underground Tank"))
            design("4")
            k.expect("4", "Not assessed: outside the sourced scope",
                "350 mm", "250 mm", "31.4 kN/m²", "8Ø12", "Wall Shear")
            k.expectAbsent("4", "Uplift Safety Factor")
        }
        k.step("5-stale-clear") {
            k.tapClickable(k.L("Ground Tank"))
            design("5a")
            k.expect("5a", "250 mm", "23.275 m³", "Tank calculation steps")
            k.setField("Capacity (m³)", "60.0")
            k.dump("5-stale")
            k.expectAbsent("5-stale", "Tank calculation steps", "PDF Report")
            design("5b")
            k.expect("5b", "275 mm", "26.374 m³", "8Ø12")
        }
        k.finish()
    }

    /** Case 6/7 design path: wait for the screen itself to move, then dump. */
    private fun designSample(case: String) {
        // Same wait-the-screen-moved pattern as FlatSlabSampleUiTest: waiting on "PDF Report" is
        // satisfied by the previous case's screen, so the dump could read a page that had not yet
        // replaced the old result. Wait for the screen itself to move, then dump; the dump walks
        // to the end of the page, safety-check rows included.
        val before = k.screenTexts()
        k.tapClickable(k.L("Design Tank Now"))
        k.waitTextChanged(before)
        k.toTop(); k.shot("$case-viewall"); k.dump("$case-result")
    }

    private fun sampleInputs(capacity: String) {
        k.tapClickable(hasText("ECP 203"))
        k.setField("Capacity (m³)", capacity)
        k.setField("Height (m)", "4.3")
        k.setField("Concrete fcu (MPa)", "25")
        k.setField("Steel fy (MPa)", "360")
    }

    @Test fun tankNotesSample() {
        k.open("home_tank")
        k.step("6-ecp-sample") {
            sampleInputs("100")
            designSample("6")
            k.expect("6",
                "Caution: Preliminary Design Only", "100%",
                "350 mm", "500 mm", "40.0 kN/m²",
                "5Ø12", "6Ø12/m'", "8Ø12", "provided 905 mm²/m at 120 mm spacing",
                "Stage I Water-Tightness (Floor midspan (water))", "1.40 / 1.80 MPa",
                "Stage II Steel (Floor (sec 1-1))", "904.78 / 831.87 mm2/m",
                // ECP one-way shear rows alongside the reference method: presence asserted here;
                // the value strings are pinned once the engine run prints them.
                "Wall One-Way Shear", "Floor One-Way Shear",
                "Tank calculation steps")
            k.scrollTo(hasText("Stage I Water-Tightness", substring = true)); k.shot("6-checks")
            k.export("6-ecp-sample", k.L("PDF Report"))
        }
        k.step("6-ar-frames") {
            runCatching {
                rule.runOnUiThread { AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags("ar")) }
                rule.activityRule.scenario.recreate(); rule.waitForIdle()
                // recreate restores the tank page (nav state saved); inputs are re-set so the sample does not depend on field retention
                sampleInputs("100")
                k.tapClickable(k.L("Design Tank Now"))
                k.waitVisible(k.L("Tank calculation steps"), 30000)
                k.toTop(); k.shot("6-ar-viewall"); k.dump("6-ar-result")
                k.scrollTo(hasText("Stage I Water-Tightness", substring = true)); k.shot("6-ar-checks")
            }
            rule.runOnUiThread { AppCompatDelegate.setApplicationLocales(LocaleListCompat.getEmptyLocaleList()) }
            rule.activityRule.scenario.recreate(); rule.waitForIdle()
            k.open("home_tank")
        }
        k.finish()
    }

    @Test fun tankNotesInputChange() {
        k.open("home_tank")
        k.step("7-input-change") {
            sampleInputs("50")
            designSample("7")
            k.expect("7",
                "Caution: Preliminary Design Only",
                "400 mm", "provided 679 mm²/m at 160 mm spacing",
                "Stage II Steel (Floor (sec 1-1))", "678.58 / 641.85 mm2/m",
                "Wall One-Way Shear", "Floor One-Way Shear",
                "Tank calculation steps")
            k.expectAbsent("7", "500 mm")
            k.shot("7-viewall")
        }
        k.finish()
    }

    private fun circularInputs(capacity: String) {
        sampleInputs(capacity)
        k.tapClickable(hasText("Elevated Tank"))
        k.tapClickable(hasText("Circular"))
    }

    /**
     * Ports of the master closure-audit cases whose intent the old engine evidenced and which fail
     * on the model change: an evidence case is a promise that a state is checked, so each failing
     * case is re-evidenced here against the notes-based engine instead of being deleted. Old case 2
     * (elevated + confirmed support) -> case 5, old case 6 (underground, during-repair earth case)
     * -> case 6, old case 3 (ground circular; CASE3/4 above cover elevated circular) -> case 7,
     * old case 5 (stale result cleared on input change) -> case 8. Old case 1 (ground default) is
     * CASE1 above. Only deterministic values are pinned (thicknesses, pressures, concrete volumes,
     * the concrete-only wall shear row); engine-run steel stays presence-only.
     */
    @Test fun tankClosureAuditPorts() {
        k.open("home_tank")
        k.step("5-ecp-elevated-confirmed") {
            k.tapClickable(hasText("ECP 203"))
            k.tapClickable(hasText("Elevated Tank"))
            k.setField("Capacity (m³)", "50.0")
            k.setField("Height (m)", "3.0")
            k.setField("Concrete fcu (MPa)", "30")
            k.setField("Steel fy (MPa)", "350")
            k.setChecked(k.L("I confirm the floor is a slab carried on all four walls with equal fixity both ways (ECP elevated rectangular tank)"), true)
            design("10")
            k.expect("10",
                "Caution: Preliminary Design Only",
                "300 mm", "275 mm", "26.5 kN/m²", "7Ø12",
                "Floor Support Confirmation", "Wall Shear Capacity", "50.06 / 192.48",
                "Base One-Way Shear", "Tank calculation steps")
            k.expectAbsent("10", "Not assessed: outside the sourced scope")
            k.export("5-ecp-elevated-confirmed", k.L("PDF Report"))
        }
        k.step("6-ecp-underground") {
            k.tapClickable(hasText("Underground Tank"))
            sampleInputs("100")
            design("11")
            k.expect("11",
                "Caution: Preliminary Design Only",
                "350 mm", "500 mm", "40.0 kN/m²",
                "Stage II Steel (Wall span, earth case (water))",
                "Wall One-Way Shear", "Floor One-Way Shear",
                "Tank calculation steps")
            k.expectAbsent("11", "Not assessed: outside the sourced scope", "Uplift, empty tank (user GWT)")
        }
        k.step("7-ecp-circular-ground") {
            k.tapClickable(hasText("Ground Tank"))
            k.tapClickable(hasText("Circular"))
            sampleInputs("100")
            design("12")
            k.expect("12",
                "Caution: Preliminary Design Only",
                "500 mm", "40.0 kN/m²",
                "Stage II Ring Steel (Wall ring at max tension)",
                "Wall One-Way Shear", "Floor One-Way Shear",
                "Tank calculation steps")
            k.expectAbsent("12", "Not assessed: outside the sourced scope", "Base One-Way Shear")
        }
        k.step("8-stale-clear") {
            k.tapClickable(hasText("Rectangular"))
            k.setField("Capacity (m³)", "50.0")
            k.setField("Height (m)", "3.5")
            k.setField("Concrete fcu (MPa)", "30")
            k.setField("Steel fy (MPa)", "400")
            design("13a")
            k.expect("13a", "400 mm", "1.997 m³", "Tank calculation steps")
            k.setField("Capacity (m³)", "60.0")
            k.dump("8-stale")
            k.expectAbsent("8-stale", "Tank calculation steps", "PDF Report")
            design("13b")
            k.expect("13b", "400 mm", "2.188 m³", "Tank calculation steps")
        }
        k.finish()
    }

    /**
     * Circular sample (ECP elevated circular tank, the tank design notes' circular method). CASE3 is
     * the notes' circular Example 1 (D = 5 m, water depth 4.0 m, fcu 25, fy 360; capacity 78.54 m3 at
     * height 4.3 m): wall 350 mm, floor 300 mm, ring 5 dia 10/m each face, wall vertical 7 dia 12/m,
     * floor 9 dia 12/m - the numbers pinned by ECPCircularTankHandCheckTest. CASE4 changes only the
     * capacity to 50.27 m3 (D = 4 m) and asserts the results move (wall 300 mm, vertical 5 dia 12/m,
     * floor 6 dia 12/m): the input-change proof for the circular path.
     */
    @Test fun circularSampleAndInputChange() {
        k.open("home_tank")
        k.step("3-ecp-circular-sample") {
            circularInputs("78.54")
            design("8")
            k.expect("8",
                "Caution: Preliminary Design Only", "100%",
                "350 mm", "300 mm", "40.0 kN/m²",
                "5Ø10", "7Ø12", "9Ø12",
                "provided 393 mm²/m at 200 mm spacing", "provided 1018 mm²/m at 110 mm spacing",
                "Stage I Water-Tightness (Wall base VL (water))", "1.51 / 1.76 MPa",
                "Stage II Steel (Wall base VL (water))", "791.68 / 710.37 mm2/m",
                "Stage II Ring Steel (Wall ring at max tension)", "785.40 / 785.40 mm2/m",
                "Stage II Steel (Floor center (water))", "1017.88 / 916.79 mm2/m",
                "Wall One-Way Shear", "Floor One-Way Shear",
                "Tank calculation steps")
            k.scrollTo(hasText("Stage II Ring Steel", substring = true)); k.shot("8-checks")
            k.export("3-ecp-circular-sample", k.L("PDF Report"))
        }
        k.step("4-input-change") {
            circularInputs("50.27")
            design("9")
            k.expect("9",
                "Caution: Preliminary Design Only",
                "300 mm", "5Ø12", "6Ø12",
                "provided 679 mm²/m at 160 mm spacing",
                "Stage II Steel (Floor center (water))", "678.58 / 621.16 mm2/m",
                "Wall One-Way Shear", "Floor One-Way Shear",
                "Tank calculation steps")
            k.expectAbsent("9", "350 mm")
            k.shot("9-viewall")
        }
        k.finish()
    }
}
