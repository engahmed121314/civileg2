package com.civileg.app.utils

import java.util.Locale

/**
 * Seismic sheet for the DXF export: building elevation with the floor forces, response spectrum with the design point,
 * force distribution bars, floor schedule and a status line. Every number comes from the calculated result passed in.
 * Nothing is defaulted or invented: a missing list simply leaves its panel out, and the sheet never states PASS.
 * English and ASCII only; the model unit is the millimetre, the sheet is not to scale.
 */
data class SeismicDxfInput(
    val codeName: String,
    val inputLines: List<String>,
    val heightM: Double,
    val floorForcesKn: List<Double>,
    val storyShearsKn: List<Double>,
    val momentsKnM: List<Double>,
    val baseShearKn: Double,
    val periodS: Double,
    val designSaG: Double,
    val spectrum: List<Pair<Double, Double>>,
    val statusLine: String,
    val reference: String
)

object SeismicDxfSheet {

    private const val SHEET_W = 10400.0
    private const val SHEET_H = 6600.0
    private const val T = 120.0 // text height

    private fun f(v: Double, d: Int) = String.format(Locale.US, "%.${d}f", v)

    /** Status text from the same rule as the PDF: a known failed limit is FAIL, anything else is PRELIMINARY. Never PASS. */
    fun statusLine(heightLimitOk: Boolean?, heightM: Double, heightLimitM: Double?): String = when {
        heightLimitOk == false && heightLimitM != null && heightLimitM < 0.0 ->
            "STATUS: FAIL - structural system not permitted in this seismic design category (Table 12-1 NP). Other required checks are not assessed."
        heightLimitOk == false && heightLimitM != null ->
            "STATUS: FAIL - height ${f(heightM, 1)} m exceeds the Table 12-1 limit of ${f(heightLimitM, 1)} m. Other required checks are not assessed."
        else -> "STATUS: PRELIMINARY - NOT FULLY CHECKED. Drift, P-delta, irregularity, torsion and member checks are not assessed."
    }

