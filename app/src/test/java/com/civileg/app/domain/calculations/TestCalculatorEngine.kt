// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import android.content.SharedPreferences
import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.utils.SettingsManager
import java.lang.reflect.Proxy

/**
 * A CalculatorEngine for tests that run without Android and without a mocking library.
 *
 * The engine's only constructor argument is a SettingsManager that the column design path does not read. The settings
 * store behind it is a proxy that throws on every access, so "the engine never reads settings" is a claim these tests
 * prove: if any design path starts reading one, the test fails with the property name instead of quietly returning a
 * default. No Android Context is involved, which is what lets the tests run in the calculation harness.
 */
internal fun testCalculatorEngine(): CalculatorEngine {
    val throwingPrefs = Proxy.newProxyInstance(
        SharedPreferences::class.java.classLoader,
        arrayOf(SharedPreferences::class.java)
    ) { _, method, _ ->
        throw AssertionError("designColumn read SettingsManager.${method.name}() - the column design must not read settings")
    } as SharedPreferences
    return CalculatorEngine(SettingsManager(throwingPrefs))
}
