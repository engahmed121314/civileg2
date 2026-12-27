package com.civileg.app.domain.calculations.base

import com.civileg.app.domain.entities.DesignCode
import java.util.Locale

/**
 * The deflection family: one builder per outcome, and every page prints from the value it returns.
 *
 * The clause numbers are read from the print, per code, and are never taken from the site that
 * happens to be most numerous:
 *  - ECP 203-2025: no clause number is written for this family, and the reason is written here so the
 *    next reader does not take the silence for an oversight. The held copy is a scan with no text layer
 *    at all (445 pages, not one character of text), and its clause numbers are set in Arabic-Indic
 *    digits whose group order does not hold still: the page that carries the limits and the page that
 *    carries the exemption each support a valid number under a different digit order, and nothing in
 *    the print settles which order is the print's. A number that can be read two ways is not read, so
 *    none is claimed. What those pages do carry in Latin digits is written instead: the permitted
 *    limits are Eq 4-74 (L/250), Eq 4-75 (cantilevers, L/450), Eq 4-76 (immediate live, L/360) with
 *    Eq 4-77 defining that increment, and the additional total after finishes Eq 4-78 (L/480) and
 *    Eq 4-79 (L/240). The exemption that stands in place of the calculation is the span-to-depth
 *    table, Table 4-10, and the print asks for it also a live load not over 5 kN/m2, spans up to and including 6 m,
 *    cantilevers up to 2 m and the slab and beam-stiffness requirements of the two clauses it names;
 *    this page tests none of those, so the exemption it reports is the table row alone. The equations
 *    that carry the arithmetic (Eq 4-70 immediate with Mcr of 4-71, the long-term and total
 *    equations) stay as they are.
 *  - SBC 304-CR-2018: 7.3.1.1/7.3.2 own a one-way member and 8.3.2 owns a two-way panel; both send
 *    the numbers on to 24.2 and the limits are Table 24.2.2. A site keeps the clause that owns its
 *    own statement, so a two-way note cites 8.3.2 and a one-way note cites 7.3.2 - both are right at
 *    their own level and neither is moved to the other.
 *  - ACI: no print of ACI 318 is held for this family here, so no ACI number is written in this
 *    file. A site that cites one passes its own clause through [exempt] or [calculated]; a site with
 *    none is recorded with [NoteGap.NO_PRINT] and its name in [ServiceabilityNote.site].
 */
object DeflectionNote {

    /** One row of a code's deflection-limit table. [divisor] is the l/divisor limit. */
    data class Limit(val appliesTo: String, val divisor: Double, val clause: String)

    /** ECP 203-2025 deflection limits. */
    private val ECP_LIMITS = listOf(
        Limit("total", 250.0, "ECP 203 deflection limits, Eq 4-74"),
        Limit("cantilever total", 450.0, "ECP 203 deflection limits, Eq 4-75"),
        Limit("live", 360.0, "ECP 203 deflection limits, Eq 4-76"),
        Limit("after attachment, sensitive", 480.0, "ECP 203 deflection limits, Eq 4-78"),
        Limit("after attachment, not sensitive", 240.0, "ECP 203 deflection limits, Eq 4-79")
    )

    /** SBC 304-CR-2018 Table 24.2.2, the limits 24.2 is checked against. */
    private val SBC_LIMITS = listOf(
        Limit("flat roof", 180.0, "SBC 304 Table 24.2.2"),
        Limit("immediate live, floor", 360.0, "SBC 304 Table 24.2.2"),
        Limit("after attachment, sensitive", 480.0, "SBC 304 Table 24.2.2"),
        Limit("after attachment, not sensitive", 240.0, "SBC 304 Table 24.2.2")
    )

    /** The limits a code's calculated deflection is checked against. Empty where no print is held. */
    fun limits(code: DesignCode): List<Limit> = when (code) {
        DesignCode.ECP -> ECP_LIMITS
        DesignCode.SBC -> SBC_LIMITS
        DesignCode.ACI -> emptyList()
    }

    /** The limit in mm for one row of [limits], or null when the row is not in the table. */
    fun limitMm(code: DesignCode, appliesTo: String, spanMm: Double): Double? =
        limits(code).firstOrNull { it.appliesTo == appliesTo }?.let { spanMm / it.divisor }

