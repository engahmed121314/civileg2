// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.utils

import android.content.Context
import android.content.SharedPreferences
import com.civileg.app.domain.entities.DesignCode
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SettingsManager internal constructor(private val prefs: SharedPreferences) {

    @Inject constructor(@ApplicationContext context: Context) : this(
        context.getSharedPreferences("app_settings", Context.MODE_PRIVATE)
    )

    var currency: String
        get() = prefs.getString(KEY_CURRENCY, "EGP") ?: "EGP"
        set(value) = prefs.edit().putString(KEY_CURRENCY, value).apply()

    var currencyRate: Double
        get() = prefs.getFloat(KEY_CURRENCY_RATE, 1.0f).toDouble()
        set(value) = prefs.edit().putFloat(KEY_CURRENCY_RATE, value.toFloat()).apply()

    var unitSystem: String
        get() = prefs.getString(KEY_UNIT_SYSTEM, "SI") ?: "SI"
        set(value) = prefs.edit().putString(KEY_UNIT_SYSTEM, value).apply()

    var language: String
        get() = prefs.getString(KEY_LANGUAGE, "ar") ?: "ar"
        set(value) = prefs.edit().putString(KEY_LANGUAGE, value).apply()

    var userName: String
        get() = prefs.getString(KEY_USER_NAME, "Civil Engineer") ?: "Civil Engineer"
        set(value) = prefs.edit().putString(KEY_USER_NAME, value).apply()

    var defaultDesignCode: DesignCode
        // Read through the same guard DesignCodeStore.load uses, so there is one way this setting is read and both
        // readers survive a stored name the enum no longer knows. This getter is called inside ViewModel init blocks,
        // where a throw takes the page down on open rather than at the point of use.
        get() = runCatching {
            DesignCode.valueOf(prefs.getString(KEY_DESIGN_CODE, DesignCode.ECP.name) ?: DesignCode.ECP.name)
        }.getOrDefault(DesignCode.ECP)
        set(value) = prefs.edit().putString(KEY_DESIGN_CODE, value.name).apply()

    var steelPrice: Double
        // Default: EGP 28,000/ton — matches Egyptian market rate for rebar (2024-2025)
        // Previously was 45,000 which was inconsistent with PriceManager.kt
        get() = prefs.getString(KEY_STEEL_PRICE, "28000")?.toDoubleOrNull() ?: 28000.0
        set(value) = prefs.edit().putString(KEY_STEEL_PRICE, value.toString()).apply()

    var concretePrice: Double
        // Default: EGP 1,200/m³ for C25 concrete (matches PriceManager.kt realistic market rates)
        get() = prefs.getString(KEY_CONCRETE_PRICE, "1200")?.toDoubleOrNull() ?: 1200.0
        set(value) = prefs.edit().putString(KEY_CONCRETE_PRICE, value.toString()).apply()

    var formworkPrice: Double
        // Default: EGP 280/m² for wood formwork (matches PriceManager.kt)
        get() = prefs.getString(KEY_FORMWORK_PRICE, "280")?.toDoubleOrNull() ?: 280.0
        set(value) = prefs.edit().putString(KEY_FORMWORK_PRICE, value.toString()).apply()

    var isDisclaimerAccepted: Boolean
        get() = prefs.getBoolean(KEY_DISCLAIMER_ACCEPTED, false)
        set(value) = prefs.edit().putBoolean(KEY_DISCLAIMER_ACCEPTED, value).apply()

    companion object {
        private const val KEY_CURRENCY = "currency"
        private const val KEY_CURRENCY_RATE = "currency_rate"
        private const val KEY_UNIT_SYSTEM = "unit_system"
        private const val KEY_LANGUAGE = "language"
        private const val KEY_USER_NAME = "user_name"
        private const val KEY_DESIGN_CODE = "design_code"
        private const val KEY_STEEL_PRICE = "steel_price"
        private const val KEY_CONCRETE_PRICE = "concrete_price"
        private const val KEY_FORMWORK_PRICE = "formwork_price"
        private const val KEY_DISCLAIMER_ACCEPTED = "disclaimer_accepted"
    }
}
