// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
interface ProjectSiteDao {
    @Query("SELECT * FROM project_sites WHERE projectId = :projectId")
    suspend fun getSite(projectId: Long): ProjectSite?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(site: ProjectSite)
}