    /** The clause that owns a member's deflection statement, per code and member type. */
    fun memberClause(code: DesignCode, twoWay: Boolean): String = when (code) {
        DesignCode.ECP -> "ECP 203 Table 4-10"
        DesignCode.SBC -> if (twoWay) "SBC 304 8.3.2" else "SBC 304 7.3.2"
        DesignCode.ACI -> ""
    }

    /** The clause that carries the calculated deflection a member clause sends the reader to. */
    fun calculationClause(code: DesignCode, twoWay: Boolean): String = when (code) {
        DesignCode.ECP -> "ECP 203 deflection calculation"
        DesignCode.SBC -> if (twoWay) "SBC 304 24.2.2" else "SBC 304 24.2"
        DesignCode.ACI -> ""
    }

    /** The full chain a calculated deflection hangs from, in the order a reader follows it. */
    fun clauses(code: DesignCode, twoWay: Boolean, exemption: Boolean): List<String> = when (code) {
        DesignCode.ECP -> if (exemption) {
            listOf("ECP 203 Table 4-10")
        } else {
            listOf("ECP 203 deflection calculation", "ECP 203 deflection limits")
        }
        DesignCode.SBC -> when {
            // An exempt note cites the clause that permits omitting the calculation, not the calculated-
            // deflection chain the reader never reaches.
            exemption && twoWay -> listOf("SBC 304 8.3.1.1", "SBC 304 Table 8.3.1.1")
            exemption -> listOf("SBC 304 7.3.1.1", "SBC 304 Table 7.3.1.1")
            twoWay -> listOf("SBC 304 8.3.2", "SBC 304 24.2.2", "SBC 304 Table 24.2.2")
            else -> listOf("SBC 304 7.3.2", "SBC 304 24.2", "SBC 304 Table 24.2.2")
        }
        DesignCode.ACI -> emptyList()
    }

    private fun mm(v: Double): String = String.format(Locale.US, "%.0f", v)

    private fun ratio(v: Double): String = String.format(Locale.US, "%.1f", v)

    /**
     * A deemed-to-satisfy thickness check. [basis] names the table row that produced [requiredMm], e.g.
     * "Table 7.3.1.1 l/20 x (0.4 + fy/700)". The check is exempt when [providedMm] reaches the
     * requirement; otherwise the calculated deflection is required and this page does not perform it,
     * which is a gap and not a failure.
     */
    fun thickness(
        code: DesignCode,
        twoWay: Boolean,
        providedMm: Double,
        requiredMm: Double,
        basis: String,
        site: String,
        extraClauses: List<String> = emptyList(),
        /**
         * Further minima that bind beside [requiredMm]: the code's own absolute floor, or a floor this
         * application applies. The largest governs, and the sentence names which one it was, so a value
         * the code did not ask for is never printed as though the code asked for it.
         */
        floors: List<Pair<String, Double>> = emptyList()
    ): ServiceabilityNote {
        val floorMax = floors.maxByOrNull { it.second }
        val floorGoverns = floorMax != null && floorMax.second > requiredMm + 1e-9
        val required = if (floorGoverns) floorMax!!.second else requiredMm
        val exempt = providedMm >= required - 1e-9
        val owner = memberClause(code, twoWay)
        // An exempt note cites the exemption it used; a required note cites the calculation it sends the
        // reader to, not the exemption that did not hold.
        val chain = clauses(code, twoWay, exemption = exempt) + extraClauses
        val requirement = if (floorGoverns) {
            "$basis ${mm(requiredMm)} mm and ${floorMax!!.first} ${mm(floorMax.second)} mm, of which the larger governs"
        } else basis
        val text = if (exempt) {
            "$requirement: h = ${mm(providedMm)} mm >= ${mm(required)} mm, so the deflection calculation is exempt" +
                (if (owner.isNotEmpty()) " ($owner)" else "")
        } else {
            "$requirement: h = ${mm(providedMm)} mm < ${mm(required)} mm, so the calculated deflection" +
                (if (owner.isNotEmpty()) " of $owner," else "") +
                (if (calculationClause(code, twoWay).isNotEmpty()) " per ${calculationClause(code, twoWay)}," else "") +
                " is required and is not implemented here"
        }
        // The Arabic twin is generated from the same numbers, so a page cannot print an Arabic sentence
        // that says something the English does not.
        val requirementAr = if (floorGoverns) {
            "$basis ${mm(requiredMm)} مم و${floorMax!!.first} ${mm(floorMax.second)} مم، والأكبر هو الحاكم"
        } else basis
        val textAr = if (exempt) {
            "$requirementAr: h ${mm(providedMm)} مم ≥ ${mm(required)} مم، فحساب الترخيم معفى" + (if (owner.isNotEmpty()) " ($owner)" else "")
        } else {
            // The owner clause is named before the calculation clause, the same order the English keeps: the reader
            // is told which clause required the calculation and then which clause defines it. The Arabic used to
            // carry only the calculation clause, so the sentence that reached an Arabic reader named 24.2 and never
            // the 7.3.2 or 8.3.2 that put the reader there.
            "$requirementAr: h ${mm(providedMm)} مم أقل من ${mm(required)} مم، فحساب الترخيم" +
                (if (owner.isNotEmpty()) " للمنشأ $owner" else "") +
                (if (calculationClause(code, twoWay).isNotEmpty()) "، وفق ${calculationClause(code, twoWay)}،" else "") +
                " مطلوب وغير منفَّذ هنا"
        }
        return ServiceabilityNote(
            text = text,
            state = if (exempt) NoteState.EXEMPT else NoteState.NOT_CALCULATED,
            clauses = chain,
            value = providedMm,
            limit = required,
            unit = "mm",
            gap = if (exempt) NoteGap.NONE else NoteGap.METHOD_NOT_IMPLEMENTED,
            passes = exempt,
            site = site,
            textAr = textAr
        )
    }

