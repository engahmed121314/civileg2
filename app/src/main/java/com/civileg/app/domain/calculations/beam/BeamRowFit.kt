package com.civileg.app.domain.calculations.beam

/**
 * Small helpers that let an engine whose bar diameters are fixed by the caller (doubly reinforced beams)
 * use [BeamBarLayout]: lay the bars out by the section width, read how far the steel centroid sits from the first row,
 * and report a plain sentence when the layout does not fit.
 *
 * No limit is defined here. Every limit lives in [BeamBarLayout] with its source.
 */
object BeamRowFit {
    private const val STIRRUP_MM = 8.0   // same assumed stirrup as ECPBeam (BeamBarLayout call site), only splits cover and stirrup

    /**
     * [coverToBarMm] is the distance from the concrete face to the bar surface, as these engines use it
     * (d = h - cover - dia/2), so the first row centre is cover + dia/2 and nothing changes for a single row.
     */
    fun layout(code: BeamBarLayout.Code, widthMm: Double, dia: Int, count: Int, coverToBarMm: Double): BeamBarLayout.Layout {
        val l = BeamBarLayout.layout(code, widthMm, dia, count, (coverToBarMm - STIRRUP_MM).coerceAtLeast(0.0), STIRRUP_MM)
        // At most MAX_ROWS rows on every code path (El-Leithy p.3 rule, applied by the project to SBC/ACI too; BeamBarLayout itself checks it for ECP only).
        if (l.ok && l.perRow < 2) {
            val msg = "Section too narrow for dia $dia mm: only ${l.perRow} bar fits in a row, at least 2 are needed (El-Leithy Details of Reinforcement for Beams p.3). Widen the section or use a smaller bar."
            return l.copy(ok = false, problem = msg, sentence = msg)
        }
        if (l.ok && l.rows.size > BeamBarLayout.MAX_ROWS) {
            val msg = "$count bars of dia $dia mm need ${l.rows.size} rows; at most ${BeamBarLayout.MAX_ROWS} rows are allowed (El-Leithy Details of Reinforcement for Beams p.3). The section is too small for this steel: widen it or deepen it."
            return l.copy(ok = false, problem = msg, sentence = msg)
        }
        return l
    }

    /** How far the steel centroid sits beyond the first row, mm. Zero for a single row. */
    fun shiftMm(l: BeamBarLayout.Layout): Double =
        if (l.rows.size > 1) l.centroidMm - l.rowCentroidMm[0] else 0.0

    /** One bar choice: [count] bars of [dia] mm and the layout that goes with them. */
    class Pick(val dia: Int, val count: Int, val layout: BeamBarLayout.Layout)

    /**
     * Smallest listed diameter whose layout fits the width with at most [preferMax] bars; otherwise the first that fits at all;
     * otherwise the largest listed diameter with its (failing) layout, so the caller can show the exact problem.
     * Count is the least that gives [astRequiredMm2]. [dias] comes from the code (ECP: BeamBarLayout.DIAMETERS).
     */
    fun select(
        code: BeamBarLayout.Code, widthMm: Double, astRequiredMm2: Double, coverToBarMm: Double,
        dias: List<Int>, preferMax: Int
    ): Pick {
        val picks = dias.map { dia ->
            val area = Math.PI * dia * dia / 4.0
            val n = kotlin.math.ceil(astRequiredMm2 / area - 1e-9).toInt().coerceAtLeast(2)
            Pick(dia, n, layout(code, widthMm, dia, n, coverToBarMm))
        }
        return picks.firstOrNull { it.layout.ok && it.count <= preferMax }
            ?: picks.filter { it.layout.ok }.minByOrNull { it.count }  // none within preferMax: fewest bars, not the smallest bar
            ?: picks.minByOrNull { it.count }!!  // nothing fits in 3 rows: the fewest-bar choice, carrying its failing text ("section too small")
    }
}
