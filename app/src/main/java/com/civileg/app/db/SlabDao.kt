package com.civileg.app.db

import androidx.room.*

@Dao
interface SlabDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSlab(slab: Slab): Long

    /** Replaces the row a recalculation is updating, matched on its primary key. */
    @Update
    suspend fun updateSlab(slab: Slab)

    @Query("SELECT * FROM slabs WHERE projectId = :projectId")
    suspend fun getSlabsForProject(projectId: Long): List<Slab>

    @Delete
    suspend fun deleteSlab(slab: Slab)
}
