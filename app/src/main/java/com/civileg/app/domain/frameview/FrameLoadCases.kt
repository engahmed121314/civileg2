package com.civileg.app.domain.frameview

import com.civileg.app.domain.entities.FrameAnalysisResult
import com.civileg.app.domain.entities.FrameAnalysisSettings
import com.civileg.app.domain.entities.LoadCombinationFrame
import com.civileg.app.domain.entities.MemberLoad
import com.civileg.app.domain.entities.MemberLoadType
import com.civileg.app.domain.entities.NodalLoad

/**
 * The rows of the LOAD CASES card: two lists that answer different questions.
 *
 * The case rows say what was put on the structure and under which case label it was entered, read from the loads
 * themselves - nothing here names a case the modeler did not enter, and nothing is given a code citation it does not
 * have. The combination rows say what the page will do with those cases, read from the settings, and whether the run
 * actually solved each one: the results tab offers only combinations the solver solved, so a listed combination that was
 * not solved is a row with no result behind it, and it says so instead of looking like the others.
 */
data class FrameLoadCaseRow(
    /** The case label as it was entered, in the spelling it was first entered with. */
    val loadCase: String,
    /** One line per load entered under this case, in the order the loads are held. */
    val loads: List<String>,
    /** True when no listed combination gives this case a non-zero factor: its loads enter no solve. */
    val entersNoCombination: Boolean = false
)

/** One combination the page lists, and whether the run behind the screen solved it. */
data class FrameCombinationRow(
    /** The stored name, which is what the results tab calls this combination. */
    val name: String,
    /** The factors as stored, written as an expression: "1.4 DL + 1.6 LL". Never parsed back out of the name. */
    val factors: String,
    val notes: List<String> = emptyList(),
    /** True when the run kept its own solve for this combination. */
    val solvedInThisRun: Boolean = false
)

object FrameLoadCases {

    /**
     * The SBC row that needs an approved special check. It says the check is required and that the app does not perform
     * it: a row a reader could take as "this combination was checked" would be a claim the app cannot make.
     */
    const val SBC_SPECIAL_CHECK_NOTE =
        "SBC 304 Table 5.3.1 note [1]: allowed only with an approved special check. The app does not perform that " +
            "check - the combination is listed because the code requires it, not because it was verified."

    /** A listed combination whose factors zero out every entered load: the run had nothing to solve for it. */
    const val NOTHING_TO_SOLVE_NOTE =
        "No entered load has a non-zero factor in this combination, so the run had nothing to solve for it."

    /** A listed combination the run did not return a solve for, where the factors did select loads. */
    const val NO_RESULT_NOTE = "The run returned no result for this combination."

    /**
     * The cases the loads were entered under. Member loads and nodal loads are grouped by the same case label, because
     * the combination factors are keyed to that label, not to which member or node carries the load.
     */
    fun caseRows(
        memberLoads: List<MemberLoad>,
        nodalLoads: List<NodalLoad>,
        settings: FrameAnalysisSettings
    ): List<FrameLoadCaseRow> {
        // Keyed by the normalized label the factors are keyed to, shown in the spelling that was entered.
        val order = mutableListOf<String>()
        val shown = HashMap<String, String>()
        val lines = HashMap<String, MutableList<String>>()

        fun addLine(label: String, line: String) {
            val key = normalize(label)
            if (key !in lines) {
                order += key
                shown[key] = label.trim()
                lines[key] = mutableListOf()
            }
            lines[key]!!.add(line)
        }

        for (load in memberLoads) addLine(load.loadCase, memberLine(load))
        for (load in nodalLoads) addLine(load.loadCase, nodalLine(load))

        val rows = order.map { key ->
            val label = shown[key] ?: key
            FrameLoadCaseRow(
                loadCase = label,
                loads = lines[key].orEmpty().toList(),
                entersNoCombination = entersNoCombination(key, settings)
            )
        }
        if (!settings.includeSelfWeight) return rows

        // The analysis adds each member's own weight as a DL load. It is not in the entered list, so it gets a row of its
        // own: a card that listed only the entered loads would say the model carries less than the run does.
        val selfWeight = FrameLoadCaseRow(
            loadCase = "Self weight",
            loads = listOf(
                "Added by the analysis as DL: each member's own weight, from its concrete section or its steel section weight."
            ),
            entersNoCombination = entersNoCombination("DL", settings)
        )
        val dlIndex = rows.indexOfFirst { normalize(it.loadCase) == "DL" }
        if (dlIndex < 0) return rows + selfWeight
        return rows.toMutableList().also { it.add(dlIndex + 1, selfWeight) }
    }

