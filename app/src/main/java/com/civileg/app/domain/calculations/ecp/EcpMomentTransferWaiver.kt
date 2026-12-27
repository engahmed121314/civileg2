// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.PanelType

/**
 * ECP 203-2025 6-2-5-7-2. The requirements of 6-2-5-7 on transferring negative moments from the slab to the columns
 * may be dispensed with in these cases:
 *  (a) interior columns, when BOTH hold: 1. live load not above 4 kN/m2; 2. adjacent spans equal or differing by not more than 20%.
 *  (b) exterior columns, when EITHER holds: 1. a rigid edge beam whose depth is not less than three times the slab thickness;
 *      2. a cantilever slab beyond the columns for a distance not less than a quarter of the span measured from the outer
 *         face of the column, carrying the same load as the slab.
 * No case is printed for corner columns. The clause does not state the base of the 20% difference, so the caller supplies
 * the adjacent span and this object forms the difference on the shorter of the two spans - the reading under which 20% is
 * exactly a span ratio of 1.2 - and prints the span, the ratio and the percentage, so the base is on the page rather than
 * implied. What the clause leaves out of 6-2-5-7 when it applies (and so what beta becomes) is not printed as a number.
 */
object EcpMomentTransferWaiver {
    data class Result(val applies: Boolean, val basis: String, val basisAr: String)

    const val MAX_LIVE_LOAD_KN_M2 = 4.0
    /** The clause's 20% difference, formed on the shorter span: a ratio of 1.2 between the two spans. */
    const val MAX_SPAN_DIFFERENCE_PERCENT = 20.0
    const val MAX_SPAN_RATIO = 1.0 + MAX_SPAN_DIFFERENCE_PERCENT / 100.0
    const val MIN_EDGE_BEAM_DEPTH_IN_SLABS = 3.0
    const val MIN_CANTILEVER_IN_SPANS = 0.25

    /** A null entry means the page has no such input; a condition with no entry cannot be met. */
    fun evaluate(
        panel: PanelType,
        liveLoadKnM2: Double,
        adjacentSpanMm: Double?,
        edgeBeamDepthMm: Double?,
        cantileverBeyondColumnMm: Double?,
        slabThicknessMm: Double,
        spanMm: Double
    ): Result = when (panel) {
        PanelType.INTERIOR -> {
            val live = liveLoadKnM2 <= MAX_LIVE_LOAD_KN_M2
            // The clause prints no base for its 20%, so the difference is formed on the shorter of the two spans - the
            // reading under which 20% is exactly a ratio of 1.2 - and all three numbers print, so a reader can form the
            // percentage another way and see what it would be.
            val entered = adjacentSpanMm != null && adjacentSpanMm > 0.0
            val shortSpan = if (entered) minOf(spanMm, adjacentSpanMm!!) else 0.0
            val longSpan = if (entered) maxOf(spanMm, adjacentSpanMm!!) else 0.0
            val ratio = if (entered && shortSpan > 0.0) longSpan / shortSpan else null
            val percent = if (ratio == null) null else (ratio - 1.0) * 100.0
            val spans = ratio != null && ratio <= MAX_SPAN_RATIO + 1e-9
            val liveText = "live load ${fmt(liveLoadKnM2)} kN/m2 " + (if (live) "is within" else "is above") + " 4"
            val spanText = if (ratio == null || percent == null) "the adjacent-span condition is not taken on this page"
                else "adjacent span ${fmt(adjacentSpanMm!!)} mm against this span ${fmt(spanMm)} mm: ratio ${"%.2f".format(ratio)} " +
                    "= ${fmt(percent)}% of the shorter span, " + (if (spans) "within" else "above") +
                    " the 20% the clause allows (base: the shorter span, which the clause does not print)"
            val liveAr = "الحمل الحي ${fmt(liveLoadKnM2)} kN/m2 " + (if (live) "لا يزيد على" else "يزيد على") + " 4"
            val spanAr = if (ratio == null || percent == null) "شرط البحور المجاورة لا يُؤخذ في هذه الصفحة"
                else "البحر المجاور ${fmt(adjacentSpanMm!!)} مم مقابل هذا البحر ${fmt(spanMm)} مم: النسبة ${"%.2f".format(ratio)} " +
                    "= ${fmt(percent)}% من البحر الأقصر، " + (if (spans) "لا يزيد على" else "يزيد على") +
                    " 20% التي يسمح بها البند (الأساس: البحر الأقصر، والبند لا ينص عليه)"
            Result(live && spans, "interior column, both conditions required: $liveText; $spanText", "عمود داخلي، يلزم الشرطان معاً: $liveAr؛ $spanAr")
        }
        PanelType.EDGE -> {
            val beam = edgeBeamDepthMm != null && edgeBeamDepthMm >= MIN_EDGE_BEAM_DEPTH_IN_SLABS * slabThicknessMm
            val cant = cantileverBeyondColumnMm != null && cantileverBeyondColumnMm >= MIN_CANTILEVER_IN_SPANS * spanMm
            val beamText = if (edgeBeamDepthMm == null) "no edge beam depth is entered on this page"
                else "edge beam depth ${fmt(edgeBeamDepthMm)} mm " + (if (beam) "is not less than" else "is under") + " 3 x slab thickness ${fmt(3 * slabThicknessMm)} mm"
            val cantText = if (cantileverBeyondColumnMm == null) "no cantilever slab beyond the column is entered on this page"
                else "cantilever ${fmt(cantileverBeyondColumnMm)} mm " + (if (cant) "is not less than" else "is under") + " a quarter of the span ${fmt(MIN_CANTILEVER_IN_SPANS * spanMm)} mm"
            val beamAr = if (edgeBeamDepthMm == null) "عمق الكمرة الطرفية غير مُدخل في هذه الصفحة"
                else "عمق الكمرة الطرفية ${fmt(edgeBeamDepthMm)} mm " + (if (beam) "لا يقل عن" else "أقل من") + " ثلاثة أمثال سمك البلاطة ${fmt(3 * slabThicknessMm)} mm"
            val cantAr = if (cantileverBeyondColumnMm == null) "بلاطة الكابولي خارج العمود غير مُدخلة في هذه الصفحة"
                else "الكابولي ${fmt(cantileverBeyondColumnMm)} mm " + (if (cant) "لا يقل عن" else "أقل من") + " ربع البحر ${fmt(MIN_CANTILEVER_IN_SPANS * spanMm)} mm"
            Result(beam || cant, "edge column, either condition suffices: $beamText; $cantText", "عمود طرفي، يكفي أحد الشرطين: $beamAr؛ $cantAr")
        }
        PanelType.CORNER -> Result(false, "corner column: the clause prints no waiver for it", "عمود ركني: البند لا ينص على استغناء له")
    }

    /** Whole numbers print whole: the tolerance keeps 1.2 - 1.0 written as 20.000000000000004 from printing as 20.00. */
    private fun fmt(v: Double) = if (Math.abs(v - Math.rint(v)) < 1e-9) Math.rint(v).toLong().toString() else "%.2f".format(v)
}
