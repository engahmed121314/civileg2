// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.db

import androidx.room.*

@Dao
interface TankDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTank(tank: Tank): Long

    /** Replaces the row a recalculation is updating, matched on its primary key. */
    @Update
    suspend fun updateTank(tank: Tank)

    @Query("SELECT * FROM tanks WHERE projectId = :projectId")
    suspend fun getTanksForProject(projectId: Long): List<Tank>

    @Delete
    suspend fun deleteTank(tank: Tank)
}
