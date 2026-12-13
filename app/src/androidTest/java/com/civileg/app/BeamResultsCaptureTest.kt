package com.civileg.app

import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import org.junit.Rule
import org.junit.Test
import java.io.File

/**
 * The beam results screen as it renders, one frame per viewport at the device's own resolution.
 *
 * Main's condition for the input-form work was that the results screen is untouched. A frame of the top of the page
 * cannot show that, and neither can a diff alone: this walks the results from the design button down and writes a
 * frame per viewport plus the page's text with its positions, so the economy card, the preliminary line, the PDF and
 * save controls, the numbered formulas, the drawing with its chips and the analysis tiles can each be seen.
 *
 * No assertions: the shape is read by a person. A test that asserted "the card exists" would pass on a card with the
 * wrong content, which is the failure mode this exists to catch.
 */
class BeamResultsCaptureTest {

    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private val k by lazy { SampleKit(rule, "beamresults") }

    @Test
    fun theResultsScreenIsCapturedFromTheDesignButtonDown() {
        k.open("home_beam")

        // The page opens with no steel grade chosen, so the first design refuses by name. Pressing it first, then
        // choosing the grade and pressing again, is the sequence BeamValidationUiTest proved on this page; skipping
        // the first press left the form in its initial state and the results never appeared.
        k.tapClickable(k.R_("beam_design_now"))
        rule.waitForIdle()
        BeamGradePicker.select(rule)
        k.tapClickable(k.R_("beam_design_now"))

        // The results block replaces the empty state; wait for the header that only exists with a result.
        // A timeout here used to end the run with nothing but the exception: run 49058996176 failed at this line and
        // left no frame and no text, so a refusal, a stale press and a missing header all looked the same. The page's
        // own text and a frame are written before the wait fails, so the next timeout says which of the three it was.
        runCatching {
            rule.waitUntil(SampleKit.COMPOSE_WAIT_MS) {
                runCatching {
                    rule.onAllNodes(k.R_("beam_results_economy")).fetchSemanticsNodes().isNotEmpty()
                }.getOrDefault(false)
            }
        }.onFailure { e ->
            k.dump("beam-results-missing")
            k.shot("beam-results-missing")
            throw AssertionError(
                "no beam_results_economy header after design -> grade -> design in " +
                    (SampleKit.COMPOSE_WAIT_MS / 1000) + " s; the page's text at that moment is in " +
                    "beam-results-missing.txt and its frame in beam-results-missing.png",
                e
            )
        }
        k.dump("beam-results-before-walk")

        k.toTop()
        var previous = ""
        for (i in 1..14) {
            k.shot("beam-results-%02d".format(i))
            rule.onAllNodes(hasScrollAction())[0].performTouchInput {
                swipeUp(startY = height * 0.85f, endY = height * 0.15f, durationMillis = 250)
            }
            rule.waitForIdle()
            val now = k.screenTexts().joinToString("|")
            if (now == previous) break
            previous = now
        }
        k.dump("beam-results-rows")
        File(k.out, "beam-results-note.txt").writeText(
            "Frames beam-results-01 upward, top to bottom, at device resolution, walked from the top of the page past " +
                "the results. beam-results-rows.txt is the whole page's text with its positions."
        )
    }
}
