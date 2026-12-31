package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.calculations.base.SlabSupportCondition

/**
 * What the Hordi page can say about a demand the engineer typed, without a load model of its own.
 *
 * The page collects a design moment and a design shear per rib and no loads at all, so the app cannot derive the
 * demand there and does not pretend to: it reports what the typed demand implies, and, where the support condition
 * fixes the shape of the demand, it refuses a value the member cannot carry.
 *
 * Two statements are formed.
 *
 * The implied uniform load, 8 Mu / (s L^2): the load the typed moment corresponds to on a simply supported span. The
 * 8 is the simply-supported coefficient for a uniform load and nothing else, so on another support condition the same
 * moment corresponds to a different load, and the note says so where the number is printed.
 *
 * The self-weight floor. One rib plus its share of topping, at the app's own 25 kN/m3 for normal-weight concrete (the
 * same unit weight the engine's self-weight lines use), carries a moment and a shear of its own. The floor is applied
 * ONLY on SIMPLY_SUPPORTED, where the demand shape is fixed. A continuous rib has a legal design moment well below the
 * simply-supported value, so a floor applied there would refuse a correct design, and a false refusal teaches a reader
 * to ignore the refusal. Every other condition - UNSPECIFIED, ONE_END_CONTINUOUS, BOTH_ENDS_CONTINUOUS, CANTILEVER -
 * reports the implied load and says the floor was not applied rather than guessing the shape.
 */
object HordiDemandBasis {

    /** Normal-weight concrete, kN/m3: the value the engine's own self-weight lines use. */
    const val CONCRETE_UNIT_WEIGHT_KN_M3 = 25.0

    /** Simply-supported coefficients for a uniform load: moment wL^2/8 and shear wL/2. */
    private const val SS_MOMENT_COEFFICIENT = 8.0
    private const val SS_SHEAR_COEFFICIENT = 2.0

    data class Basis(
        val impliedLoadKnM2: Double,
        val selfWeightKnM2: Double,
        val floorApplies: Boolean,
        val selfWeightMomentKnMPerRib: Double,
        val selfWeightShearKnPerRib: Double,
        val momentBelowFloor: Boolean,
        val shearBelowFloor: Boolean,
        val noteEn: String,
        val noteAr: String,
        val refusalEn: String,
        val refusalAr: String
    ) {
        /** True when the page must not design on this demand. */
        val refused: Boolean get() = momentBelowFloor || shearBelowFloor
    }

