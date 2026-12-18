package com.civileg.app.domain.calculations.exposure

/**
 * The cover a raft or a strip footing reads on ECP, from the same function the column and the single footing read.
 *
 * THE GROUP IS GENERAL, AND IT IS NOT AN INPUT. Table 4-13 splits its cover columns into all elements except walls and
 * solid slabs, and walls and solid slabs. A foundation is cast against ground, so it is not a structural wall and it is
 * not a solid slab in the sense that second group means; the durability side of the same question is Table 2-21, which
 * carries foundations in its own row ("elements in contact with water"), and clause 2-4-3-2-7 makes that row a floor
 * under the cover. The general group is also the larger of the two on every class - class 4 is 40 and 45 mm against 35
 * and 40 - and the larger of Table 4-13 and Table 2-21 governs, so reading a buried element on the smaller group would
 * take cover off it. That is the whole reason there is no group selector on these pages.
 */
object EcpFoundationCover {

    /**
     * The cover, or null when the page holds neither a class nor an environment row: nothing is invented, and the
     * design keeps the refusal it has for a blank cover.
     */
    fun read(
        exposureClass: Int?,
        fcuNmm2: Double,
        largestBarMm: Double,
        durability: EcpDurabilityRow?
    ): CoverOutcome? {
        if (exposureClass == null || durability == null) return null
        val cls = EcpExposureClass.of(exposureClass)
        return EcpColumnCover.cover(cls, fcuNmm2, largestBarMm, durability, EcpCoverGroup.GENERAL)
    }
}
