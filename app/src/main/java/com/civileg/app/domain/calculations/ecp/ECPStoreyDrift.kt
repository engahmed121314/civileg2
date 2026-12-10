package com.civileg.app.domain.calculations.ecp

import com.civileg.app.domain.calculations.base.StoreyDriftRow
import java.util.Locale

/**
 * The displacement chain of ECP 201-2012 clause 8-7-4, and the storey drifts it produces.
 *
 * The chain, in the code's own order (clause 8-7-4):
 *  - dc is the displacement of a point computed with the DESIGN response spectrum (8-7-4 item 1, per 8-4-2-5).
 *    This engine's equivalent-SDOF roof displacement is that quantity at the roof.
 *  - ds = 0.7 R dc (Eq. 8-25), R being the response modification factor of Table 8-1 of Annex 8-A, and ds may not
 *    exceed the displacement computed with the ELASTIC horizontal spectrum of 8-4-2-2 (8-7-4 item 1, last line).
 *  - dr is the difference between the average lateral movement at the top of a storey and at its bottom (the
 *    definition of dr under 8-7-4), which on the shape below is ds at the level minus ds at the level under it.
 *
 * The shape: 8-7-2-3-3 item 1 expressly permits approximating the fundamental-mode displacements
 * with horizontal displacements increasing linearly over the full height of the building, and Eq. 8-17 then
 * distributes the forces as Fi = Fb ui Wi / sum(uj Wj) on those displacements. This app's distribution takes
 * ui = Hi, so the linear shape is already the shape its forces are distributed on, and the same shape gives the
 * storey drifts. It is still not a structural analysis, and every note produced here says so.
 */
object ECPStoreyDrift {

    /** The whole chain: one row per storey, and the roof-level anchors it was built from, all in mm. */
    data class Chain(
        val rows: List<StoreyDriftRow>,
        val roofDcMm: Double,
        /** 0.7 R dc at the roof, before the elastic-spectrum upper bound. */
        val roofDsUncappedMm: Double,
        /** The elastic-spectrum roof displacement: the upper bound of 8-7-4. */
        val roofElasticMm: Double,
        /** ds actually used at the roof: the smaller of the two above. */
        val roofDsMm: Double,
        val capGoverned: Boolean,
        val heightM: Double
    ) {
        val maxDrMm: Double get() = rows.maxOfOrNull { it.drMm } ?: 0.0

        /** The storey carrying the largest drift: the one a limit is checked at first. */
        val governing: StoreyDriftRow? get() = rows.maxByOrNull { it.drMm }
    }

    /**
     * Builds the chain on the linear shape of 8-7-2-3-3.
     *
     * @param roofDcMm dc at the roof, mm: the design-spectrum displacement the engine already reports.
     * @param roofDsUncappedMm 0.7 R dc at the roof, mm, with R from Table 8-1 of Annex 8-A.
     * @param roofElasticMm the roof displacement from the elastic horizontal spectrum, mm (8-4-2-2).
     * @param levelHeightsM each floor level's height above the base, m, ascending, the last being the building
     *        height. Returns null when any of these cannot carry the chain, so the caller can say why instead of
     *        printing a drift built on unusable levels.
     */
    fun chain(
        roofDcMm: Double,
        roofDsUncappedMm: Double,
        roofElasticMm: Double,
        levelHeightsM: List<Double>
    ): Chain? {
        if (levelHeightsM.isEmpty()) return null
        if (levelHeightsM.any { !it.isFinite() || it <= 0.0 }) return null
        if (levelHeightsM.zipWithNext().any { (below, above) -> above <= below }) return null
        if (!roofDcMm.isFinite() || roofDcMm <= 0.0) return null
        if (!roofDsUncappedMm.isFinite() || roofDsUncappedMm <= 0.0) return null
        if (!roofElasticMm.isFinite() || roofElasticMm <= 0.0) return null

        val h = levelHeightsM.last()
        // Both ds and its upper bound scale with the level height on a linear shape, so one comparison at the roof
        // decides every storey and the drifts scale with it.
        val roofDs = minOf(roofDsUncappedMm, roofElasticMm)

        var levelUnder = 0.0
        var dsUnder = 0.0
        val rows = levelHeightsM.mapIndexed { index, level ->
            val row = StoreyDriftRow(
                storey = index + 1,
                levelHeightM = level,
                storeyHeightM = level - levelUnder,
                dcMm = roofDcMm * level / h,
                dsMm = roofDs * level / h,
                drMm = (roofDs * level / h) - dsUnder
            )
            levelUnder = level
            dsUnder = row.dsMm
            row
        }

        return Chain(
            rows = rows,
            roofDcMm = roofDcMm,
            roofDsUncappedMm = roofDsUncappedMm,
            roofElasticMm = roofElasticMm,
            roofDsMm = roofDs,
            capGoverned = roofDsUncappedMm > roofElasticMm,
            heightM = h
        )
    }