    /**
     * The combinations the page lists, each with its stored factors, any note that applies to it, and whether the run
     * solved it. [enteredCases] are the case labels the loads were entered under, used only to say why a combination
     * the run did not solve had nothing to solve.
     */
    fun combinationRows(
        settings: FrameAnalysisSettings,
        result: FrameAnalysisResult?,
        enteredCases: List<String> = emptyList()
    ): List<FrameCombinationRow> {
        val solved = result?.combinationSolves?.map { it.combination }.orEmpty().toSet()
        return settings.loadCombinations.map { combo ->
            val solvedHere = combo.name in solved
            val notes = buildList {
                if (combo.requiresSpecialCheck) add(SBC_SPECIAL_CHECK_NOTE)
                if (!solvedHere) {
                    add(if (selectsNoLoad(combo, enteredCases)) NOTHING_TO_SOLVE_NOTE else NO_RESULT_NOTE)
                }
            }
            FrameCombinationRow(
                name = combo.name,
                factors = factorExpression(combo),
                notes = notes,
                solvedInThisRun = solvedHere
            )
        }
    }

    /** The listed combinations the run did not solve. */
    fun listedNotSolved(listed: List<String>, solved: Collection<String>): List<String> =
        listed.filterNot { it in solved }

    /** The combinations the run solved that the page does not list. */
    fun solvedNotListed(listed: List<String>, solved: Collection<String>): List<String> =
        solved.filterNot { it in listed }

    private fun memberLine(load: MemberLoad): String {
        val unit = when (load.loadType) {
            MemberLoadType.UDL, MemberLoadType.LinearVarying, MemberLoadType.Trapezoidal -> "kN/m"
            MemberLoadType.PointLoad -> "kN"
            MemberLoadType.Moment -> "kN.m"
        }
        val name = load.loadType.displayNameEn
        val value = "${num(load.value)} $unit"
        val position = if (load.loadType == MemberLoadType.UDL) "" else " at ${num(load.position)} m"
        return "Member ${load.memberId}: $name $value$position"
    }

    private fun nodalLine(load: NodalLoad): String {
        val parts = buildList {
            if (load.fx != 0.0) add("Fx ${num(load.fx)} kN")
            if (load.fy != 0.0) add("Fy ${num(load.fy)} kN")
            if (load.mz != 0.0) add("Mz ${num(load.mz)} kN.m")
        }
        val what = if (parts.isEmpty()) "no force" else parts.joinToString(", ")
        return "Node ${load.nodeId}: $what"
    }

    /** The factors as stored, written the way a combination is written: "1.4 DL + 1.6 LL". */
    private fun factorExpression(combo: LoadCombinationFrame): String {
        val parts = buildList {
            if (combo.dlFactor != 0.0) add("${num(combo.dlFactor)} DL")
            if (combo.llFactor != 0.0) add("${num(combo.llFactor)} LL")
            if (combo.wlFactor != 0.0) add("${num(combo.wlFactor)} WL")
        }
        return if (parts.isEmpty()) "0" else parts.joinToString(" + ")
    }

    /** True when every entered case has a zero factor in [combo], so scaling the loads leaves nothing to solve. */
    private fun selectsNoLoad(combo: LoadCombinationFrame, enteredCases: List<String>): Boolean {
        if (enteredCases.isEmpty()) return false
        return enteredCases.all { factorFor(combo, normalize(it))?.let { f -> f == 0.0 } ?: false }
    }

    private fun entersNoCombination(label: String, settings: FrameAnalysisSettings): Boolean {
        val key = normalize(label)
        val combos = settings.loadCombinations
        if (combos.isEmpty()) return false
        // A label the factors are not keyed to is rejected by the engine before any solve, so it is not claimed here.
        if (factorFor(combos.first(), key) == null) return false
        return combos.all { factorFor(it, key) == 0.0 }
    }

    /** The factor this combination applies to a case label, or null when the label is not one the factors are keyed to. */
    private fun factorFor(combo: LoadCombinationFrame, label: String): Double? = when (label) {
        "DL" -> combo.dlFactor
        "LL" -> combo.llFactor
        "WL" -> combo.wlFactor
        else -> null
    }

    /** The case label as the engine keys factors to: trimmed and upper-cased. */
    private fun normalize(label: String): String = label.trim().uppercase()

    private fun num(v: Double): String {
        if (!v.isFinite()) return "-"
        if (v == 0.0) return "0"
        val whole = v.toLong()
        if (v == whole.toDouble()) return whole.toString()
        return "%.3f".format(v).trimEnd('0').trimEnd('.')
    }
}
