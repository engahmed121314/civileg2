package com.civileg.app.domain.calculations

/**
 * A member in axial tension, designed for its steel.
 *
 * As = T / (fy / gamma_s). The reference prints exactly that for the hanger and for the tie, and the app already uses the
 * same fs wherever it turns a tension demand into reinforcement: the tank's hoop steel (ECPTank, with ECP 203-2025 Eq 3-3
 * for the design tension), the column interaction point at pure tension, and the slab's fs. ECP 203-2025 §2-3-1 is the
 * clause the app cites for fyd = fy / gamma_s.
 *
 * What this is not, and what the caller must not read into it: a concrete tension capacity. A reinforced concrete tension
 * member also needs the concrete area beside the steel, and that is a separate step with its own reference range. This
 * object returns steel only.
 */
object TensionMemberDesign {

    /** ECP 203-2025 steel material factor, the value the app's other engines use for fy / gamma_s. */
    const val DEFAULT_GAMMA_S = 1.15

    /**
     * The steel a design tension needs.
     *
     * @param designTensionKn the factored tension, because this app applies its load factors per combination and a
     *        characteristic value passed here would be designed at the wrong level.
     * @return null when there is nothing to design - no tension, or an input that cannot produce a stress. A null is a
     *         refusal, not a zero, so a caller cannot print a bar area for a member that is not in tension.
     */
    fun steelArea(
        designTensionKn: Double,
        fyMpa: Double,
        gammaS: Double = DEFAULT_GAMMA_S
    ): SteelPath? {
        if (!designTensionKn.isFinite() || !fyMpa.isFinite() || !gammaS.isFinite()) return null
        if (designTensionKn <= 0.0 || fyMpa <= 0.0 || gammaS <= 0.0) return null
        val fs = fyMpa / gammaS
        return SteelPath(
            designTensionKn = designTensionKn,
            fsMpa = fs,
            asRequiredMm2 = designTensionKn * 1000.0 / fs
        )
    }

    data class SteelPath(
        val designTensionKn: Double,
        /** fy / gamma_s, the stress the steel is designed at. */
        val fsMpa: Double,
        val asRequiredMm2: Double
    )

    // ── The concrete beside the steel ───────────────────────────────────────────────────────────────────────────────
    //
    // The reference asks for a concrete area of 20 to 50 times the steel on a member in pure tension. It gives a range
    // and not a value, and this app does not pick inside a range the reference hands the engineer: it reports the
    // bracket, and the page says where the section the engineer entered sits in it. That is also why there is no
    // concrete capacity computed here - the range is the reference's whole statement about the concrete.

    /** The reference's lower bound: Ac = 20 As. */
    const val MIN_CONCRETE_TO_STEEL = 20.0

    /** The reference's upper bound: Ac = 50 As. */
    const val MAX_CONCRETE_TO_STEEL = 50.0

    data class ConcreteArea(val minMm2: Double, val maxMm2: Double)

    /** The bracket the reference puts the concrete area in, from the steel this member needs. */
    fun concreteAreaRange(asMm2: Double): ConcreteArea? {
        if (!asMm2.isFinite() || asMm2 <= 0.0) return null
        return ConcreteArea(asMm2 * MIN_CONCRETE_TO_STEEL, asMm2 * MAX_CONCRETE_TO_STEEL)
    }

    /** Where an entered section sits against that bracket. Null when either area is not a usable number. */
    enum class ConcreteAreaVerdict { Below, InRange, Above }

    fun concreteAreaVerdict(acMm2: Double, asMm2: Double): ConcreteAreaVerdict? {
        val range = concreteAreaRange(asMm2) ?: return null
        if (!acMm2.isFinite() || acMm2 <= 0.0) return null
        return when {
            acMm2 < range.minMm2 -> ConcreteAreaVerdict.Below
            acMm2 > range.maxMm2 -> ConcreteAreaVerdict.Above
            else -> ConcreteAreaVerdict.InRange
        }
    }
}