    /** The sentence that goes on the result: what the chain is and what it is not. */
    fun basis(chain: Chain, r: Double): Pair<String, String> {
        val governing = chain.governing
        val storey = governing?.storey ?: 0
        val maxDr = governing?.drMm ?: 0.0
        val storeyH = governing?.storeyHeightM ?: 0.0
        val ar = String.format(
            Locale.US,
            "الإزاحة التصميمية ds = 0.7 R dc (بند 8-7-4، معادلة 8-25) وR = %.2f من الجدول 8-1 قبل تخفيض 85%% " +
                "الذي حُسب به القص، وdc من الطيف التصميمي. ds عند القمة = %.1f مم قبل الحد الأعلى، وحدُّها الأعلى " +
                "الإزاحة من الطيف المرن %.1f مم (بند 8-4-2-2)%s. حُسبت إزاحات المستويات والإزاحة النسبية للدور " +
                "على الشكل الخطي المتزايد على كامل الارتفاع الذي يسمح به البند 8-7-2-3-3 (وهو الشكل نفسه الذي " +
                "توزَّع به القوى، معادلة 8-17)، وليس على تحليل إنشائي. أقصى إزاحة نسبية dr = %.1f مم في الدور %d " +
                "(h = %.0f مم)",
            r, chain.roofDsUncappedMm, chain.roofElasticMm,
            if (chain.capGoverned) " فحكم الحد الأعلى وصارت ds = %.1f مم".format(Locale.US, chain.roofDsMm) else "",
            maxDr, storey, storeyH * 1000.0
        )
        val en = String.format(
            Locale.US,
            "Design displacement ds = 0.7 R dc (8-7-4, Eq. 8-25) with R = %.2f from Table 8-1, before the 85%% " +
                "reduction the base shear was computed with, and dc from the design spectrum. ds at the roof = %.1f mm " +
                "before the upper bound, and its upper bound is the elastic-spectrum displacement %.1f mm (8-4-2-2)%s. " +
                "The level displacements and the storey drifts are computed on the horizontal displacements increasing " +
                "linearly over the full height that 8-7-2-3-3 permits (the same shape the forces are distributed on, " +
                "Eq. 8-17), not on a structural analysis. Largest storey drift dr = %.1f mm at storey %d (h = %.0f mm)",
            r, chain.roofDsUncappedMm, chain.roofElasticMm,
            if (chain.capGoverned) ", which governed and made ds = %.1f mm".format(Locale.US, chain.roofDsMm) else "",
            maxDr, storey, storeyH * 1000.0
        )
        return ar to en
    }

    /**
     * The four cases of ECP 201-2012 8-8-2-2 items 2 to 5 for the P-Delta sensitivity
     * coefficient theta = Ptot dr / (Vtot h) of Eq. 8-29. The print states theta <= 0.10 in item 2 and
     * 0.10 <= theta <= 0.20 in item 3, so the two meet at exactly 0.10; the boundary is read as item 2 states it,
     * where the second-order effects need not be considered at all.
     */
    enum class ThetaBand {
        /** theta <= 0.10: second-order (P-Delta) effects need not be considered (8-8-2-2 item 2). */
        NEGLIGIBLE,

        /** 0.10 < theta <= 0.20: may be taken approximately by multiplying the seismic forces by 1/(1-theta) (item 3). */
        AMPLIFY,

        /** 0.20 < theta <= 0.30: the analysis must be carried out with a P-Delta method (item 4). */
        PDELTA_ANALYSIS,

        /** theta > 0.30: not permitted (item 5). */
        NOT_PERMITTED
    }

    /** Which of the code's four cases a theta falls in. */
    fun band(theta: Double): ThetaBand = when {
        !theta.isFinite() -> ThetaBand.NOT_PERMITTED
        theta <= 0.10 -> ThetaBand.NEGLIGIBLE
        theta <= 0.20 -> ThetaBand.AMPLIFY
        theta <= 0.30 -> ThetaBand.PDELTA_ANALYSIS
        else -> ThetaBand.NOT_PERMITTED
    }

