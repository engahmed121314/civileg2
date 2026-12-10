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
}
