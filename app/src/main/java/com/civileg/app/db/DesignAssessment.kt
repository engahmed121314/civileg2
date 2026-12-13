package com.civileg.app.db

import com.google.gson.JsonParser

/**
 * Assessment state of a saved design, read from the stored result JSON (no schema change).
 * SHEAR_WALL rows carry a "verdict" in results; SLAB rows carry "assessment" in inputData. Rows saved before the verdict existed have no
 * "verdict" key and are treated as INCOMPLETE (legacy numbers were never source-verified).
 */
enum class DesignAssessment { NOT_TRACKED, PASS, FAIL, INCOMPLETE, NOT_ATTEMPTED }

fun Design.assessment(): DesignAssessment {
    if (type == DesignType.SLAB || type == DesignType.HORDI_SLAB || type == DesignType.WAFFLE_SLAB) return slabAssessment()
    if (type == DesignType.SEISMIC) return seismicAssessment()
    if (type == DesignType.FRAME_ANALYSIS) return frameAssessment()
    if (type == DesignType.WATER_TANK) return tankAssessment()
    if (type == DesignType.STAIRCASE || type == DesignType.PILE_FOUNDATION) return stairAssessment()   // both save listedChecksFailed + codeAcceptanceComplete
    if (type == DesignType.FOOTING || type == DesignType.FLAT_SLAB) return slabAssessment()   // footing saves the same COMPLETE/INCOMPLETE/FAIL key in inputData
    if (type != DesignType.SHEAR_WALL) return DesignAssessment.NOT_TRACKED
    val obj = try { JsonParser.parseString(results).asJsonObject } catch (e: Exception) { return DesignAssessment.INCOMPLETE }
    return when (obj.get("verdict")?.takeIf { !it.isJsonNull }?.asString) {
        "PASS" -> DesignAssessment.PASS
        "FAIL" -> DesignAssessment.FAIL
        else -> DesignAssessment.INCOMPLETE
    }
}

/**
 * Solid/other slabs save "assessment" (COMPLETE / INCOMPLETE / FAIL) in inputData. Rows saved before that key existed
 * (or unreadable JSON) are INCOMPLETE: the saved boolean alone cannot tell incomplete from failed, so they are never counted as failed.
 */
private fun Design.slabAssessment(): DesignAssessment = try {
    when (JsonParser.parseString(inputData).asJsonObject.get("assessment")?.takeIf { !it.isJsonNull }?.asString) {
        "COMPLETE" -> DesignAssessment.PASS
        "FAIL" -> DesignAssessment.FAIL
        // A row whose engine produced no design. It is neither a pass nor a failure, and it must not be counted as
        // one: before this value existed those rows read as INCOMPLETE, which reads as partial work.
        "NOT_ATTEMPTED" -> DesignAssessment.NOT_ATTEMPTED
        else -> DesignAssessment.INCOMPLETE
    }
} catch (e: Exception) { DesignAssessment.INCOMPLETE }

/**
 * Frame rows save "verdict" (SAFE / UNSAFE / NOT_ASSESSED) in inputData, derived from the member designs at save time.
 * Only an explicit UNSAFE is FAIL; NOT_ASSESSED, a missing key (rows saved before this key existed, which carried a
 * hard-coded isSafe = true) and bad JSON are INCOMPLETE. The isSafe column alone is never read as a pass.
 */
private fun Design.frameAssessment(): DesignAssessment = try {
    when (JsonParser.parseString(inputData).asJsonObject.get("verdict")?.takeIf { !it.isJsonNull }?.asString) {
        "SAFE" -> DesignAssessment.PASS
        "UNSAFE" -> DesignAssessment.FAIL
        else -> DesignAssessment.INCOMPLETE
    }
} catch (e: Exception) { DesignAssessment.INCOMPLETE }

/**
 * Seismic rows save "status" (FAIL / INCOMPLETE) in inputData. A seismic design is never a verified PASS today;
 * only an explicit FAIL is FAIL, everything else (missing key, legacy rows, bad JSON) is INCOMPLETE.
 */
private fun Design.seismicAssessment(): DesignAssessment = try {
    if (JsonParser.parseString(inputData).asJsonObject.get("status")?.takeIf { !it.isJsonNull }?.asString == "FAIL") DesignAssessment.FAIL else DesignAssessment.INCOMPLETE
} catch (e: Exception) { DesignAssessment.INCOMPLETE }

/**
 * Tank rows save "verdict" (SAFE / UNSAFE / ASSESSMENT INCOMPLETE) in inputData. Only an explicit UNSAFE is FAIL;
 * anything else - an incomplete assessment, a legacy row whose verdict was the phrase this app no longer prints, a
 * missing key and bad JSON - is INCOMPLETE. The isSafe column alone is never read as a failure.
 */
private fun Design.tankAssessment(): DesignAssessment = try {
    when (JsonParser.parseString(inputData).asJsonObject.get("verdict")?.takeIf { !it.isJsonNull }?.asString) {
        "SAFE" -> DesignAssessment.PASS
        "UNSAFE" -> DesignAssessment.FAIL
        else -> DesignAssessment.INCOMPLETE
    }
} catch (e: Exception) { DesignAssessment.INCOMPLETE }

/**
 * Stair rows save codeAcceptanceComplete and listedChecksFailed in inputData (a saved stair is always isSafe=false).
 * listedChecksFailed true = FAIL; false with incomplete acceptance = INCOMPLETE (pending, not failed); false and complete = PASS.
 * Rows saved before listedChecksFailed existed (or bad JSON) are INCOMPLETE (decision 10:38: saved isSafe was always false, so neither FAIL nor PASS can be claimed).
 */
private fun Design.stairAssessment(): DesignAssessment = try {
    val o = JsonParser.parseString(inputData).asJsonObject
    val failed = o.get("listedChecksFailed")?.takeIf { !it.isJsonNull }?.asBoolean
    val complete = o.get("codeAcceptanceComplete")?.takeIf { !it.isJsonNull }?.asBoolean
    when {
        failed == null -> DesignAssessment.INCOMPLETE
        failed -> DesignAssessment.FAIL
        complete == false -> DesignAssessment.INCOMPLETE
        complete == true -> DesignAssessment.PASS
        else -> DesignAssessment.INCOMPLETE
    }
} catch (e: Exception) { DesignAssessment.INCOMPLETE }

/** True when the stored steel/capacity numbers are not a verified design quantity. */
fun Design.quantitiesProvisional(): Boolean = type == DesignType.SHEAR_WALL && (assessment() == DesignAssessment.INCOMPLETE ||
    (assessment() == DesignAssessment.FAIL && hasUnassessed()))

private fun Design.hasUnassessed(): Boolean = try {
    JsonParser.parseString(results).asJsonObject.getAsJsonArray("unassessed")?.size()?.let { it > 0 } ?: true
} catch (e: Exception) { true }
