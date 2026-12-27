package com.civileg.app.db

import com.civileg.app.domain.entities.ColumnBracing
import com.civileg.app.domain.entities.DesignCode
import com.civileg.app.domain.entities.FrameAnalysisSettings
import com.civileg.app.domain.entities.JointLoadingType
import com.civileg.app.domain.entities.JointTransverseBeams
import com.civileg.app.domain.entities.LoadCombinationFrame
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser

/**
 * The calculation settings of a saved frame design: written into the record's inputData and read back from it.
 *
 * Why this exists: saveFrameAnalysisDesign wrote no settings at all, so a reopened design took whatever the
 * session happened to hold. Braced and unbraced pick different rows of ECP Tables 6-7 and 6-8, so the same record
 * could reopen with a different slenderness verdict than the one it was designed under, and nothing on the screen
 * said so. A record that does not restore the inputs it was computed with looks complete while it is stale.
 *
 * What a record says and what it never said are kept apart on the way back in. Decoding starts from the Kotlin
 * defaults of [FrameAnalysisSettings] and copies only the keys the JSON actually carries, so a setting that was
 * never saved is reported in [Decoded.missing] rather than presented as the original value. That is the shape
 * Gson would get wrong on its own: it instantiates the class without its constructor, so an absent field arrives
 * as the JVM default - null for an enum - and not as the Kotlin default.
 */
object FrameSettingsCodec {

    /** Key inside a saved design's inputData. Absent on every record written before this codec existed. */
    const val KEY = "settings"

    /** Every key [encode] writes. A record that lacks one of them is reported as missing, never filled in silence. */
    val KEYS = listOf(
        "designCode", "steelFy", "eColumn", "eSteel", "loadCombinations", "includeSelfWeight",
        "jointLoadingType", "jointTransverseBeams", "columnBracing", "columnBracingMinor",
        "isPartOfSfrs", "seismicSystemCode", "sds", "redundancyRho"
    )

    /**
     * Settings the verdict depends on, checked against what the engine and the checks actually read:
     * - designCode, loadCombinations, includeSelfWeight, eSteel: consumed by the analysis (factors, self weight, stiffness).
     * - columnBracing, columnBracingMinor: consumed by SlendernessClassifier (Tables 6-7 and 6-8).
     * - jointLoadingType, jointTransverseBeams: consumed by JointClassifier, so they change the joint checks.
     * - isPartOfSfrs, seismicSystemCode: consumed by the chapter-18 seismic check the page prints.
     * - sds, redundancyRho: consumed by the SBC 304 (5.3.1e) and (5.3.1g) combinations the frame forms, so they decide
     *   the factored demands a design was made under.
     * An absent or damaged one of these means a recomputed verdict is not the record's verdict, so the page must
     * get the engineer's confirmation and a fresh solve before presenting one as valid.
     *
     * eColumn is deliberately not here: nothing reads it - the engine computes Ec from fcu per member.
     * steelFy is not here either: the record has always carried it in its own key, so a row without a settings block
     * still restores it and its absence cannot be a silent default.
     */
    val LOAD_BEARING = listOf(
        "designCode", "columnBracing", "columnBracingMinor", "includeSelfWeight", "loadCombinations",
        "eSteel", "jointLoadingType", "jointTransverseBeams", "isPartOfSfrs", "seismicSystemCode",
        "sds", "redundancyRho"
    )

    /**
     * A decoded settings block.
     *
     * [settings] is what the record states, over the Kotlin defaults for anything it does not state.
     * [missing] names the keys the record does not carry. [invalid] names the keys it carries in a form that could
     * not be read. [hadBlock] is false for a record written before the block existed, which is a different fact
     * from a block that is present and incomplete.
     */
    data class Decoded(
        val settings: FrameAnalysisSettings,
        val missing: List<String>,
        val invalid: List<String>,
        val hadBlock: Boolean
    ) {
        val needsReview: Boolean get() = missing.isNotEmpty() || invalid.isNotEmpty()

        /** The load-bearing keys that were not restored, damaged ones first. */
        val blocking: List<String> get() = (invalid + missing).filter { it in LOAD_BEARING }.distinct()

        val blocksVerdict: Boolean get() = blocking.isNotEmpty()
    }

    /**
     * The blocking keys the engineer has not confirmed or corrected yet. Empty means every setting the record failed
     * to state has been looked at, so a fresh solve may be trusted; anything left here keeps the verdict untrusted.
     */
    fun remainingBlocking(decoded: Decoded, confirmed: Set<String>): List<String> =
        decoded.blocking.filter { it !in confirmed }

