package com.civileg.app.domain.calculations

/**
 * InputGuard — حراس المدخلات الموحد (Rule 1.4: loud failures, no silent zeros).
 *
 * كل نقطة دخول محرك يجب أن تستدعي InputGuard أولاً.
 * القيم الصفرية/السالبة/NaN ترفع IllegalArgumentException برسالة ثنائية اللغة
 * بدل إنتاج نتائج زائفة بصمت.
 *
 * ADR-010: التحقق قبل الحساب — لا معادلة على مدخلات غير صالحة.
 */
object InputGuard {

    /**
     * Why a guarded input was refused, carried as a code beside the field name.
     *
     * The engine holds no locale: a screen that wants to say this in the reader's language maps [Rule] and the field
     * key to its own strings, and [InputRefusal.message] stays the log line it has always been for logs and tests.
     */
    enum class Rule { NOT_POSITIVE, NON_NEGATIVE, OUT_OF_RANGE, NULL, BLANK, EMPTY, AT_LEAST_ONE, NOT_FINITE }

    /** A refused input: which field, which rule, and the message the engine has always thrown. */
    class InputRefusal(val field: String, val rule: Rule, message: String) : IllegalArgumentException(message)

    private inline fun guard(field: String, rule: Rule, ok: Boolean, message: () -> String) {
        if (!ok) throw InputRefusal(field, rule, message())
    }

    fun positive(name: String, value: Double): Double {
        guard(name, Rule.NOT_POSITIVE, value.isFinite() && value > 0) {
            "Input '$name' must be finite and positive, got $value / يجب أن يكون '$name' موجباً ومنتهياً، القيمة: $value"
        }
        return value
    }

    fun positive(name: String, value: Int): Int {
        guard(name, Rule.NOT_POSITIVE, value > 0) {
            "Input '$name' must be positive, got $value / يجب أن يكون '$name' موجباً، القيمة: $value"
        }
        return value
    }

    fun positive(name: String, value: Float): Float {
        guard(name, Rule.NOT_POSITIVE, value.isFinite() && value > 0f) {
            "Input '$name' must be finite and positive, got $value / يجب أن يكون '$name' موجباً ومنتهياً، القيمة: $value"
        }
        return value
    }

    fun positive(name: String, value: Long): Long {
        guard(name, Rule.NOT_POSITIVE, value > 0L) {
            "Input '$name' must be positive, got $value / يجب أن يكون '$name' موجباً، القيمة: $value"
        }
        return value
    }

    fun nonNegative(name: String, value: Double): Double {
        guard(name, Rule.NON_NEGATIVE, value.isFinite() && value >= 0) {
            "Input '$name' must be finite and non-negative, got $value / يجب أن يكون '$name' غير سالب ومنتهياً، القيمة: $value"
        }
        return value
    }

    fun nonNegative(name: String, value: Int): Int {
        guard(name, Rule.NON_NEGATIVE, value >= 0) {
            "Input '$name' must be non-negative, got $value / يجب أن يكون '$name' غير سالب، القيمة: $value"
        }
        return value
    }

    fun inRange(name: String, value: Double, min: Double, max: Double): Double {
        guard(name, Rule.OUT_OF_RANGE, value.isFinite() && value >= min && value <= max) {
            "Input '$name' must be in [$min, $max], got $value / يجب أن يكون '$name' في المدى [$min, $max]، القيمة: $value"
        }
        return value
    }

    fun inRange(name: String, value: Int, min: Int, max: Int): Int {
        guard(name, Rule.OUT_OF_RANGE, value >= min && value <= max) {
            "Input '$name' must be in [$min, $max], got $value / يجب أن يكون '$name' في المدى [$min, $max]، القيمة: $value"
        }
        return value
    }

    fun <T> notNull(name: String, value: T?): T {
        guard(name, Rule.NULL, value != null) {
            "Input '$name' must not be null / لا يمكن أن يكون '$name' معدوماً"
        }
        return value!!
    }

    fun notBlank(name: String, value: String): String {
        guard(name, Rule.BLANK, value.isNotBlank()) {
            "Input '$name' must not be blank / لا يمكن أن يكون '$name' فارغاً"
        }
        return value
    }

    fun <T> notEmpty(name: String, collection: Collection<T>): Collection<T> {
        guard(name, Rule.EMPTY, collection.isNotEmpty()) {
            "Input '$name' must not be empty / لا يمكن أن تكون '$name' فارغة"
        }
        return collection
    }

    /**
     * At least one of the named values must be positive.
     * Returns the positive values.
     */
    fun atLeastOne(vararg pairs: Pair<String, Double>): List<Double> {
        val positives = pairs.filter { it.second.isFinite() && it.second > 0 }.map { it.second }
        guard(pairs.joinToString(",") { it.first }, Rule.AT_LEAST_ONE, positives.isNotEmpty()) {
            "At least one of [${pairs.joinToString { it.first }}] must be positive / يجب أن يكون واحداً على الأقل من [${pairs.joinToString { it.first }}] موجباً"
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
        guard(name, Rule.NOT_FINITE, value.isFinite()) {
            "Computed '$name' must be finite, got $value / القيمة المحسوبة '$name' غير منتهية: $value"
        }
        return value
    }
}
