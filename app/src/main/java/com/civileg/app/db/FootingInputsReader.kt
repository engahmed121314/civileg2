package com.civileg.app.db

import com.civileg.app.domain.plan2d.FootingInputsFill
import com.google.gson.JsonObject
import com.google.gson.JsonParser

/**
 * Reads the input record a footing row was solved from, and hands the strict reader its raw values.
 *
 * This layer only navigates the JSON tree: it turns each field into the text the row holds, and a field the
 * row does not have becomes null. Every decision about what counts as present and readable is in
 * [FootingInputsFill], which is pure and tested; nothing here fills a value in.
 */
internal object FootingInputsReader {

    fun read(design: Design): FootingInputsFill.Result {
        val record = recordOf(design.inputData)
            ?: return FootingInputsFill.Result(null, missing = listOf(DesignRepository.SOLVED_INPUTS_KEY))
        val raw = HashMap<String, String?>()
        for (key in KEYS) raw[key] = record.string(key)
        // The column dowel and tie data is its own object. A row that carries one that is not an object hands
        // on empty text, which the strict reader refuses as unreadable rather than reading as "no column data".
        for (key in FootingInputsFill.columnFields) raw[key] = record.columnString(key)
        return FootingInputsFill.read(raw)
    }

    private fun recordOf(inputData: String?): JsonObject? {
        if (inputData.isNullOrBlank()) return null
        val root = try {
            JsonParser.parseString(inputData) as? JsonObject
        } catch (e: Exception) {
            null
        } ?: return null
        return root.get(DesignRepository.SOLVED_INPUTS_KEY)?.takeIf { it.isJsonObject }?.asJsonObject
    }

    private fun JsonObject.string(key: String): String? {
        val element = get(key) ?: return null
        if (element.isJsonNull || !element.isJsonPrimitive) return null
        return try { element.asString } catch (e: Exception) { null }
    }

    private fun JsonObject.columnString(key: String): String? {
        val column = get("column") ?: return null
        if (column.isJsonNull) return null
        if (!column.isJsonObject) return ""
        return column.asJsonObject.string(key)
    }

    // The names the record is written with: the fields of the record the footing page saves, except the column
    // group, which is read from its own object above.
    private val KEYS = listOf(
        "type", "pu", "ps", "pu2", "distanceMm", "fcu", "fy", "soil", "colB", "colT", "code",
        "preferredDiameter", "preferredSpacing", "maxLeftMm", "maxRightMm",
        "excavationDepthM", "workingSpaceM", "blindingThicknessM", "combinedThicknessMm"
    )
}
