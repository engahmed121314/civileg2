package com.civileg.app.db

import com.google.gson.JsonParser

/**
 * Assessment state of a saved design, read from the stored result JSON (no schema change).
 * Only SHEAR_WALL rows carry the verdict today. Rows saved before the verdict existed have no
 * "verdict" key and are treated as INCOMPLETE (legacy numbers were never source-verified).
 */
enum class DesignAssessment { NOT_TRACKED, PASS, FAIL, INCOMPLETE }

fun Design.assessment(): DesignAssessment {
    if (type != DesignType.SHEAR_WALL) return DesignAssessment.NOT_TRACKED
    val obj = try { JsonParser.parseString(results).asJsonObject } catch (e: Exception) { return DesignAssessment.INCOMPLETE }
    return when (obj.get("verdict")?.takeIf { !it.isJsonNull }?.asString) {
        "PASS" -> DesignAssessment.PASS
        "FAIL" -> DesignAssessment.FAIL
        else -> DesignAssessment.INCOMPLETE
    }
}

/** True when the stored steel/capacity numbers are not a verified design quantity. */
fun Design.quantitiesProvisional(): Boolean = assessment() == DesignAssessment.INCOMPLETE ||
    (assessment() == DesignAssessment.FAIL && hasUnassessed())

private fun Design.hasUnassessed(): Boolean = try {
    JsonParser.parseString(results).asJsonObject.getAsJsonArray("unassessed")?.size()?.let { it > 0 } ?: true
} catch (e: Exception) { true }
