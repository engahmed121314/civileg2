package com.civileg.app

import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Rule
import org.junit.Test

/**
 * The harness's entry points fail, by name, when the page has nothing that matches.
 *
 * Why this test exists: setField, clearField and pick used to index `onAllNodes(m)[0]` and let Compose's own assertion
 * out when nothing matched - a message about a semantics node, in the matcher's words, not about the field the case
 * wanted and not in the language the page was drawn in. tapClickable and waitVisible already named their target. This
 * pins all five, because a change to the harness that puts a quiet return back has to fail here rather than leave every
 * page case green - which is what "a check that cannot fail proves nothing" means for the harness itself.
 *
 * It drives all five entry points against the app's real activity, with a tag no page carries, so what it asserts is
 * the failure of the entry point and not the shape of a fixture:
 *   tapClickable, waitVisible, setField, clearField, pick.
 *
 * Each case asserts three things: that it failed at all, that the failure is the harness's own sentence rather than the
 * framework's, and that the sentence carries the page's own words - the language the page was drawn in. A failure that
 * names only the matcher leaves the reader to guess whether the page is Arabic; a failure raised by Compose
 * ("assertExists") is indistinguishable from the harness naming nothing, which is why the cases require the entry
 * point's own prefix and the page-words clause rather than any AssertionError.
 */
class HarnessFailsOnMissingTargetTest {

    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    /** The tag no page carries, and the words every message must contain for the case to count as pinned. */
    private val absent = "no_such_target_a7f3"

    private fun kit() = SampleKit(rule, "harness-missing-target")

    /** What every message must carry: the page's own words, so a reader sees the language the page was drawn in. */
    private val pageClause = "The page shows:"

    private fun assertFailsByName(entryPoint: String, needle: String = absent, block: () -> Unit) {
        val message = try {
            block()
            null
        } catch (e: AssertionError) {
            e.message ?: ""
        } catch (e: Throwable) {
            // Not an AssertionError: the entry point threw something else, which is the defect - the harness has to
            // fail with its own words, not with whatever the framework happened to raise.
            throw AssertionError(
                entryPoint + ": expected the harness to fail with its own words and it threw " +
                    e.javaClass.simpleName + ": " + e.message
            )
        }
        if (message == null) {
            throw AssertionError(
                entryPoint + ": returned quietly with nothing on the page matching " + absent +
                    " - an entry point that acts on nothing is the quiet success this row is about"
            )
        }
        if (!message.contains(needle)) {
            throw AssertionError(
                entryPoint + ": failed without naming what it was waiting for (" + needle + "): " + message
            )
        }
        // The harness's own words, not Compose's: without this the case passes on "Failed: assertExists" because that
        // message happens to quote the matcher, which is the hole this row was opened for.
        if (!message.startsWith(entryPoint)) {
            throw AssertionError(
                entryPoint + ": failed in the framework's words rather than the harness's - the message has to start " +
                    "with the entry point's own name so a reader knows which step acted on nothing: " + message
            )
        }
        if (!message.contains(pageClause)) {
            throw AssertionError(
                entryPoint + ": failed without saying what the page was showing, so a case that named an English " +
                    "label on an Arabic page reads as a harness fault the reader cannot see: " + message
            )
        }
    }

    @Test
    fun setFieldNamesTheFieldItCouldNotFind() {
        assertFailsByName("setField") { kit().setField(absent, "1") }
    }

    @Test
    fun clearFieldNamesTheFieldItCouldNotFind() {
        assertFailsByName("clearField") { kit().clearField(absent) }
    }

    @Test
    fun pickNamesTheFieldItCouldNotFind() {
        assertFailsByName("pick") { kit().pick(absent, absent) }
    }

    @Test
    fun tapClickableNamesTheControlItCouldNotFind() {
        assertFailsByName("tapClickable") { kit().tapClickable(hasTestTag(absent)) }
    }

    @Test
    fun waitTextChangedFailsWhenThePageDoesNotRespond() {
        // The page's text as it stands, waited on with nothing changed: the wait has to fail, and its message has to
        // say that the page did not respond rather than that a condition was not met. Ten call sites used to ignore
        // this function's answer, which is why it now returns Unit.
        val before = kit().screenTexts()
        assertFailsByName("waitTextChanged", "did not change") { kit().waitTextChanged(before, 1_000) }
    }

    @Test
    fun theEntryPointIsNamedAndNotTheScrollHelperItCalls() {
        // The shape that escaped the first cut: clearField fails inside scrollTo, so the message was scrollTo's, and a
        // reader was told the scroll acted on nothing when the step was clearField. #2684 caught it on the device.
        val message = try {
            kit().clearField(absent)
            null
        } catch (e: AssertionError) {
            e.message ?: ""
        } catch (e: Throwable) {
            throw AssertionError("clearField threw " + e.javaClass.simpleName + " instead of the harness's sentence: " + e.message)
        }
        if (message == null) throw AssertionError("clearField returned quietly with nothing matching " + absent)
        if (message.startsWith("scrollTo")) {
            throw AssertionError("clearField failed in the scroll helper's name, so the reader is sent to the wrong step: " + message)
        }
        if (!message.startsWith("clearField")) {
            throw AssertionError("clearField's failure has to name clearField first: " + message)
        }
        // The scroll's own words are kept, not dropped: the walk trace is what says whether the node was absent or
        // merely never displayed.
        if (!message.contains("The scroll helper said:")) {
            throw AssertionError("the scroll's own trace has to survive the rethrow, or the reader loses why: " + message)
        }
    }

    @Test
    fun waitVisibleNamesTheNodeItNeverSaw() {
        // A short timeout: the failure is the point, not the wait.
        assertFailsByName("waitVisible") { kit().waitVisible(hasTestTag(absent), 1_000) }
    }
}
