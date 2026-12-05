package com.civileg.app.db

import com.civileg.app.domain.plan2d.FootingKind
import com.civileg.app.domain.plan2d.FootingStatus
import com.civileg.app.domain.plan2d.PlanDesignLink
import com.civileg.app.domain.plan2d.PlanFootingResult
import com.google.gson.JsonObject
import com.google.gson.JsonParser

/**
 * Reads a saved design row into the numbers the plan draws, and nothing else.
 *
 * This is the only place where a design's stored JSON is turned into plan numbers. It never guesses: a row it
 * cannot parse, a row whose type this plan does not draw as a footing, or a row missing the numbers it needs
 * all come back as null, and the element falls back to its marker and the legend's no-result line.
 */
internal object PlanDesignLinkReader {

    /**
     * The footing [design] describes, or null when this row is not a footing the plan can draw.
     *
     * [runLengthMm] is the length the element occupies on the grid, used only by a strip footing, whose design
     * gives a required width but never the length of the wall it carries.
     */
    fun footing(design: Design, runLengthMm: Double?): PlanFootingResult? {
        val results = objectOf(design.results) ?: return null
        val input = objectOf(design.inputData)
        val kind = PlanDesignLink.footingKindOf(
            designType = design.type.name,
            kindTag = input?.string("footingKind"),
            isCombined = results.bool("isCombined") ?: false
        ) ?: return null
        val status = PlanDesignLink.statusOf(design.isSafe)
        return when (kind) {
            FootingKind.STRIP -> PlanFootingResult(
                kind = kind,
                lengthMm = PlanDesignLink.stripLengthMm(runLengthMm),
                widthMm = results.number("requiredWidthMm"),
                thicknessMm = results.number("thicknessMm"),
                status = status
            )
            FootingKind.PILE_CAP -> {
                val cap = results.obj("capResult")
                PlanFootingResult(
                    kind = kind,
                    lengthMm = cap?.number("capLength"),
                    widthMm = cap?.number("capWidth"),
                    thicknessMm = cap?.number("capThickness"),
                    piles = results.number("numberOfPiles")?.toInt() ?: 0,
                    pileDiameterMm = results.number("pileDiameterMm"),
                    status = status
                )
            }
            else -> PlanFootingResult(
                kind = kind,
                lengthMm = results.number("length"),
                widthMm = results.number("width"),
                thicknessMm = results.number("thickness"),
                status = status
            )
        }
    }

    private fun objectOf(json: String?): JsonObject? {
        if (json.isNullOrBlank()) return null
        return try {
            JsonParser.parseString(json) as? JsonObject
        } catch (e: Exception) {
            null
        }
    }

    private fun JsonObject.number(key: String): Double? {
        val element = get(key) ?: return null
        if (!element.isJsonPrimitive) return null
        val value = try { element.asDouble } catch (e: Exception) { return null }
        // A stored non-finite value is not a dimension the plan can draw.
        return if (value.isFinite() && value > 0.0) value else null
    }

    private fun JsonObject.bool(key: String): Boolean? {
        val element = get(key) ?: return null
        if (!element.isJsonPrimitive) return null
        return try { element.asBoolean } catch (e: Exception) { null }
    }

    private fun JsonObject.string(key: String): String? {
        val element = get(key) ?: return null
        if (!element.isJsonPrimitive) return null
        return try { element.asString } catch (e: Exception) { null }
    }

    private fun JsonObject.obj(key: String): JsonObject? = get(key) as? JsonObject
}
