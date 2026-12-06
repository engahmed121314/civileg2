package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.PanelType

/**
 * ECP 203-2025 6-2-5-7-2. The requirements of 6-2-5-7 on transferring negative moments from the slab to the columns
 * may be dispensed with in these cases:
 *  (a) interior columns, when BOTH hold: 1. live load not above 4 kN/m2; 2. adjacent spans equal or differing by not more than 20%.
 *  (b) exterior columns, when EITHER holds: 1. a rigid edge beam whose depth is not less than three times the slab thickness;
 *      2. a cantilever slab beyond the columns for a distance not less than a quarter of the span measured from the outer
 *         face of the column, carrying the same load as the slab.
 * No case is printed for corner columns. The clause does not state the base of the 20% difference, so the caller supplies the percentage.
 * What the clause leaves out of 6-2-5-7 when it applies (and so what beta becomes) is not printed as a number.
 */
object EcpMomentTransferWaiver {
    data class Result(val applies: Boolean, val basis: String, val basisAr: String)

    const val MAX_LIVE_LOAD_KN_M2 = 4.0
    const val MAX_SPAN_DIFFERENCE_PERCENT = 20.0
    const val MIN_EDGE_BEAM_DEPTH_IN_SLABS = 3.0
    const val MIN_CANTILEVER_IN_SPANS = 0.25

    /** A null entry means the page has no such input; a condition with no entry cannot be met. */
    fun evaluate(
        panel: PanelType,
        liveLoadKnM2: Double,
        adjacentSpanDifferencePercent: Double?,
        edgeBeamDepthMm: Double?,
        cantileverBeyondColumnMm: Double?,
        slabThicknessMm: Double,
        spanMm: Double
    ): Result = when (panel) {
        PanelType.INTERIOR -> {
            val live = liveLoadKnM2 <= MAX_LIVE_LOAD_KN_M2
            val spans = adjacentSpanDifferencePercent != null && adjacentSpanDifferencePercent <= MAX_SPAN_DIFFERENCE_PERCENT
            val liveText = "live load ${fmt(liveLoadKnM2)} kN/m2 " + (if (live) "is within" else "is above") + " 4"
            val spanText = if (adjacentSpanDifferencePercent == null) "adjacent spans are not entered on this page, so the 20% condition is not tested"
                else "adjacent span difference ${fmt(adjacentSpanDifferencePercent)}% " + (if (spans) "is within" else "is above") + " 20%"
            val liveAr = "الحمل الحي ${fmt(liveLoadKnM2)} kN/m2 " + (if (live) "لا يزيد على" else "يزيد على") + " 4"
            val spanAr = if (adjacentSpanDifferencePercent == null) "البحور المجاورة غير مُدخلة في هذه الصفحة فلا يُفحص شرط 20%"
                else "فرق البحور المجاورة ${fmt(adjacentSpanDifferencePercent)}% " + (if (spans) "لا يزيد على" else "يزيد على") + " 20%"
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

    /**
     * The row the page and the report print. It says whether the waiver is taken, what the clause requires, and -
     * for every condition the page cannot supply - that the page has no such input, so the reader can see which
     * condition decided it. The beta that follows is named because not taking the waiver is what keeps it.
     */
    fun statement(r: Result, beta: Double): String =
        (if (r.applies) "waiver taken under ECP 203-2025 6-2-5-7-2" else "waiver not taken under ECP 203-2025 6-2-5-7-2") +
            ": " + r.basis + "; beta = " + "%.2f".format(beta) + " from Eq 6-25 is used"

    fun statementAr(r: Result, beta: Double): String =
        (if (r.applies) "يُؤخذ بالاستغناء عن البند ECP 203-2025 6-2-5-7-2" else "لا يُؤخذ بالاستغناء عن البند ECP 203-2025 6-2-5-7-2") +
            ": " + r.basisAr + "؛ يُستخدم β = " + "%.2f".format(beta) + " من Eq 6-25"

    private fun fmt(v: Double) = if (v == Math.rint(v)) v.toLong().toString() else "%.2f".format(v)
}
