// Copyright (c) 2026 Ahmed Magdy. All rights reserved.
// Proprietary and confidential. No copying, modification, distribution,
// or use in training any AI model without written permission.

package com.civileg.app.domain.calculations.base

import com.civileg.app.domain.entities.DesignCode
import java.util.Locale

/**
 * The support-condition family: which row of the code's thickness/deflection table a declared support
 * condition selects, and what the page's analysis actually is.
 *
 * The condition-to-rule mapping is a table, because the condition selects a row: ECP 203-2025 Table 4-10
 * (solid 25/28/31/10, ribbed 20/23/24/8) and 6-2-1-2-6-2 (L/30, L/35, L/40), SBC 304-CR-2018 Table 7.3.1.1
 * (l/20, l/24, l/28, l/10) and Table 8.3.1.2 for a two-way panel, ACI 318M-14 Table 9.3.1.1. The ECP
 * solid-slab row is read from [SolidSlabDeemedToSatisfy] rather than copied, so the table has one owner.
 *
 * An undeclared condition never gets a row: the note is a missing input, not an assumption.
 */
object SupportConditionNote {

    /** The member whose row is being looked up. */
    enum class Member { SOLID_ONE_WAY, RIBBED_ONE_WAY, TWO_WAY_PANEL }

    /**
     * The waffle page's support case, in one place. It is not a note about a declared condition - that page
     * designs every panel as carried on beams on all sides and asks for no condition - so it is a statement
     * about the case the page uses. It lives here so that a change to the support table is read beside it.
     */
    const val WAFFLE_ON_BEAMS =
        "Support case: slab carried on beams (the design reference case 1); designed as a two-way " +
            "hollow-block slab without blocks. Beam design is not part of this page."

    /** One row of the table: the condition, its span/depth divisor and the clause that carries it. */
    data class Row(val condition: SlabSupportCondition, val divisor: Double?, val table: String, val clause: String)

    /**
     * The analysis each page actually runs. One sentence per model, so the claim is not rewritten per
     * site with a different equation or a different clause.
     */
    enum class Analysis(val sentence: String) {
        SIMPLY_SUPPORTED_STRIP(
            "the analysis is the simply-supported one-way strip, M+ = wu l^2/8 (ECP 203 Eq 6-4a), and no support negative moment is designed"
        ),
        SIMPLY_SUPPORTED_TWO_WAY_STRIP(
            "the short-direction strip carries the full panel load, Mu = wu lx^2/8, and the long direction takes the minimum steel"
        ),
        AS_DECLARED("the analysis follows the declared support condition"),
        NOT_CLAIMED("")
    }

    /** ECP 203-2025 Table 4-10 solid-slab row, read from the object that owns it. */
    private fun ecpSolid(condition: SlabSupportCondition): Row =
        Row(condition, SolidSlabDeemedToSatisfy.table410Base(condition), "ECP 203 Table 4-10 solid slabs", "ECP 203 deflection exemption")

    private fun ecpRibbed(condition: SlabSupportCondition): Row = Row(
        condition,
        when (condition) {
            SlabSupportCondition.SIMPLY_SUPPORTED -> 20.0
            SlabSupportCondition.ONE_END_CONTINUOUS -> 23.0
            SlabSupportCondition.BOTH_ENDS_CONTINUOUS -> 24.0
            SlabSupportCondition.CANTILEVER -> 8.0
            SlabSupportCondition.UNSPECIFIED -> null
        },
        "ECP 203 Table 4-10 ribbed slabs",
        "ECP 203 deflection exemption"
    )

    private fun sbcOneWay(condition: SlabSupportCondition): Row = Row(
        condition,
        when (condition) {
            SlabSupportCondition.SIMPLY_SUPPORTED -> 20.0
            SlabSupportCondition.ONE_END_CONTINUOUS -> 24.0
            SlabSupportCondition.BOTH_ENDS_CONTINUOUS -> 28.0
            SlabSupportCondition.CANTILEVER -> 10.0
            SlabSupportCondition.UNSPECIFIED -> null
        },
        "SBC 304 Table 7.3.1.1",
        "SBC 304 7.3.1.1"
    )

    /** ACI 318M-14 Table 9.3.1.1, the values the supplied translation carries. No ACI number is added by this file. */
    private fun aciBeam(condition: SlabSupportCondition): Row = Row(
        condition,
        when (condition) {
            SlabSupportCondition.SIMPLY_SUPPORTED -> 16.0
            SlabSupportCondition.ONE_END_CONTINUOUS -> 18.5
            SlabSupportCondition.BOTH_ENDS_CONTINUOUS -> 21.0
            SlabSupportCondition.CANTILEVER -> 8.0
            SlabSupportCondition.UNSPECIFIED -> null
        },
        "ACI 318 Table 9.3.1.1",
        "ACI 318 9.3.1.1"
    )

    /** The rows a code offers for one member type. A two-way panel has no divisor row on any of the three codes. */
    fun table(code: DesignCode, member: Member): List<Row> = when {
        member == Member.TWO_WAY_PANEL -> SlabSupportCondition.entries.map {
            Row(it, null, if (code == DesignCode.SBC) "SBC 304 Table 8.3.1.2" else "two-way panel", "")
        }
        code == DesignCode.ECP && member == Member.SOLID_ONE_WAY -> SlabSupportCondition.entries.map { ecpSolid(it) }
        code == DesignCode.ECP && member == Member.RIBBED_ONE_WAY -> SlabSupportCondition.entries.map { ecpRibbed(it) }
        code == DesignCode.SBC -> SlabSupportCondition.entries.map { sbcOneWay(it) }
        else -> SlabSupportCondition.entries.map { aciBeam(it) }
    }

