package com.civileg.app.domain.calculations.utils

/**
 * The governing utilization ratio of a strip footing, derived from the checks the engine actually reports.
 *
 * A strip design reports its checks one by one and has no single ratio of its own, so the ratio the app stores
 * is the largest demand over capacity among those checks. Nothing here is an assumption about the element: each
 * [Check] carries the demand and the capacity the engine printed for that check, and a check with no capacity
 * (one the engine could not compute) is skipped and named rather than counted as zero or as a pass.
 */
object StripFootingUtilization {

    /** One check as the engine reports it: a demand and the capacity it was measured against. */
    data class Check(val name: String, val demand: Double, val capacity: Double)

    /**
     * [ratio] is the governing demand over capacity, or null when no check carried a usable capacity.
     * [governing] names the check that produced the ratio. [skipped] names the checks left out and why.
     */
    data class Governing(val ratio: Double?, val governing: String?, val skipped: List<String>)

    /**
     * The checks a strip design reports, built from its own numbers.
     *
     * Each argument is one figure the engine printed, paired with the figure it was measured against, so the
     * denominators are visible here in one place instead of scattered through the save path. Punching checks
     * arrive already built because the engine reports one per column.
     */
    fun checksOf(
        bearingDemandKpa: Double,
        bearingCapacityKpa: Double,
        longitudinalShearDemandKn: Double,
        longitudinalShearCapacityKn: Double,
        transverseShearDemandKnPerM: Double,
        transverseShearCapacityKnPerM: Double,
        punching: List<Check>,
        requiredThicknessMm: Double,
        thicknessMm: Double
    ): List<Check> = buildList {
        add(Check("bearing", bearingDemandKpa, bearingCapacityKpa))
        add(Check("longitudinal one-way shear", longitudinalShearDemandKn, longitudinalShearCapacityKn))
        add(Check("transverse one-way shear", transverseShearDemandKnPerM, transverseShearCapacityKnPerM))
        addAll(punching)
        add(Check("thickness", requiredThicknessMm, thicknessMm))
    }

    fun governing(checks: List<Check>): Governing {
        val skipped = ArrayList<String>()
        var ratio: Double? = null
        var governing: String? = null
        for (check in checks) {
            if (!check.capacity.isFinite() || check.capacity <= 0.0) {
                skipped += "${check.name}: no usable capacity"
                continue
            }
            if (!check.demand.isFinite() || check.demand < 0.0) {
                skipped += "${check.name}: no usable demand"
                continue
            }
            val r = check.demand / check.capacity
            if (ratio == null || r > ratio) { ratio = r; governing = check.name }
        }
        return Governing(ratio, governing, skipped)
    }
}
