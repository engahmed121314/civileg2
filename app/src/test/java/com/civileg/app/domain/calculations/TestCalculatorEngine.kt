package com.civileg.app.domain.calculations

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.utils.SettingsManager

/**
 * A CalculatorEngine for tests that run without Android and without a mocking library.
 *
 * The engine's only constructor argument is a SettingsManager that designColumn never reads (it is injected for the rest
 * of the engine), so the instance is allocated without running its constructor, which is what would ask for an Android
 * Context. Nothing is mocked: if a design path ever starts reading it, the test fails loudly on a null field instead of
 * silently passing.
 */
internal fun testCalculatorEngine(): CalculatorEngine {
    val unsafeClass = Class.forName("sun.misc.Unsafe")
    val theUnsafe = unsafeClass.getDeclaredField("theUnsafe").apply { isAccessible = true }.get(null)
    val allocate = unsafeClass.getMethod("allocateInstance", Class::class.java)
    val settings = allocate.invoke(theUnsafe, SettingsManager::class.java) as SettingsManager
    return CalculatorEngine(settings)
}
