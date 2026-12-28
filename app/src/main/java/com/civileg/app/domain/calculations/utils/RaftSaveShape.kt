package com.civileg.app.domain.calculations.utils

import org.json.JSONArray
import org.json.JSONObject

/**
 * What a saved raft design has to carry besides its result.
 *
 * The result states the checks, the strips and the quantities, and it states neither the raft's width, nor its length,
 * nor the columns it was designed for - so a record built from the result alone could not say what plan it came from.
 * These are the inputs, kept as data so the record can be reopened faithfully the day a page can load one back.
 *
 * [fields] is the plain map a test can hold to; [inputsJson] is the same thing written the way the repository stores it.
 */
object RaftSaveShape {

    fun fields(input: RaftFoundationEngine.Input): Map<String, Any?> = linkedMapOf(
        "raftWidthMm" to input.raftWidthMm,
        "raftLengthMm" to input.raftLengthMm,
        "thicknessMm" to input.thicknessMm,
        // Null means the engineer did not enter it and the code's minimum cover was used; a 0.0 would read as a cover.
        "coverMm" to input.coverMm,
        "soilAllowableKpa" to input.soilAllowableKpa,
        "fcu" to input.fcu,
        "fy" to input.fy,
        "code" to input.code.name,
        "esoilMpa" to input.esoilMpa,
        "subgradeKnM3" to input.subgradeKnM3,
        "stockLengthMm" to input.stockLengthMm,
        "columns" to input.columns.map { linkedMapOf(
            "xMm" to it.xMm, "yMm" to it.yMm, "widthMm" to it.widthMm, "depthMm" to it.depthMm,
            "puKn" to it.puKn, "psKn" to it.psKn
        ) }
    )

    fun inputsJson(input: RaftFoundationEngine.Input): String {
        val o = JSONObject()
        fields(input).forEach { (k, v) ->
            when (v) {
                null -> Unit // an absent key says "not entered"; a 0.0 or "" would read as a value
                is List<*> -> o.put(k, JSONArray().apply { v.forEach { row -> put(JSONObject(row as Map<*, *>)) } })
                else -> o.put(k, v)
            }
        }
        return o.toString()
    }
}
