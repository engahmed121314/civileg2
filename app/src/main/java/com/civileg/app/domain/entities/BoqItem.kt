// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.entities

import android.os.Parcelable
import kotlinx.parcelize.Parcelize

/**
 * عنصر في جدول الكميات والأسعار (Bill of Quantities)
 */
@Parcelize
data class BoqItem(
    val itemId: String,           // كود العنصر (مثلاً: CONC_001)
    val description: String,      // وصف العنصر
    val category: BoqCategory,    // التصنيف
    val unit: String,             // وحدة القياس
    val quantity: Double,         // الكمية
    /** User-entered rate; null means NOT PRICED, never a fallback or a default. */
    val unitPrice: Double? = null,  // سعر الوحدة
    /** Priced amount; zero when unpriced so totals stay partial subtotals. */
    val total: Double = quantity * (unitPrice ?: 0.0),
    val codeReference: String? = null  // مرجع الكود إن وجد
) : Parcelable {
    val priced: Boolean get() = unitPrice != null
}

enum class BoqCategory(val displayName: String) {
    CONCRETE("Concrete Works"),
    REINFORCEMENT("Reinforcement Steel"),
    FORMWORK("Formwork & Shuttering"),
    EXCAVATION("Excavation & Earthwork"),
    FINISHES("Finishes"),
    MISCELLANEOUS("Miscellaneous")
}

/**
 * جدول الكميات الكامل للمشروع
 */
@Parcelize
data class BillOfQuantities(
    val projectName: String,
    val designCode: DesignCode,
    val items: List<BoqItem>,
    val currency: String = "EGP",
    val lastUpdated: Long = System.currentTimeMillis()
) : Parcelable {
    
    // حسابات مجمعة
    fun getTotalByCategory(category: BoqCategory): Double =
        items.filter { it.category == category }.sumOf { it.total }

    fun getGrandTotal(): Double = items.sumOf { it.total }

    /** Lines without a user-entered rate; every one renders NOT PRICED. */
    fun getMissingCostItems(): List<String> =
        items.filter { !it.priced }.map { "${it.description}: no user-entered rate" }

    /** True only when every line carries a user-entered rate; otherwise totals are partial subtotals. */
    fun isCostComplete(): Boolean = items.all { it.priced }
    
    fun getConcreteVolume(): Double =
        items.filter { it.category == BoqCategory.CONCRETE }.sumOf { it.quantity }
    
    fun getSteelWeight(): Double =
        items.filter { it.category == BoqCategory.REINFORCEMENT }.sumOf { it.quantity }
}
