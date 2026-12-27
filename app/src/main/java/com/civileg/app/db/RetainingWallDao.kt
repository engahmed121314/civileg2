// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.db

import androidx.room.*

@Dao
interface RetainingWallDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRetainingWall(retainingWall: RetainingWall): Long

    /** Replaces the row a recalculation is updating, matched on its primary key. */
    @Update
    suspend fun updateRetainingWall(retainingWall: RetainingWall)

    @Query("SELECT * FROM retaining_walls WHERE projectId = :projectId")
    suspend fun getRetainingWallsForProject(projectId: Long): List<RetainingWall>

    @Delete
    suspend fun deleteRetainingWall(retainingWall: RetainingWall)
}
