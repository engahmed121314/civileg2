package com.civileg.app

import androidx.activity.ComponentActivity
import androidx.test.platform.app.InstrumentationRegistry
import com.civileg.app.utils.LocaleHelper

/**
 * The stored language is process state, not class state.
 *
 * LocaleHelper writes the chosen language into the same SharedPreferences the app reads in
 * attachBaseContext, and that store survives from one test class to the next inside a single
 * instrumentation run. A class that pins a language and then restores "whatever it found when it
 * started" therefore hands the next class the language the previous one chose, and a class that
 * asserts Arabic finds English instead.
 *
 * The suite-start value is captured once, on the first call, and every class restores to that. A
 * class that never pins anything is unaffected: it keeps whatever the suite started with, which is
 * what the app's own default gives on a fresh install.
 */
object LanguagePin {

    @Volatile
    private var suiteStart: String? = null

    /** The language the suite started in, captured on first use and never overwritten. */
    fun suiteStart(activity: ComponentActivity): String {
        val captured = suiteStart
        if (captured != null) return captured
        val current = LocaleHelper.getLocale(activity)
        suiteStart = current
        return current
    }

    /**
     * Apply a language and relaunch the activity, on the main thread.
     *
     * Activity.recreate() throws IllegalStateException when it is not called from the main thread, and both
     * callers here run on the instrumentation thread: @Before and, for restore, @After. The first device run of
     * this file failed in teardown with exactly that, which took every test in both classes that pin a language
     * regardless of what the test asserted - a teardown that throws fails the class, not the case. runOnMainSync
     * blocks the instrumentation thread until the work is done, so the caller's waitForIdle still sees the
     * relaunched activity rather than racing it.
     */
    private fun applyOnMainThread(activity: ComponentActivity, language: String) {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            LocaleHelper.setLocale(activity, language)
            activity.recreate()
        }
    }

    /** Pin the language this class asserts in, and recreate the activity so its resources follow. */
    fun pin(activity: ComponentActivity, language: String) {
        suiteStart(activity)
        applyOnMainThread(activity, language)
    }

    /** Put the suite-start language back. Safe to call whether or not this class pinned anything. */
    fun restore(activity: ComponentActivity) {
        val target = suiteStart ?: return
        applyOnMainThread(activity, target)
    }
}