    fun encode(settings: FrameAnalysisSettings): String {
        val o = JsonObject()
        o.addProperty("designCode", settings.designCode.name)
        o.addProperty("steelFy", settings.steelFy)
        o.addProperty("eColumn", settings.eColumn)
        o.addProperty("eSteel", settings.eSteel)
        o.addProperty("includeSelfWeight", settings.includeSelfWeight)
        o.addProperty("jointLoadingType", settings.jointLoadingType.name)
        o.addProperty("columnBracing", settings.columnBracing.name)
        o.addProperty("columnBracingMinor", settings.columnBracingMinor.name)
        o.addProperty("isPartOfSfrs", settings.isPartOfSfrs)
        o.addProperty("seismicSystemCode", settings.seismicSystemCode)
        // Written even when absent, as null: a record then states "no Sds given" instead of looking like one written
        // before the field existed.
        o.add("sds", settings.sds?.let { com.google.gson.JsonPrimitive(it) }
            ?: com.google.gson.JsonNull.INSTANCE)
        o.add("redundancyRho", settings.redundancyRho?.let { com.google.gson.JsonPrimitive(it) }
            ?: com.google.gson.JsonNull.INSTANCE)
        o.add("loadCombinations", JsonArray().apply {
            settings.loadCombinations.forEach { c ->
                add(JsonObject().apply {
                    addProperty("name", c.name)
                    addProperty("dlFactor", c.dlFactor)
                    addProperty("llFactor", c.llFactor)
                    addProperty("wlFactor", c.wlFactor)
                    addProperty("nameEn", c.nameEn)
                    addProperty("requiresSpecialCheck", c.requiresSpecialCheck)
                    addProperty("eqFactor", c.eqFactor)
                })
            }
        })
        o.add("jointTransverseBeams", JsonArray().apply {
            settings.jointTransverseBeams.forEach { b ->
                add(JsonObject().apply {
                    addProperty("nodeId", b.nodeId)
                    addProperty("count", b.count)
                    addProperty("widthMm", b.widthMm)
                    addProperty("depthMm", b.depthMm)
                })
            }
        })
        return o.toString()
    }

