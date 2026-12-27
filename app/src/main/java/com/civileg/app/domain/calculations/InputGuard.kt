// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations

import com.civileg.app.utils.LocaleHelper

/**
 * InputGuard — حراس المدخلات الموحد (Rule 1.4: loud failures, no silent zeros).
 *
 * كل نقطة دخول محرك يجب أن تستدعي InputGuard أولاً.
 * القيم الصفرية/السالبة/NaN ترفع IllegalArgumentException برسالة بلغة واحدة: لغة التطبيق.
 * الرسالة كانت تحمل اللغتين معاً في نص واحد، فتقرأها الصفحة العربية إنجليزي وعربي في سطر واحد.
 *
 * ADR-010: التحقق قبل الحساب — لا معادلة على مدخلات غير صالحة.
 */
object InputGuard {

    fun positive(name: String, value: Double): Double {
        require(value.isFinite() && value > 0) {
            LocaleHelper.text(
                "أدخل قيمة موجبة ومنتهية لـ '$name'، والقيمة المدخلة $value",
                "Input '$name' must be finite and positive, got $value"
            )
        }
        return value
    }

    fun positive(name: String, value: Int): Int {
        require(value > 0) {
            LocaleHelper.text(
                "أدخل قيمة موجبة لـ '$name'، والقيمة المدخلة $value",
                "Input '$name' must be positive, got $value"
            )
        }
        return value
    }

    fun positive(name: String, value: Float): Float {
        require(value.isFinite() && value > 0f) {
            LocaleHelper.text(
                "أدخل قيمة موجبة ومنتهية لـ '$name'، والقيمة المدخلة $value",
                "Input '$name' must be finite and positive, got $value"
            )
        }
        return value
    }

    fun positive(name: String, value: Long): Long {
        require(value > 0L) {
            LocaleHelper.text(
                "أدخل قيمة موجبة لـ '$name'، والقيمة المدخلة $value",
                "Input '$name' must be positive, got $value"
            )
        }
        return value
    }

    fun nonNegative(name: String, value: Double): Double {
        require(value.isFinite() && value >= 0) {
            LocaleHelper.text(
                "أدخل قيمة غير سالبة ومنتهية لـ '$name'، والقيمة المدخلة $value",
                "Input '$name' must be finite and non-negative, got $value"
            )
        }
        return value
    }

    fun nonNegative(name: String, value: Int): Int {
        require(value >= 0) {
            LocaleHelper.text(
                "أدخل قيمة غير سالبة لـ '$name'، والقيمة المدخلة $value",
                "Input '$name' must be non-negative, got $value"
            )
        }
        return value
    }

    fun inRange(name: String, value: Double, min: Double, max: Double): Double {
        require(value.isFinite() && value >= min && value <= max) {
            LocaleHelper.text(
                "أدخل قيمة لـ '$name' بين $min و$max، والقيمة المدخلة $value",
                "Input '$name' must be in [$min, $max], got $value"
            )
        }
        return value
    }

    fun inRange(name: String, value: Int, min: Int, max: Int): Int {
        require(value >= min && value <= max) {
            LocaleHelper.text(
                "أدخل قيمة لـ '$name' بين $min و$max، والقيمة المدخلة $value",
                "Input '$name' must be in [$min, $max], got $value"
            )
        }
        return value
    }

    fun <T> notNull(name: String, value: T?): T {
        require(value != null) {
            LocaleHelper.text(
                "أدخل قيمة لـ '$name'، فلا يمكن تركها فارغة",
                "Input '$name' must not be null"
            )
        }
        return value
    }

    fun notBlank(name: String, value: String): String {
        require(value.isNotBlank()) {
            LocaleHelper.text(
                "لا تترك '$name' فارغاً",
                "Input '$name' must not be blank"
            )
        }
        return value
    }

    fun <T> notEmpty(name: String, collection: Collection<T>): Collection<T> {
        require(collection.isNotEmpty()) {
            LocaleHelper.text(
                "لا تترك '$name' فارغة",
                "Input '$name' must not be empty"
            )
        }
        return collection
    }

    /**
     * At least one of the named values must be positive.
     * Returns the positive values.
     */
    fun atLeastOne(vararg pairs: Pair<String, Double>): List<Double> {
        val positives = pairs.filter { it.second.isFinite() && it.second > 0 }.map { it.second }
        require(positives.isNotEmpty()) {
            LocaleHelper.text(
                "أدخل قيمة موجبة لواحد على الأقل من [${pairs.joinToString { it.first }}]",
                "At least one of [${pairs.joinToString { it.first }}] must be positive"
            )
        }
        return positives
    }

    fun require(condition: Boolean, message: String) {
        require(condition) { message }
    }

    /**
     * Finite check for computed intermediates — fails loud on NaN/Infinity.
     */
    fun finite(name: String, value: Double): Double {
        require(value.isFinite()) {
            LocaleHelper.text(
                "تعذر إتمام الحساب: القيمة المحسوبة '$name' غير منتهية ($value)",
                "Computed '$name' must be finite, got $value"
            )
        }
        return value
    }
}
