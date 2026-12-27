// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.utils

import com.civileg.app.domain.calculations.base.WaffleSlabDesign
import com.civileg.app.domain.calculations.beam.BeamBarLayout
import kotlin.math.max
import kotlin.math.min

/**
 * Review sheet for the waffle slab page: the panel plan with the solid parts, voids and ribs of the calculated layout,
 * and the section of the internal rib in each direction with the bars the calculation chose.
 *
 * Everything drawn comes from the calculation result or the entered input. Nothing is added that the page did not compute:
 * the sheet does not show shear links, anchorage, laps, support-strip steel or solid-zone steel, and it says so on the sheet.
 * It is a review sheet, not a construction drawing, and the status of the calculation is printed on it as the page shows it.
 *
 * Bar rows follow BeamBarLayout, the same layout the rib calculation used: row pitch = bar diameter + 25 mm clear,
 * and the steel centroid sits at h - d from the soffit, where d is the effective depth the capacity was evaluated at.
 * English only in the DXF (ADR-009).
 */
object WaffleDxfDrawing {

    /** Clear distance between rows, as used by the rib calculation. */
    private val ROW_GAP_MM: Double = BeamBarLayout.rowGap(BeamBarLayout.Code.ECP)

    /** Centre of each bar row measured up from the soffit of the rib, mm. Empty when the rib has no bars or no layout. */
    fun rowCentresFromSoffit(ribHeightMm: Double, effectiveDepthMm: Double, diameterMm: Int, rows: List<Int>): List<Double> {
        val total = rows.sum()
        if (total <= 0 || diameterMm <= 0 || rows.isEmpty() || effectiveDepthMm <= 0.0) return emptyList()
        val pitch = diameterMm + ROW_GAP_MM
        val centroid = ribHeightMm - effectiveDepthMm
        val shift = rows.indices.sumOf { rows[it] * it * pitch } / total
        val first = centroid - shift
        return rows.indices.map { first + it * pitch }
    }

    /** Bar x positions across the rib width for each row, bottom row first. An upper row of 2 sits above the outer bars of the row below. */
    fun barXPositions(ribWidthMm: Double, diameterMm: Int, rows: List<Int>): List<List<Double>> {
        val pitch = diameterMm + ROW_GAP_MM
        val out = mutableListOf<List<Double>>()
        rows.forEachIndexed { i, n ->
            val xs = if (i > 0 && n == 2 && out[i - 1].size >= 2) {
                listOf(out[i - 1].first(), out[i - 1].last())
            } else {
                List(n) { k -> ribWidthMm / 2.0 + (k - (n - 1) / 2.0) * pitch }
            }
            out.add(xs)
        }
        return out
    }

    /** True when the bottom row of bars fits inside the rib width at the row spacing the calculation used. */
    fun bottomRowFits(ribWidthMm: Double, diameterMm: Int, rows: List<Int>): Boolean {
        if (rows.isEmpty()) return true
        val n = rows.first()
        return (n - 1) * (diameterMm + ROW_GAP_MM) + diameterMm <= ribWidthMm + 1e-6
    }

    /**
     * The sheet, or null for a refused case, where there is nothing to review. A case whose code page designs no rib
     * still gets its sheet: the rib sections, the schedule and the notes then say the rib steel is not calculated and
     * why, instead of the drawing not existing at all and saying nothing.
     */
    fun build(input: WaffleSlabDesign.WaffleSlabInput, result: WaffleSlabDesign.WaffleSlabResult): DxfDrawable? {
        val ribX = result.ribDesign
        val ribY = result.ribDesignY
        if (ribX == null && ribY == null && result.refusalReason != null) return null
        return DxfDrawable { ex -> draw(ex, input, result, ribX, ribY) }
    }

    private fun f0(v: Double) = "%.0f".format(v)
    private fun f1(v: Double) = "%.1f".format(v)

