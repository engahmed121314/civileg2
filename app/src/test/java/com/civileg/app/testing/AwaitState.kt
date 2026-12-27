// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.testing

import android.os.Looper
import androidx.lifecycle.LiveData
import org.robolectric.Shadows.shadowOf

/**
 * Waits for the state a test asserts on, instead of waiting a fixed time and hoping.
 *
 * Why this exists: the design calls in the view models run on Dispatchers.Default inside
 * viewModelScope.launch. Before that, the launch body ran to completion on the test thread before the next
 * line of the test, so a test could call the view model and read the result on the next line. Now the result
 * arrives from a background thread, and the completion is posted back to the main looper, which a Robolectric
 * test only runs when it pumps the looper.
 *
 * So this pumps the looper and re-reads the state until the state the test is waiting for appears, or the
 * timeout expires. It is not a sleep followed by an assertion: the wait ends the moment the state is right,
 * and when it does not arrive the failure prints the state that was actually seen rather than "expected
 * not null".
 *
 * Test-only. Nothing in app/src/main refers to this file.
 */
object AwaitState {

    const val TIMEOUT_MS = 10_000L

    /** Interval between two looks at the state. It is how often the state is re-read, not how long the test waits. */
    private const val RECHECK_MS = 1L

    /** The first non-null value the state holds, or a failure naming what was waited for and what was there. */
    fun <T : Any> value(what: String, timeoutMs: Long = TIMEOUT_MS, read: () -> LiveData<T?>): T =
        await(what, timeoutMs) { read().value }

    /** The first non-null value read from any source - a StateFlow, a plain field, a computed property. */
    fun <T : Any> await(what: String, timeoutMs: Long = TIMEOUT_MS, read: () -> T?): T {
        val deadline = System.nanoTime() + timeoutMs * 1_000_000L
        while (System.nanoTime() < deadline) {
            pumpMainLooper()
            read()?.let { return it }
            Thread.sleep(RECHECK_MS)
        }
        throw AssertionError(
            "timed out after $timeoutMs ms waiting for $what; the state it actually saw was null"
        )
    }

    /** Waits until the condition holds - used where the test is waiting for state to be cleared, not set. */
    fun until(what: String, timeoutMs: Long = TIMEOUT_MS, condition: () -> Boolean) {
        val deadline = System.nanoTime() + timeoutMs * 1_000_000L
        while (System.nanoTime() < deadline) {
            pumpMainLooper()
            if (condition()) return
            Thread.sleep(RECHECK_MS)
        }
        throw AssertionError("timed out after $timeoutMs ms waiting for $what; the condition was still false")
    }

    private fun pumpMainLooper() {
        val looper = Looper.getMainLooper() ?: return
        shadowOf(looper).idle()
    }
}
