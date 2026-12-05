package com.civileg.app.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction

/** A stored plan: its header row and its element rows, read or written as one unit. */
data class Plan2DStored(
    val plan: Plan2DEntity,
    val elements: List<Plan2DElementEntity>
)

@Dao
interface Plan2DDao {

    @Query("SELECT * FROM plan_2d WHERE projectId = :projectId")
    suspend fun plan(projectId: Long): Plan2DEntity?

    @Query("SELECT * FROM plan_2d_elements WHERE projectId = :projectId ORDER BY elementId")
    suspend fun elements(projectId: Long): List<Plan2DElementEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPlan(row: Plan2DEntity)

    /**
     * Inserts the element rows of one save. Deliberately not REPLACE: the unique index on
     * (projectId, kind, markNumber) has to refuse a repeated mark, not let the second row delete the first,
     * which would reload the plan one element short of what the user placed. [save] is one transaction, so a
     * refusal rolls back to the plan that was stored before it.
     */
    @Insert
    suspend fun insertElements(rows: List<Plan2DElementEntity>)

    @Query("DELETE FROM plan_2d_elements WHERE projectId = :projectId")
    suspend fun clearElements(projectId: Long)

    @Query("DELETE FROM plan_2d WHERE projectId = :projectId")
    suspend fun deletePlanRow(projectId: Long)

    /** Deletes the whole plan of one project: its elements first, then its header. */
    @Transaction
    suspend fun deletePlan(projectId: Long) {
        clearElements(projectId)
        deletePlanRow(projectId)
    }

    /** The design a placed element is drawn from, or null when it has none yet. */
    @Query("SELECT designId FROM plan_2d_elements WHERE projectId = :projectId AND elementId = :elementId")
    suspend fun elementDesignId(projectId: Long, elementId: Int): Long?

    /**
     * Points one placed element at a design row. Deliberately one column of one row: the plan is not re-saved
     * to record a link, so an element's page cannot overwrite a plan that has moved on since the page opened.
     * Returns the number of rows changed, which is zero when the element is no longer in the plan.
     */
    @Query("UPDATE plan_2d_elements SET designId = :designId WHERE projectId = :projectId AND elementId = :elementId")
    suspend fun setElementDesign(projectId: Long, elementId: Int, designId: Long): Int

    /** Reads the header and the elements together, so a half-written plan cannot be read. */
    @Transaction
    suspend fun load(projectId: Long): Plan2DStored? =
        plan(projectId)?.let { Plan2DStored(it, elements(projectId)) }

    /** Replaces the plan of one project in a single transaction: header, then elements. */
    @Transaction
    suspend fun save(row: Plan2DEntity, elements: List<Plan2DElementEntity>) {
        upsertPlan(row)
        clearElements(row.projectId)
        if (elements.isNotEmpty()) insertElements(elements)
    }
}