    /** Decodes a settings block. A null or blank [raw] means the record carries none. */
    fun decode(raw: String?): Decoded {
        val defaults = FrameAnalysisSettings()
        if (raw.isNullOrBlank()) return Decoded(defaults, KEYS, emptyList(), hadBlock = false)
        val o = runCatching { JsonParser.parseString(raw) }.getOrNull()
            ?.takeIf { it.isJsonObject }?.asJsonObject
            ?: return Decoded(defaults, emptyList(), KEYS, hadBlock = true)

        var s = defaults
        val missing = mutableListOf<String>()
        val invalid = mutableListOf<String>()

        fun string(key: String): String? = o.get(key)
            ?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isString }?.asString
        fun number(key: String): Double? = o.get(key)
            ?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isNumber }?.asDouble
        fun flag(key: String): Boolean? = o.get(key)
            ?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isBoolean }?.asBoolean

        if (!o.has("designCode")) missing += "designCode" else {
            val e = DesignCode.entries.firstOrNull { it.name == string("designCode") }
            if (e == null) invalid += "designCode" else s = s.copy(designCode = e)
        }
        if (!o.has("steelFy")) missing += "steelFy" else {
            val v = number("steelFy")
            if (v == null || v <= 0.0) invalid += "steelFy" else s = s.copy(steelFy = v)
        }
        if (!o.has("eColumn")) missing += "eColumn" else {
            val v = number("eColumn")
            if (v == null || v <= 0.0) invalid += "eColumn" else s = s.copy(eColumn = v)
        }
        if (!o.has("eSteel")) missing += "eSteel" else {
            val v = number("eSteel")
            if (v == null || v <= 0.0) invalid += "eSteel" else s = s.copy(eSteel = v)
        }
        if (!o.has("includeSelfWeight")) missing += "includeSelfWeight" else {
            val v = flag("includeSelfWeight")
            if (v == null) invalid += "includeSelfWeight" else s = s.copy(includeSelfWeight = v)
        }
        if (!o.has("jointLoadingType")) missing += "jointLoadingType" else {
            val e = JointLoadingType.entries.firstOrNull { it.name == string("jointLoadingType") }
            if (e == null) invalid += "jointLoadingType" else s = s.copy(jointLoadingType = e)
        }
        if (!o.has("columnBracing")) missing += "columnBracing" else {
            val e = ColumnBracing.entries.firstOrNull { it.name == string("columnBracing") }
            if (e == null) invalid += "columnBracing" else s = s.copy(columnBracing = e)
        }
        if (!o.has("columnBracingMinor")) missing += "columnBracingMinor" else {
            val e = ColumnBracing.entries.firstOrNull { it.name == string("columnBracingMinor") }
            if (e == null) invalid += "columnBracingMinor" else s = s.copy(columnBracingMinor = e)
        }
        if (!o.has("isPartOfSfrs")) missing += "isPartOfSfrs" else {
            val v = flag("isPartOfSfrs")
            if (v == null) invalid += "isPartOfSfrs" else s = s.copy(isPartOfSfrs = v)
        }
        if (!o.has("seismicSystemCode")) missing += "seismicSystemCode" else {
            val v = string("seismicSystemCode")
            if (v == null) invalid += "seismicSystemCode" else s = s.copy(seismicSystemCode = v)
        }
        if (!o.has("sds")) missing += "sds" else {
            val el = o.get("sds")
            s = when {
                el == null || el.isJsonNull -> s.copy(sds = null)
                el.isJsonPrimitive && el.asJsonPrimitive.isNumber -> {
                    val v = el.asDouble
                    if (v.isFinite() && v >= 0.0) s.copy(sds = v) else { invalid += "sds"; s }
                }
                else -> { invalid += "sds"; s }
            }
        }
        if (!o.has("redundancyRho")) missing += "redundancyRho" else {
            val el = o.get("redundancyRho")
            s = when {
                el == null || el.isJsonNull -> s.copy(redundancyRho = null)
                el.isJsonPrimitive && el.asJsonPrimitive.isNumber -> {
                    val v = el.asDouble
                    if (v.isFinite() && v >= 1.0) s.copy(redundancyRho = v) else { invalid += "redundancyRho"; s }
                }
                else -> { invalid += "redundancyRho"; s }
            }
        }
        if (!o.has("loadCombinations")) missing += "loadCombinations" else {
            val combos = readCombinations(o.get("loadCombinations"))
            if (combos == null) invalid += "loadCombinations" else s = s.copy(loadCombinations = combos)
        }
        if (!o.has("jointTransverseBeams")) missing += "jointTransverseBeams" else {
            val beams = readTransverseBeams(o.get("jointTransverseBeams"))
            if (beams == null) invalid += "jointTransverseBeams" else s = s.copy(jointTransverseBeams = beams)
        }

        return Decoded(s, missing, invalid, hadBlock = true)
    }

    /** Null when the array is not an array of complete combinations: a half-read load set is not a load set. */
    private fun readCombinations(el: com.google.gson.JsonElement?): List<LoadCombinationFrame>? {
        if (el == null || !el.isJsonArray) return null
        return runCatching {
            el.asJsonArray.map { item ->
                val c = item.asJsonObject
                LoadCombinationFrame(
                    name = c.get("name").asString,
                    dlFactor = c.get("dlFactor").asDouble,
                    llFactor = c.get("llFactor").asDouble,
                    wlFactor = c.get("wlFactor").asDouble,
                    nameEn = c.get("nameEn")?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isString }?.asString.orEmpty(),
                    requiresSpecialCheck = c.get("requiresSpecialCheck")
                        ?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isBoolean }?.asBoolean ?: false,
                    // Absent on every combination written before the seismic rows existed, and absent means a
                    // combination with no earthquake term - which is what those were.
                    eqFactor = c.get("eqFactor")
                        ?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isNumber }?.asDouble ?: 0.0
                )
            }
        }.getOrNull()
    }

    private fun readTransverseBeams(el: com.google.gson.JsonElement?): List<JointTransverseBeams>? {
        if (el == null || !el.isJsonArray) return null
        return runCatching {
            el.asJsonArray.map { item ->
                val b = item.asJsonObject
                JointTransverseBeams(
                    nodeId = b.get("nodeId").asInt,
                    count = b.get("count").asInt,
                    widthMm = b.get("widthMm").asDouble,
                    // Absent in projects saved before the area reading; those joints keep the width judgement.
                    depthMm = b.get("depthMm")?.takeIf { it.isJsonPrimitive }?.asDouble ?: 0.0
                )
            }
        }.getOrNull()
    }
}
