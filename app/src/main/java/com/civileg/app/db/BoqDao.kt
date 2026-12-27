// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.db

import androidx.lifecycle.LiveData
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update

@Dao
interface BoqDao {

    // ── estimates ────────────────────────────────────────────────────────────────────────────

    @Query("SELECT * FROM boq_projects ORDER BY updatedAt DESC")
    fun observeProjects(): LiveData<List<BoqProjectEntity>>

    @Query("SELECT * FROM boq_projects WHERE id = :boqId")
    suspend fun project(boqId: Long): BoqProjectEntity?

    /** The estimate that belongs to [projectId], when the page was opened from a project. */
    @Query("SELECT * FROM boq_projects WHERE projectId = :projectId ORDER BY updatedAt DESC LIMIT 1")
    suspend fun projectForProject(projectId: Long): BoqProjectEntity?

    @Insert
    suspend fun insertProject(project: BoqProjectEntity): Long

    @Update
    suspend fun updateProject(project: BoqProjectEntity)

    @Query("UPDATE boq_projects SET name = :name, country = :country, currency = :currency, priceBasis = :priceBasis, updatedAt = :updatedAt WHERE id = :boqId")
    suspend fun renameProject(
        boqId: Long,
        name: String,
        country: String,
        currency: String,
        priceBasis: String,
        updatedAt: Long
    )

    @Query("DELETE FROM boq_projects WHERE id = :boqId")
    suspend fun deleteProject(boqId: Long)

    // ── lines ────────────────────────────────────────────────────────────────────────────────

    @Query("SELECT * FROM boq_lines WHERE boqId = :boqId")
    suspend fun lines(boqId: Long): List<BoqLineEntity>

    @Query("SELECT * FROM boq_lines WHERE boqId = :boqId AND itemId = :itemId")
    suspend fun line(boqId: Long, itemId: String): BoqLineEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertLine(line: BoqLineEntity): Long

    @Query("DELETE FROM boq_lines WHERE boqId = :boqId AND itemId = :itemId")
    suspend fun deleteLine(boqId: Long, itemId: String)

    @Query("DELETE FROM boq_lines WHERE boqId = :boqId")
    suspend fun clearLines(boqId: Long)

    // ── imported files ───────────────────────────────────────────────────────────────────────

    @Query("SELECT * FROM boq_imports WHERE kind = :kind ORDER BY importedAt DESC LIMIT 1")
    suspend fun latestImport(kind: String): BoqImportEntity?

    @Query("SELECT * FROM boq_imports WHERE kind = :kind AND basis = :basis LIMIT 1")
    suspend fun importOf(kind: String, basis: String): BoqImportEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveImport(record: BoqImportEntity): Long

    /** Keeps the app on one month: importing December replaces November's file of the same kind. */
    @Query("DELETE FROM boq_imports WHERE kind = :kind AND basis <> :basis")
    suspend fun dropOtherMonths(kind: String, basis: String)
}
