// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.SharedPreferencesMigration
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking

/** The title-block fields the report and the DXF both print, so they are read and written in one place. */
data class ProjectSettings(
    val projectName: String = "",
    val engineerName: String = "",
    val companyName: String = "Civil EG"
)

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(
    name = "civil_engineer_prefs",
    produceMigrations = { context ->
        // These three fields used to live in the "project_settings" SharedPreferences file, which the quality
        // engineer screen wrote and the DXF title block read, while the report read this store instead, so a
        // name typed on that screen never reached the PDF. They move here once, on the first access to this
        // store, and from then on this is the only place they are written or read.
        listOf(
            SharedPreferencesMigration(
                context,
                PreferencesManager.LEGACY_PROJECT_SETTINGS_FILE,
                PreferencesManager.PROJECT_SETTINGS_KEYS
            )
        )
    }
)

class PreferencesManager(private val context: Context) {
    
    companion object Keys {
        val CONCRETE_PRICE = doublePreferencesKey("concrete_price")
        val STEEL_PRICE = doublePreferencesKey("steel_price")
        val FORMWORK_PRICE = doublePreferencesKey("formwork_price")
        val CURRENCY = stringPreferencesKey("currency")
        val DEFAULT_CODE = stringPreferencesKey("default_design_code")
        val UNIT_SYSTEM = stringPreferencesKey("unit_system")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val REPORT_LANGUAGE = stringPreferencesKey("report_language")
        val IS_PREMIUM = booleanPreferencesKey("is_premium_user")
        // One spelling per title-block field. The DataStore keys, the setters and the SharedPreferences
        // migration all read these, so a rename cannot silently break the carry-over of a name already typed
        // into the old "project_settings" file. ProjectSettingsKeysTest holds them to the old file's names.
        const val PROJECT_NAME_KEY = "project_name"
        const val ENGINEER_NAME_KEY = "engineer_name"
        const val COMPANY_NAME_KEY = "company_name"

        /** The three keys as the migration names them: exactly the keys the old file used. */
        val PROJECT_SETTINGS_KEYS = setOf(PROJECT_NAME_KEY, ENGINEER_NAME_KEY, COMPANY_NAME_KEY)

        /** The SharedPreferences file these three fields used to live in. */
        const val LEGACY_PROJECT_SETTINGS_FILE = "project_settings"

        val PROJECT_NAME = stringPreferencesKey(PROJECT_NAME_KEY)
        val ENGINEER_NAME = stringPreferencesKey(ENGINEER_NAME_KEY)
        val COMPANY_NAME = stringPreferencesKey(COMPANY_NAME_KEY)
    }

    val isPremiumUser: Flow<Boolean> = context.dataStore.data
        .map { it[IS_PREMIUM] ?: false }
    
    val concretePrice: Flow<Double> = context.dataStore.data
        .map { it[CONCRETE_PRICE] ?: 1200.0 }
    
    val steelPrice: Flow<Double> = context.dataStore.data
        .map { it[STEEL_PRICE] ?: 18000.0 }
    
    val formworkPrice: Flow<Double> = context.dataStore.data
        .map { it[FORMWORK_PRICE] ?: 150.0 }
    
    val currency: Flow<String> = context.dataStore.data
        .map { it[CURRENCY] ?: "EGP" }
    
    val defaultDesignCode: Flow<String> = context.dataStore.data
        .map { it[DEFAULT_CODE] ?: "ECP" }
    
    val unitSystem: Flow<String> = context.dataStore.data
        .map { it[UNIT_SYSTEM] ?: "SI" }

    val themeMode: Flow<String> = context.dataStore.data
        .map { it[THEME_MODE] ?: "SYSTEM" }
    
    val reportLanguage: Flow<String> = context.dataStore.data
        .map { it[REPORT_LANGUAGE] ?: "ar" }
    
    val projectName: Flow<String> = context.dataStore.data
        .map { it[PROJECT_NAME] ?: "" }
    
    val engineerName: Flow<String> = context.dataStore.data
        .map { it[ENGINEER_NAME] ?: "" }
    
    val companyName: Flow<String> = context.dataStore.data
        .map { it[COMPANY_NAME] ?: "Civil EG" }

    val projectSettings: Flow<ProjectSettings> = context.dataStore.data
        .map {
            ProjectSettings(
                projectName = it[PROJECT_NAME] ?: "",
                engineerName = it[ENGINEER_NAME] ?: "",
                companyName = it[COMPANY_NAME] ?: "Civil EG"
            )
        }
    
    suspend fun setConcretePrice(price: Double) {
        context.dataStore.edit { it[CONCRETE_PRICE] = price }
    }
    
    suspend fun setSteelPrice(price: Double) {
        context.dataStore.edit { it[STEEL_PRICE] = price }
    }
    
    suspend fun setFormworkPrice(price: Double) {
        context.dataStore.edit { it[FORMWORK_PRICE] = price }
    }
    
    suspend fun setCurrency(currency: String) {
        context.dataStore.edit { it[CURRENCY] = currency }
    }
    
    suspend fun setDefaultDesignCode(code: String) {
        context.dataStore.edit { it[DEFAULT_CODE] = code }
    }
    
    suspend fun setUnitSystem(system: String) {
        context.dataStore.edit { it[UNIT_SYSTEM] = system }
    }

    suspend fun setThemeMode(mode: String) {
        context.dataStore.edit { it[THEME_MODE] = mode }
    }

    suspend fun setReportLanguage(lang: String) {
        context.dataStore.edit { it[REPORT_LANGUAGE] = lang }
    }

    suspend fun setProjectName(name: String) {
        context.dataStore.edit { it[PROJECT_NAME] = name }
    }

    suspend fun setEngineerName(name: String) {
        context.dataStore.edit { it[ENGINEER_NAME] = name }
    }

    suspend fun setCompanyName(name: String) {
        context.dataStore.edit { it[COMPANY_NAME] = name }
    }

    /**
     * The project settings as one synchronous read, for the DXF export path, which builds its title block
     * outside a coroutine. It reads the same store every other surface reads.
     */
    fun projectSettingsNow(): ProjectSettings = runBlocking {
        val prefs = context.dataStore.data.first()
        ProjectSettings(
            projectName = prefs[PROJECT_NAME] ?: "",
            engineerName = prefs[ENGINEER_NAME] ?: "",
            companyName = prefs[COMPANY_NAME] ?: "Civil EG"
        )
    }

    suspend fun setPremiumUser(isPremium: Boolean) {
        context.dataStore.edit { it[IS_PREMIUM] = isPremium }
    }
}
