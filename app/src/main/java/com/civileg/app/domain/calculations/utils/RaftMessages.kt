package com.civileg.app.domain.calculations.utils

import com.civileg.app.domain.calculations.fsT
import com.civileg.app.domain.calculations.utils.RaftFoundationEngine.RaftProblem

/**
 * What the raft page says when the engine refuses the inputs.
 *
 * The engine's own sentences are English on purpose: they are the calc text, they reach the notes and the sheet, and
 * tests read them. A refusal that reaches the screen is not calc text, so the page does not print the engine's sentence:
 * it prints the wording below, in the build's language, from the problem the engine named.
 *
 * Two rules the Arabic follows. No Latin letters except the symbols the app prints in every language (fcu, fy, Pu, Ps,
 * Esoil, K), because a sentence in Latin inside an Arabic screen is the defect this table exists to stop. And no full
 * stop at the end: in an RTL line a trailing Latin-typed full stop is the mark that lands on the wrong side, so the
 * Arabic sentences carry their break as a semicolon inside the line and stop there.
 *
 * The column is named as the page numbers it, in Arabic-Indic digits, never by an internal index.
 */
object RaftMessages {

    /** Arabic wording for a refused input. */
    fun arabic(problem: RaftProblem, columnIndex: Int?): String {
        val col = columnPrefix(columnIndex)
        return when (problem) {
            RaftProblem.RAFT_DIMENSIONS -> "أدخل عرض اللبشة وطولها بقيم أكبر من الصفر"
            RaftProblem.THICKNESS -> "أدخل سمك اللبشة أكبر من الصفر"
            RaftProblem.NO_COLUMNS -> "أضف عمودًا واحدًا على الأقل"
            RaftProblem.MATERIALS -> "أدخل fcu و fy بقيم أكبر من الصفر"
            RaftProblem.SOIL_BEARING -> "أدخل قدرة تحمل التربة أكبر من الصفر"
            RaftProblem.COLUMN_SIZE -> "$colأدخل عرض العمود وعمقه أكبر من الصفر"
            RaftProblem.COLUMN_LOADS -> "$colأدخل Pu و Ps بقيم أكبر من الصفر"
            RaftProblem.COLUMN_OUTSIDE -> "$colخارج حدود اللبشة؛ أدخل إحداثيات داخل حدودها أو كبّر اللبشة"
            RaftProblem.MIN_DEPTH -> "السمك لا يكفي بعد الغطاء وتسليح الشد؛ زد سمك اللبشة"
            RaftProblem.BEARING_BELOW_SELF_WEIGHT ->
                "قدرة تحمل التربة أقل من ضغط وزن اللبشة؛ أدخل قدرة أكبر أو سمكًا أقل"
            RaftProblem.PUNCHING_EDGES ->
                "$colمقطع قص الاختراق مقطوع بأكثر من حافتي لبشة؛ كبّر اللبشة حول العمود"
        }
    }

    /** English wording for the English build; it says the same thing as the engine's sentence, for the screen. */
    fun english(problem: RaftProblem, columnIndex: Int?): String {
        val col = columnIndex?.let { "Column ${it + 1}: " } ?: ""
        return when (problem) {
            RaftProblem.RAFT_DIMENSIONS -> "Enter the raft width and length greater than zero."
            RaftProblem.THICKNESS -> "Enter the raft thickness greater than zero."
            RaftProblem.NO_COLUMNS -> "Add at least one column."
            RaftProblem.MATERIALS -> "Enter fcu and fy greater than zero."
            RaftProblem.SOIL_BEARING -> "Enter the allowable soil bearing greater than zero."
            RaftProblem.COLUMN_SIZE -> col + "Enter the column width and depth greater than zero."
            RaftProblem.COLUMN_LOADS -> col + "Enter Pu and Ps greater than zero."
            RaftProblem.COLUMN_OUTSIDE -> col + "outside the raft outline; enter coordinates inside it or enlarge the raft."
            RaftProblem.MIN_DEPTH -> "The thickness does not cover the cover plus the tension steel; increase the raft thickness."
            RaftProblem.BEARING_BELOW_SELF_WEIGHT ->
                "The allowable bearing is less than the raft self-weight pressure; enter a larger bearing or a smaller thickness."
            RaftProblem.PUNCHING_EDGES ->
                col + "the punching section is cut by more than two raft edges; enlarge the raft around the column."
        }
    }

    /** The wording for the build the app is running in. */
    fun forProblem(problem: RaftProblem, columnIndex: Int?): String =
        fsT(arabic(problem, columnIndex), english(problem, columnIndex))

    /** "العمود ٣: " for the third column, empty when the refusal is not about one column. */
    private fun columnPrefix(columnIndex: Int?): String =
        columnIndex?.let { "العمود " + arabicDigits(it + 1) + ": " } ?: ""

    /** Latin digits are what the app's Arabic never prints: 3 becomes ٣. */
    private fun arabicDigits(n: Int): String =
        n.toString().map { if (it in '0'..'9') '٠' + (it - '0') else it }.joinToString("")
}