    fun row(code: DesignCode, member: Member, condition: SlabSupportCondition): Row? =
        table(code, member).firstOrNull { it.condition == condition && it.divisor != null }

    /**
     * The note for a declared condition: the row that was applied, the ratio against its limit, and the
     * analysis the page runs. [factor] is the steel-grade factor of the code's own rule (ECP Eq 4-81,
     * SBC/ACI 9.3.1.1.1), applied as the code applies it: the table value is divided by it.
     */
    fun note(
        code: DesignCode,
        member: Member,
        condition: SlabSupportCondition,
        spanMm: Double,
        thicknessMm: Double,
        factor: Double = 1.0,
        analysis: Analysis = Analysis.AS_DECLARED,
        site: String
    ): ServiceabilityNote {
        if (condition == SlabSupportCondition.UNSPECIFIED) return undeclared(code, member, site)
        val row = row(code, member, condition)
            ?: return undeclared(code, member, site)
        val divisor = requireNotNull(row.divisor)
        val allowed = divisor / factor
        val ratio = spanMm / thicknessMm
        val text = "${row.table}, ${HordiDeemedToSatisfy.label(condition)}: L/t = ${fmt(ratio)} against the limit ${fmt(allowed)}" +
            " (L/${fmt(divisor)}" + (if (factor != 1.0) " divided by the ${fmt3(factor)} steel factor" else "") + ", ${row.clause}); " +
            analysis.sentence
        return ServiceabilityNote(
            text = text,
            state = NoteState.CALCULATED,
            clauses = listOfNotNull(row.clause.ifEmpty { null }, if (factor != 1.0) clauseOf(code) else null),
            value = ratio,
            limit = allowed,
            unit = "L/t",
            gap = NoteGap.NONE,
            passes = ratio <= allowed + 1e-9,
            site = site
        )
    }

    /** One wording for "nobody declared the support system", wherever the gate is written. */
    fun undeclaredText(tableName: String): String =
        "support condition not declared - no $tableName row is presumed; select the actual support system"

    /**
     * A minimum-thickness rule that the declared condition selects but that is not one of the table rows
     * (ECP 203-2025 Eq 6-6a for a waffle, a/35). [rule] names the rule, [clause] carries it.
     */
    fun minimumThickness(
        code: DesignCode,
        condition: SlabSupportCondition,
        providedMm: Double,
        requiredMm: Double,
        rule: String,
        clause: String,
        site: String,
        analysis: Analysis = Analysis.NOT_CLAIMED
    ): ServiceabilityNote {
        if (condition == SlabSupportCondition.UNSPECIFIED) return undeclared(code, Member.RIBBED_ONE_WAY, site)
        val ok = providedMm >= requiredMm - 1e-9
        return ServiceabilityNote(
            text = "$rule (${HordiDeemedToSatisfy.label(condition)}): t = ${fmt(providedMm)} mm against ${fmt(requiredMm)} mm ($clause)" +
                (if (analysis.sentence.isEmpty()) "" else "; " + analysis.sentence),
            state = if (ok) NoteState.EXEMPT else NoteState.NOT_CALCULATED,
            clauses = listOf(clause),
            value = providedMm,
            limit = requiredMm,
            unit = "mm",
            gap = if (ok) NoteGap.NONE else NoteGap.METHOD_NOT_IMPLEMENTED,
            passes = ok,
            site = site
        )
    }

    /** The edge assumption the slab screen states, in one place. */
    const val EDGES_DECLARED = "all edges simply supported; continuous or fixed edges are not supported on this page"

    /** The short form the verdict line uses. */
    const val EDGES_SHORT = "simply supported edges"

    /** No condition declared: nothing is presumed and no row is applied. */
    fun undeclared(code: DesignCode, member: Member, site: String): ServiceabilityNote {
        val tableName = when {
            member == Member.TWO_WAY_PANEL -> "the two-way thickness table"
            code == DesignCode.ECP -> "Table 4-10"
            code == DesignCode.SBC -> "Table 7.3.1.1"
            else -> "Table 9.3.1.1"
        }
        val clause = when (code) {
            DesignCode.ECP -> "ECP 203 deflection exemption"
            DesignCode.SBC -> "SBC 304 7.3.1.1"
            DesignCode.ACI -> ""
        }
        return ServiceabilityNote(
            text = undeclaredText(tableName) +
                (if (clause.isNotEmpty()) " ($clause)" else ""),
            state = NoteState.NOT_CALCULATED,
            clauses = listOfNotNull(clause.ifEmpty { null }),
            gap = NoteGap.MISSING_INPUT,
            site = site
        )
    }

    private fun clauseOf(code: DesignCode): String = when (code) {
        DesignCode.ECP -> "ECP 203 Eq 4-81"
        DesignCode.SBC -> "SBC 304 7.3.1.1.1"
        DesignCode.ACI -> "ACI 318 9.3.1.1.1"
    }

    private fun fmt(v: Double): String = String.format(Locale.US, "%.1f", v)
    private fun fmt3(v: Double): String = String.format(Locale.US, "%.3f", v)
}
