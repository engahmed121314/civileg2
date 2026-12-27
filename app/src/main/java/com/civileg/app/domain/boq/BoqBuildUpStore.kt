// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.boq

import com.google.gson.Gson
import com.google.gson.JsonParser

/**
 * What the build-up sheet keeps between openings: the project's region, the workbook map the user
 * imported (if any), and what they measured and priced.
 *
 * It is stored as JSON so the same shape can be read back by the parser that wrote it, and so a
 * future field can be added without a database migration. A record that does not decode is treated
 * as no record at all: a half-read build-up would be worse than an empty one.
 */
object BoqBuildUpStore {

    const val KIND = "boq-build-up"

    data class Snapshot(
        val region: ProjectRegion,
        /** Null when the page is on the derived structure. */
        val map: WorkbookMap?,
        val entries: Map<String, BuildUpEntry>
    )

    private val gson = Gson()

    fun encode(snapshot: Snapshot): String = gson.toJson(
        Stored(
            country = snapshot.region.country.name,
            currency = snapshot.region.currency,
            map = snapshot.map,
            entries = snapshot.entries
        )
    )

    fun decode(json: String): Snapshot? {
        val stored = try {
            gson.fromJson(json, Stored::class.java)
        } catch (e: Exception) {
            null
        } ?: return null
        val country = Country.entries.firstOrNull { it.name == stored.country } ?: return null
        val region = ProjectRegion.of(country, stored.currency) ?: return null
        val entries = stored.entries.orEmpty().filterValues { entry ->
            entry != null && entry.lineId.isNotBlank()
        }
        return Snapshot(region, stored.map, entries)
    }

    /** True when the text looks like one of these records, so a foreign payload is not read as one. */
    fun looksLikeBuildUp(json: String): Boolean = try {
        JsonParser.parseString(json).asJsonObject.has("entries")
    } catch (e: Exception) {
        false
    }

    private data class Stored(
        val country: String = "",
        val currency: String = "",
        val map: WorkbookMap? = null,
        val entries: Map<String, BuildUpEntry>? = null
    )
}
