package com.civileg.app.db

import androidx.room.*

@Dao
interface BeamDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBeam(beam: Beam): Long

    /** Replaces the row a recalculation is updating, matched on its primary key. */
    @Update
    suspend fun updateBeam(beam: Beam)

    @Query("SELECT * FROM beams WHERE projectId = :projectId")
    suspend fun getBeamsForProject(projectId: Long): List<Beam>

    @Delete
    suspend fun deleteBeam(beam: Beam)
}
