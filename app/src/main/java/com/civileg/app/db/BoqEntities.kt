// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * The quantities page's own tables.
 *
 * Nothing here holds a rate, a unit or a description of a catalogue item: those come from the
 * imported price file and the catalogue in code. What is stored is what the user did — the project
 * he is estimating, the quantity he measured, the price he picked, and the numbers he supplied for
 * the components that need one.
 */

/**
 * One priced estimate. [projectId] links it to a project when the page was opened from one, and is
 * null when the estimate stands on its own. [priceBasis] is the month of the imported price file it
 * was priced against, kept so a later import cannot silently reprice an old estimate.
 */
@Entity(
    tableName = "boq_projects",
    foreignKeys = [
        ForeignKey(
            entity = Project::class,
            parentColumns = ["id"],
            childColumns = ["projectId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["projectId"])]
)
data class BoqProjectEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val projectId: Long? = null,
    val name: String,
    /** [com.civileg.app.domain.boq.Country] name: EGYPT, SAUDI or UAE. */
    val country: String,
    val currency: String,
    val priceBasis: String,
    val createdAt: Long,
    val updatedAt: Long
)

/**
 * One catalogue item inside one estimate. [choice] is a [com.civileg.app.domain.boq.PriceChoice]:
 * NONE, FROM_RECIPE, OLD_RATE or DIRECT_ROW. A line with no price chosen stores NONE and no rate;
 * an old rate is only ever stored because the user picked it.
 *
 * [parametersJson] maps a component's price-row number to the number the user supplied for it,
 * such as a layer thickness or a developed width, as {"154": 0.35}. A parameter is per line, not
 * per item, because two items can use the same component at different thicknesses.
 */
@Entity(
    tableName = "boq_lines",
    foreignKeys = [
        ForeignKey(
            entity = BoqProjectEntity::class,
            parentColumns = ["id"],
            childColumns = ["boqId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["boqId"]),
        Index(value = ["boqId", "itemId"], unique = true)
    ]
)
data class BoqLineEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val boqId: Long,
    /** Catalogue id, b001 to b077. Never a row number of a price file. */
    val itemId: String,
    /** Null until the user measures the item. Never zero as a stand-in for "not measured". */
    val quantity: Double? = null,
    val choice: String = "NONE",
    val directRowNo: Int? = null,
    /**
     * The old BOQ rate as a bare number. Kept because SQLite cannot drop a column without rebuilding
     * the table; it is no longer written and never read as a rate. An old rate is a rate only with
     * its currency, region and date, and those live together in [oldRateStamp].
     */
    val oldRate: Double? = null,
    /** The old BOQ rate with all four of its values, as JSON. Null when the user picked none. */
    val oldRateStamp: String? = null,
    val parametersJson: String = "",
    val note: String = "",
    val updatedAt: Long
)

/**
 * One imported file, kept exactly as it was imported so the parser that validated it is also the
 * one that reads it back. [kind] is "price-table" or "boq-recipe"; one row per kind per month.
 */
@Entity(
    tableName = "boq_imports",
    indices = [Index(value = ["kind", "basis"], unique = true)]
)
data class BoqImportEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val kind: String,
    val name: String,
    val basis: String,
    val importedAt: Long,
    val payload: String
) {
    companion object {
        const val KIND_PRICE_TABLE = "price-table"
        const val KIND_RECIPE = "boq-recipe"
    }
}
