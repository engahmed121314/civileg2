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
     * A value as a message may show it. An empty or non-numeric field parses to NaN and an overflowed value is
     * infinite; neither is something an engineer can act on, and "got NaN" tells him nothing about what to type.
     * A message names the field and says what it needs, and never prints NaN, Infinity or a type name.
     */
    private fun shown(value: Double): String = when {
        value.isNaN() -> "nothing"
        value.isInfinite() -> "a value that is not finite"
        value == value.toLong().toDouble() -> value.toLong().toString()
        else -> "%.6g".format(java.util.Locale.US, value)
    }

    private fun shown(value: Float): String = shown(value.toDouble())

    /** The refusal for a value that is present but does not satisfy the predicate. */
    private fun refused(name: String, value: Double, needs: String, needsAr: String): String = when {
        value.isNaN() ->
            "Input '$name' is required: the field is empty or not a number / يجب إدخال '$name': الحقل فارغ أو ليس رقماً"
        value.isInfinite() ->
            "Input '$name' must be a finite number / يجب أن يكون '$name' رقماً منتهياً"
        else ->
            "Input '$name' must be $needs, got ${shown(value)} / يجب أن يكون '$name' $needsAr، القيمة: ${shown(value)}"
    }

    /** A computed intermediate that is not a number: the value itself is not printable, so it is not printed. */
    private fun computedNotFinite(name: String, value: Double): String = if (value.isNaN())
        "Computed '$name' is not a number / القيمة المحسوبة '$name' ليست رقماً"
    else
        "Computed '$name' is not a finite number / القيمة المحسوبة '$name' ليست رقماً منتهياً"

    fun positive(name: String, value: Double): Double {
        require(value.isFinite() && value > 0) { refused(name, value, "greater than zero", "أكبر من صفر") }
        return value
    }

    fun positive(name: String, value: Int): Int {
        require(value > 0) {
            "Input '$name' must be greater than zero, got $value / يجب أن يكون '$name' أكبر من صفر، القيمة: $value"
        }
        return value
    }

    fun positive(name: String, value: Float): Float {
        require(value.isFinite() && value > 0f) { refused(name, value.toDouble(), "greater than zero", "أكبر من صفر") }
        return value
    }

    fun positive(name: String, value: Long): Long {
        require(value > 0L) {
            "Input '$name' must be greater than zero, got $value / يجب أن يكون '$name' أكبر من صفر، القيمة: $value"
        }
        return value
    }

    fun nonNegative(name: String, value: Double): Double {
        require(value.isFinite() && value >= 0) { refused(name, value, "zero or greater", "صفراً أو أكبر") }
        return value
    }

    fun nonNegative(name: String, value: Int): Int {
        require(value >= 0) {
            "Input '$name' must be zero or greater, got $value / يجب أن يكون '$name' صفراً أو أكبر، القيمة: $value"
        }
        return value
    }

    fun inRange(name: String, value: Double, min: Double, max: Double): Double {
        require(value.isFinite() && value >= min && value <= max) {
            refused(name, value, "in [${shown(min)}, ${shown(max)}]", "في المدى [${shown(min)}, ${shown(max)}]")
        }
        return value
    }

    fun inRange(name: String, value: Int, min: Int, max: Int): Int {
        require(value >= min && value <= max) {
            "Input '$name' must be in [$min, $max], got $value / يجب أن يكون '$name' في المدى [$min, $max]، القيمة: $value"
        }
        return value
    }

    fun <T> notNull(name: String, value: T?): T {
        require(value != null) {
            "Input '$name' must not be null / لا يمكن أن يكون '$name' معدوماً"
        }
        return value
    }

    fun notBlank(name: String, value: String): String {
        require(value.isNotBlank()) {
            "Input '$name' must not be blank / لا يمكن أن يكون '$name' فارغاً"
        }
        return value
    }

    fun <T> notEmpty(name: String, collection: Collection<T>): Collection<T> {
        require(collection.isNotEmpty()) {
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
        require(positives.isNotEmpty()) {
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
        require(value.isFinite()) { computedNotFinite(name, value) }
        return value
    }
}
