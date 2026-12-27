// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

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
 * Each case asserts two things, and the second is the one this row is about: that it failed at all, and that the
 * message names what it could not find. A failure that does not name its target is the same unhelpfulness the row was
 * opened for, one severity down.
 */
class HarnessFailsOnMissingTargetTest {

    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    /** The tag no page carries, and the words every message must contain for the case to count as pinned. */
    private val absent = "no_such_target_a7f3"

    private fun kit() = SampleKit(rule, "harness-missing-target")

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
    fun waitVisibleNamesTheNodeItNeverSaw() {
        // A short timeout: the failure is the point, not the wait.
        assertFailsByName("waitVisible") { kit().waitVisible(hasTestTag(absent), 1_000) }
    }
}
