package com.civileg.app.domain.calculations.provenance

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/**
 * Persists provenance inside Design.inputData (a JSON text column, so no Room migration). Additive only: it adds one
 * "provenance" key and never touches or renames any other key (e.g. "assessment").
 */
object ProvenanceJson {
    const val KEY = "provenance"
    const val SCHEMA_VERSION = 1

    fun toJson(values: List<ComputedValue>): JSONObject {
        require(values.map { it.key }.toSet().size == values.size) { "Duplicate provenance keys" }
        val arr = JSONArray()
        for (v in values) {
            arr.put(JSONObject().apply {
                put("key", v.key)
                put("unit", v.unit)
                put("computed", v.computed)
                put("user_value", v.userValue ?: JSONObject.NULL)
                put("value", v.value)
                put("overridden", v.isOverridden)
                put("source", v.source.wire)
                put("source_label", v.sourceLabel)
                put("inputs", JSONArray(v.inputs))
            })
        }
        return JSONObject().put("schema", SCHEMA_VERSION).put("values", arr)
    }

    /** Returns [inputData] with the provenance block added or replaced. Blank input becomes a new object. */
    fun attach(inputData: String, values: List<ComputedValue>): String {
        val root = if (inputData.isBlank()) JSONObject() else try {
            JSONObject(inputData)
        } catch (e: JSONException) {
            throw IllegalArgumentException("inputData is not a JSON object, provenance not attached", e)
        }
        root.put(KEY, toJson(values))
        return root.toString()
    }

    /**
     * Reads provenance back. Rows saved before this existed, or with a newer schema, give an empty list.
     * A malformed entry throws instead of being dropped, so a damaged record is noticed.
     */
    fun read(inputData: String): List<ComputedValue> {
        if (inputData.isBlank()) return emptyList()
        val root = try { JSONObject(inputData) } catch (e: JSONException) { return emptyList() }
        val block = root.optJSONObject(KEY) ?: return emptyList()
        if (block.optInt("schema", -1) != SCHEMA_VERSION) return emptyList()
        val arr = block.optJSONArray("values") ?: return emptyList()
        return (0 until arr.length()).map { i ->
            val o = arr.optJSONObject(i) ?: throw IllegalArgumentException("Provenance entry $i is not an object")
            try {
                val inputs = o.getJSONArray("inputs").let { a -> (0 until a.length()).map { a.getString(it) } }
                ComputedValue(
                    key = o.getString("key"),
                    unit = o.getString("unit"),
                    computed = o.getDouble("computed"),
                    source = ProvenanceSource.fromWire(o.getString("source")),
                    sourceLabel = o.getString("source_label"),
                    inputs = inputs,
                    userValue = if (o.isNull("user_value")) null else o.getDouble("user_value")
                )
            } catch (e: JSONException) {
                throw IllegalArgumentException("Provenance entry $i is malformed: ${e.message}", e)
            }
        }
    }
}
