// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.db

import androidx.room.*

@Dao
interface ColumnDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertColumn(column: ColumnEntity): Long

    /** Replaces the row a recalculation is updating, matched on its primary key. */
    @Update
    suspend fun updateColumn(column: ColumnEntity)

    @Query("SELECT * FROM columns_table WHERE projectId = :projectId")
    suspend fun getColumnsForProject(projectId: Long): List<ColumnEntity>

    @Delete
    suspend fun deleteColumn(column: ColumnEntity)
}
