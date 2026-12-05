package com.civileg.app

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.Lifecycle
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.File

/**
 * Tank page sample cases for the closure audit: five evidenced states.
 * 1 = ECP ground default: incomplete basis. The page prints no status word for it; the utilization ring shows a dash.
 * 2 = ECP elevated + floor-support confirmed: the only fully assessed configuration.
 * 3 = circular. 4 = underground. 5 = stale: an input change after a result clears it.
 * Expected values are the ECP engine's own doubles (JVM run) put through the screen formats.
 */
class TankSampleUiTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val k by lazy { SampleKit(rule, "tank") }

    /**
     * A DXF export ends in an ACTION_VIEW intent. If nothing intercepts it the viewer opens for real, takes the screen,
     * and every later step fails with "No compose hierarchies found" while the app is simply not in front. The monitor is
     * a field so it survives the whole case and is dropped in @After, the way BeamValidationUiTest holds its PDF monitor.
     */
    private val viewer = android.app.Instrumentation.ActivityMonitor(
        android.content.IntentFilter(android.content.Intent.ACTION_VIEW), null, true)

    @Before fun watchViewerIntents() {
        InstrumentationRegistry.getInstrumentation().addMonitor(viewer)
    }

    @After fun dropViewerMonitor() {
        runCatching { InstrumentationRegistry.getInstrumentation().removeMonitor(viewer) }
    }

    private fun hasScrollableRoot(): Boolean = runCatching {
        rule.onAllNodes(hasScrollAction()).fetchSemanticsNodes().isNotEmpty()
    }.getOrDefault(false)

    /** Waits until MainActivity is resumed again with a compose root attached, and names the cause when it is not. */
    private fun awaitAppInFront(ms: Long) {
        runCatching { rule.waitUntil(ms) { rule.activityRule.scenario.state == Lifecycle.State.RESUMED && hasScrollableRoot() } }
        assertTrue(
            "MainActivity is not in front after the DXF export: state=" + rule.activityRule.scenario.state +
                ", compose root with a scrollable node=" + hasScrollableRoot() + ". The DXF viewer opened and took the screen.",
            rule.activityRule.scenario.state == Lifecycle.State.RESUMED && hasScrollableRoot()
        )
    }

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
        // The file lands before the app fires ACTION_VIEW. Wait for MainActivity to be resumed again before the next step
        // reads the screen, so a viewer that did open is reported as itself instead of as a missing compose hierarchy.
        awaitAppInFront(15_000)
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
            k.expect("1", "–",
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
            k.expect("2", "Utilization of assessed checks",
                "300 mm", "275 mm", "26.5 kN/m²", "7Ø12", "8Ø10/m'",
                "Floor Support Confirmation", "50.06 / 192.48", "173.38 / 200.00", "0.24 / 0.19",
                "Tank calculation steps")
            k.export("2-ecp-elevated", k.L("PDF Report"))
        }
        k.step("3-ecp-circular") {
            k.tapClickable(k.L("Ground Tank"))
            k.tapClickable(k.L("Circular"))
            k.setField("Height (m)", "3.5")
            k.setField("Steel fy (MPa)", "400")
            design("3")
            k.expect("3", "–",
                "300 mm", "450 mm", "31.4 kN/m²", "9Ø14",
                "Base One-Way Shear", "78.38 / 280.49")
            k.expectAbsent("3", "Wall Shear")
        }
        k.step("4-ecp-underground") {
            k.tapClickable(k.L("Underground Tank"))
            design("4")
            k.expect("4", "–",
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
}
