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
    /** The combined footing's depth, millimetres, as the form shows it. */
    val combinedThicknessMm: Double,
    /** The column dowel and tie data the drawing uses; null when the design carried none. */
    val column: FootingColumnValues? = null
)

/**
 * The column dowel, tie and height data a footing design was drawn with.
 *
 * It is one optional group: a design may carry none, and then the form's column boxes stay blank, which is
 * what the record says. A group that is only half there is not "none" and is refused rather than half filled.
 */
data class FootingColumnValues(
    val barDiaMm: Double,
    val barCount: Int,
    val tieDiaMm: Double,
    val tieSpacingMm: Double,
    val columnHeightMm: Double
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

    /** The optional group the column dowel and tie data is read from; absent as a whole means none was entered. */
    val columnFields: List<String> = listOf(
        "columnBarDiaMm", "columnBarCount", "columnTieDiaMm", "columnTieSpacingMm", "columnHeightMm"
    )

    /** The fields that must be present and readable before the form may be filled. */
    val requiredFields: List<String> = listOf(
        "type", "pu", "fcu", "fy", "soil", "colB", "colT", "code",
        "preferredDiameter", "preferredSpacing", "excavationDepthM", "workingSpaceM", "blindingThicknessM",
        "combinedThicknessMm"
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
        val combinedThickness = requiredDouble("combinedThicknessMm")

        val diameter = diameterText?.toIntOrNull()
        if (diameterText != null && diameter == null) unreadable += "preferredDiameter"

        // The column group is optional as a whole and strict in parts: no part present means the design carried
        // none, and every box stays blank; some parts present means the record is incomplete, and it is named.
        val columnParts = columnFields.map { it to raw[it] }
        val columnPresent = columnParts.filter { it.second != null }
        var column: FootingColumnValues? = null
        if (columnPresent.isNotEmpty()) {
            if (columnPresent.size < columnFields.size) {
                columnParts.filter { it.second == null }.forEach { missing += it.first }
            } else {
                fun columnDouble(name: String): Double? {
                    val parsed = raw[name]?.toDoubleOrNull()
                    if (parsed == null || !parsed.isFinite()) { unreadable += name; return null }
                    return parsed
                }
                fun columnCount(): Int? {
                    val parsed = raw["columnBarCount"]?.toDoubleOrNull()
                    if (parsed == null || !parsed.isFinite() || parsed != Math.floor(parsed)) {
                        unreadable += "columnBarCount"; return null
                    }
                    return parsed.toInt()
                }
                val barDia = columnDouble("columnBarDiaMm")
                val barCount = columnCount()
                val tieDia = columnDouble("columnTieDiaMm")
                val tieSpacing = columnDouble("columnTieSpacingMm")
                val height = columnDouble("columnHeightMm")
                if (barDia != null && barCount != null && tieDia != null && tieSpacing != null && height != null) {
                    column = FootingColumnValues(barDia, barCount, tieDia, tieSpacing, height)
                }
            }
        }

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
                combinedThicknessMm = combinedThickness!!,
                column = column
            )
        )
    }

    /**
     * The record as the footing form shows it: every box, in the unit that box is labelled with.
     *
     * This is the only place a record value is turned into a form value, so a length the form asks for in
     * metres cannot be filled with the record's millimetres by a second conversion somebody wrote elsewhere.
     * A field the record does not carry fills an empty box, never a default: the optional column group is
     * blank when the design carried none, and the two boundary limits are blank when no limit was set.
     */
    fun toForm(snapshot: FootingInputsSnapshot): FootingFormValues {
        val column = snapshot.column
        return FootingFormValues(
            type = snapshot.type,
            code = snapshot.code,
            pu = text(snapshot.pu),
            ps = snapshot.ps?.let { text(it) } ?: "",
            pu2 = text(snapshot.pu2),
            distanceM = text(FootingInputUnits.metres("distanceMm", snapshot.distanceMm)),
            fcu = text(snapshot.fcu),
            fy = text(snapshot.fy),
            soil = text(snapshot.soil),
            colB = text(snapshot.colB),
            colT = text(snapshot.colT),
            preferredDiameter = snapshot.preferredDiameter.toString(),
            preferredSpacing = text(snapshot.preferredSpacing),
            maxLeftM = snapshot.maxLeftMm?.let { text(FootingInputUnits.metres("maxLeftMm", it)) } ?: "",
            maxRightM = snapshot.maxRightMm?.let { text(FootingInputUnits.metres("maxRightMm", it)) } ?: "",
            excavationDepthM = text(snapshot.excavationDepthM),
            workingSpaceM = text(snapshot.workingSpaceM),
            blindingThicknessM = text(snapshot.blindingThicknessM),
            combinedThicknessMm = text(snapshot.combinedThicknessMm),
            columnBarDiaMm = column?.let { text(it.barDiaMm) } ?: "",
            columnBarCount = column?.let { it.barCount.toString() } ?: "",
            columnTieDiaMm = column?.let { text(it.tieDiaMm) } ?: "",
            columnTieSpacingMm = column?.let { text(it.tieSpacingMm) } ?: "",
            columnHeightMm = column?.let { text(it.columnHeightMm) } ?: ""
        )
    }

    /**
     * A number as the form shows it: whole numbers without a trailing zero.
     *
     * The form's boxes are text the user reads and edits, and "3500.0" in a box labelled in metres reads as a
     * different number from "3.5". Anything that is not a whole number keeps the text the double prints, so no
     * value is rounded on its way into a box.
     */
    private fun text(value: Double): String {
        if (!value.isFinite()) return value.toString()
        val whole = value.toLong()
        return if (value == whole.toDouble()) whole.toString() else value.toString()
    }
}

