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
