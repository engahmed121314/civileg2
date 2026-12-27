// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.utils

import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/**
 * The saved JSON of a design row as rows a reader can look at. Nothing is recomputed, and nothing is reformatted
 * beyond naming a key: the values are the bytes that were saved.
 *
 * Two shapes, one walk: [flattenStoredResult] for a section that shows label and value only, and
 * [flattenStoredResultKeyed] for a reader that has to know which key a row came from - the saved inputs, where the
 * same key means different things on different pages (a beam's "load" is a moment, a column's is an axial force).
 */
internal fun flattenStoredResult(json: String, maxRows: Int = 400): List<Pair<String, String>>? =
    flattenStoredResultKeyed(json, maxRows)?.map { (_, label, value) -> label to value }

/** As [flattenStoredResult], keeping each row's key path as stored beside its label and value. */
internal fun flattenStoredResultKeyed(json: String, maxRows: Int = 400): List<Triple<String, String, String>>? {
    val root: Any = try {
        val t = json.trim()
        if (t.startsWith("[")) JSONArray(t) else JSONObject(t)
    } catch (e: Exception) {
        return null
    }
    val rows = ArrayList<Triple<String, String, String>>()
    fun humanize(k: String) = k.replace(Regex("([a-z0-9])([A-Z])"), "$1 $2").replace('_', ' ')
        .lowercase(Locale.ROOT).replaceFirstChar { it.uppercase() }
    fun walk(value: Any?, keyPath: String, label: String) {
        if (rows.size >= maxRows) return
        when (value) {
            is JSONObject -> value.keys().asSequence().toList().forEach { k ->
                val path = if (keyPath.isEmpty()) k else "$keyPath / $k"
                walk(value.opt(k), path, if (label.isEmpty()) humanize(k) else "$label / ${humanize(k)}")
            }
            is JSONArray -> {
                if (value.length() == 0) rows.add(Triple(keyPath, label, "-"))
                else for (i in 0 until value.length()) walk(value.opt(i), "$keyPath [${i + 1}]", "$label [${i + 1}]")
            }
            null, JSONObject.NULL -> rows.add(Triple(keyPath, label, "-"))
            else -> rows.add(Triple(keyPath, label, value.toString()))
        }
    }
    walk(root, "", "")
    return rows
}