    /**
     * The SBC 304-CR-2018 Table 7.3.1.1 scope answer the two SBC slab pages ask for and neither can get:
     * one sentence, one Arabic twin, two sites.
     */
    fun sbcApplicabilityUnconfirmed(site: String): ServiceabilityNote = missingInput(
        DesignCode.SBC, false,
        "Table 7.3.1.1 applies only to a slab that does not support or attach to partitions or other construction likely to be damaged by large deflections (a balcony facade or finishes are such construction); this page does not ask, so the exemption stays unconfirmed",
        site,
        ar = "جدول 7.3.1.1 ينطبق فقط على بلاطة لا تحمل أو تتصل بحوائط أو إنشاءات يضرها الترخيم الكبير (واجهة البلكونة أو التشطيبات من هذا النوع)؛ الصفحة لا تسأل عن ذلك، فقبول الترخيم يبقى غير مؤكد"
    )

    /** The exemption is confirmed and holds. [sentence] is the site's own line, kept verbatim and [sentenceAr]
     * is the same sentence in Arabic, both built by whoever holds the values. [sentenceAr] is empty only while a
     * producer has not been converted, and an empty Arabic side falls back to the English line rather than
     * printing nothing. */
    fun exempt(code: DesignCode, twoWay: Boolean, sentence: String, sentenceAr: String, site: String, extraClauses: List<String> = emptyList()): ServiceabilityNote =
        ServiceabilityNote(
            text = sentence,
            state = NoteState.EXEMPT,
            clauses = clauses(code, twoWay, exemption = true) + extraClauses,
            gap = NoteGap.NONE,
            passes = true,
            site = site,
            textAr = sentenceAr
        )

    /** A calculated deflection compared with a code limit. */
    fun calculated(
        code: DesignCode,
        twoWay: Boolean,
        valueMm: Double,
        limitMm: Double,
        sentence: String,
        site: String,
        extraClauses: List<String> = emptyList(),
        ar: String = ""
    ): ServiceabilityNote = ServiceabilityNote(
        text = sentence,
        state = NoteState.CALCULATED,
        clauses = clauses(code, twoWay, exemption = false) + extraClauses,
        value = valueMm,
        limit = limitMm,
        unit = "mm",
        gap = NoteGap.NONE,
        passes = valueMm <= limitMm + 1e-9,
        site = site,
        textAr = ar
    )

    /** The clause requires a calculated deflection and no method for it is implemented on this page. */
    fun notImplemented(
        code: DesignCode,
        twoWay: Boolean,
        sentence: String,
        site: String,
        extraClauses: List<String> = emptyList(),
        ar: String = ""
    ): ServiceabilityNote = ServiceabilityNote(
        text = sentence,
        state = NoteState.NOT_CALCULATED,
        clauses = clauses(code, twoWay, exemption = false) + extraClauses,
        gap = NoteGap.METHOD_NOT_IMPLEMENTED,
        site = site,
        textAr = ar
    )

