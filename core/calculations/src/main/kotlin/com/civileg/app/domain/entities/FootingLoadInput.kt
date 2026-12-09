package com.civileg.app.domain.entities

/**
 * The two loads a footing is designed from, decided in one place so no page and no engine divides a factored load by an
 * averaged factor.
 *
 * Three shapes of entry are allowed, and nothing else:
 *  1. Dead and live entered: the app forms both numbers through [GoverningGravityLoad] and the report can print the
 *     expression it applied.
 *  2. A factored load typed from a frame analysis together with the service load typed beside it: both are taken as
 *     entered, because the app cannot see the loads behind them and will not invent the ratio between them.
 *  3. Neither: refused, with the reason.
 *
 * A typed factored load on its own is refused rather than divided. A dead load without a live load (or the reverse) is
 * refused rather than read as a zero, and a typed factored load that disagrees with the entered dead and live loads is
 * refused rather than silently preferred, because the two cannot both be right.
 */
object FootingLoadInput {
    data class Resolved(
        /** Factored load to design for, kN. */
        val factoredKn: Double,
        /** Service load the plan and the bearing check use, kN. */
        val serviceKn: Double,
        /** What produced the pair: the clause expression, or that both numbers were typed. */
        val combination: String
    )

    /** What the report prints when the user typed both loads and the app formed neither. */
    const val TYPED = "typed factored and service loads"

    fun resolve(
        code: DesignCode,
        factoredKn: Double? = null,
        serviceKn: Double? = null,
        deadKn: Double? = null,
        liveKn: Double? = null
    ): Resolved {
        require(deadKn == null || liveKn != null) {
            "liveLoadKn: a dead load was entered without a live load. Enter both, or enter neither and type the factored and service loads. / أدخل الاثنين، أو لا تُدخل أيًّا منهما واكتب الحمل المضروب وحمل الخدمة معًا."
        }
        require(liveKn == null || deadKn != null) {
            "deadLoadKn: a live load was entered without a dead load. Enter both, or enter neither and type the factored and service loads. / أدخل الاثنين، أو لا تُدخل أيًّا منهما واكتب الحمل المضروب وحمل الخدمة معًا."
        }
        if (deadKn != null && liveKn != null) {
            val formed = GoverningGravityLoad.of(code, deadKn, liveKn)
            if (factoredKn != null && !sameLoad(factoredKn, formed.factoredKn)) {
                throw IllegalArgumentException(
                    "axialLoad: the typed factored load ${"%.1f".format(factoredKn)} kN is not what the entered dead and live " +
                        "loads give - ${"%.1f".format(formed.factoredKn)} kN by ${formed.combination}. Enter the dead and live " +
                        "loads, or the factored and service loads, not both."
                )
            }
            return Resolved(formed.factoredKn, formed.serviceKn, formed.combination)
        }
        requireNotNull(factoredKn) {
            "axialLoad: enter the dead and live loads, or type the factored load with the service load beside it / " +
                "أدخل الحمل الميت والحي، أو اكتب الحمل المضروب وحمل الخدمة معه"
        }
        requireNotNull(serviceKn) {
            "serviceAxialLoad: a typed factored load of ${"%.1f".format(factoredKn)} kN needs the service load typed beside " +
                "it. The app does not derive it by dividing by an average load factor, because that factor assumes dead " +
                "equals live and would size the footing on a ratio you did not enter. / التطبيق لا يقسم حملًا على معامل متوسط " +
                "يفترض تساوي الحمل الميت والحي، لأن ذلك يقيس القاعدة على نسبة لم تُدخلها."
        }
        require(factoredKn.isFinite() && factoredKn > 0.0) { "axialLoad: the factored load must be a positive number (got $factoredKn)" }
        require(serviceKn.isFinite() && serviceKn > 0.0) { "serviceAxialLoad: the service load must be a positive number (got $serviceKn)" }
        return Resolved(factoredKn, serviceKn, TYPED)
    }

    /** A floating-point comparison, not a design allowance: the same load reached by two routes must not trip the refusal. */
    private fun sameLoad(a: Double, b: Double): Boolean = kotlin.math.abs(a - b) <= 1e-6 * maxOf(1.0, kotlin.math.abs(b))
}
