// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.entities

import android.os.Parcelable
import kotlinx.parcelize.Parcelize

@Parcelize
data class BOMItem(
    val description: String,
    val category: String,
    val quantity: Double,
    val unit: String,
    val weightKg: Double,
    /** null = NOT ISSUED (no verified unit rate). Never 0.0. */
    val totalCost: Double?
) : Parcelable

@Parcelize
data class SteelWarehouseProResult(
    val codeName: String,
    val tributaryAreaM2: Double,
    val serviceLoadKnM2: Double,
    val frameReactionKn: Double,
    val baseShearKn: Double,
    val maxMomentKnM: Double,
    val maxAxialKn: Double,
    val maxShearKn: Double,
    val driftMm: Double,
    val utilization: Double,
    val compressionZone: String,
    val tensionZone: String,
    val notes: List<String>,
    val billOfMaterials: List<BOMItem> = emptyList(),
    /** null = NOT ISSUED (no verified unit rate). Duration and safety score were invented values and are removed. */
    val totalCost: Double? = null
) : Parcelable
