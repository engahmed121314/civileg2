package com.civileg.core.locale

/**
 * Platform-independent language switch for engine display names.
 *
 * The Android app registers its locale lookup once at startup
 * (see CivilEGApplication.onCreate); other platforms register their own.
 * Until a provider is registered the engines use English, which is also what the
 * previous android implementation returned before the application context was set.
 */
object LocaleProvider {
    @Volatile
    private var arabicCheck: () -> Boolean = { false }

    fun register(isArabic: () -> Boolean) {
        arabicCheck = isArabic
    }

    fun isArabic(): Boolean = try {
        arabicCheck()
    } catch (_: Exception) {
        false
    }
}
