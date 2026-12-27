// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.utils

import android.content.Context
import android.content.res.Configuration
import java.util.*

object LocaleHelper {
    private const val PREFS_NAME = "app_settings"
    private const val SELECTED_LANGUAGE = "language"

    fun setLocale(context: Context, language: String) {
        // Persist to SharedPreferences (same store as SettingsManager)
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(SELECTED_LANGUAGE, language).apply()

        // Apply locale to the activity's resources directly
        val locale = Locale(language)
        Locale.setDefault(locale)
        // Numbers format with Western digits in every UI language (String.format and "%.2f".format use this category).
        Locale.setDefault(Locale.Category.FORMAT, Locale.US)

        val config = Configuration(context.resources.configuration)
        config.setLocale(locale)
        config.setLayoutDirection(locale)

        @Suppress("DEPRECATION")
        context.resources.updateConfiguration(config, context.resources.displayMetrics)
    }

    fun getLocale(context: Context): String {
        // Read from unified app_settings (same as SettingsManager)
        // Also check legacy locale_prefs for migration
        val unifiedPrefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val unifiedLang = unifiedPrefs.getString(SELECTED_LANGUAGE, null)
        if (unifiedLang != null) return unifiedLang

        // Migrate from old locale_prefs if exists
        val legacyPrefs = context.getSharedPreferences("locale_prefs", Context.MODE_PRIVATE)
        val legacyLang = legacyPrefs.getString("app_language", "ar") ?: "ar"
        // Migrate to unified store
        unifiedPrefs.edit().putString(SELECTED_LANGUAGE, legacyLang).apply()
        return legacyLang
    }

    /**
     * Quick check: is the current app locale Arabic?
     * Useful in enum displayName properties where context isn't easily accessible.
     */
    fun isArabic(): Boolean {
        // Use the app-wide SharedPreferences directly to avoid needing a Context
        // This is consistent with SettingsManager and getLocale
        return try {
            val ctx = currentAppContext ?: return false
            getLocale(ctx) == "ar"
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Set the application context for use in isArabic() — called from CivilEGApplication.onCreate().
     */
    @Volatile
    private var currentAppContext: Context? = null

    fun initApplicationContext(context: Context) {
        currentAppContext = context.applicationContext
    }

    /**
     * Public access to the app context (for utilities like PdfDrawingGenerator
     * that need to load font assets but don't receive a Context parameter).
     */
    fun getAppContext(): Context? = currentAppContext

    /**
     * Wrap a base Context with the correct locale configuration.
     * Use in Activity.attachBaseContext() for proper per-activity locale.
     */
    fun wrapContext(base: Context): Context {
        val lang = getLocale(base)
        val locale = Locale(lang)
        Locale.setDefault(locale)
        // Numbers format with Western digits in every UI language (String.format and "%.2f".format use this category).
        Locale.setDefault(Locale.Category.FORMAT, Locale.US)

        // Override locale only. Copying the entire display configuration freezes
        // orientation/screen dimensions when MainActivity handles configChanges.
        val config = Configuration()
        config.setLocale(locale)
        config.setLayoutDirection(locale)

        return base.createConfigurationContext(config)
    }

    /**
     * Apply saved locale to an Activity's resources.
     * Call this in onCreate() BEFORE setContent().
     */
    fun applySavedLocale(context: Context) {
        val lang = getLocale(context)
        val locale = Locale(lang)
        Locale.setDefault(locale)
        // Numbers format with Western digits in every UI language (String.format and "%.2f".format use this category).
        Locale.setDefault(Locale.Category.FORMAT, Locale.US)

        val config = Configuration(context.resources.configuration)
        config.setLocale(locale)
        config.setLayoutDirection(locale)

        @Suppress("DEPRECATION")
        context.resources.updateConfiguration(config, context.resources.displayMetrics)
    }

    /**
     * The half of a bilingual message that belongs to the app language.
     *
     * An engine writes one message in both languages in one string - "width must be positive / العرض
     * يجب أن يكون موجباً" - because the page that shows it is Arabic and the report that prints it is
     * English. A page shows one language, so the message is cut at its separator before it is shown.
     * The separator is the first " / " whose left side is Latin and whose right side is Arabic; a
     * message that is not bilingual (a platform exception, a path, a formula) comes back unchanged.
     */
    fun pickLanguage(text: String): String {
        val arabic = isArabic()
        var from = 0
        while (true) {
            val at = text.indexOf(" / ", from)
            if (at < 0) return text
            val left = text.substring(0, at)
            val right = text.substring(at + 3)
            val leftLatin = left.any { it in 'A'..'Z' || it in 'a'..'z' }
            val leftArabic = left.any { it in '\u0600'..'\u06FF' }
            val rightArabic = right.any { it in '\u0600'..'\u06FF' }
            if (leftLatin && !leftArabic && rightArabic) return if (arabic) right else left
            from = at + 3
        }
    }

    /** The app language's text: [ar] when the app is Arabic, [en] otherwise. */
    fun text(ar: String, en: String): String = if (isArabic()) ar else en

    /**
     * One error line in one language: this language's prefix, then the detail cut to the same
     * language, so a page never shows an English instruction above an Arabic one.
     */
    fun errorText(arPrefix: String, enPrefix: String, detail: String?): String =
        text(arPrefix, enPrefix) + pickLanguage(detail.orEmpty())
}