    fun build(input: SeismicDxfInput): DxfDrawable = DxfDrawable { ex ->
        require(input.heightM > 0.0 && input.heightM.isFinite()) { "Building height must be positive" }
        ex.addSheetFrame(SHEET_W, SHEET_H, "SEISMIC ANALYSIS", input.codeName, "NOT TO SCALE")

        // Header: basis, inputs, status
        var y = SHEET_H - 100.0
        ex.addText(0.0, y, "SEISMIC ANALYSIS - ${input.codeName}", T * 1.5, "TEXT")
        y -= T * 2.0
        input.inputLines.forEach { line -> ex.addText(0.0, y, line, T * 0.8, "TEXT"); y -= T * 1.2 }
        ex.addText(0.0, y, input.statusLine, T * 0.85, "STATUS")
        y -= T * 1.2
        ex.addText(0.0, y, "BASIS: ${input.reference}", T * 0.7, "TEXT")

        val n = input.floorForcesKn.size
        val panelTop = 4800.0
        val panelBottom = 1500.0

        // 1. Elevation: x 0..3000
        if (n > 0) {
            val fMax = input.floorForcesKn.maxOrNull()?.takeIf { it > 0.0 } ?: 1.0
            val top = panelTop - 300.0
            val base = panelBottom + 300.0
            val step = (top - base) / n
            val cx = 1100.0
            val half = 350.0
            ex.addText(0.0, panelTop + 150.0, "ELEVATION", T, "TEXT")
            ex.addLine2D(cx - 1000.0, base, cx + 1000.0, base, "GROUND")
            ex.addLine2D(cx - half, base, cx - half, top, "BUILDING")
            ex.addLine2D(cx + half, base, cx + half, top, "BUILDING")
            for (i in 0..n) {
                val fy = base + i * step
                ex.addLine2D(cx - half, fy, cx + half, fy, "BUILDING")
                if (i >= 1) {
                    val len = 150.0 + 850.0 * (input.floorForcesKn[i - 1] / fMax)
                    ex.addLine2D(cx + half, fy, cx + half + len, fy, "FORCES")
                    ex.addLine2D(cx + half + len, fy, cx + half + len - 50.0, fy + 25.0, "FORCES")
                    ex.addLine2D(cx + half + len, fy, cx + half + len - 50.0, fy - 25.0, "FORCES")
                    ex.addText(cx + half + len + 40.0, fy - 30.0, "F$i=${f(input.floorForcesKn[i - 1], 1)} kN", T * 0.6, "FORCES")
                    ex.addText(cx - half - 380.0, fy - 30.0, "${i}F", T * 0.6, "TEXT")
                }
            }
            ex.addLine2D(cx - half - 700.0, base, cx - half - 100.0, base, "FORCES")
            ex.addText(cx - half - 760.0, base - 170.0, "V=${f(input.baseShearKn, 1)} kN", T * 0.7, "FORCES")
            ex.addText(cx - 450.0, base - 400.0, "H = ${f(input.heightM, 1)} m", T * 0.8, "TEXT")
        }

        // 2. Spectrum: x 3700..6700, y 3200..4800
        val pts = input.spectrum.filter { it.first > 0.0 && it.second > 0.0 }
        if (pts.isNotEmpty()) {
            val pl = 3900.0; val pr = 6700.0; val pb = 3300.0; val pt = 4700.0
            ex.addText(3700.0, panelTop + 150.0, "RESPONSE SPECTRUM", T, "TEXT")
            ex.addPolyline(listOf(pl to pt, pl to pb, pr to pb), "SPECTRUM")
            val maxT = pts.maxOf { it.first }
            val maxSa = maxOf(pts.maxOf { it.second }, input.designSaG)
            fun px(t: Double) = pl + t / maxT * (pr - pl)
            fun py(sa: Double) = pb + sa / maxSa * (pt - pb)
            ex.addPolyline(pts.map { px(it.first) to py(it.second) }, "SPECTRUM")
            for (g in 1..4) {
                ex.addText(px(maxT * g / 4.0) - 80.0, pb - 160.0, f(maxT * g / 4.0, 1), T * 0.5, "TEXT")
                ex.addText(pl - 380.0, py(maxSa * g / 4.0) - 30.0, f(maxSa * g / 4.0, 3), T * 0.5, "TEXT")
            }
            ex.addText(pr - 300.0, pb - 330.0, "T (s)", T * 0.6, "TEXT")
            ex.addText(pl - 380.0, pt + 80.0, "Sd (g)", T * 0.6, "TEXT")
            if (input.periodS > 0.0 && input.periodS <= maxT && input.designSaG > 0.0) {
                val dx = px(input.periodS); val dy = py(input.designSaG)
                ex.addLine2D(dx, pb, dx, dy, "DESIGN_POINT")
                ex.addLine2D(pl, dy, dx, dy, "DESIGN_POINT")
                ex.addCircle(dx, dy, 40.0, "DESIGN_POINT")
                ex.addText(minOf(dx + 80.0, pr - 1200.0), dy + 60.0, "T1=${f(input.periodS, 3)} s, Sd=${f(input.designSaG, 4)} g", T * 0.6, "DESIGN_POINT")
            }
        }

        // 3. Force distribution bars: x 3700..6700, y 1500..2800
        if (n > 0) {
            val fMax = input.floorForcesKn.maxOrNull()?.takeIf { it > 0.0 } ?: 1.0
            val bl = 3900.0; val br = 6700.0; val bb = 1700.0; val bt = 2700.0
            ex.addText(3700.0, 2900.0, "FORCE DISTRIBUTION Fi (kN)", T, "TEXT")
            ex.addLine2D(bl, bb, br, bb, "FORCES")
            val bw = (br - bl) / n
            for (i in 0 until n) {
                val x0 = bl + i * bw + bw * 0.2
                val h = (input.floorForcesKn[i] / fMax) * (bt - bb)
                ex.addPolyline(listOf(x0 to bb, x0 + bw * 0.6 to bb, x0 + bw * 0.6 to bb + h, x0 to bb + h), "FORCES", closed = true)
                if (n <= 12) {
                    ex.addText(x0, bb - 140.0, "${i + 1}F", T * 0.5, "TEXT")
                    ex.addText(x0, bb + h + 40.0, f(input.floorForcesKn[i], 1), T * 0.5, "TEXT")
                }
            }
        }

        // 4. Schedule: x 7300..10200
        if (n > 0) {
            val x0 = 7300.0
            val rowH = minOf(300.0, (panelTop - panelBottom) / (n + 2.0))
            val th = minOf(rowH * 0.5, T * 0.75) // same size class as the other panel text
            val cols = doubleArrayOf(0.0, 500.0, 1300.0, 2100.0)
            ex.addText(x0, panelTop + 150.0, "FLOOR SCHEDULE", T, "TEXT")
            var ry = panelTop
            listOf("Floor", "Fi kN", "Vi kN", "Mi kNm").forEachIndexed { c, h -> ex.addText(x0 + cols[c], ry - th, h, th, "TABLE") }
            ry -= rowH
            ex.addLine2D(x0, ry, x0 + 2900.0, ry, "TABLE")
            for (i in n - 1 downTo 0) {
                ry -= rowH
                ex.addText(x0 + cols[0], ry + rowH * 0.25, "${i + 1}", th, "TABLE")
                ex.addText(x0 + cols[1], ry + rowH * 0.25, f(input.floorForcesKn[i], 2), th, "TABLE")
                input.storyShearsKn.getOrNull(i)?.let { ex.addText(x0 + cols[2], ry + rowH * 0.25, f(it, 2), th, "TABLE") }
                input.momentsKnM.getOrNull(i)?.let { ex.addText(x0 + cols[3], ry + rowH * 0.25, f(it, 1), th, "TABLE") }
            }
            ex.addLine2D(x0, ry, x0 + 2900.0, ry, "TABLE")
            ex.addText(x0, ry - th * 1.8, "Total V = ${f(input.baseShearKn, 2)} kN", th, "TABLE")
        }
    }
}
