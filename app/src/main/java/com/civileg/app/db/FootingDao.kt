// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.db

import androidx.room.*

@Dao
interface FootingDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFooting(footing: Footing): Long

    /** Replaces the row a recalculation is updating, matched on its primary key. */
    @Update
    suspend fun updateFooting(footing: Footing)

    @Query("SELECT * FROM footings WHERE projectId = :projectId")
    suspend fun getFootingsForProject(projectId: Long): List<Footing>
    
    @Delete
    suspend fun deleteFooting(footing: Footing)
}
