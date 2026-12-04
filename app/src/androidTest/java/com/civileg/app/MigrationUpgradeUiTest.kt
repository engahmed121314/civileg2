package com.civileg.app

import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Rule
import org.junit.Test
import java.io.File

/**
 * Runs on the NEW build after it was installed over the version-14 build. It never creates a project: it opens the
 * project the version-14 build saved, its saved design and the 2D plan screen, with a frame at each step, and writes
 * a PASS or FAIL line for each step to upgrade-ui-steps.txt. It fails at the end if any step failed.
 */
class MigrationUpgradeUiTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val kit by lazy { SampleKit(rule, "upgrade") }
    private val project = "Upgrade seed project"
    private val design = "ST-upgrade-seed"
    private val failed = ArrayList<String>()

    private fun step(name: String, block: () -> Unit) {
        val line = try { block(); "PASS ui step: $name" } catch (t: Throwable) {
            failed.add(name); "FAIL ui step: $name: ${t.javaClass.simpleName} ${t.message?.replace('\n', ' ')?.take(200)}"
        }
        File(kit.out, "upgrade-ui-steps.txt").appendText(line + "\n")
    }
    private fun settle(ms: Long = 2500) { rule.waitForIdle(); Thread.sleep(ms); rule.waitForIdle() }
    private fun tab(vararg names: String): Boolean {
        for (n in names) if (runCatching { kit.tap(kit.R_(n)); true }.getOrDefault(false)) return true
        return false
    }

    @Test(timeout = 600_000) fun afterUpgradeOpensPages() {
        kit.declineDonation()
        step("projects list lists the carried-over project") {
            check(tab("nav_more_hub", "nav_more")) { "more tab not reachable" }
            kit.tap(kit.R_("nav_projects")); settle()
            kit.shot("03-projects-after-upgrade"); kit.dump("03-projects-after-upgrade")
            check(kit.exists(hasText(project))) { "project '$project' is not listed" }
        }
        step("project page opens and lists the saved design") {
            kit.tapClickable(hasText(project)); settle()
            kit.shot("04-project-page"); kit.dump("04-project-page")
            check(kit.exists(hasText(design))) { "design '$design' not on the project page" }
        }
        step("saved design opens its stored result") {
            kit.tapClickable(hasText(design)); settle()
            kit.shot("05-stored-result")
            androidx.test.espresso.Espresso.pressBack(); rule.waitForIdle()
        }
        step("2D plan screen opens from the tools hub") {
            androidx.test.espresso.Espresso.pressBack(); rule.waitForIdle()
            check(tab("toolbox_title", "nav_tools_hub", "nav_tools")) { "tools tab not reachable" }
            settle(1500)
            kit.tap(kit.R_("plan2d_title")); settle()
            kit.shot("06-plan-first-screen"); kit.dump("06-plan-first-screen")
        }
        step("2D plan screen opens for the carried-over project") {
            kit.tapClickable(hasText(project)); settle()
            kit.shot("07-plan-for-project"); kit.dump("07-plan-for-project")
        }
        if (failed.isNotEmpty()) throw AssertionError("upgrade UI steps failed: $failed")
    }
}
