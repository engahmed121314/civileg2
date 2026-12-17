package com.civileg.app.domain.entities

/**
 * A gravity-load source perpendicular to the plane, not a stiffness member or a joint-confinement declaration.
 * Occurs once per receiving location. Nullable inputs deliberately survive an incomplete JSON record as missing,
 * even under Gson's constructor-free decoding. No geometric or load value may be inferred from a missing field.
 */
data class TransverseSecondaryBeam(
    val id: Int? = null,
    val memberId: Int? = null,
    val positionM: Double? = null,
    val baySpacingM: Double? = null,
    val slabWidthM: Double? = null,
    val widthMm: Double? = null,
    val netDepthMm: Double? = null,
    val deadSlabKNm2: Double? = null,
    val liveSlabKNm2: Double? = null,
    val distribution: SecondarySlabDistribution? = null,
    val slabSides: SecondarySlabSides? = null
)

enum class SecondarySlabDistribution { OneWay, TwoWayEcp }
enum class SecondarySlabSides(val count: Int) { Edge(1), Interior(2) }
