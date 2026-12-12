package com.civileg.app.domain.calculations.base

import com.google.gson.JsonObject

/**
 * Reads a tank wall's steel out of a row written before the wall carried directions.
 *
 * Those rows hold one flat required area and one provided area, with no direction on them. The row's tank type is what
 * says which direction that area belonged to, because the two paths put different things there: the circular path wrote
 * the hoop total of clause 6-5-2-2, and the rectangular path wrote the horizontal requirement, which is the same
 * direction under its rectangular name. So the mapping is by the type beside it, and it is a reading, not a guess.
 *
 * The migrated direction is marked MIGRATED: the number is real, its label was not recorded. The other direction is
 * NOT_RECORDED - the row never carried it - and a surface must say so rather than print a zero.
 *
 * Returns null when the type is neither circular nor rectangular, or when the row carries no areas at all. Null means
 * "cannot be determined", and the caller reports the wall as not recorded; it is never mapped into a direction.
 */
object TankWallMigration {

    private val CIRCULAR = setOf("CIRCULAR_GROUND", "CIRCULAR_ELEVATED", "CIRCULAR_UNDERGROUND", "CIRCULAR")
    private val RECTANGULAR = setOf("RECTANGULAR_GROUND", "RECTANGULAR_ELEVATED", "RECTANGULAR_UNDERGROUND", "RECTANGULAR")

    /** True when [wall] already carries directions and needs no migration. */
    fun carriesDirections(wall: JsonObject): Boolean = wall.has("vertical") || wall.has("hoop")

    fun migrate(wall: JsonObject, tankTypeName: String?): TankWallReinforcement? {
        if (carriesDirections(wall)) return null
        val type = tankTypeName?.trim()?.uppercase() ?: return null
        if (type !in CIRCULAR && type !in RECTANGULAR) return null
        val required = wall.doubleOrNull("astRequired") ?: return null
        val provided = wall.doubleOrNull("astProvided") ?: return null

        val migrated = TankWallDirection(
            requiredMm2PerM = required,
            providedMm2PerM = provided,
            barDiameterMm = wall.doubleOrNull("barDiameter") ?: 0.0,
            spacingMm = wall.doubleOrNull("spacing") ?: 0.0,
            numberOfBars = wall.intOrNull("numberOfBars") ?: 0,
            state = DirectionState.MIGRATED,
            basis = ""
        )
        val notRecorded = TankWallDirection(
            requiredMm2PerM = 0.0,
            providedMm2PerM = 0.0,
            barDiameterMm = 0.0,
            spacingMm = 0.0,
            numberOfBars = 0,
            state = DirectionState.NOT_RECORDED,
            basis = ""
        )
        return TankWallReinforcement(
            vertical = notRecorded,
            hoop = migrated,
            isSafe = wall.booleanOrNull("isSafe") ?: false,
            utilizationRatio = wall.doubleOrNull("utilizationRatio") ?: 0.0,
            warnings = wall.stringList("warnings"),
            warningsEn = wall.stringList("warningsEn"),
            codeNotes = wall.stringList("codeNotes"),
            description = wall.stringOrNull("description") ?: ""
        )
    }

    private fun JsonObject.doubleOrNull(name: String): Double? =
        if (has(name) && !get(name).isJsonNull) get(name).asDouble else null

    private fun JsonObject.intOrNull(name: String): Int? =
        if (has(name) && !get(name).isJsonNull) get(name).asInt else null

    private fun JsonObject.booleanOrNull(name: String): Boolean? =
        if (has(name) && !get(name).isJsonNull) get(name).asBoolean else null

    private fun JsonObject.stringOrNull(name: String): String? =
        if (has(name) && !get(name).isJsonNull) get(name).asString else null

    private fun JsonObject.stringList(name: String): List<String> {
        if (!has(name) || get(name).isJsonNull || !get(name).isJsonArray) return emptyList()
        return get(name).asJsonArray.map { it.asString }
    }
}