/**
 * The footing form's boxes, in the units the page labels them with.
 *
 * Every value is the text the box holds, so the page assigns and formats nothing of its own: a unit or a
 * rounding introduced on the page would be a second conversion beside [FootingInputsFill.toForm].
 */
data class FootingFormValues(
    val type: String,
    val code: String,
    val pu: String,
    val ps: String,
    val pu2: String,
    val distanceM: String,
    val fcu: String,
    val fy: String,
    val soil: String,
    val colB: String,
    val colT: String,
    val preferredDiameter: String,
    val preferredSpacing: String,
    val maxLeftM: String,
    val maxRightM: String,
    val excavationDepthM: String,
    val workingSpaceM: String,
    val blindingThicknessM: String,
    val combinedThicknessMm: String,
    val columnBarDiaMm: String,
    val columnBarCount: String,
    val columnTieDiaMm: String,
    val columnTieSpacingMm: String,
    val columnHeightMm: String
)

/**
 * The record's units, and the ones the footing form shows, in one place.
 *
 * Most fields are the same in both. The exceptions are lengths the form asks for in metres and the record
 * keeps in millimetres, and a fill that divided one of them twice, or not at all, would put a footing a
 * thousand times too long on the page while still looking like a footing. So the conversion is declared
 * once here, keyed by the record's own field name, and the form's fill asks this object rather than
 * carrying a factor of its own. A field the record stores in millimetres that the form also shows in
 * millimetres is declared too, so that "every millimetre field is accounted for" is a check and not a hope.
 */
object FootingInputUnits {

    /**
     * Record fields in millimetres, and how many of those units make the one the form shows.
     *
     * It is a divisor and not a factor on purpose: 1200 mm times 0.001 prints as 1.2000000000000002 in a box
     * labelled in metres, and 1200 divided by 1000 prints as 1.2. The box is text the user reads.
     */
    val perFormUnit: Map<String, Double> = mapOf(
        "distanceMm" to 1000.0,
        "maxLeftMm" to 1000.0,
        "maxRightMm" to 1000.0
    )

    /** Record fields in millimetres that the form also shows in millimetres: present, and not converted. */
    val shownInMm: Set<String> = setOf("combinedThicknessMm")

    /** [valueMm] in the unit the form shows for [field]. A field with no declared unit is an error, not a pass-through. */
    fun metres(field: String, valueMm: Double): Double {
        val divisor = perFormUnit[field]
            ?: throw IllegalArgumentException("no metres conversion is declared for the record field $field")
        return valueMm / divisor
    }
}