    /**
     * Fills each storey with Vtot, Ptot and theta from Eq. 8-29, keeping the drifts the chain produced.
     *
     * @param floorWeightsKn the weight of each storey, in the same order as the chain's rows.
     * @param storeyShearsKn the shear in each storey from the distribution the page used, same order.
     * Returns null when the weights or shears cannot carry the check (wrong count, a non-positive shear), so the
     * caller says why instead of printing a coefficient built on nothing.
     */
    fun stability(chain: Chain, floorWeightsKn: List<Double>, storeyShearsKn: List<Double>): Chain? {
        val n = chain.rows.size
        if (floorWeightsKn.size != n || storeyShearsKn.size != n) return null
        if (floorWeightsKn.any { !it.isFinite() || it <= 0.0 }) return null
        if (storeyShearsKn.any { !it.isFinite() || it <= 0.0 }) return null

        var weightAbove = 0.0
        val above = DoubleArray(n)
        for (i in n - 1 downTo 0) {
            weightAbove += floorWeightsKn[i]
            above[i] = weightAbove
        }
        val rows = chain.rows.mapIndexed { i, row ->
            val shear = storeyShearsKn[i]
            val hMm = row.storeyHeightM * 1000.0
            row.copy(
                shearKn = shear,
                weightAboveKn = above[i],
                theta = if (shear > 0.0 && hMm > 0.0) above[i] * row.drMm / (shear * hMm) else 0.0
            )
        }
        return chain.copy(rows = rows)
    }

    /** The storey carrying the largest theta: the one the code's four cases are read at first. */
    fun governingTheta(chain: Chain): StoreyDriftRow? = chain.rows.maxByOrNull { it.theta }

    /**
     * The sentence that goes on the result: theta at its governing storey, the numbers under it, and which of the
     * code's four cases it falls in. It says what this page does not do with that number, because the code's
     * remedies - amplifying the forces by 1/(1-theta), or a P-Delta analysis - are design actions this page
     * does not perform.
     */
    fun thetaNote(chain: Chain): Pair<String, String> {
        val row = governingTheta(chain) ?: return "" to ""
        val b = band(row.theta)
        val arCase = when (b) {
            ThetaBand.NEGLIGIBLE ->
                "وهو لا يوجب أخذ التأثيرات الثانوية (P-Δ) في الاعتبار (فقرة 2)"
            ThetaBand.AMPLIFY ->
                "ويمكن أخذ التأثيرات الثانوية تقريبياً بضرب قوى الزلزال في المعامل 1/(1-θ) = %.3f (فقرة 3)، وهذه " +
                    "الصفحة لا تضرب القوى ولا تعدّل القص القاعدي بهذا المعامل"
            ThetaBand.PDELTA_ANALYSIS ->
                "ويجب أن يتم التحليل بطريقة P-Δ (فقرة 4)، وهذه الصفحة لا تجري تحليل P-Δ"
            ThetaBand.NOT_PERMITTED ->
                "وهو يزيد على 0.30 الذي لا يسمح به الكود (فقرة 5)"
        }
        val enCase = when (b) {
            ThetaBand.NEGLIGIBLE ->
                "so the second-order (P-Delta) effects need not be considered (item 2)"
            ThetaBand.AMPLIFY ->
                "so they may be taken approximately by multiplying the seismic forces by 1/(1-theta) = %.3f (item 3); " +
                    "this page does not amplify the forces or change the base shear by that factor"
            ThetaBand.PDELTA_ANALYSIS ->
                "so the analysis must be carried out with a P-Delta method (item 4); this page does not run a P-Delta analysis"
            ThetaBand.NOT_PERMITTED ->
                "which is above the 0.30 the code does not permit (item 5)"
        }
        val factor = if (row.theta < 1.0) 1.0 / (1.0 - row.theta) else Double.POSITIVE_INFINITY
        val ar = String.format(
            Locale.US,
            "معامل حساسية الإزاحة النسبية θ = Ptot dr / (Vtot h) (بند 8-8-2-2، معادلة 8-29): Ptot وزن ما هو أعلى " +
                "الدور، وVtot قص الدور من توزيع القوى في هذه الصفحة، وdr من الشكل الخطي أعلاه. أقصى قيمة θ = %.3f في " +
                "الدور %d (Ptot = %.1f كيلونيوتن، Vtot = %.1f كيلونيوتن، dr = %.1f مم، h = %.0f مم)، " +
                arCase.format(Locale.US, factor),
            row.theta, row.storey, row.weightAboveKn, row.shearKn, row.drMm, row.storeyHeightM * 1000.0
        )
        val en = String.format(
            Locale.US,
            "P-Delta sensitivity coefficient theta = Ptot dr / (Vtot h) (8-8-2-2, Eq. 8-29): Ptot is the weight at " +
                "and above the storey, Vtot the storey shear from the distribution this page used, and dr the drift " +
                "of the linear shape above. Largest theta = %.3f at storey %d (Ptot = %.1f kN, Vtot = %.1f kN, " +
                "dr = %.1f mm, h = %.0f mm), " + enCase.format(Locale.US, factor),
            row.theta, row.storey, row.weightAboveKn, row.shearKn, row.drMm, row.storeyHeightM * 1000.0
        )
        return ar to en
    }
}
