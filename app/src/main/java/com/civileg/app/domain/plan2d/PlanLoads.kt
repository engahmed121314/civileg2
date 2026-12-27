package com.civileg.app.domain.plan2d

/**
 * The loads the plan's elements carry, read from the types they were placed with.
 *
 * The plan holds a type; the page that designs the element holds the design. A load is an input of that design, so the
 * plan shows the number the type carries and writes back to that same type: an edit here is an edit of the type, and
 * every element placed with it designs with the new number. A per-element copy would be a second design of one element,
 * and the two would part company the first time either was edited.
 *
 * Nothing here is factored, combined, defaulted or added up. A service load keeps the dead and the live number the page
 * takes, apart, because the page applies its own code's factors to them; a number the page takes factored is labelled
 * factored; a hordi's moment and shear are design forces, and are labelled as what they are rather than as loads. A
 * number that is not a load - a raft type's bearing capacity - is not here at all.
 */

/** The family whose page takes these numbers. A raft's type carries a bearing capacity, not a load, so it has none. */
enum class LoadFamily { BEAM, COLUMN, FOOTING, HORDI }

/**
 * What one number is, so the page can say it in the field's own label rather than in a paragraph: a service dead load,
 * a service live load, a service total the page takes whole, a factored force, or a design force the page is given.
 */
enum class LoadNature { SERVICE_DEAD, SERVICE_LIVE, SERVICE_TOTAL, FACTORED, DESIGN_FORCE }

/** One load input of one type, named the way the page that designs the element names it, in that page's unit. */
enum class LoadField(val family: LoadFamily, val unit: String, val nature: LoadNature) {
    /** A beam's service dead load, kN/m, self-weight excluded: the beam page adds that itself. */
    BEAM_DEAD(LoadFamily.BEAM, "kN/m", LoadNature.SERVICE_DEAD),
    /** A beam's service live load, kN/m. */
    BEAM_LIVE(LoadFamily.BEAM, "kN/m", LoadNature.SERVICE_LIVE),
    /** The column page's factored axial load, kN. That page takes one factored number, so the plan carries one. */
    COLUMN_PU(LoadFamily.COLUMN, "kN", LoadNature.FACTORED),
    /** The footing page's factored column load, kN. */
    FOOTING_P(LoadFamily.FOOTING, "kN", LoadNature.FACTORED),
    /** The footing page's service column load, kN: it needs it for a single-column footing. */
    FOOTING_SERVICE(LoadFamily.FOOTING, "kN", LoadNature.SERVICE_TOTAL),
    /** The hordi page's design moment, kN.m, which that page takes as given. */
    HORDI_MOMENT(LoadFamily.HORDI, "kN.m", LoadNature.DESIGN_FORCE),
    /** The hordi page's design shear, kN. */
    HORDI_SHEAR(LoadFamily.HORDI, "kN", LoadNature.DESIGN_FORCE)
}

/** One number on one type. */
data class LoadValue(val field: LoadField, val value: Double)

/** One type the plan placed: the numbers it carries and the elements that read them. */
data class TypeLoads(
    val family: LoadFamily,
    val typeId: String,
    val values: List<LoadValue>,
    /** The ids of the elements placed with this type, in plan order. */
    val elementIds: List<Int>
) {
    val placedCount: Int get() = elementIds.size

    fun valueOf(field: LoadField): Double? = values.firstOrNull { it.field == field }?.value
}

/**
 * The load groups of the plan, in the order its elements were placed.
 *
 * Only a type that has an element placed with it appears: this is the plan's own loads, not the catalogue of types it
 * could place. A type the plan no longer carries, or a raft, carries no numbers here and is left out rather than shown
 * empty - a group with no row would read as a load of zero.
 */
fun PlanState.typeLoads(): List<TypeLoads> {
    val placed = LinkedHashMap<String, MutableList<Int>>()
    elements.forEach { el ->
        val family = el.kind.loadFamily() ?: return@forEach
        placed.getOrPut(family.name + "|" + el.typeId) { ArrayList() }.add(el.id)
    }
    return placed.mapNotNull { (key, ids) ->
        val family = LoadFamily.valueOf(key.substringBefore('|'))
        val typeId = key.substringAfter('|')
        val values = loadsOf(family, typeId)
        if (values.isEmpty()) null else TypeLoads(family, typeId, values, ids)
    }
}

/** The family that designs an element of this kind, or null for the kind whose type carries no load. */
private fun PlanElementKind.loadFamily(): LoadFamily? = when (this) {
    PlanElementKind.BEAM_X, PlanElementKind.BEAM_Y -> LoadFamily.BEAM
    PlanElementKind.COLUMN -> LoadFamily.COLUMN
    PlanElementKind.FOOTING -> LoadFamily.FOOTING
    PlanElementKind.HORDI -> LoadFamily.HORDI
    PlanElementKind.RAFT -> null
}

private fun PlanState.loadsOf(family: LoadFamily, typeId: String): List<LoadValue> = when (family) {
    LoadFamily.BEAM -> beamType(typeId)?.let {
        listOf(LoadValue(LoadField.BEAM_DEAD, it.deadLoadKnPerM), LoadValue(LoadField.BEAM_LIVE, it.liveLoadKnPerM))
    }.orEmpty()
    LoadFamily.COLUMN -> columnType(typeId)?.let {
        listOf(LoadValue(LoadField.COLUMN_PU, it.puKn))
    }.orEmpty()
    LoadFamily.FOOTING -> footingType(typeId)?.let {
        listOf(LoadValue(LoadField.FOOTING_P, it.pKn), LoadValue(LoadField.FOOTING_SERVICE, it.serviceKn))
    }.orEmpty()
    LoadFamily.HORDI -> hordiType(typeId)?.let {
        listOf(LoadValue(LoadField.HORDI_MOMENT, it.designMomentKnM), LoadValue(LoadField.HORDI_SHEAR, it.designShearKn))
    }.orEmpty()
}

/**
 * Writes a beam type's two service loads, and nothing else.
 *
 * Every beam placed with this type reads them, which is the point: one type, one pair of loads, one design. The copy
 * is of the type alone - the grid, the elements, the storeys and the rooms are the same objects, so no quantity moves.
 */
fun PlanState.withBeamLoads(typeId: String, deadKnPerM: Double, liveKnPerM: Double): PlanState =
    copy(beamTypes = beamTypes.map {
        if (it.id == typeId) it.copy(deadLoadKnPerM = deadKnPerM, liveLoadKnPerM = liveKnPerM) else it
    })

/** Writes a column type's factored axial load. The column page takes one factored number, so one is written. */
fun PlanState.withColumnLoad(typeId: String, puKn: Double): PlanState =
    copy(columnTypes = columnTypes.map { if (it.id == typeId) it.copy(puKn = puKn) else it })

/** Writes a footing type's factored and service column loads, both of which its page takes. */
fun PlanState.withFootingLoads(typeId: String, pKn: Double, serviceKn: Double): PlanState =
    copy(footingTypes = footingTypes.map { if (it.id == typeId) it.copy(pKn = pKn, serviceKn = serviceKn) else it })

/** Writes a hordi type's design moment and shear, the two forces its page is given. */
fun PlanState.withHordiForces(typeId: String, momentKnM: Double, shearKn: Double): PlanState =
    copy(hordiTypes = hordiTypes.map {
        if (it.id == typeId) it.copy(designMomentKnM = momentKnM, designShearKn = shearKn) else it
    })
