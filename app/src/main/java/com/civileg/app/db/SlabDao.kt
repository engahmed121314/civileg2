// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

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
