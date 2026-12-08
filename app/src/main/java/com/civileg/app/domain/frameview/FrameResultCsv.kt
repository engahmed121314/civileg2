package com.civileg.app.domain.frameview

/**
 * The CSV for one result view, written from the same computed values the screen prints.
 *
 * A row exists only where the engine produced a number: a member with no diagram point has no row, an unassessed member
 * carries its reason in the verdict column instead of a blank that reads as zero. The header states the view, the unit and
 * the load case, so a sheet opened later still says what it is.
 */
object FrameResultCsv {

    fun of(view: FrameResultView): String {
        val sb = StringBuilder()
        sb.append("# frames ").append(view.type.label)
        if (view.combination.isNotBlank()) sb.append(" | case ").append(view.combination)
        view.scale?.let { sb.append(" | unit ").append(it.unit) }
        sb.append('\n')
        if (!view.drawable) {
            sb.append("unavailable,").append(escape(view.unavailableReason ?: "")).append('\n')
            return sb.toString()
        }
        when (view.type) {
            FrameViewType.BMD, FrameViewType.SHEAR, FrameViewType.AXIAL -> {
                sb.append("member,value,unit,position_fraction\n")
                val unit = view.scale?.unit ?: ""
                for (row in view.memberValues) {
                    sb.append(row.memberId).append(',')
                        .append(num(row.value)).append(',')
                        .append(unit).append(',')
                        .append(num(row.positionFraction)).append('\n')
                }
                for (id in view.notDrawn) {
                    sb.append("not_drawn,member ").append(id).append(": no ${view.type.label} points in this solve\n")
                }
            }
            FrameViewType.DEFORM -> {
                sb.append("node,dx_mm,dy_mm,magnitude_mm\n")
                for (row in view.nodeValues) {
                    sb.append(row.nodeId).append(',')
                        .append(num(row.dx)).append(',')
                        .append(num(row.dy)).append(',')
                        .append(num(row.magnitude)).append('\n')
                }
            }
            FrameViewType.LOADS -> {
                // The loads view paints the model, so there is nothing computed to tabulate. Say so in a row instead of
                // handing back a sheet whose header is the whole file, which reads as an export that lost its data.
                sb.append("note,the applied loads are the model's own and are drawn on the canvas; this view has no result rows\n")
            }
            FrameViewType.REACT -> {
                sb.append("node,fx_kN,fy_kN,mz_kNm\n")
                for (row in view.reactions) {
                    sb.append(row.nodeId).append(',')
                        .append(num(row.fx)).append(',')
                        .append(num(row.fy)).append(',')
                        .append(num(row.mz)).append('\n')
                }
            }
            FrameViewType.VALUES -> {
                sb.append("member,moment_kNm,shear_kN,axial_kN,moment_at_fraction\n")
                for (row in view.valueRows) {
                    sb.append(row.memberId).append(',')
                        .append(num(row.momentKnM)).append(',')
                        .append(num(row.shearKn)).append(',')
                        .append(num(row.axialKn)).append(',')
                        .append(num(row.momentPositionFraction)).append('\n')
                }
                for (id in view.notDrawn) {
                    sb.append("not_drawn,member ").append(id).append(": no diagram points in this solve\n")
                }
            }
            FrameViewType.CHECK -> {
                sb.append("member,utilisation,verdict,basis\n")
                for (row in view.utilisations) {
                    sb.append(row.memberId).append(',')
                        .append(if (row.utilisation.isNaN()) "" else num(row.utilisation)).append(',')
                        .append(if (row.utilisation.isNaN()) "no verdict" else if (row.safe) "SAFE" else "UNSAFE").append(',')
                        .append(escape(row.basis)).append('\n')
                }
                for (entry in view.notEvaluated) {
                    sb.append("not_evaluated,").append(escape(entry)).append('\n')
                }
            }
        }
        return sb.toString()
    }

    private fun num(v: Double): String = when {
        !v.isFinite() -> ""
        kotlin.math.abs(v) < 1e-9 -> "0"
        else -> "%.4f".format(v).trimEnd('0').trimEnd('.')
    }

    private fun escape(s: String): String =
        if (s.contains(',') || s.contains('"') || s.contains('\n')) {
            "\"" + s.replace("\"", "\"\"") + "\""
        } else {
            s
        }
}