    /**
     * Forms the two statements for one typed demand. [spanMm] is the clear span between support faces, which is the
     * span the simply-supported shape is taken over.
     */
    fun of(
        ribWidthMm: Double,
        ribSpacingMm: Double,
        totalThicknessMm: Double,
        toppingThicknessMm: Double,
        spanMm: Double,
        momentKnMPerRib: Double,
        shearKnPerRib: Double,
        support: SlabSupportCondition
    ): Basis {
        val pitchM = ribSpacingMm / 1000.0
        val spanM = spanMm / 1000.0
        val impliedLoad = SS_MOMENT_COEFFICIENT * momentKnMPerRib / (pitchM * spanM * spanM)

        // Concrete per metre of width: (1000 / pitch) ribs of ribWidth x (total - topping), plus the topping strip.
        val ribAreaPerMetre = (1000.0 / ribSpacingMm) * ribWidthMm * (totalThicknessMm - toppingThicknessMm)
        val toppingAreaPerMetre = 1000.0 * toppingThicknessMm
        val selfWeight = (ribAreaPerMetre + toppingAreaPerMetre) * 1e-6 * CONCRETE_UNIT_WEIGHT_KN_M3

        val floorMoment = selfWeight * pitchM * spanM * spanM / SS_MOMENT_COEFFICIENT
        val floorShear = selfWeight * pitchM * spanM / SS_SHEAR_COEFFICIENT

        val applies = support == SlabSupportCondition.SIMPLY_SUPPORTED
        val momentBelow = applies && momentKnMPerRib < floorMoment - 1e-9
        val shearBelow = applies && shearKnPerRib < floorShear - 1e-9

        val floorSentenceEn = if (applies) {
            String.format(
                java.util.Locale.US,
                " Self-weight floor: one rib and its topping share weigh %.2f kN/m2, which alone gives %.2f kN.m per " +
                    "rib and %.2f kN per rib on a simply-supported %.2f m span; the entered demand is %s that floor.",
                selfWeight, floorMoment, floorShear, spanM,
                when {
                    momentBelow || shearBelow -> "BELOW"
                    else -> "above"
                }
            )
        } else {
            String.format(
                java.util.Locale.US,
                " Self-weight floor not applied: the %s support condition does not fix the shape of the demand on " +
                    "this page, so only the implied load is reported.",
                support.name
            )
        }
        val floorSentenceAr = if (applies) {
            String.format(
                java.util.Locale.US,
                " حد الوزن الذاتي: الكمرة الفرعية وحصتها من البلاطة العليا تزنان %.2f ك.نيوتن/م2، وهذا وحده يعطي %.2f " +
                    "ك.نيوتن.متر للكمرة و%.2f ك.نيوتن للكمرة على بحر %.2f متر بسيط الارتكاز؛ والعزم المدخل %s هذا الحد.",
                selfWeight, floorMoment, floorShear, spanM,
                when {
                    momentBelow || shearBelow -> "أقل من"
                    else -> "أعلى من"
                }
            )
        } else {
            String.format(
                java.util.Locale.US,
                " حد الوزن الذاتي غير مطبق: حالة الارتكاز %s لا تحدد شكل العزم على هذه الصفحة، فيُعرض الحمل المستنتج فقط.",
                support.name
            )
        }

        val noteEn = String.format(
            java.util.Locale.US,
            "Demand basis: the entered %.2f kN.m per rib is a uniform load of %.2f kN/m2 on a %.0f mm rib pitch over " +
                "a %.2f m clear span, formed with the simply-supported coefficient 1/8; on another support condition " +
                "the same moment corresponds to a different load. This page has no load input, so the load is what " +
                "the typed demand implies, not a load the app designed.",
            momentKnMPerRib, impliedLoad, ribSpacingMm, spanM
        ) + floorSentenceEn
        val noteAr = String.format(
            java.util.Locale.US,
            "أساس الحمل: العزم المدخل %.2f ك.نيوتن.متر للكمرة يعادل حملاً منتظماً %.2f ك.نيوتن/م2 على مسافة كمرات %.0f " +
                "مم وبحر صافٍ %.2f متر، محسوباً بمعامل بسيط الارتكاز 1/8؛ وعلى حالة ارتكاز أخرى يعادل العزم نفسه حملاً " +
                "مختلفاً. هذه الصفحة لا تُدخل فيها الأحمال، فالحمل هو ما يستلزمه العزم المدخل وليس حملاً صممه التطبيق.",
            momentKnMPerRib, impliedLoad, ribSpacingMm, spanM
        ) + floorSentenceAr

        val refusalEn = buildString {
            if (momentBelow) {
                append(
                    String.format(
                        java.util.Locale.US,
                        "The entered moment %.2f kN.m per rib is below the %.2f kN.m per rib the rib carries by its " +
                            "own weight on a simply-supported %.2f m span (self-weight %.2f kN/m2 on a %.0f mm pitch). " +
                            "A design demand below self-weight cannot be right: check the analysis, the span or the " +
                            "rib geometry.",
                        momentKnMPerRib, floorMoment, spanM, selfWeight, ribSpacingMm
                    )
                )
            }
            if (shearBelow) {
                if (isNotEmpty()) append(" ")
                append(
                    String.format(
                        java.util.Locale.US,
                        "The entered shear %.2f kN per rib is below the %.2f kN per rib the rib carries by its own " +
                            "weight on a simply-supported %.2f m span (self-weight %.2f kN/m2 on a %.0f mm pitch).",
                        shearKnPerRib, floorShear, spanM, selfWeight, ribSpacingMm
                    )
                )
            }
        }
        val refusalAr = buildString {
            if (momentBelow) {
                append(
                    String.format(
                        java.util.Locale.US,
                        "العزم المدخل %.2f ك.نيوتن.متر للكمرة أقل من %.2f ك.نيوتن.متر للكمرة التي تحملها الكمرة بوزنها " +
                            "الذاتي على بحر %.2f متر بسيط الارتكاز (وزن ذاتي %.2f ك.نيوتن/م2 على مسافة كمرات %.0f مم). " +
                            "عزم تصميم أقل من الوزن الذاتي لا يكون صحيحاً: راجع التحليل أو البحر أو أبعاد الكمرة.",
                        momentKnMPerRib, floorMoment, spanM, selfWeight, ribSpacingMm
                    )
                )
            }
            if (shearBelow) {
                if (isNotEmpty()) append(" ")
                append(
                    String.format(
                        java.util.Locale.US,
                        "القص المدخل %.2f ك.نيوتن للكمرة أقل من %.2f ك.نيوتن للكمرة التي تحملها الكمرة بوزنها الذاتي " +
                            "على بحر %.2f متر بسيط الارتكاز (وزن ذاتي %.2f ك.نيوتن/م2 على مسافة كمرات %.0f مم).",
                        shearKnPerRib, floorShear, spanM, selfWeight, ribSpacingMm
                    )
                )
            }
        }

        return Basis(
            impliedLoadKnM2 = impliedLoad,
            selfWeightKnM2 = selfWeight,
            floorApplies = applies,
            selfWeightMomentKnMPerRib = floorMoment,
            selfWeightShearKnPerRib = floorShear,
            momentBelowFloor = momentBelow,
            shearBelowFloor = shearBelow,
            noteEn = noteEn,
            noteAr = noteAr,
            refusalEn = refusalEn,
            refusalAr = refusalAr
        )
    }
}
