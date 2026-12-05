package com.civileg.app.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * The 2D plan of one project: the header row.
 *
 * One row per project, written on the first edit, deleted with the project. The grid spans and the column
 * and footing type definitions are stored as JSON because they are small and always read whole, the way
 * designs.inputData and building_layouts.jsonModelData already are. The placed elements live in
 * [Plan2DElementEntity], not here.
 *
 * nextElementId, columnMarkHighWater and footingMarkHighWater are stored because they cannot be derived
 * from the elements that survive: they are what stops a reopened plan reusing a deleted element's id or a
 * deleted column's mark.
 */
@Entity(
    tableName = "plan_2d",
    foreignKeys = [ForeignKey(
        entity = Project::class,
        parentColumns = ["id"],
        childColumns = ["projectId"],
        onDelete = ForeignKey.CASCADE
    )]
)
data class Plan2DEntity(
    @PrimaryKey
    val projectId: Long,
    val gridXSpansJson: String,
    val gridYSpansJson: String,
    val typesJson: String,
    /** Layer visibility and hatch per element kind, as JSON; empty means every layer is visible. */
    @ColumnInfo(defaultValue = "''")
    val layersJson: String,
    val nextElementId: Int,
    val columnMarkHighWater: Int,
    val footingMarkHighWater: Int,
    /** Version of the payload in this row, so a later room table can read an older plan. */
    val schemaVersion: Int,
    val updatedAt: Long
)

/**
 * One placed element of a project's plan.
 *
 * The unique index on (projectId, kind, markNumber) is deliberate: it makes the database enforce the rule
 * the bar schedule depends on, that two elements of one kind cannot carry the same mark number. A bug that
 * tries is refused at the save instead of producing a plan whose sheet has to withhold its total.
 */
@Entity(
    tableName = "plan_2d_elements",
    indices = [
        Index(value = ["projectId"]),
        Index(value = ["projectId", "kind", "markNumber"], unique = true)
    ],
    foreignKeys = [ForeignKey(
        entity = Project::class,
        parentColumns = ["id"],
        childColumns = ["projectId"],
        onDelete = ForeignKey.CASCADE
    )]
)
data class Plan2DElementEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val projectId: Long,
    /** The plan's own element id, the one PlacedElement.id carries; not the row id. */
    val elementId: Int,
    val kind: String,
    val typeId: String,
    val gridI: Int,
    val gridJ: Int,
    /** End node of the footprint; equal to gridI and gridJ for a point element. */
    @ColumnInfo(defaultValue = "0")
    val toI: Int,
    @ColumnInfo(defaultValue = "0")
    val toJ: Int,
    /** The design row this element is drawn from; null when it has no design result yet. */
    val designId: Long?,
    /** The placement number the mark is made from. */
    val markNumber: Int
)
