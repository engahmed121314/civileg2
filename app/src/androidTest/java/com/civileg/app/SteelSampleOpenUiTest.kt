package com.civileg.app

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * The steel design page opens, draws, and can be framed and dumped.
 *
 * This is deliberately not one of the page's checks. It exists so the harness has a steel page to read at all: until
 * now no instrumentation test could reach it, which is why the page has had no device evidence. A steel test that
 * cannot open the page proves nothing, and a registration that only matched a title would let the next steel test pass
 * over an empty screen, so this case also requires the page's own content in the dump: the five tab labels and the
 * default tab's action.
 *
 * The page's top bar renders home_steel ("Steel Structures"), not screen_steel_title ("Steel Structure Design"), which
 * appears nowhere in app code outside the strings files. SampleKit's destinationTitles records that, so open() itself
 * fails the case if the tap does not land on the steel page.
 */
class SteelSampleOpenUiTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val k by lazy { SampleKit(rule, "steel") }

    @Test fun theSteelPageOpensAndDrawsItsOwnContent() {
        k.open("home_steel")
        k.shot("steel-open")
        val d = k.dump("steel-open")

        assertTrue("the steel page's title must be on the page: ${d.take(400)}", d.contains("Steel Structures"))
        // The five tabs the page renders, in the order it renders them.
        listOf("Industrial Warehouse", "Member Design", "Connections", "Baseplate", "Structure & BOM").forEach { tab ->
            assertTrue("the steel page's \"$tab\" tab must be drawn: ${d.take(600)}", d.contains(tab))
        }
        // The default tab is the warehouse design, and this is its own action: the page is not just its frame.
        assertTrue("the warehouse tab's own action must be drawn: ${d.take(800)}", d.contains("Analyze Warehouse"))

        k.finish()
    }
}
