package com.civileg.app.domain.plan2d

/**
 * The inputs a saved footing design was solved from, as the footing form needs them.
 *
 * Nothing here has a default. A form filled from defaults would quietly change the design and then save it as
 * a new one under the saved design's name, which is a wrong number presented as the saved one; so a record
 * that is missing a field or carries one that will not parse is refused whole, and the reader names what was
 * wrong. The page shows those names and fills nothing.
 */
data class FootingInputsSnapshot(
    val type: String,
    val pu: Double,
    val ps: Double?,
    val pu2: Double,
    val distanceMm: Double,
    val fcu: Double,
    val fy: Double,
    val soil: Double,
    val colB: Double,
    val colT: Double,
    val code: String,
    val preferredDiameter: Int,
    val preferredSpacing: Double,
    val maxLeftMm: Double?,
    val maxRightMm: Double?,
    val excavationDepthM: Double,
    val workingSpaceM: Double,
    val blindingThicknessM: Double,
    /** The column dowel and tie data the drawing uses, as stored; null when the design carried none. */
    val columnJson: String? = null
)

object FootingInputsFill {

    /** A record read whole, or the reasons it was refused. Never both. */
    data class Result(
        val snapshot: FootingInputsSnapshot?,
        val missing: List<String> = emptyList(),
        val unreadable: List<String> = emptyList()
    ) {
        val ok: Boolean get() = snapshot != null
    }

    /** The fields that must be present and readable before the form may be filled. */
    val requiredFields: List<String> = listOf(
        "type", "pu", "fcu", "fy", "soil", "colB", "colT", "code",
        "preferredDiameter", "preferredSpacing", "excavationDepthM", "workingSpaceM", "blindingThicknessM"
    )

    /**
     * Reads the record from its raw values, where a null value means the field is absent from the saved row.
     *
     * Every required field must be present and must parse; a field the record carries but that is not required
     * may be absent, and an optional number that is present must still parse.
     */
    fun read(raw: Map<String, String?>): Result {
        val missing = ArrayList<String>()
        val unreadable = ArrayList<String>()
        fun required(name: String): String? {
            val value = raw[name]
            if (value == null) { missing += name; return null }
            return value
        }
        fun requiredDouble(name: String): Double? {
            val value = required(name) ?: return null
            val parsed = value.toDoubleOrNull()
            if (parsed == null || !parsed.isFinite()) { unreadable += name; return null }
            return parsed
        }
        fun optionalDouble(name: String): Double? {
            val value = raw[name] ?: return null
            val parsed = value.toDoubleOrNull()
            if (parsed == null || !parsed.isFinite()) { unreadable += name; return null }
            return parsed
        }

        val type = required("type")
        val code = required("code")
        val pu = requiredDouble("pu")
        val ps = optionalDouble("ps")
        val pu2 = optionalDouble("pu2") ?: 0.0
        val distanceMm = optionalDouble("distanceMm") ?: 0.0
        val fcu = requiredDouble("fcu")
        val fy = requiredDouble("fy")
        val soil = requiredDouble("soil")
        val colB = requiredDouble("colB")
        val colT = requiredDouble("colT")
        val diameterText = required("preferredDiameter")
        val spacing = requiredDouble("preferredSpacing")
        val maxLeft = optionalDouble("maxLeftMm")
        val maxRight = optionalDouble("maxRightMm")
        val excavation = requiredDouble("excavationDepthM")
        val workingSpace = requiredDouble("workingSpaceM")
        val blinding = requiredDouble("blindingThicknessM")

        val diameter = diameterText?.toIntOrNull()
        if (diameterText != null && diameter == null) unreadable += "preferredDiameter"

        if (missing.isNotEmpty() || unreadable.isNotEmpty()) return Result(null, missing, unreadable)

        return Result(
            snapshot = FootingInputsSnapshot(
                type = type!!,
                pu = pu!!,
                ps = ps,
                pu2 = pu2,
                distanceMm = distanceMm,
                fcu = fcu!!,
                fy = fy!!,
                soil = soil!!,
                colB = colB!!,
                colT = colT!!,
                code = code!!,
                preferredDiameter = diameter!!,
                preferredSpacing = spacing!!,
                maxLeftMm = maxLeft,
                maxRightMm = maxRight,
                excavationDepthM = excavation!!,
                workingSpaceM = workingSpace!!,
                blindingThicknessM = blinding!!,
                columnJson = raw["column"]
            )
        )
    }
}
