package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.entities.DesignCode

/** Strip footing form text to engine input. A blank or non-numeric field is rejected, never replaced by a default value. */
object StripFormParser {
    data class ColumnText(val x: String, val w: String, val d: String, val pu: String, val ps: String)

    data class Form(
        val length: String, val width: String, val thickness: String, val soil: String, val fcu: String, val fy: String,
        /** Blank = the selected code's minimum cover. */
        val cover: String,
        val code: DesignCode,
        /** All three blank = no wall on the strip. */
        val wallThickness: String, val wallPu: String, val wallPs: String,
        val columns: List<ColumnText>,
        /** Soil modulus Esoil (MPa) and subgrade modulus K (kN/m3), both optional: blank = not entered (the ECP rigidity check then waits for its input). */
        val esoil: String = "", val kSubgrade: String = "",
        /** Nominal maximum aggregate, mm. Required: ECP 203 7-3-3-1 sets the bar spacing from it. */
        val maxAggregate: String = ""
    )

    enum class Problem { FIELDS, COLUMNS, WALL, NO_LOAD }

    sealed class Parsed {
        data class Ok(val input: StripFootingEngine.Input) : Parsed()
        data class Rejected(val problem: Problem) : Parsed()
    }

    private fun positive(v: String): Double? = v.trim().toDoubleOrNull()?.takeIf { it.isFinite() && it > 0.0 }

    fun parse(f: Form): Parsed {
        val len = positive(f.length); val b = positive(f.width); val t = positive(f.thickness)
        val soil = positive(f.soil); val fcu = positive(f.fcu); val fy = positive(f.fy)
        val cover = if (f.cover.isBlank()) null else positive(f.cover)
        val esoil = if (f.esoil.isBlank()) null else positive(f.esoil)
        val kSub = if (f.kSubgrade.isBlank()) null else positive(f.kSubgrade)
        val maxAggregate = positive(f.maxAggregate)
        if (len == null || b == null || t == null || soil == null || fcu == null || fy == null || (f.cover.isNotBlank() && cover == null) ||
            (f.esoil.isNotBlank() && esoil == null) || (f.kSubgrade.isNotBlank() && kSub == null) || maxAggregate == null) {
            return Parsed.Rejected(Problem.FIELDS)
        }
        val wallBlank = f.wallThickness.isBlank() && f.wallPu.isBlank() && f.wallPs.isBlank()
        val wall = if (wallBlank) null else {
            val wt = positive(f.wallThickness); val wu = positive(f.wallPu); val ws = positive(f.wallPs)
            if (wt == null || wu == null || ws == null) return Parsed.Rejected(Problem.WALL)
            StripFootingEngine.Wall(wt, wu, ws)
        }
        val cols = f.columns.map { c ->
            val x = c.x.trim().toDoubleOrNull()?.takeIf { it.isFinite() }
            val w = positive(c.w); val d = positive(c.d); val pu = positive(c.pu); val ps = positive(c.ps)
            if (x == null || w == null || d == null || pu == null || ps == null) return Parsed.Rejected(Problem.COLUMNS)
            StripFootingEngine.Column(x, w, d, pu, ps)
        }
        if (cols.isEmpty() && wall == null) return Parsed.Rejected(Problem.NO_LOAD)
        return Parsed.Ok(
            StripFootingEngine.Input(
                lengthMm = len, widthMm = b, thicknessMm = t, columns = cols, wall = wall, soilAllowableKpa = soil,
                fcu = fcu, fy = fy, code = f.code, coverMm = cover, esoilMpa = esoil, subgradeKnM3 = kSub,
                maxAggregateMm = maxAggregate
            )
        )
    }

    /** Every value the shown result depends on. The screen drops the result when this changes, so an edited input never leaves a stale design. */
    fun signature(f: Form): List<String> =
        listOf(f.length, f.width, f.thickness, f.soil, f.fcu, f.fy, f.cover, f.code.name, f.wallThickness, f.wallPu, f.wallPs, f.esoil, f.kSubgrade, f.maxAggregate) +
            f.columns.flatMap { listOf(it.x, it.w, it.d, it.pu, it.ps) } + f.columns.size.toString()
}
