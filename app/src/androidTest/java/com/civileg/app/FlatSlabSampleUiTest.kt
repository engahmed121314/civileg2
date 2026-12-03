package com.civileg.app

import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.core.os.LocaleListCompat
import org.junit.Rule
import org.junit.Test

/** Flat slab owner spec (post drawing-patch): CASE1 ECP/SBC/ACI defaults, CASE2 t=150, CASE3 t 250->300. Frames per case, PDFs for ECP default and ECP failing. */
class FlatSlabSampleUiTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val k by lazy { SampleKit(rule, "flatslab") }

    private fun design(case: String) {
        k.tapClickable(k.L("Design Flat Slab"))
        k.waitVisible(k.L("PDF Report") or hasText("FAIL", substring = true), 30000)
        k.toTop(); k.shot("$case-viewall"); k.dump("$case-result")
    }

    @Test fun flatSlabOwnerCases() {
        k.open("home_flat_slab")
        k.step("1-ecp-default") {
            k.tapClickable(hasText("ECP 203")); k.tapClickable(hasText("INTERIOR"))
            k.setField("Slab Thk (mm)", "250"); design("1")
            k.expect("1", "مقطع الثقب على d/2 بعد منطقة التسليح",
                "10.06", "30.00", "Punching, concrete only (Eq 4-46): studs required", "Punching shear with studs (Eq 4-47)",
                "جدول حصر حديد البلاطة المسطحة")
            k.tapClickable((k.L("Plan View") or hasText("مسقط أفقي"))); k.shot("1-plan"); k.tapClickable(k.L("View All"))
            // Drawing frame: only after the English page is up (PDF Report) and the View All chip is on screen.
            k.waitVisible(k.L("PDF Report")); k.scrollTo(k.L("View All")); rule.waitForIdle(); android.os.SystemClock.sleep(1000)
            k.shot("1-drawing-viewall-en")
            k.export("1-ecp-default", k.L("PDF Report"), waitMs = 120000)
            k.export("1-ecp-dxf", hasText("DXF"), ext = "dxf", waitMs = 30000)
            rule.waitForIdle(); repeat(3) { k.heal() }; android.os.SystemClock.sleep(1500)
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
                k.tapClickable(k.L("View All")); k.scrollTo(k.L("View All")); rule.waitForIdle(); android.os.SystemClock.sleep(1000)
                k.shot("1-ar-drawing-viewall")
            }
            rule.runOnUiThread { AppCompatDelegate.setApplicationLocales(LocaleListCompat.getEmptyLocaleList()) }
            rule.activityRule.scenario.recreate(); rule.waitForIdle()
            k.open("home_flat_slab")
        }
        k.step("1-sbc") {
            k.tapClickable(hasText("SBC 304")); design("1s")
            k.expect("1s", "99%", "Utilization Ratio", "931.6 / 708.0 kN", "Table 22.6.5.2", "22.6.6", "22.6.8", "1.52", "20.83", "جدول حصر الحديد وكمية الحديد غير مُصدَرة")
            k.tapClickable((k.L("Plan View") or hasText("مسقط أفقي"))); k.shot("1s-plan"); k.tapClickable(k.L("View All"))
        }
        k.step("1-aci") {
            k.tapClickable(hasText("ACI 318")); design("1a")
            k.expect("1a", "99%", "931.6 / 708.0 kN", "1.52", "ACI 318-14 evaluated from SBC 304-CR-18 text")
        }
        k.step("2-ecp-unsafe") {
            k.tapClickable(hasText("ECP 203")); k.setField("Slab Thk (mm)", "150"); design("2")
            k.expect("2", "665.0 / 349.1", "FAIL", "238%", "71.42", "30.00")
            k.expectAbsent("2", "the punching section d/2 beyond the reinforced zone")
            k.export("2-ecp-failing", k.L("PDF Report"), waitMs = 120000)
        }
        k.step("2-sbc") { k.tapClickable(hasText("SBC 304")); design("2s"); k.expect("2s", "813.6 / 314.3", "FAIL", "17.96", "20.83") }
        k.step("2-aci") { k.tapClickable(hasText("ACI 318")); design("2a"); k.expect("2a", "813.6 / 314.3", "FAIL", "17.96", "20.83") }
        k.step("3-ecp-pair") {
            k.tapClickable(hasText("ECP 203")); k.setField("Slab Thk (mm)", "250"); design("3a"); k.expect("3a", "10.06")
            k.setField("Slab Thk (mm)", "300"); design("3b"); k.expect("3b", "99%", "936.7 / 1017.3 kN", "6.23"); k.shot("3b-viewall")
        }
        k.step("3-sbc") { k.tapClickable(hasText("SBC 304")); design("3s"); k.expect("3s", "99%", "995.1 / 945.5 kN", "0.43") }
        k.step("3-aci") { k.tapClickable(hasText("ACI 318")); design("3ac"); k.expect("3ac", "99%", "995.1 / 945.5 kN", "0.43") }
        k.step("4-en-locale-drawing") {
            rule.runOnUiThread { AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags("en")) }
            rule.activityRule.scenario.recreate(); rule.waitForIdle()
            k.open("home_flat_slab")
            k.tapClickable(hasText("ECP 203")); k.tapClickable(hasText("INTERIOR")); k.setField("Slab Thk (mm)", "250")
            k.tapClickable(hasText("Design Flat Slab"))
            k.waitVisible(hasText("PDF Report"), 30000)
            k.tapClickable(hasText("View All")); k.scrollTo(hasText("View All")); rule.waitForIdle(); android.os.SystemClock.sleep(1000)
            k.shot("4-en-drawing-viewall")
            rule.runOnUiThread { AppCompatDelegate.setApplicationLocales(LocaleListCompat.getEmptyLocaleList()) }
        }
        k.finish()
    }
}
