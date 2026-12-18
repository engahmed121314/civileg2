package com.civileg.app.domain.plan2d

/**
 * The rows the plan's beam card prints, built from the take-down's beams and the designs the beam page saved.
 *
 * The card itself only formats: which state a beam is in, and whether it has numbers to print at all, is decided
 * here so it can be tested without a screen. A beam with no design has no numbers - not zeros - and a design that
 * is incomplete is not a failing design.
 */
object PlanMemberRows {

    /** One row of the card. [verdict] is never null: no entry reads as [MemberDesign.Verdict.NOT_DESIGNED]. */
    data class Row(
        val mark: String,
        val spanM: Double,
        val verdict: MemberDesign.Verdict,
        /** The reason an incomplete design gave; null for every other state. */
        val reason: String?,
        /** Only the numbers the design produced, in the order the card prints them. Empty when there is no design. */
        val utilization: Double?,
        val steelKg: Double?,
        val concreteM3: Double?,
        val designedAtMs: Long?
    ) {
        /** True when this beam has a design to print numbers from. A refusal has none. */
        val hasNumbers: Boolean get() = utilization != null || steelKg != null || concreteM3 != null
    }

    fun build(
        beams: List<PlanLoadPath.BeamRow>,
        designs: Map<String, MemberDesign.Stored>,
        keyOf: (PlanLoadPath.BeamRow) -> String
    ): List<Row> = beams.map { beam ->
        val entry = designs[keyOf(beam)]
        val result = entry?.result
        Row(
            mark = beam.mark,
            spanM = beam.lengthMm / 1000.0,
            verdict = result?.verdict ?: MemberDesign.Verdict.NOT_DESIGNED,
            reason = result?.reason?.takeIf { it.isNotBlank() },
            utilization = result?.utilization,
            steelKg = result?.steelKg,
            concreteM3 = result?.concreteM3,
            designedAtMs = entry?.designedAtMs
        )
    }
}
