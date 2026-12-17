package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.entities.DesignCode

/** Raft form text to engine input. A blank or non-numeric field is rejected, never replaced by a default value. */
object RaftFormParser {
    data class ColumnText(val x: String, val y: String, val w: String, val d: String, val pu: String, val ps: String)

    data class Form(
        val raftB: String, val raftL: String, val thickness: String, val soil: String, val fcu: String, val fy: String,
        /** Blank = the selected code's minimum cover. */
        val cover: String,
        /** Blank = not entered; both feed only the ECP 203-2025 6-7-3-2 rigidity check. */
        val esoil: String, val subgrade: String,
        val code: DesignCode,
        val columns: List<ColumnText>,
        /** Stock length the bars are cut from, mm. Blank = not entered: the bar schedule, the lap count and the tonnage are
         *  withheld rather than cut to a length nobody gave. */
        val stock: String = ""
    )

    enum class Problem { FIELDS, COLUMNS, OUTSIDE_FOOTPRINT, OVERLAP }

    sealed class Parsed {
        data class Ok(val input: RaftFoundationEngine.Input) : Parsed()
        data class Rejected(val problem: Problem) : Parsed()
    }

    /**
     * A starting layout for the column list: a grid at a target spacing inside the raft, with the edge distance equal
     * to the gap between the inner columns so the grid is centred in the raft it belongs to.
     *
     * One spacing serves both directions, because the count in each direction follows from that direction's own
     * dimension: a 6000 x 3000 raft at 2000 mm gives three columns across and two up, with no second input. The
     * spacing is a target - the grid is spread evenly inside the raft, so the actual pitch is the dimension divided
     * by one more than the count. Size and loads stay blank on every row it returns: this is geometry, and a load is
     * the user's to state.
     *
     * Returns null when the raft size or the spacing is not a positive number, so the caller says which field it is
     * waiting for instead of generating from a guess.
     */
    fun startingGrid(raftB: String, raftL: String, spacingMm: String): List<ColumnText>? {
        val b = positive(raftB) ?: return null
        val l = positive(raftL) ?: return null
        val s = positive(spacingMm) ?: return null
        fun count(dim: Double) = kotlin.math.round(dim / s).toInt().coerceAtLeast(1)
        val acrossX = count(b)
        val acrossY = count(l)
        val out = mutableListOf<ColumnText>()
        // Reading order, the way the list and the drawing are read: one row of columns at a time, from the near edge
        // outward, and within a row from left to right. The grid is a list the user then edits, so its order is the
        // order he reads, not an artefact of which loop is outside.
        for (j in 1..acrossY) {
            for (i in 1..acrossX) {
                out += ColumnText(
                    x = "%.0f".format(b / (acrossX + 1) * i),
                    y = "%.0f".format(l / (acrossY + 1) * j),
                    w = "", d = "", pu = "", ps = ""
                )
            }
        }
        return out
    }

    private fun positive(v: String): Double? = v.trim().toDoubleOrNull()?.takeIf { it.isFinite() && it > 0.0 }

    fun parse(f: Form): Parsed {
        val b = positive(f.raftB); val l = positive(f.raftL); val t = positive(f.thickness)
        val soil = positive(f.soil); val fcu = positive(f.fcu); val fy = positive(f.fy)
        val cover = if (f.cover.isBlank()) null else positive(f.cover)
        val esoil = if (f.esoil.isBlank()) null else positive(f.esoil)
        val subgrade = if (f.subgrade.isBlank()) null else positive(f.subgrade)
        val stock = if (f.stock.isBlank()) null else positive(f.stock)
        if (b == null || l == null || t == null || soil == null || fcu == null || fy == null || (f.cover.isNotBlank() && cover == null)
            || (f.esoil.isNotBlank() && esoil == null) || (f.subgrade.isNotBlank() && subgrade == null)
            || (f.stock.isNotBlank() && stock == null)) {
            return Parsed.Rejected(Problem.FIELDS)
        }
        if (f.columns.isEmpty()) return Parsed.Rejected(Problem.COLUMNS)
        val cols = f.columns.map { c ->
            val x = c.x.trim().toDoubleOrNull()?.takeIf { it.isFinite() }
            val y = c.y.trim().toDoubleOrNull()?.takeIf { it.isFinite() }
            val w = positive(c.w); val d = positive(c.d); val pu = positive(c.pu); val ps = positive(c.ps)
            if (x == null || y == null || w == null || d == null || pu == null || ps == null) return Parsed.Rejected(Problem.COLUMNS)
            RaftFoundationEngine.Column(x, y, w, d, pu, ps)
        }
        // A column whose face falls outside the raft, or two columns whose faces overlap, is refused here rather than
        // left to the engine: the engine already requires the first, and a require reaches the page as an exception
        // instead of a sentence, and it does not look for the second at all. x and y are the column centre, the way
        // the engine reads them.
        for (c in cols) {
            if (c.xMm - c.widthMm / 2.0 < 0.0 || c.xMm + c.widthMm / 2.0 > b ||
                c.yMm - c.depthMm / 2.0 < 0.0 || c.yMm + c.depthMm / 2.0 > l
            ) return Parsed.Rejected(Problem.OUTSIDE_FOOTPRINT)
        }
        for (i in cols.indices) {
            for (j in i + 1 until cols.size) {
                val a = cols[i]
                val c = cols[j]
                val overlapsX = kotlin.math.abs(a.xMm - c.xMm) < (a.widthMm + c.widthMm) / 2.0
                val overlapsY = kotlin.math.abs(a.yMm - c.yMm) < (a.depthMm + c.depthMm) / 2.0
                if (overlapsX && overlapsY) return Parsed.Rejected(Problem.OVERLAP)
            }
        }
        return Parsed.Ok(RaftFoundationEngine.Input(b, l, t, cols, soil, fcu, fy, f.code, cover, esoil, subgrade, stock))
    }

    /** Every value the shown result depends on. The screen drops the result when this changes, so an edited input never leaves a stale design. */
    fun signature(f: Form): List<String> =
        listOf(f.raftB, f.raftL, f.thickness, f.soil, f.fcu, f.fy, f.cover, f.esoil, f.subgrade, f.stock, f.code.name) +
            f.columns.flatMap { listOf(it.x, it.y, it.w, it.d, it.pu, it.ps) } + f.columns.size.toString()
}
