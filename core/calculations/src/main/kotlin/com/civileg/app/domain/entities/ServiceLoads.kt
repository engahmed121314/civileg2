package com.civileg.app.domain.entities

/**
 * The two service (unfactored) loads a page asks for, in kN: the dead load D.L. and the live load L.L.
 *
 * The service load is [total] = D.L. + L.L., directly. Nothing in the app recovers a service load by
 * dividing a factored one: the split is an input, and every factored load is built forward from it by the
 * design code's combination ([LoadCombination.factored]).
 *
 * A page that needs a service load collects both numbers. A half is not zero and not the other half: the
 * missing input refuses, because a service load nobody entered is exactly what the division used to invent.
 */
data class ServiceLoads(val dead: Double, val live: Double) {
    init {
        require(dead.isFinite() && live.isFinite()) {
            "Dead load D.L. and live load L.L. must be finite numbers, kN / " +
                "يجب أن يكون الحمل الميت D.L. والحمل الحي L.L. أرقاماً منتهية، بالكيلونيوتن"
        }
        require(dead > 0.0) {
            "Dead load D.L. must be greater than zero, kN: it is the load the element carries on its own / " +
                "يجب أن يكون الحمل الميت D.L. أكبر من صفر بالكيلونيوتن: هو الحمل الذي يحمله العنصر بوزنه الذاتي"
        }
        require(live >= 0.0) {
            "Live load L.L. must be zero or more, kN / " +
                "يجب أن يكون الحمل الحي L.L. صفراً أو أكثر بالكيلونيوتن"
        }
    }

    /** حمل الخدمة: مجموع الحملين المُدخلين، لا قسمة على معامل. Service load, kN: D.L. + L.L. */
    val total: Double get() = dead + live

    /** L.L. as a fraction of D.L.; [Double.POSITIVE_INFINITY] when the dead load is zero (refused above). */
    val liveOverDead: Double get() = if (dead > 0.0) live / dead else Double.POSITIVE_INFINITY

    companion object {
        /**
         * ECP 203-2025 Eq [3-2] U = 1.50 (D.L. + L.L.) is permitted only where the live load is not more than
         * 75 per cent of the dead load. Above that ratio only Eq [3-1] U = 1.40 D.L. + 1.60 L.L. applies.
         */
        const val ECP_EQ_3_2_LIVE_OVER_DEAD_MAX = 0.75
    }
}
