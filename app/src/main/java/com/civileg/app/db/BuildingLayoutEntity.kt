// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.db

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "building_layouts")
data class BuildingLayoutEntity(
    @PrimaryKey
    val id: String,
    val name: String,
    val structureType: String,
    val plotWidth: Double,
    val plotLength: Double,
    val gridSpacing: Double,
    val jsonModelData: String,
    val updatedAt: Long
)
