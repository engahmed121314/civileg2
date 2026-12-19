package com.civileg.app

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File

/**
 * A page whose result only exists after a design run, photographed after that run.
 *
 * Every capture this suite had before this file shoots a page in its initial state: TypographySampleUiTest says so in
 * its own scope line ("initial state only (no calculation run)"), and the sweep's page() opens a page the same way. So
 * for a page whose value is its result, the artifact proves the form renders and proves nothing about the design - which
 * is how two rows sat unclosable on evidence while their unit tests were green.
 *
 * The shape: open the page, fill what the design needs, press design, wait for the block that only exists with a
 * result, then frame it. Modelled on BeamResultsCaptureTest, which proved the shape on the beam results screen.
 *
 * Each case also asserts something about what it captured, so the case is evidence rather than a picture: the card that
 * carries the drawing has to be reached, the frame has to be written and non-trivial in size, and the page text has to
 * carry a bar callout. A frame on its own cannot tell a drawing from an empty card.
 */
class DesignResultCaptureTest {

    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private val k by lazy { SampleKit(rule, "designresults") }

    /** A frame smaller than this is a blank or one-colour screen; the smallest real page frame here is about 40 kB. */
    private val minFrameBytes = 12_000L

    private fun assertFrameIsEvidence(name: String) {
        val f = File(k.out, "$name.png")
        assertTrue("$name: no frame was written at all", f.exists())
        assertTrue(
            "$name: the frame is ${f.length()} bytes, which is a blank screen rather than a drawing",
            f.length() >= minFrameBytes
        )
    }

    @Test
    fun theIsolatedFootingDrawingIsCapturedAfterADesignRun() {
        k.open("home_footing")

        // The page opens on the isolated type with the fields blank; these are the six the design needs, and the cover
        // is deliberately left blank so the page uses its own default rather than a number this test invented.
        k.setField("Column Length (mm)", "600")
        k.setField("Column Width (mm)", "300")
        k.setField("Concrete fcu (MPa)", "25")
        k.setField("Steel fy (MPa)", "360")
        k.setField("Axial Load Pu1 (kN)", "1200")
        k.setField("Soil Capacity (kN/m²)", "150")

        k.tapClickable(k.R_("footing_design_now"))

        // The drawing card only exists with a result. A timeout here is three different failures - a refusal, a press
        // that did not land, a result that never appeared - so the page's text and a frame are written first and the
        // failure says which artifact holds them.
        runCatching { k.scrollTo(k.R_("footing_drawing_title")) }.onFailure { e ->
            k.dump("footing-drawing-missing")
            k.shot("footing-drawing-missing")
            throw AssertionError(
                "no footing drawing card after filling the six design inputs and pressing design. The page's text at " +
                    "that moment is footing-drawing-missing.txt and its frame footing-drawing-missing.png, both under " +
                    "designresults/ in the actual-drawing-samples artifact.",
                e
            )
        }

        k.shotCard("footing-drawing", k.R_("footing_drawing_title"))
        k.dump("footing-drawing-text")
        assertFrameIsEvidence("footing-drawing")

        // The text half: a drawing card with no bar callout on it is an empty frame. The page prints its reinforcement
        // as diameter-and-spacing, so a bar line carries the diameter sign or the word for it.
        val text = k.screenTexts().joinToString(" | ")
        val hasBarLine = text.contains("Ø") || text.contains("dia") || text.contains("T1") || text.contains("@")
        assertTrue(
            "the footing drawing was captured but the page carries no bar callout, so the frame is a card and not a " +
                "reinforcement drawing. Page text: $text",
            hasBarLine
        )

        k.write(
            "designresults-note.txt",
            "footing-drawing.png is the isolated footing's reinforcement card, framed after a design run on the inputs " +
                "above (600 x 300 column, fcu 25, fy 360, Pu 1200 kN, soil 150 kN/m2, cover left at the page default). " +
                "footing-drawing-text.txt is the whole page's text at that moment, so the card's contents can be read " +
                "without the frame.\n"
        )
    }
}
