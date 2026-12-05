package com.civileg.app.db

import com.civileg.app.domain.calculations.utils.CalculatorEngine
import com.civileg.app.domain.entities.DesignCode
import com.google.gson.JsonParser

/**
 * Tank designs saved while the page carried a third verdict ("NOT ASSESSED") must not reopen as incomplete.
 *
 * The page now decides SAFE or UNSAFE from its rows, so each such record is re-decided here: the inputs stored with
 * the record are re-run through the same engine path the page uses ([CalculatorEngine.designTank]) and the stored
 * verdict is replaced with the result. Records that already carry SAFE or UNSAFE are left untouched, so the pass is
 * idempotent and cheap to repeat. A record whose stored inputs cannot be read is left as it is: a verdict is never
 * guessed.
 *
 * @return the number of records rewritten.
 */
suspend fun DesignDao.migrateLegacyTankVerdicts(engine: CalculatorEngine): Int {
    var rewritten = 0
    for (design in getTankDesigns()) {
        val input = runCatching { JsonParser.parseString(design.inputData).asJsonObject }.getOrNull() ?: continue
        val stored = input.get("verdict")?.takeIf { !it.isJsonNull }?.asString
        if (stored == "SAFE" || stored == "UNSAFE") continue
        val verdict = runCatching { tankVerdict(engine, design.results) }.getOrNull() ?: continue
        input.addProperty("verdict", verdict)
        updateInputData(design.id, input.toString())
        rewritten++
    }
    return rewritten
}

/** The verdict the tank page now decides for a record's stored inputs, or null when the record does not carry them. */
private fun tankVerdict(engine: CalculatorEngine, results: String): String? {
    val r = JsonParser.parseString(results).asJsonObject
    val type = CalculatorEngine.TankType.valueOf(r.get("type").asString)
    val code = DesignCode.valueOf(r.get("code").asString)
    val heightM = r.get("height").asDouble
    // The page sizes the plan from the capacity at a water depth of height - 300 mm, so a record saved without a
    // stored capacity gives the same plan from its stored length and width.
    val capacity = r.get("capacity")?.takeIf { !it.isJsonNull }?.asDouble?.takeIf { it > 0.0 }
        ?: (r.get("length").asDouble * r.get("width").asDouble * (heightM - 0.3))
    return engine.designTank(
        type = type,
        capacity = capacity,
        heightM = heightM,
        fcu = r.get("fcu").asDouble,
        fy = r.get("fy").asDouble,
        code = code,
        floorSupportConfirmed = r.get("floorSupportConfirmed")?.takeIf { !it.isJsonNull }?.asBoolean ?: false
    ).safetyCheck
}
