// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.boq

import com.google.gson.JsonArray
import com.google.gson.JsonObject

/**
 * A price table written back out as the price file the estimate tab stores.
 *
 * The page keeps one payload shape for a price table, whichever way it arrived: a file read by
 * [BoqImport] or a workbook read by [BoqPriceSheet] both end up stored as this JSON. Writing the
 * table rather than the workbook's bytes means the stored record is the same size and the same shape
 * for both paths, and that reading it back is the same parser, so the two imports cannot drift.
 *
 * Everything the table carries is written, including each row's precision: a table read from a price
 * list that states months is stored as months, and comes back as months.
 */
object BoqPriceJson {

    fun write(table: PriceTable): String {
        val root = JsonObject()
        root.addProperty("kind", BoqImport.PRICE_KIND)
        root.addProperty("name", table.name)
        root.addProperty("basis", table.basis)

        val currencies = JsonObject()
        table.currencies.forEach { (country, code) -> currencies.addProperty(country.name, code) }
        root.add("currencies", currencies)

        val rows = JsonArray()
        for (row in table.rows) {
            val json = JsonObject()
            json.addProperty("country", row.country.name)
            json.addProperty("no", row.no)
            json.addProperty("description", row.description)
            json.addProperty("unit", row.unit.symbolAr)
            json.addProperty("price", row.price)
            json.addProperty("date", row.date)
            json.addProperty("precision", row.datePrecision.name)
            if (row.section.isNotBlank()) json.addProperty("section", row.section)
            if (row.kind.isNotBlank()) json.addProperty("kind", row.kind)
            rows.add(json)
        }
        root.add("rows", rows)
        return root.toString()
    }
}
