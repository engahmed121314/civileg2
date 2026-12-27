// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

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

    enum class Problem { FIELDS, COLUMNS }

    sealed class Parsed {
        data class Ok(val input: RaftFoundationEngine.Input) : Parsed()
        data class Rejected(val problem: Problem) : Parsed()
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
        return Parsed.Ok(RaftFoundationEngine.Input(b, l, t, cols, soil, fcu, fy, f.code, cover, esoil, subgrade, stock))
    }

    /** Every value the shown result depends on. The screen drops the result when this changes, so an edited input never leaves a stale design. */
    fun signature(f: Form): List<String> =
        listOf(f.raftB, f.raftL, f.thickness, f.soil, f.fcu, f.fy, f.cover, f.esoil, f.subgrade, f.stock, f.code.name) +
            f.columns.flatMap { listOf(it.x, it.y, it.w, it.d, it.pu, it.ps) } + f.columns.size.toString()
}
