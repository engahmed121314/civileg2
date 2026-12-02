package com.civileg.app.utils

import com.civileg.app.domain.FlatSlabInput
import com.civileg.app.domain.FlatSlabResult
import com.civileg.app.domain.calculations.utils.FlatSlabDetailing
import java.util.Locale

/**
 * Flat slab panel sheet: plan with columns, drop panels, column and middle strip limits, representative bottom and
 * support top bars, and the bar schedule. English only (everything inside the canvas).
 * Bar lengths are the ECP 203-2025 Figure 7-4-b values (see [FlatSlabDetailing]); for SBC / ACI the reinforcement is
 * listed but no lengths or schedule are drawn.
 */
object FlatSlabDxfSheet {

    private fun f0(v: Double): String = Math.round(v).toString()

    private fun DxfExporter.rect(x: Double, y: Double, w: Double, h: Double, layer: String) {
        addPolyline(listOf(x to y, x + w to y, x + w to y + h, x to y + h), layer, closed = true)
    }

    fun build(
        title: String,
        input: FlatSlabInput,
        result: FlatSlabResult,
        codeLabel: String,
        scheduleSupported: Boolean
    ): DxfDrawable = DxfDrawable { ex ->
        val lx = input.lx
        val ly = input.ly
        require(lx > 0 && ly > 0)
        val cw = input.columnWidth
        val cd = input.columnDepth
        val hasDrop = input.dropThickness > 0.0 && input.dropSizeX > 0.0 && input.dropSizeY > 0.0
        val halfX = maxOf(cw, if (hasDrop) input.dropSizeX else 0.0) / 2.0
        val halfY = maxOf(cd, if (hasDrop) input.dropSizeY else 0.0) / 2.0
        val th = (maxOf(lx, ly) / 80.0).coerceAtLeast(40.0)
        val tt = th * 0.8

        val ox = halfX + th * 9.0          // plan origin (lower-left column centre), room for dimension lines
        val oy = halfY + th * 6.0
        val planTop = oy + ly + halfY
        val layout = if (scheduleSupported)
            FlatSlabDetailing.layout(result, lx, ly, input.clearCover, cw, cd) else null
        val bars = layout?.bars.orEmpty()

        // ---- plan ----
        ex.addText(ox, planTop + th * 2.5, "PLAN OF PANEL (support centre line to centre line)", th, "TEXT")
        ex.rect(ox, oy, lx, ly, "SLABS")
        for ((cx, cy) in listOf(0.0 to 0.0, lx to 0.0, 0.0 to ly, lx to ly)) {
            if (hasDrop) ex.rect(ox + cx - input.dropSizeX / 2.0, oy + cy - input.dropSizeY / 2.0, input.dropSizeX, input.dropSizeY, "SLABS")
            ex.rect(ox + cx - cw / 2.0, oy + cy - cd / 2.0, cw, cd, "COLUMNS")
        }
        // strip limits: bars along X are spread across Y, so the X column strip limits are horizontal
        val sx = result.columnStripWidthX / 2.0
        val sy = result.columnStripWidthY / 2.0
        if (sx > 0.0) {
            ex.addLine2D(ox, oy + sx, ox + lx, oy + sx, "STRIPS")
            ex.addLine2D(ox, oy + ly - sx, ox + lx, oy + ly - sx, "STRIPS")
        }
        if (sy > 0.0) {
            ex.addLine2D(ox + sy, oy, ox + sy, oy + ly, "STRIPS")
            ex.addLine2D(ox + lx - sy, oy, ox + lx - sy, oy + ly, "STRIPS")
        }
        ex.addText(ox + lx / 2.0 - th * 5.0, oy + sx / 2.0 - tt / 2.0, "COLUMN STRIP (X bars)", tt, "TEXT")
        ex.addText(ox + lx / 2.0 - th * 5.0, oy + ly / 2.0 + th * 2.2, "MIDDLE STRIP (X bars)", tt, "TEXT")
        ex.addText(ox + sy / 2.0 + tt, oy + ly * 0.62, "COLUMN", tt, "TEXT", 90.0)
        ex.addText(ox + sy / 2.0 + tt * 2.4, oy + ly * 0.62, "STRIP (Y)", tt, "TEXT", 90.0)

        // representative bars (one of each mark; the same set is repeated at every strip and support)
        fun markOf(alongX: Boolean, top: Boolean, zone: FlatSlabDetailing.Zone, ext: String? = null): FlatSlabDetailing.Bar? =
            bars.firstOrNull { it.alongX == alongX && it.top == top && it.zone == zone && (ext == null || it.extensionLabel == ext) }
        val cs = FlatSlabDetailing.Zone.COLUMN_STRIP
        val ms = FlatSlabDetailing.Zone.MIDDLE_STRIP
        val gap = th * 1.1
        markOf(true, false, cs)?.let { b ->
            val y = oy + sx / 2.0 - th * 1.6
            ex.addLine2D(ox - 75.0, y, ox + lx + 75.0, y, "0_REBAR_BOTTOM"); ex.addText(ox + lx * 0.12, y + tt * 0.3, b.mark, tt, "TEXT")
        }
        markOf(true, false, ms)?.let { b ->
            val y = oy + ly / 2.0
            ex.addLine2D(ox - 75.0, y, ox + lx + 75.0, y, "0_REBAR_BOTTOM"); ex.addText(ox + lx * 0.12, y + tt * 0.3, b.mark, tt, "TEXT")
        }
        markOf(false, false, cs)?.let { b ->
            val x = ox + sy / 2.0 - th * 1.6
            ex.addLine2D(x, oy - 75.0, x, oy + ly + 75.0, "0_REBAR_BOTTOM"); ex.addText(x + tt * 0.3, oy + ly * 0.12, b.mark, tt, "TEXT")
        }
        markOf(false, false, ms)?.let { b ->
            val x = ox + lx / 2.0
            ex.addLine2D(x, oy - 75.0, x, oy + ly + 75.0, "0_REBAR_BOTTOM"); ex.addText(x + tt * 0.3, oy + ly * 0.12, b.mark, tt, "TEXT")
        }
        // support top bars at the lower-left column, centred on the column
        fun topX(b: FlatSlabDetailing.Bar?, y: Double) {
            b ?: return
            ex.addLine2D(ox - b.lengthMm / 2.0, y, ox + b.lengthMm / 2.0, y, "0_REBAR_TOP")
            ex.addText(ox + b.lengthMm / 2.0 + tt * 0.5, y - tt * 0.3, b.mark, tt, "TEXT")
        }
        fun topY(b: FlatSlabDetailing.Bar?, x: Double) {
            b ?: return
            ex.addLine2D(x, oy - b.lengthMm / 2.0, x, oy + b.lengthMm / 2.0, "0_REBAR_TOP")
            ex.addText(x - tt * 0.3, oy + b.lengthMm / 2.0 + tt * 0.5, b.mark, tt, "TEXT")
        }
        topX(markOf(true, true, cs, "d = 0.30 Ln"), oy + sx / 2.0 + gap)
        topX(markOf(true, true, cs, "b = 0.20 Ln"), oy + sx / 2.0 + 2.2 * gap)
        topX(markOf(true, true, ms), oy + ly / 2.0 - 2.0 * gap)
        topY(markOf(false, true, cs, "d = 0.30 Ln"), ox + sy / 2.0 + gap)
        topY(markOf(false, true, cs, "b = 0.20 Ln"), ox + sy / 2.0 + 2.2 * gap)
        topY(markOf(false, true, ms), ox + lx / 2.0 - 2.0 * gap)

        // dimensions
        ex.addDimensionH(ox, ox + lx, oy - halfY - th * 3.0, f0(lx), offset = th * 1.2)
        ex.addDimensionV(oy, oy + ly, ox - halfX - th * 3.5, f0(ly), offset = th * 1.2)
        if (sx > 0.0) ex.addDimensionV(oy, oy + sx, ox + lx + halfX + th * 2.0, f0(sx), offset = th * 1.2)
        if (sy > 0.0) ex.addDimensionH(ox, ox + sy, oy + ly + halfY + th * 1.2, f0(sy), offset = th * 1.2)

        // ---- schedule and provided reinforcement ----
        val tx = ox + lx + halfX + th * 9.0
        var ty = planTop
        ex.addText(tx, ty, "PROVIDED REINFORCEMENT (design result)", th, "TEXT"); ty -= th * 1.8
        fun prov(label: String, r: com.civileg.app.domain.RebarResult?) {
            if (r == null || r.diameter <= 0) return
            ex.addText(tx, ty, "$label: ${r.bars} bars, dia ${r.diameter} @ ${r.spacing} mm", tt, "TEXT"); ty -= th * 1.3
        }
        prov("X column strip bottom", result.columnStripBotRebar)
        prov("X middle strip bottom", result.middleStripBotRebar)
        prov("X column strip top", result.columnStripTopRebar)
        prov("X middle strip top", result.middleStripTopRebar)
        prov("Y column strip bottom", result.columnStripBotRebarY)
        prov("Y middle strip bottom", result.middleStripBotRebarY)
        prov("Y column strip top", result.columnStripTopRebarY)
        prov("Y middle strip top", result.middleStripTopRebarY)
        ty -= th * 1.2
        val notes = mutableListOf<String>()
        if (layout != null) {
            ex.addText(tx, ty, "BAR SCHEDULE (per panel, straight bars)", th, "TEXT"); ty -= th * 1.8
            val cw1 = tt * 0.62
            val xs = listOf(0.0, 5.0, 12.0, 26.0, 33.0, 38.0, 46.0, 57.0).map { tx + it * cw1 * 1.25 }
            listOf("MARK", "DIR", "POSITION", "DIA", "NO.", "LENGTH", "EXT/FACE", "KG").forEachIndexed { i, h -> ex.addText(xs[i], ty, h, tt, "TEXT") }
            ty -= th * 0.5
            ex.addLine2D(tx, ty, xs[7] + 6.0 * cw1 * 1.25, ty, "TEXT"); ty -= th * 1.2
            var total = 0.0
            bars.forEach { b ->
                val pos = (if (b.top) "TOP " else "BOT ") + (if (b.zone == FlatSlabDetailing.Zone.COLUMN_STRIP) "COL" else "MID")
                val cells = listOf(
                    b.mark, if (b.alongX) "X" else "Y", pos, b.rebar.diameter.toString(), b.count.toString(),
                    f0(b.lengthMm), if (b.top) f0(b.extensionMm) else "-", String.format(Locale.US, "%.1f", b.weightKg)
                )
                cells.forEachIndexed { i, c -> ex.addText(xs[i], ty, c, tt, "TEXT") }
                total += b.weightKg
                ty -= th * 1.2
            }
            ex.addLine2D(tx, ty + th * 0.4, xs[7] + 6.0 * cw1 * 1.25, ty + th * 0.4, "TEXT")
            ex.addText(xs[6], ty - th * 0.5, "TOTAL", tt, "TEXT")
            ex.addText(xs[7], ty - th * 0.5, String.format(Locale.US, "%.1f", total), tt, "TEXT")
            ty -= th * 2.4
            notes += "Straight-bar detailing: all bottom bars straight and run to the supports; the bent-bar option of ECP 203-2025 Figure 7-4-b is not issued (conservative steel)"
            notes += "Top bar length = column size + 2 x extension from the column face; column strip 50% at d = 0.30 Ln and 50% at b = 0.20 Ln, middle strip c = 0.22 Ln (ECP 203-2025 Figure 7-4-b, Ln = clear span)"
            notes += "Bottom bar length = panel span + 2 x 75 mm past the support centre line (Figure 7-4-b minimum)"
            FlatSlabDetailing.exclusions().drop(1).forEach { notes += "Not in the schedule: $it" }
            layout.skipped.forEach { notes += "Not scheduled: $it" }
        } else {
            notes += "Bar lengths and schedule are not issued for $codeLabel: the cut-off lengths available are ECP 203-2025 Figure 7-4-b only"
        }
        notes += "Representative bars drawn; the same bars repeat across each strip and at every support"
        notes += "Code: $codeLabel. Drop panel ${if (hasDrop) "drawn as entered: ${f0(input.dropSizeX)} x ${f0(input.dropSizeY)} x ${f0(input.dropThickness)} mm" else "none"}"
        notes += "Column ${f0(cw)} x ${f0(cd)} mm, slab thickness ${f0(input.slabThickness)} mm, cover ${f0(input.clearCover)} mm"

        // ---- sheet frame and notes ----
        val maxChars = ((tx - ox + th * 40.0) / (tt * 0.62)).toInt().coerceAtLeast(40)
        val wrapped = notes.flatMap { line ->
            val out = mutableListOf<String>(); var cur = ""
            line.split(' ').forEach { w ->
                if (cur.isNotEmpty() && cur.length + 1 + w.length > maxChars) { out.add(cur); cur = w } else cur = if (cur.isEmpty()) w else "$cur $w"
            }
            if (cur.isNotEmpty()) out.add(cur)
            out
        }
        val width = tx + th * 46.0
        val height = planTop + th * 4.0
        ex.flushDimensionText(tt)
        val pad = (maxOf(width, height) * 0.08).coerceIn(40.0, 260.0)
        val blockH = (width * 0.55).coerceIn(150.0, 2100.0) * 0.28
        val needed = th * 2.0 + wrapped.size * th * 1.1 + th
        val extra = maxOf(0.0, needed - (pad + blockH + 40.0)) + blockH * 0.4
        ex.addSheetFrame(width, height, title, "${f0(lx)} x ${f0(ly)} x ${f0(input.slabThickness)}", extraBottom = extra)
        var ny = -th * 2.0
        ex.addText(0.0, ny, "NOTES", th * 0.9, "TEXT"); ny -= th * 1.5
        wrapped.forEach { ex.addText(0.0, ny, it, tt * 0.9, "TEXT"); ny -= th * 1.1 }
    }
}