    /**
     * A deemed-to-satisfy thickness check whose requirement is the table value multiplied by a factor this
     * application applies and the code does not require. The sentence states the table value, the factor and
     * the product, so a reader can see which part came from the code and which part came from the app.
     */
    fun thicknessWithFactor(
        code: DesignCode,
        twoWay: Boolean,
        providedMm: Double,
        tableRequiredMm: Double,
        factor: Double,
        factorName: String,
        basis: String,
        site: String,
        extraClauses: List<String> = emptyList()
    ): ServiceabilityNote {
        val required = tableRequiredMm * factor
        val exempt = providedMm >= required - 1e-9
        val sentence = String.format(
            Locale.US,
            "%s gives %.0f mm; this application applies its %s x%.2f, which is not a code requirement, " +
                "so the comparison is against %.0f mm and the thickness provided is %.0f mm",
            basis, tableRequiredMm, factorName, factor, required, providedMm
        )
        return ServiceabilityNote(
            text = sentence,
            state = if (exempt) NoteState.EXEMPT else NoteState.NOT_CALCULATED,
            clauses = clauses(code, twoWay, exemption = exempt) + extraClauses,
            value = providedMm,
            limit = required,
            unit = "mm",
            gap = if (exempt) NoteGap.NONE else NoteGap.METHOD_NOT_IMPLEMENTED,
            passes = exempt,
            site = site
        )
    }

    /**
     * A deflection estimated by applying another member's table to a member the table does not cover. The
     * number exists and no clause accepts it, so the note carries no clause and stays open: nothing here
     * establishes a deemed-to-satisfy table for a joist, and printing a clause number would invent one.
     */
    fun approximationNotAcceptance(subject: String, site: String): ServiceabilityNote = ServiceabilityNote(
        text = "the deflection was approximated by applying the beam table to $subject, which is not a code " +
            "acceptance: neither SBC 304 nor ACI 318 states a deemed-to-satisfy deflection table " +
            "for it. Verify the deflection separately",
        state = NoteState.NOT_CALCULATED,
        clauses = emptyList(),
        gap = NoteGap.METHOD_NOT_IMPLEMENTED,
        site = site
    )

    /**
     * A prestressed member. The nonprestressed member clause (7.3.2, 8.3.2) does not govern a prestressed
     * slab, and no print of the prestressed clause is held here, so this builder does not borrow the
     * nonprestressed chain: it carries the one clause the page names and records the method gap.
     */
    fun notImplementedPrestressed(
        code: DesignCode,
        clause: String,
        sentence: String,
        site: String,
        ar: String = ""
    ): ServiceabilityNote = ServiceabilityNote(
        text = sentence,
        state = NoteState.NOT_CALCULATED,
        clauses = listOfNotNull(clause.takeIf { it.isNotBlank() }),
        gap = NoteGap.METHOD_NOT_IMPLEMENTED,
        site = site,
        textAr = ar
    )

    /**
     * The ECP 203-2025 exemption needs the user's answer that the building is ordinary, the loads uniform
     * and not heavy (item d) and that no element the slab carries can be damaged by deflection (item c).
     * One builder for it, because the two ECP entry points wrote the same sentence twice.
     */
    fun ecpConditionsNotConfirmed(twoWay: Boolean, site: String): ServiceabilityNote = missingInput(
        DesignCode.ECP, twoWay,
        "exemption conditions not confirmed (normal building, uniform non-heavy loads, no deflection-sensitive elements, ECP 203 Table 4-10)",
        site
    )

    /** An input the check cannot run without was not given. */
    fun missingInput(
        code: DesignCode,
        twoWay: Boolean,
        what: String,
        site: String,
        extraClauses: List<String> = emptyList(),
        ar: String = ""
    ): ServiceabilityNote = ServiceabilityNote(
        text = what,
        state = NoteState.NOT_CALCULATED,
        clauses = clauses(code, twoWay, exemption = true) + extraClauses,
        gap = NoteGap.MISSING_INPUT,
        site = site,
        textAr = ar
    )
}