    private fun draw(
        ex: DxfExporter,
        input: WaffleSlabDesign.WaffleSlabInput,
        result: WaffleSlabDesign.WaffleSlabResult,
        ribX: WaffleSlabDesign.RibDesignResult?,
        ribY: WaffleSlabDesign.RibDesignResult?
    ) {
        val lx = input.lx
        val ly = input.ly
        val bw = input.ribWidth
        val h = input.ribHeight
        val ts = input.toppingThickness
        val sp = input.ribSpacing

        val w = lx * 1.12
        val secBand = ly * 0.42
        val dimBand = ly * 0.10
        val hTotal = secBand + ly + dimBand
        val th = (max(w, hTotal) / 95.0).coerceIn(15.0, 150.0)
        val planY = secBand
        val planTop = planY + ly

        // ── Plan: panel outline ──
        ex.addPolyline(listOf(0.0 to planY, lx to planY, lx to planTop, 0.0 to planTop), "SLABS", closed = true)

        // ── Plan: voids and solid parts, from the calculated layout ──
        val nx = result.voidsAlongX
        val ny = result.voidsAlongY
        val e = result.voidSizeMm
        val xx = result.solidPartXMm
        val xy = result.solidPartYMm
        val layoutDrawn = nx > 0 && ny > 0 && e > 0.0
        if (layoutDrawn) {
            for (i in 0 until nx) {
                for (j in 0 until ny) {
                    val x0 = xx + i * (e + bw)
                    val y0 = planY + xy + j * (e + bw)
                    ex.addPolyline(listOf(x0 to y0, x0 + e to y0, x0 + e to y0 + e, x0 to y0 + e), "VOIDS", closed = true)
                }
            }
            // solid part boundary lines (the edge of the ribbed field)
            ex.addPolyline(
                listOf(xx to planY + xy, lx - xx to planY + xy, lx - xx to planTop - xy, xx to planTop - xy),
                "SOLID", closed = true
            )
            ex.addText(xx * 0.1 + th * 0.3, planY + xy * 0.5 - th * 0.3, "SOLID", th * 0.7, "TEXT")
            ex.addDimensionH(0.0, xx, planTop + dimBand * 0.35, "${f0(xx)}", "DIMENSIONS", dimBand * 0.25)
            ex.addDimensionH(xx, xx + e, planTop + dimBand * 0.35, "e ${f0(e)}", "DIMENSIONS", dimBand * 0.25)
            ex.addDimensionH(xx + e, xx + e + bw, planTop + dimBand * 0.35, "${f0(bw)}", "DIMENSIONS", dimBand * 0.25)
        } else {
            ex.addText(th, planY + ly / 2.0, "RIB AND VOID LAYOUT NOT CALCULATED FOR THIS CASE: NOT DRAWN", th, "TEXT")
        }
        ex.addDimensionH(0.0, lx, planY - dimBand * 0.35, "Lx ${f0(lx)}", "DIMENSIONS", dimBand * 0.25)
        ex.addDimensionV(planY, planTop, lx + w * 0.02, "Ly ${f0(ly)}", "DIMENSIONS", w * 0.02)
        ex.addViewTitle(0.0, planTop + dimBand * 0.75, "PLAN: ${if (layoutDrawn) "$nx x $ny voids of ${f0(e)} mm, ribs ${f0(bw)} mm wide" else "layout not calculated"}", th * 0.8, "TEXT")

        // ── Sections of the internal ribs ──
        val depth = h + ts
        val k = min(secBand * 0.55 / depth, w * 0.26 / sp)
        data class Sec(val title: String, val rib: WaffleSlabDesign.RibDesignResult?, val ox: Double)
        val secs = listOf(Sec("RIB X (ribs along Lx)", ribX, w * 0.03), Sec("RIB Y (ribs along Ly)", ribY, w * 0.36))
        val baseY = secBand * 0.30
        secs.forEach { s ->
            val ox = s.ox
            fun px(v: Double) = ox + v * k
            fun py(v: Double) = baseY + v * k
            val a = (sp - bw) / 2.0
            val b = a + bw
            ex.addPolyline(
                listOf(
                    px(a) to py(0.0), px(b) to py(0.0), px(b) to py(h), px(sp) to py(h),
                    px(sp) to py(depth), px(0.0) to py(depth), px(0.0) to py(h), px(a) to py(h)
                ),
                "SLABS", closed = true
            )
            ex.addText(ox, baseY - th * 2.2, s.title, th * 0.8, "TEXT")
            val rib = s.rib
            if (rib == null) {
                ex.addText(ox, baseY + depth * k * 0.5, "RIB STEEL NOT CALCULATED", th * 0.8, "TEXT")
            } else {
                val dia = rib.flexureReinforcement.diameter
                val rows = rib.rowsPerRow
                val centres = rowCentresFromSoffit(h, rib.ribEffectiveDepthMm, dia, rows)
                if (centres.isNotEmpty()) {
                    val xs = barXPositions(bw, dia, rows)
                    centres.forEachIndexed { r, yc ->
                        xs[r].forEach { xb -> ex.addCircle(px(a + xb), py(yc), max(dia * k / 2.0, 1.0), "REBAR") }
                    }
                    // effective depth, measured from the top of the rib stem as the calculation does
                    ex.addDimensionV(py(h - rib.ribEffectiveDepthMm), py(h), px(sp) + th * 2.0, "d ${f1(rib.ribEffectiveDepthMm)}", "DIMENSIONS", th * 1.2)
                }
                ex.addDimensionH(px(a), px(b), py(0.0) - th * 0.9, "${f0(bw)}", "DIMENSIONS", th * 0.8)
                ex.addDimensionV(py(0.0), py(depth), px(0.0) - th * 3.0, "${f0(depth)}", "DIMENSIONS", -th * 1.2)
            }
        }

        // ── Schedule text, only what the page computed ──
        var sy = secBand * 0.80
        val sx = w * 0.70
        fun line(text: String, scale: Double = 0.75) {
            ex.addText(sx, sy, text, th * scale, "TEXT")
            sy -= th * 1.3
        }
        line("RIB SCHEDULE (calculated)", 0.9)
        // A ratio the engine could not measure is printed as n/a with the gate that closed it named in the notes:
        // the schedule column is about 36 characters wide, so the name goes where the sheet can wrap it.
        val rowNotes = mutableListOf<String>()
        secs.forEach { s ->
            val rib = s.rib
            if (rib == null) {
                line("${s.title.substringBefore(" (")}: not calculated")
                // The reason goes in the notes, which wrap, so the statement is never a bare absence.
                rowNotes.add("${s.title.substringBefore(" (")}: not calculated - " +
                    (result.ribDesignNotComputedReason ?: "the engine produced no rib design for this case"))
            } else {
                val shearDone = rib.shearReinforcement.concreteShearCapacity.isFinite()
                val ratio = if (rib.utilizationIsFailureMarker) "ratio n/a"
                else "${f0(rib.utilizationRatio * 100)}%" + if (shearDone) "" else " flexure only"
                line("${s.title.substringBefore(" (")}: ${WaffleSlabDesign.ribBarText(rib)}")
                line("  As ${f0(rib.flexureReinforcement.providedArea)} / ${f0(rib.flexureReinforcement.requiredArea)} mm2, d ${f1(rib.ribEffectiveDepthMm)} mm")
                line("  ${if (shearDone) "shear Vu ${f1(rib.shearDemandKn)} / Vc ${f1(rib.shearReinforcement.concreteShearCapacity)} kN" else "shear not computed"}, $ratio")
                // The gate that closed, by name, so an n/a on the sheet is never anonymous.
                rib.utilizationMarkerCheck?.takeIf { it.isNotBlank() }?.let {
                    rowNotes.add("${s.title.substringBefore(" (")} rib ratio: n/a - $it")
                }
                if (!bottomRowFits(bw, rib.flexureReinforcement.diameter, rib.rowsPerRow)) line("  BARS DO NOT FIT THE RIB WIDTH")
            }
        }

        // ── Notes below the sheet ──
        val notes = mutableListOf(
            "STATUS: ${result.verdict}",
            "REVIEW SHEET, NOT FOR CONSTRUCTION. Not designed on this page: shear links, bar anchorage and laps, support-strip steel, solid-zone steel.",
            "Solid head reinforcement is not designed: no solid-head flexure calculation runs for this page, so no head bars are drawn or scheduled on this sheet.",
            "Section scale differs from the plan scale. Dimensions in mm. Bars drawn as calculated, one count per rib, rows per the rib layout.",
            "Effective depth d is measured from the top of the rib stem; the topping flange is not counted in the rib flexural capacity.",
            "Code: ${input.designCode.displayName}. Cover ${f0(input.clearCover)} mm. Rib spacing ${f0(sp)} mm, topping ${f0(ts)} mm, rib height ${f0(h)} mm."
        )
        notes += rowNotes
        ex.flushDimensionText(th * 0.85)
        val maxChars = ((w * 0.95) / (th * 0.7 * 0.62)).toInt().coerceAtLeast(24)
        val wrapped = notes.flatMap { text ->
            val outLines = mutableListOf<String>()
            var cur = ""
            text.split(' ').forEach { word ->
                if (cur.isNotEmpty() && cur.length + 1 + word.length > maxChars) { outLines.add(cur); cur = word }
                else cur = if (cur.isEmpty()) word else "$cur $word"
            }
            if (cur.isNotEmpty()) outLines.add(cur)
            outLines
        }
        val extra = wrapped.size * th * 1.3 + th * 2.0
        ex.addSheetFrame(
            contentWidth = w,
            contentHeight = hTotal,
            title = "WAFFLE SLAB REVIEW SHEET",
            subtitle = "Lx ${f0(lx)} x Ly ${f0(ly)} mm",
            extraBottom = extra
        )
        var ny0 = -th * 2.0
        wrapped.forEach { text ->
            ex.addText(0.0, ny0, text, th * 0.7, "TEXT")
            ny0 -= th * 1.3
        }
    }
}
