package com.civileg.app.db

import androidx.room.*

@Dao
interface StairDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertStair(stair: Stair): Long

    /** Replaces the row a recalculation is updating, matched on its primary key. */
    @Update
    suspend fun updateStair(stair: Stair)

    @Query("SELECT * FROM stairs WHERE projectId = :projectId")
    suspend fun getStairsForProject(projectId: Long): List<Stair>

    @Delete
    suspend fun deleteStair(stair: Stair)
}
